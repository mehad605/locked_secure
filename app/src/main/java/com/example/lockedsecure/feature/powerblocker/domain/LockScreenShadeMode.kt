package com.example.lockedsecure.feature.powerblocker.domain

/**
 * Policy controlling how LockedSecure handles the Quick Settings / notification shade
 * while the device keyguard is locked.
 */
enum class LockScreenShadeMode(
    val storageKey: String,
) {
    /** Allow pulling down notifications while overlaying an auto-fit shield over Quick Settings toggles. */
    SHIELD_TOGGLES("shield_toggles"),

    /** Immediately collapse the Quick Settings / Control Center shade while locked. */
    BLOCK_SHADE("block_shade"),

    /** Only block the power/shutdown menu; leave the notification shade untouched. */
    ALLOW_SHADE("allow_shade"),
    ;

    companion object {
        /** Resolves [key] to a [LockScreenShadeMode], defaulting to [SHIELD_TOGGLES]. */
        fun fromStorageKey(key: String?): LockScreenShadeMode {
            val match = entries.firstOrNull { it.storageKey == key }
            return match ?: SHIELD_TOGGLES
        }
    }
}
