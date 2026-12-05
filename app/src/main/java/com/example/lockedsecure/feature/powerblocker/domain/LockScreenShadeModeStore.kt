package com.example.lockedsecure.feature.powerblocker.domain

/**
 * Persistence boundary for the user's selected [LockScreenShadeMode].
 *
 * Platform implementations must back this with Direct-Boot-safe storage so
 * `PowerMenuBlockerService` can read it before the first unlock after a reboot.
 */
interface LockScreenShadeModeStore {
    /** Reads the persisted [LockScreenShadeMode], defaulting to [LockScreenShadeMode.SHIELD_TOGGLES]. */
    fun readMode(): LockScreenShadeMode

    /** Persists [mode] for immediate use by both the dashboard and accessibility service. */
    fun writeMode(mode: LockScreenShadeMode)
}
