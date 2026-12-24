package jp.nuits.echomuse.board

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class AnniversaryDataTest {

    @Test
    fun pageTitleIsMonthDayWithoutPadding() {
        assertEquals("12月25日", anniversaryPageTitle(LocalDate.of(2026, 12, 25)))
        assertEquals("1月1日", anniversaryPageTitle(LocalDate.of(2026, 1, 1)))
    }

    @Test
    fun apiUrlTargetsTheDateArticle() {
        val url = AnniversaryUrls.apiUrl(LocalDate.of(2026, 12, 25))
        assertTrue(url.startsWith("https://ja.wikipedia.org/w/api.php?action=parse&page="))
        assertTrue(url.contains("prop=wikitext"))
        assertTrue(url.contains("formatversion=2"))
    }

    // A wikitext fixture shaped like a real date article: other
    // sections around the anniversary one, links with and
    // without labels, a template, a ref and a sub-bullet.
    private val fixtureWikitext = """
        '''12月25日'''（じゅうにがつにじゅうごにち）は、[[グレゴリオ暦]]で年始から359日目にあたる。
        == できごと ==
        * [[1868年]] - [[ええじゃないか]]。
        == 記念日・年中行事 ==
        * [[クリスマス]]
        * マライア・キャリー「[[恋人たちのクリスマス]]」の日（[[日本記念日協会]]認定）
        * '''学校給食記念日'''<ref>出典</ref>
        * [[昭和天皇]]の{{仮名}}祭
        ** サブ項目は含めない
        * [[ファイル:Example.jpg|thumb|画像の行]]
        == 誕生日 ==
        * [[1701年]] - [[アイザック・ニュートン]]
    """.trimIndent()

    @Test
    fun extractsOnlyTheAnniversarySection() {
        val items = extractAnniversaryItems(fixtureWikitext)
        assertEquals(
            listOf(
                "クリスマス",
                "マライア・キャリー「恋人たちのクリスマス」の日（日本記念日協会認定）",
                "学校給食記念日",
                "昭和天皇の祭",
            ),
            items,
        )
    }

    @Test
    fun missingSectionYieldsNoItems() {
        assertTrue(extractAnniversaryItems("== できごと ==\n* 何か").isEmpty())
        assertTrue(extractAnniversaryItems("").isEmpty())
    }

    @Test
    fun sectionHeadingWithoutSpacesAlsoMatches() {
        val items = extractAnniversaryItems("==記念日・年中行事==\n* 元日")
        assertEquals(listOf("元日"), items)
    }

    @Test
    fun parsesApiJsonBody() {
        val body = """{"parse":{"title":"12月25日","wikitext":"== 記念日・年中行事 ==\n* [[クリスマス]]\n* [[大晦日]]ではない"}}"""
        assertEquals(listOf("クリスマス", "大晦日ではない"), parseAnniversaryApiBody(body))
    }

    @Test
    fun cleanLineStripsMarkup() {
        assertEquals("クリスマス", cleanAnniversaryLine("[[クリスマス]]"))
        assertEquals("恋人たちのクリスマス", cleanAnniversaryLine("[[All I Want for Christmas Is You|恋人たちのクリスマス]]"))
        assertEquals("太字と斜体", cleanAnniversaryLine("'''太字'''と''斜体''"))
        assertEquals("注釈なし", cleanAnniversaryLine("注釈<ref name=\"a\">脚注</ref>なし"))
        assertEquals("前後", cleanAnniversaryLine("前{{テンプレート|引数}}後"))
        assertEquals("入れ子", cleanAnniversaryLine("{{外|{{内}}}}入れ子"))
    }

    @Test
    fun cleanLineDropsParensThatHeldOnlyATemplate() {
        // Real 12月24日 lines: the parenthesis holds only a flag-icon template.
        assertEquals("クリスマス・イヴ", cleanAnniversaryLine("[[クリスマス・イヴ]]（{{World}}）"))
        assertEquals("納めの地蔵", cleanAnniversaryLine("納めの地蔵（{{JPN}}）"))
        assertEquals("半角", cleanAnniversaryLine("半角({{JPN}})"))
        // A parenthesis with real text survives.
        assertEquals("例の日（日本）", cleanAnniversaryLine("例の日（日本）"))
    }

    @Test
    fun extractsRealDecember24Items() {
        val wt = """
            == 記念日・年中行事 ==
            * [[クリスマス・イヴ]]（{{World}}）
            ** [[イエス・キリスト]]誕生を祝う[[クリスマス]]前夜。
            * 納めの地蔵（{{JPN}}）
            * 終い愛宕（{{JPN}}）
        """.trimIndent()
        assertEquals(listOf("クリスマス・イヴ", "納めの地蔵", "終い愛宕"), extractAnniversaryItems(wt))
    }

    @Test
    fun pageCountRoundsUp() {
        assertEquals(0, AnniversaryPolicy.pageCount(0))
        assertEquals(1, AnniversaryPolicy.pageCount(1))
        assertEquals(1, AnniversaryPolicy.pageCount(3))
        assertEquals(2, AnniversaryPolicy.pageCount(4))
        assertEquals(3, AnniversaryPolicy.pageCount(7))
    }

    @Test
    fun pageItemsSlicesAndClamps() {
        val items = (1..7).map { "項目$it" }
        assertEquals(listOf("項目1", "項目2", "項目3"), AnniversaryPolicy.pageItems(items, 0))
        assertEquals(listOf("項目4", "項目5", "項目6"), AnniversaryPolicy.pageItems(items, 1))
        assertEquals(listOf("項目7"), AnniversaryPolicy.pageItems(items, 2))
        assertEquals(listOf("項目7"), AnniversaryPolicy.pageItems(items, 99))
        assertTrue(AnniversaryPolicy.pageItems(emptyList(), 0).isEmpty())
    }

    @Test
    fun pageIndexAdvancesAndWraps() {
        assertEquals(0, AnniversaryPolicy.pageIndex(0L, 3))
        assertEquals(0, AnniversaryPolicy.pageIndex(9_999L, 3))
        assertEquals(1, AnniversaryPolicy.pageIndex(10_000L, 3))
        assertEquals(2, AnniversaryPolicy.pageIndex(25_000L, 3))
        assertEquals(0, AnniversaryPolicy.pageIndex(30_000L, 3))
        assertEquals(0, AnniversaryPolicy.pageIndex(10_000L, 1))
        assertEquals(0, AnniversaryPolicy.pageIndex(10_000L, 0))
    }
}
