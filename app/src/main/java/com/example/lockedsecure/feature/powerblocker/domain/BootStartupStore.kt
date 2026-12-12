package com.example.lockedsecure.feature.powerblocker.domain

/**
 * Pure Kotlin policy deciding whether LockedSecure should run automatically for the current device
 * boot cycle based on the user's `Start on Boot` preference.
 */
object BootStartupPolicy {
    /**
     * Returns true when protection should be active for [currentBootCount]:
     * - Always true when [startOnBootEnabled] is enabled (including Direct Boot before unlock).
     * - When [startOnBootEnabled] is disabled, true only after the user explicitly opens
     *   LockedSecure during this boot cycle (`authorizedBootCount == currentBootCount`).
     */
    fun isActiveForBoot(
        startOnBootEnabled: Boolean,
        currentBootCount: Int,
        authorizedBootCount: Int,
    ): Boolean = startOnBootEnabled || authorizedBootCount == currentBootCount
}

/**
 * Persistence contract for the user's `Start on Boot` preference and last user-authorized boot
 * count.
 */
interface BootStartupStore {
    /** Returns true if LockedSecure should start protecting immediately when the device boots. */
    fun isStartOnBootEnabled(): Boolean

    /** Persists whether LockedSecure should start automatically on boot. */
    fun setStartOnBootEnabled(enabled: Boolean)

    /** Authorizes protection for the current device boot cycle (called when user opens the app). */
    fun authorizeCurrentBoot() = Unit

    /** Returns true if protection is authorized to run during the current device boot cycle. */
    fun isActiveForCurrentBoot(): Boolean = isStartOnBootEnabled()
}
