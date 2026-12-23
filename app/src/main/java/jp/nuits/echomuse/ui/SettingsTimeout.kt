package jp.nuits.echomuse.ui

/**
 * The settings screen's idle auto-return: after [TIMEOUT_MS]
 * with no touch, the settings (or an optionally-opened setup
 * step) closes itself and the standby screen comes back, so a
 * settings screen left open by accident does not cover the
 * standby board forever.
 *
 * The predicate is pure so the timing rule is unit-tested;
 * MainActivity supplies the context gates (never while the web
 * setup overlay is up — that session has its own countdown —
 * and never while the BLE pairing window is open).
 */
object SettingsTimeout {
    /** Idle time after which the settings screen closes: 60 s. */
    const val TIMEOUT_MS = 60_000L

    /** True when the idle limit has been reached. [enabled]
     *  carries the context gates (which screen is showing, no
     *  pairing window); the clock comparison is all that happens
     *  here. */
    fun isDue(nowMs: Long, lastTouchMs: Long, enabled: Boolean): Boolean =
        enabled && nowMs - lastTouchMs >= TIMEOUT_MS
}
