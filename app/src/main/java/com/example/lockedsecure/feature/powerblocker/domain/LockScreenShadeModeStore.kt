package com.example.lockedsecure.feature.powerblocker.domain

/**
 * Persistence boundary for the user's optional [LockScreenShadeMode] and cached Quick Settings
 * geometry per display size.
 *
 * Platform implementations must back this with Direct-Boot-safe storage so
 * `PowerMenuBlockerService` can read it before the first unlock after a reboot.
 */
interface LockScreenShadeModeStore {
    /** Reads the persisted [LockScreenShadeMode], defaulting to [LockScreenShadeMode.ALLOW_SHADE]. */
    fun readMode(): LockScreenShadeMode

    /** Persists [mode] for immediate use by both the dashboard and accessibility service. */
    fun writeMode(mode: LockScreenShadeMode)

    /** Reads the last measured Quick Settings shield bounds for [displayKey], or null if uncalibrated. */
    fun readCachedShieldRect(displayKey: String): ScreenRect? = null

    /** Caches measured Quick Settings shield bounds [rect] for [displayKey] to guarantee 0 ms accuracy. */
    fun writeCachedShieldRect(
        displayKey: String,
        rect: ScreenRect,
    ) = Unit
}
