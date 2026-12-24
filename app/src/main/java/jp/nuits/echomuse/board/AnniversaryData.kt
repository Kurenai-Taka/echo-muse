package jp.nuits.echomuse.board

import org.json.JSONObject
import java.net.URLEncoder
import java.time.LocalDate

/**
 * "What day is today" (今日はなんの日) data for the standby
 * screen: the commemorative days and annual events listed in the
 * Japanese Wikipedia date article for today (e.g. "12月25日").
 *
 * Only the article's 記念日・年中行事 (anniversaries / annual
 * events) section is used — not できごと (historical events),
 * 誕生日 (birthdays) or 忌日 (death anniversaries). One bullet of
 * that section becomes one display line, with the wikitext
 * markup stripped. The data comes from the MediaWiki API
 * (action=parse, prop=wikitext); no API key is needed.
 *
 * Failure policy matches the weather board's: when the fetch
 * fails, nothing is shown, and yesterday's items are never
 * carried over into a new day. The snapshot records the ISO
 * date its items belong to, and the UI hides items whose date
 * is not today even before the next fetch runs.
 *
 * All parse functions are pure and unit-tested; fetching is
 * separate (see the service's refreshAnniversaries).
 */

data class AnniversarySnapshot(
    val items: List<String> = emptyList(),
    /** ISO date (yyyy-MM-dd) the items belong to; "" = none. */
    val dateIso: String = "",
)

object AnniversaryUrls {
    /** MediaWiki API URL for a date's article wikitext. */
    fun apiUrl(date: LocalDate): String =
        "https://ja.wikipedia.org/w/api.php?action=parse&page=" +
            URLEncoder.encode(anniversaryPageTitle(date), "UTF-8") +
            "&prop=wikitext&format=json&formatversion=2"
}

/** Wikipedia date-article title for [date], e.g. "12月25日". */
fun anniversaryPageTitle(date: LocalDate): String =
    "${date.monthValue}月${date.dayOfMonth}日"

private const val ANNIVERSARY_SECTION = "記念日・年中行事"

/** Upper bound on items kept from one article (sanity cap; the
 *  display pages through them a few lines at a time). */
private const val MAX_ANNIVERSARY_ITEMS = 40

/**
 * Parses a MediaWiki API (action=parse, formatversion=2)
 * response body into the day's anniversary lines. Throws on a
 * malformed body, like the other board parsers; the caller
 * treats that as a fetch failure.
 */
fun parseAnniversaryApiBody(body: String): List<String> {
    val wikitext = JSONObject(body).getJSONObject("parse").getString("wikitext")
    return extractAnniversaryItems(wikitext)
}

/**
 * The display lines of the 記念日・年中行事 section of a date
 * article's wikitext: top-level bullets only (sub-bullets are
 * detail lines and are skipped), each cleaned of markup.
 * Returns an empty list when the section is absent.
 */
fun extractAnniversaryItems(wikitext: String): List<String> {
    val lines = wikitext.lines()
    val start = lines.indexOfFirst { line ->
        val t = line.trim()
        t.startsWith("==") && !t.startsWith("===") &&
            t.trim('=', ' ').trim() == ANNIVERSARY_SECTION
    }
    if (start < 0) return emptyList()
    val out = ArrayList<String>()
    for (i in start + 1 until lines.size) {
        val t = lines[i].trim()
        if (t.startsWith("==") && !t.startsWith("===")) break
        if (!t.startsWith("*") || t.startsWith("**")) continue
        val raw = t.substring(1).trim()
        // Image bullets are captions, not anniversaries.
        if (raw.startsWith("[[ファイル:") || raw.startsWith("[[File:") ||
            raw.startsWith("[[画像:")
        ) {
            continue
        }
        val cleaned = cleanAnniversaryLine(raw)
        if (cleaned.isEmpty()) continue
        out += cleaned
        if (out.size >= MAX_ANNIVERSARY_ITEMS) break
    }
    return out
}

private val REF_PAIR = Regex("<ref[^>]*>.*?</ref>", RegexOption.IGNORE_CASE)
private val REF_SELF_CLOSING = Regex("<ref[^>]*/>", RegexOption.IGNORE_CASE)
private val LINK_WITH_LABEL = Regex("""\[\[([^\]|]+)\|([^\]]+)\]\]""")
private val LINK_PLAIN = Regex("""\[\[([^\]]+)\]\]""")
private val HTML_TAG = Regex("<[^>]+>")

/**
 * Strips wikitext markup from one anniversary bullet: refs,
 * templates (nesting-aware), links (keeping the label side),
 * bold/italic markers and HTML tags.
 */
fun cleanAnniversaryLine(raw: String): String {
    var s = REF_PAIR.replace(raw, "")
    s = REF_SELF_CLOSING.replace(s, "")
    s = stripTemplates(s)
    s = LINK_WITH_LABEL.replace(s) { it.groupValues[2] }
    s = LINK_PLAIN.replace(s) { it.groupValues[1] }
    s = s.replace("'''", "").replace("''", "")
    s = HTML_TAG.replace(s, "")
    // A parenthesis that held only a template (e.g. a flag icon such as
    // {{JPN}}) is empty once the template is stripped; drop the pair too.
    var prev: String
    do {
        prev = s
        s = s.replace(Regex("（\\s*）"), "").replace(Regex("\\(\\s*\\)"), "")
    } while (s != prev)
    return s.trim()
}

/** Removes {{...}} templates, tracking nesting depth so a
 *  template inside a template goes away as a whole. */
private fun stripTemplates(s: String): String {
    val out = StringBuilder()
    var depth = 0
    var i = 0
    while (i < s.length) {
        if (s.startsWith("{{", i)) {
            depth++
            i += 2
        } else if (s.startsWith("}}", i) && depth > 0) {
            depth--
            i += 2
        } else {
            if (depth == 0) out.append(s[i])
            i++
        }
    }
    return out.toString()
}

/**
 * Paging for the standby anniversary block: items are shown a
 * page of a few lines at a time (lines never wrap; a line too
 * long for the block marquee-scrolls instead), and the page
 * advances on a fixed interval while more pages remain unseen.
 */
object AnniversaryPolicy {

    /** Lines shown at once, in both standby layouts. */
    const val LINES_PER_PAGE = 3

    /** How long one page stays before the next one rotates in. */
    const val PAGE_INTERVAL_MS = 10_000L

    fun pageCount(itemCount: Int, linesPerPage: Int = LINES_PER_PAGE): Int =
        if (itemCount <= 0) 0 else (itemCount + linesPerPage - 1) / linesPerPage

    /** The items on [page] (clamped into range). */
    fun pageItems(
        items: List<String>,
        page: Int,
        linesPerPage: Int = LINES_PER_PAGE,
    ): List<String> {
        val pages = pageCount(items.size, linesPerPage)
        if (pages == 0) return emptyList()
        val p = page.coerceIn(0, pages - 1)
        val from = p * linesPerPage
        return items.subList(from, minOf(items.size, from + linesPerPage))
    }

    /** Page index for an elapsed time: advances every
     *  [intervalMs] and wraps around. */
    fun pageIndex(elapsedMs: Long, pageCount: Int, intervalMs: Long = PAGE_INTERVAL_MS): Int {
        if (pageCount <= 0) return 0
        val step = (elapsedMs / intervalMs).coerceAtLeast(0L)
        return (step % pageCount).toInt()
    }
}
