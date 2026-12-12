package com.example.lockedsecure.feature.dashboard.domain

import com.example.lockedsecure.feature.powerblocker.domain.BootStartupStore
import com.example.lockedsecure.feature.powerblocker.domain.LockScreenShadeMode
import com.example.lockedsecure.feature.powerblocker.domain.LockScreenShadeModeStore
import com.example.lockedsecure.feature.volumefloor.LockVolumeSession
import com.example.lockedsecure.feature.volumefloor.VolumeFloorPolicy
import com.example.lockedsecure.feature.volumefloor.VolumeFloorStore

data class ProtectionStatus(
    val isAccessibilityEnabled: Boolean,
    val isAdminEnabled: Boolean,
) {
    val isFullyProtected: Boolean get() = isAccessibilityEnabled && isAdminEnabled
}

fun interface ProtectionStatusReader {
    fun readStatus(): ProtectionStatus
}

enum class SettingsTarget { ACCESSIBILITY, DEVICE_ADMIN }

sealed interface NavigationResult {
    data object Opened : NavigationResult

    data class Unavailable(
        val target: SettingsTarget,
    ) : NavigationResult
}

interface SettingsNavigator {
    fun openAccessibilitySettings(): NavigationResult

    fun openDeviceAdminSettings(): NavigationResult
}

data class GuardSettings(
    val shadeMode: LockScreenShadeMode,
    val volumeFloorEnabled: Boolean,
    val volumeFloorPercent: Int,
    val startOnBootEnabled: Boolean,
)

data class GuardStores(
    val shadeMode: LockScreenShadeModeStore = InMemoryShadeModeStore(),
    val volumeFloor: VolumeFloorStore = InMemoryVolumeFloorStore(),
    val bootStartup: BootStartupStore = InMemoryBootStartupStore(),
)

class DashboardController(
    private val statusReader: ProtectionStatusReader,
    private val navigator: SettingsNavigator,
    private val stores: GuardStores = GuardStores(),
) {
    fun loadStatus(): ProtectionStatus = statusReader.readStatus()

    fun loadGuardSettings(): GuardSettings = GuardSettings(
        stores.shadeMode.readMode(),
        stores.volumeFloor.isEnabled(),
        stores.volumeFloor.readFloorPercent(),
        stores.bootStartup.isStartOnBootEnabled(),
    )

    fun onShadeModeSelected(mode: LockScreenShadeMode) = stores.shadeMode.writeMode(mode)

    fun onVolumeFloorToggled(enabled: Boolean) {
        stores.volumeFloor.setEnabled(enabled)
        if (!enabled) stores.volumeFloor.writeSession(null)
    }

    fun onVolumeFloorPercentChanged(percent: Int) {
        stores.volumeFloor.writeFloorPercent(VolumeFloorPolicy.sanitizePercent(percent))
        stores.volumeFloor.writeSession(null)
    }

    fun onStartOnBootToggled(enabled: Boolean) = stores.bootStartup.setStartOnBootEnabled(enabled)

    fun onPowerBlockerAction(): NavigationResult = navigator.openAccessibilitySettings()

    fun onAdminProtectionAction(): NavigationResult = navigator.openDeviceAdminSettings()
}

private class InMemoryShadeModeStore : LockScreenShadeModeStore {
    private var current = LockScreenShadeMode.ALLOW_SHADE

    override fun readMode() = current

    override fun writeMode(mode: LockScreenShadeMode) {
        current = mode
    }
}

private class InMemoryVolumeFloorStore : VolumeFloorStore {
    private var enabled = true
    private var floorPercent = VolumeFloorPolicy.DEFAULT_FLOOR_PERCENT
    private var session: LockVolumeSession? = null

    override fun isEnabled() = enabled

    override fun setEnabled(enabled: Boolean) {
        this.enabled = enabled
    }

    override fun readFloorPercent() = floorPercent

    override fun writeFloorPercent(percent: Int) {
        floorPercent = VolumeFloorPolicy.sanitizePercent(percent)
    }

    override fun readSession() = session

    override fun writeSession(session: LockVolumeSession?) {
        this.session = session
    }
}

private class InMemoryBootStartupStore : BootStartupStore {
    private var startOnBoot = true

    override fun isStartOnBootEnabled() = startOnBoot

    override fun setStartOnBootEnabled(enabled: Boolean) {
        startOnBoot = enabled
    }
}
