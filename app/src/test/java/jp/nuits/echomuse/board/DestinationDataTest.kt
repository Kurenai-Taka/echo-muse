package jp.nuits.echomuse.board

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DestinationDataTest {

    @Test
    fun validateIdAcceptsTokensAndTrims() {
        assertEquals("abc-123_DEF", DestinationPolicy.validateId("  abc-123_DEF  "))
        assertEquals("a".repeat(128), DestinationPolicy.validateId("a".repeat(128)))
    }

    @Test
    fun validateIdRejectsBlankLongAndSpaced() {
        assertNull(DestinationPolicy.validateId(""))
        assertNull(DestinationPolicy.validateId("   "))
        assertNull(DestinationPolicy.validateId("a".repeat(129)))
        assertNull(DestinationPolicy.validateId("has space"))
        assertNull(DestinationPolicy.validateId("tab\there"))
        assertNull(DestinationPolicy.validateId("new\nline"))
    }

    @Test
    fun cleanLabelStripsControlsAndTrims() {
        assertEquals("受付用", DestinationPolicy.cleanLabel("  受付用  "))
        assertEquals("ab", DestinationPolicy.cleanLabel("a\nb"))
        assertEquals("あ".repeat(40), DestinationPolicy.cleanLabel("あ".repeat(40)))
    }

    @Test
    fun cleanLabelRejectsBlankAndTooLong() {
        assertNull(DestinationPolicy.cleanLabel(""))
        assertNull(DestinationPolicy.cleanLabel(" \n "))
        assertNull(DestinationPolicy.cleanLabel("あ".repeat(41)))
    }

    @Test
    fun displayLabelDefaultsToMain() {
        assertEquals("メイン", DestinationPolicy.displayLabel(null))
        assertEquals(
            "受付用",
            DestinationPolicy.displayLabel(ChatDestination("id-1", "受付用")),
        )
    }

    @Test
    fun serializeParseRoundTrip() {
        val entries = listOf(
            ChatDestination("id-1", "受付用"),
            ChatDestination("id-2", "夜間用"),
        )
        val (parsed, selected) = DestinationPolicy.parse(
            DestinationPolicy.serialize(entries, "id-2"),
        )
        assertEquals(entries, parsed)
        assertEquals("id-2", selected)
    }

    @Test
    fun parseDropsInvalidEntriesAndDanglingSelection() {
        val json = """
            {"entries":[
              {"id":"ok-1","label":"有効"},
              {"id":"has space","label":"無効"},
              {"id":"ok-1","label":"重複"},
              {"id":"","label":"空"}
            ],"selected":"has space"}
        """.trimIndent()
        val (entries, selected) = DestinationPolicy.parse(json)
        assertEquals(listOf(ChatDestination("ok-1", "有効")), entries)
        assertNull(selected)
    }

    @Test
    fun parseToleratesGarbage() {
        assertEquals(emptyList<ChatDestination>() to null, DestinationPolicy.parse(null))
        assertEquals(emptyList<ChatDestination>() to null, DestinationPolicy.parse(""))
        assertEquals(emptyList<ChatDestination>() to null, DestinationPolicy.parse("not json"))
        assertEquals(emptyList<ChatDestination>() to null, DestinationPolicy.parse("{}"))
    }

    @Test
    fun generatedIdsAreUniqueAndValid() {
        val a = DestinationPolicy.newId()
        val b = DestinationPolicy.newId()
        assertTrue(a != b)
        assertEquals(a, DestinationPolicy.validateId(a))
    }

    @Test
    fun nextGeneratedLabelUsesBaseThenNumbers() {
        // The settings create flow asks for no name: the first
        // created destination takes the fixed base label, later
        // ones take the first free numbered variant, and a gap
        // (only a numbered label in use) leaves the base free.
        assertEquals("受付用", DestinationPolicy.nextGeneratedLabel(emptyList()))
        assertEquals(
            "受付用2",
            DestinationPolicy.nextGeneratedLabel(listOf(ChatDestination("id-1", "受付用"))),
        )
        assertEquals(
            "受付用3",
            DestinationPolicy.nextGeneratedLabel(
                listOf(ChatDestination("id-1", "受付用"), ChatDestination("id-2", "受付用2")),
            ),
        )
        assertEquals(
            "受付用",
            DestinationPolicy.nextGeneratedLabel(listOf(ChatDestination("id-1", "受付用2"))),
        )
        assertEquals(
            "受付用2",
            DestinationPolicy.nextGeneratedLabel(
                listOf(ChatDestination("id-1", "受付用"), ChatDestination("id-2", "受付用3")),
            ),
        )
    }

    @Test
    fun useVideoCallTruthTable() {
        // No destination (the main chat): the 音声/映像 setting
        // — now the main-chat path preference — decides.
        assertFalse(DestinationPolicy.useVideoCall(destinationSelected = false, videoSettingEnabled = false))
        assertTrue(DestinationPolicy.useVideoCall(destinationSelected = false, videoSettingEnabled = true))
        // Destination selected: always the video path, the only
        // one that can carry the destination in SDK v0.1.0.
        assertTrue(DestinationPolicy.useVideoCall(destinationSelected = true, videoSettingEnabled = false))
        assertTrue(DestinationPolicy.useVideoCall(destinationSelected = true, videoSettingEnabled = true))
    }

    @Test
    fun generatedEntryRoundTripsAsSelection() {
        // The create-new path (settings dialog / web page) stores
        // a generated ID with a cleaned label and selects the new
        // entry; the stored form must parse back to exactly that.
        val id = DestinationPolicy.newId()
        val label = DestinationPolicy.cleanLabel(" 受付用 ")
        assertEquals("受付用", label)
        val (entries, selected) = DestinationPolicy.parse(
            DestinationPolicy.serialize(listOf(ChatDestination(id, label!!)), id),
        )
        assertEquals(listOf(ChatDestination(id, "受付用")), entries)
        assertEquals(id, selected)
    }
}
