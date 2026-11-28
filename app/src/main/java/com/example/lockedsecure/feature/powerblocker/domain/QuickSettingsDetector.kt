package com.example.lockedsecure.feature.powerblocker.domain

/**
 * Classifies whether a [PowerMenuEvent] represents an expanded Quick Settings or Control Center
 * panel where Airplane Mode, Wi-Fi, or Mobile Data could be toggled while the phone is locked.
 */
fun interface QuickSettingsDetector {
    /**
     * Returns true if [event] represents a Quick Settings / Control Center surface that should
     * be collapsed while the device is locked.
     */
    fun isQuickSettings(event: PowerMenuEvent): Boolean
}

/**
 * Default cross-OEM Quick Settings / Control Center detector.
 *
 * Deliberately excludes Keyguard and Bouncer class names so lock-screen PIN/pattern entry and
 * incoming calls are never interrupted, while catching expanded Quick Settings panels across
 * AOSP, Pixel, Realme UI / ColorOS, Samsung One UI, and Xiaomi MIUI/HyperOS without needing
 * `canRetrieveWindowContent="true"`.
 */
internal class DefaultQuickSettingsDetector : QuickSettingsDetector {
    override fun isQuickSettings(event: PowerMenuEvent): Boolean {
        val className = event.className.orEmpty()
        if (!event.isWindowStateChanged || isUnlockSurface(className)) return false

        val matchesClass =
            QUICK_SETTINGS_CLASS_TOKENS.any { token ->
                className.contains(token, ignoreCase = true)
            }
        val matchesSystemUiAnnouncement =
            isSystemUiPackage(event.packageName) &&
                matchesQuickSettingsText(event.eventText)
        return matchesClass || matchesSystemUiAnnouncement
    }

    private fun isUnlockSurface(className: String): Boolean =
        UNLOCK_SURFACE_TOKENS.any { token -> className.contains(token, ignoreCase = true) }

    private fun isSystemUiPackage(packageName: String?): Boolean =
        packageName != null &&
            (packageName == SYSTEM_UI_PACKAGE || packageName.endsWith(SYSTEM_UI_SUFFIX))

    private fun matchesQuickSettingsText(text: String?): Boolean =
        text != null &&
            QUICK_SETTINGS_TEXT_TOKENS.any { token -> text.contains(token, ignoreCase = true) }

    private companion object {
        const val SYSTEM_UI_PACKAGE = "com.android.systemui"
        const val SYSTEM_UI_SUFFIX = ".systemui"
        val UNLOCK_SURFACE_TOKENS = listOf("keyguard", "bouncer", "biometric", "incall")
        val QUICK_SETTINGS_CLASS_TOKENS = listOf("QuickSettings", "QSPanel", "QSDetail", "ControlCenter")
        val QUICK_SETTINGS_TEXT_TOKENS = listOf("quick settings", "control center")
    }
}
