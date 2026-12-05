package com.example.lockedsecure.feature.dashboard.domain

import com.example.lockedsecure.feature.powerblocker.domain.LockScreenShadeMode
import com.example.lockedsecure.feature.powerblocker.domain.LockScreenShadeModeStore

/**
 * Coordinates dashboard state queries, lock-screen shade preferences, and system-settings actions.
 *
 * Pure Kotlin controller decoupled from Android Activities and View toolkits.
 */
class DashboardController(
    private val statusReader: ProtectionStatusReader,
    private val navigator: SettingsNavigator,
    private val shadeModeStore: LockScreenShadeModeStore = InMemoryShadeModeStore(),
) {
    /**
     * Reads the latest [ProtectionStatus] from the platform.
     */
    fun loadStatus(): ProtectionStatus = statusReader.readStatus()

    /**
     * Reads the currently active [LockScreenShadeMode].
     */
    fun loadShadeMode(): LockScreenShadeMode = shadeModeStore.readMode()

    /**
     * Persists a newly selected [LockScreenShadeMode].
     */
    fun onShadeModeSelected(mode: LockScreenShadeMode) {
        shadeModeStore.writeMode(mode)
    }

    /**
     * Requests opening Android Accessibility settings.
     */
    fun onPowerBlockerAction(): NavigationResult = navigator.openAccessibilitySettings()

    /**
     * Requests opening Android Device Administrator settings.
     */
    fun onAdminProtectionAction(): NavigationResult = navigator.openDeviceAdminSettings()
}

private class InMemoryShadeModeStore : LockScreenShadeModeStore {
    private var current: LockScreenShadeMode = LockScreenShadeMode.SHIELD_TOGGLES

    override fun readMode(): LockScreenShadeMode = current

    override fun writeMode(mode: LockScreenShadeMode) {
        current = mode
    }
}
