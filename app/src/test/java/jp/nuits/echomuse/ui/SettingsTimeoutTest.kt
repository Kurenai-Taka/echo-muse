package jp.nuits.echomuse.ui

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsTimeoutTest {

    @Test
    fun timeoutIsSixtySeconds() {
        assertTrue(SettingsTimeout.TIMEOUT_MS == 60_000L)
    }

    @Test
    fun dueExactlyAtTheLimit() {
        val t0 = 1_000_000L
        assertFalse(SettingsTimeout.isDue(t0 + 59_999L, t0, enabled = true))
        assertTrue(SettingsTimeout.isDue(t0 + 60_000L, t0, enabled = true))
        assertTrue(SettingsTimeout.isDue(t0 + 600_000L, t0, enabled = true))
    }

    @Test
    fun neverDueWhileDisabled() {
        val t0 = 1_000_000L
        // The context gates (web setup overlay up, pairing
        // window open, a dialog showing) all arrive as
        // enabled = false and must hold the return back forever.
        assertFalse(SettingsTimeout.isDue(t0 + 3_600_000L, t0, enabled = false))
    }

    @Test
    fun aTouchRestartsTheClock() {
        val t0 = 1_000_000L
        val touched = t0 + 50_000L
        assertFalse(SettingsTimeout.isDue(t0 + 100_000L, touched, enabled = true))
        assertTrue(SettingsTimeout.isDue(touched + 60_000L, touched, enabled = true))
    }
}
