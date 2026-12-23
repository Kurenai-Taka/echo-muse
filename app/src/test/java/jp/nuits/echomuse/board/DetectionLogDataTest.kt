package jp.nuits.echomuse.board

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.TimeZone

class DetectionLogDataTest {

    init {
        // Line timestamps render in the default timezone; pin
        // it so the expectations below are stable anywhere.
        TimeZone.setDefault(TimeZone.getTimeZone("Asia/Tokyo"))
    }

    // 2026-12-23 16:43:44 JST
    private val t0 = 1798011824000L

    @Test
    fun lineFormatsCarryTheRecordedFacts() {
        assertEquals(
            "2026-12-23 16:43:44 SERVICE_START sensitivity=標準",
            DetectionLogPolicy.serviceStartLine(t0, "標準"),
        )
        assertEquals(
            "2026-12-23 16:43:44 WAKE score=0.812 sensitivity=標準",
            DetectionLogPolicy.wakeLine(t0, 0.8123f, "標準"),
        )
        assertEquals(
            "2026-12-23 16:43:44 CALL_START source=wake path=video sensitivity=高",
            DetectionLogPolicy.callStartLine(t0, "wake", "video", "高"),
        )
        assertEquals(
            "2026-12-23 16:43:44 CALL_END reason=user_hangup durationSec=12",
            DetectionLogPolicy.callEndLine(t0, "user_hangup", 12),
        )
        assertEquals(
            "2026-12-23 16:43:44 CALL_END reason=auto_false_accept durationSec=6 maxRms=812",
            DetectionLogPolicy.callEndLine(t0, "auto_false_accept", 6, 812),
        )
    }

    @Test
    fun appendedToEmptyFileIsJustTheLine() {
        assertEquals("a\n", DetectionLogPolicy.appended("", "a", maxBytes = 100))
    }

    @Test
    fun appendedKeepsEverythingUnderTheCap() {
        val once = DetectionLogPolicy.appended("", "one", maxBytes = 100)
        val twice = DetectionLogPolicy.appended(once, "two", maxBytes = 100)
        assertEquals("one\ntwo\n", twice)
    }

    @Test
    fun appendedRepairsAMissingTrailingNewline() {
        assertEquals("one\ntwo\n", DetectionLogPolicy.appended("one", "two", maxBytes = 100))
    }

    @Test
    fun appendedDropsOldestCompleteLinesPastTheCap() {
        // Each line is 4 chars + newline = 5 bytes; cap 12
        // holds at most two lines.
        var text = ""
        for (line in listOf("aaaa", "bbbb", "cccc", "dddd")) {
            text = DetectionLogPolicy.appended(text, line, maxBytes = 12)
        }
        assertEquals("cccc\ndddd\n", text)
        assertTrue(text.toByteArray(Charsets.UTF_8).size <= 12)
    }

    @Test
    fun appendedCountsUtf8BytesNotCharacters() {
        // 標準 is 2 characters but 6 UTF-8 bytes; with the
        // newline each line costs 7 bytes, so a 15-byte cap
        // holds two lines, not three.
        var text = ""
        repeat(3) {
            text = DetectionLogPolicy.appended(text, "標準", maxBytes = 15)
        }
        assertEquals("標準\n標準\n", text)
    }

    @Test
    fun appendedAlwaysKeepsTheNewestLine() {
        val text = DetectionLogPolicy.appended("old\n", "newest", maxBytes = 3)
        assertEquals("newest\n", text)
    }

    @Test
    fun displayTextShowsNewestFirst() {
        assertEquals(
            "third\nsecond\nfirst",
            DetectionLogPolicy.displayText("first\nsecond\nthird\n"),
        )
        assertEquals("", DetectionLogPolicy.displayText(""))
        assertEquals("", DetectionLogPolicy.displayText("\n"))
    }

    @Test
    fun probeIgnoresRoomLevelInput() {
        val probe = FalseAcceptPolicy.Probe()
        // The loudest room audio observed on 2026-12-23.
        probe.onFrameRms(927.0)
        probe.onFrameRms(120.0)
        assertFalse(probe.heardVoice)
        assertEquals(927.0, probe.maxRms, 0.0)
    }

    @Test
    fun probeHearsDirectedSpeech() {
        val probe = FalseAcceptPolicy.Probe()
        probe.onFrameRms(300.0)
        probe.onFrameRms(16_016.0)
        assertTrue(probe.heardVoice)
    }

    @Test
    fun verdictWaitsForTheFullWindow() {
        val probe = FalseAcceptPolicy.Probe()
        probe.onFrameRms(500.0)
        assertFalse(probe.shouldAutoHangup(FalseAcceptPolicy.WINDOW_MS - 1))
        assertTrue(probe.shouldAutoHangup(FalseAcceptPolicy.WINDOW_MS))
        assertTrue(probe.shouldAutoHangup(FalseAcceptPolicy.WINDOW_MS + 60_000))
    }

    @Test
    fun verdictNeverFiresAfterVoiceWasHeard() {
        val probe = FalseAcceptPolicy.Probe()
        probe.onFrameRms(FalseAcceptPolicy.VOICE_RMS_THRESHOLD)
        assertFalse(probe.shouldAutoHangup(FalseAcceptPolicy.WINDOW_MS))
        assertFalse(probe.shouldAutoHangup(Long.MAX_VALUE / 2))
    }
}
