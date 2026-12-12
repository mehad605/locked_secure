package com.example.lockedsecure.feature.dashboard.domain

import com.example.lockedsecure.feature.powerblocker.domain.BootStartupStore
import com.example.lockedsecure.feature.powerblocker.domain.LockScreenShadeMode
import com.example.lockedsecure.feature.powerblocker.domain.LockScreenShadeModeStore
import com.example.lockedsecure.feature.volumefloor.domain.LockVolumeSession
import com.example.lockedsecure.feature.volumefloor.domain.VolumeFloorPolicy
import com.example.lockedsecure.feature.volumefloor.domain.VolumeFloorStore

/**
 * Immutable snapshot of the configurable lock-screen guards & startup settings rendered on the
 * dashboard.
 */
data class GuardSettings(
    val shadeMode: LockScreenShadeMode,
    val volumeFloorEnabled: Boolean,
    val volumeFloorPercent: Int,
    val startOnBootEnabled: Boolean,
)

/**
 * Collaborator bundle grouping the three optional lock-screen & startup persistence stores.
 */
data class GuardStores(
    val shadeMode: LockScreenShadeModeStore = InMemoryShadeModeStore(),
    val volumeFloor: VolumeFloorStore = InMemoryVolumeFloorStore(),
    val bootStartup: BootStartupStore = InMemoryBootStartupStore(),
)

/**
 * Coordinates dashboard state queries, optional lock-screen guards, startup preference, and
 * system-settings actions. Pure Kotlin controller decoupled from Android Views.
 */
class DashboardController(
    private val statusReader: ProtectionStatusReader,
    private val navigator: SettingsNavigator,
    private val stores: GuardStores = GuardStores(),
) {
    /** Reads the latest [ProtectionStatus] from the platform. */
    fun loadStatus(): ProtectionStatus = statusReader.readStatus()

    /** Reads all optional lock-screen guard and startup settings in one snapshot. */
    fun loadGuardSettings(): GuardSettings =
        GuardSettings(
            shadeMode = stores.shadeMode.readMode(),
            volumeFloorEnabled = stores.volumeFloor.isEnabled(),
            volumeFloorPercent = stores.volumeFloor.readFloorPercent(),
            startOnBootEnabled = stores.bootStartup.isStartOnBootEnabled(),
        )

    /** Persists a newly selected [LockScreenShadeMode]. */
    fun onShadeModeSelected(mode: LockScreenShadeMode) {
        stores.shadeMode.writeMode(mode)
    }

    /** Persists the user's volume-floor toggle and clears any stale lock session when turned off. */
    fun onVolumeFloorToggled(enabled: Boolean) {
        stores.volumeFloor.setEnabled(enabled)
        if (!enabled) {
            stores.volumeFloor.writeSession(null)
        }
    }

    /** Persists the user's minimum lock-screen volume floor percentage (`10..100`). */
    fun onVolumeFloorPercentChanged(percent: Int) {
        stores.volumeFloor.writeFloorPercent(VolumeFloorPolicy.sanitizePercent(percent))
        stores.volumeFloor.writeSession(null)
    }

    /** Persists whether LockedSecure starts protecting automatically on device boot. */
    fun onStartOnBootToggled(enabled: Boolean) {
        stores.bootStartup.setStartOnBootEnabled(enabled)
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
    private var floorPercent: Int = VolumeFloorPolicy.DEFAULT_FLOOR_PERCENT
    private var session: LockVolumeSession? = null

    override fun isEnabled(): Boolean = enabled

    override fun setEnabled(enabled: Boolean) {
        this.enabled = enabled
    }

    override fun readFloorPercent(): Int = floorPercent

    override fun writeFloorPercent(percent: Int) {
        floorPercent = VolumeFloorPolicy.sanitizePercent(percent)
    }

    override fun readSession(): LockVolumeSession? = session

    override fun writeSession(session: LockVolumeSession?) {
        this.session = session
    }
}

private class InMemoryBootStartupStore : BootStartupStore {
    private var startOnBoot: Boolean = true

    override fun isStartOnBootEnabled(): Boolean = startOnBoot

    override fun setStartOnBootEnabled(enabled: Boolean) {
        startOnBoot = enabled
    }
}
