package com.example.lockedsecure.feature.powerblocker.domain

/**
 * Optional policy controlling how LockedSecure handles the Quick Settings / notification tray
 * while the device keyguard is locked.
 *
 * Defaults to [ALLOW_SHADE] (off) so lock-screen notification tray protection is strictly
 * opt-in; users can enable [SHIELD_TOGGLES] or [BLOCK_SHADE] from the dashboard at any time.
 */
enum class LockScreenShadeMode(
    val storageKey: String,
) {
    /** Off (default): power menu blocking only; notification tray stays untouched. */
    ALLOW_SHADE("allow_shade"),

    /** 0 ms status-bar pull proxy: arms toggle shield first, then opens notifications underneath. */
    SHIELD_TOGGLES("shield_toggles"),

    /** 0 ms status-bar guard: prevents pulling down the notification / Quick Settings tray while locked. */
    BLOCK_SHADE("block_shade"),
    ;

    companion object {
        /** Resolves [key] to a [LockScreenShadeMode], defaulting to [ALLOW_SHADE] (opt-in off). */
        fun fromStorageKey(key: String?): LockScreenShadeMode {
            val match = entries.firstOrNull { it.storageKey == key }
            return match ?: ALLOW_SHADE
        }
    }
}
