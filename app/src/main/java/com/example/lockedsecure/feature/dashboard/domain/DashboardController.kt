package com.example.lockedsecure.feature.dashboard.domain

import com.example.lockedsecure.feature.powerblocker.domain.LockScreenShadeMode
import com.example.lockedsecure.feature.powerblocker.domain.LockScreenShadeModeStore
import com.example.lockedsecure.feature.volumefloor.domain.LockVolumeSession
import com.example.lockedsecure.feature.volumefloor.domain.VolumeFloorStore

/**
 * Coordinates dashboard state queries, optional lock-screen guards, and system-settings actions.
 *
 * Pure Kotlin controller decoupled from Android Activities and View toolkits.
 */
class DashboardController(
    private val statusReader: ProtectionStatusReader,
    private val navigator: SettingsNavigator,
    private val shadeModeStore: LockScreenShadeModeStore = InMemoryShadeModeStore(),
    private val volumeFloorStore: VolumeFloorStore = InMemoryVolumeFloorStore(),
) {
    /** Reads the latest [ProtectionStatus] from the platform. */
    fun loadStatus(): ProtectionStatus = statusReader.readStatus()

    /** Reads the currently active [LockScreenShadeMode]. */
    fun loadShadeMode(): LockScreenShadeMode = shadeModeStore.readMode()

    /** Persists a newly selected [LockScreenShadeMode]. */
    fun onShadeModeSelected(mode: LockScreenShadeMode) {
        shadeModeStore.writeMode(mode)
    }

    /** Returns true if the 70% / pre-lock volume floor guard is enabled. */
    fun loadVolumeFloorEnabled(): Boolean = volumeFloorStore.isEnabled()

    /** Persists the user's volume-floor preference and clears any stale lock session when turned off. */
    fun onVolumeFloorToggled(enabled: Boolean) {
        volumeFloorStore.setEnabled(enabled)
        if (!enabled) {
            volumeFloorStore.writeSession(null)
        }
    }

    /** Requests opening Android Accessibility settings. */
    fun onPowerBlockerAction(): NavigationResult = navigator.openAccessibilitySettings()

    /** Requests opening Android Device Administrator settings. */
    fun onAdminProtectionAction(): NavigationResult = navigator.openDeviceAdminSettings()
}

private class InMemoryShadeModeStore : LockScreenShadeModeStore {
    private var current: LockScreenShadeMode = LockScreenShadeMode.ALLOW_SHADE

    override fun readMode(): LockScreenShadeMode = current

    override fun writeMode(mode: LockScreenShadeMode) {
        current = mode
    }
}

private class InMemoryVolumeFloorStore : VolumeFloorStore {
    private var enabled: Boolean = true
    private var session: LockVolumeSession? = null

    override fun isEnabled(): Boolean = enabled

    override fun setEnabled(enabled: Boolean) {
        this.enabled = enabled
    }

    override fun readSession(): LockVolumeSession? = session

    override fun writeSession(session: LockVolumeSession?) {
        this.session = session
    }
}
