package com.example.lockedsecure.feature.dashboard.domain

import com.example.lockedsecure.feature.powerblocker.domain.LockScreenShadeMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pure JVM unit tests for [DashboardController], [ProtectionStatus], and [GuardSettings].
 */
class DashboardControllerTest {
    @Test
    fun protectionStatusIsFullyProtectedOnlyWhenBothEnabled() {
        assertFalse(ProtectionStatus(isAccessibilityEnabled = false, isAdminEnabled = false).isFullyProtected)
        assertFalse(ProtectionStatus(isAccessibilityEnabled = true, isAdminEnabled = false).isFullyProtected)
        assertFalse(ProtectionStatus(isAccessibilityEnabled = false, isAdminEnabled = true).isFullyProtected)
        assertTrue(ProtectionStatus(isAccessibilityEnabled = true, isAdminEnabled = true).isFullyProtected)
    }

    @Test
    fun controllerDelegatesStatusNavigationAndGuardSettings() {
        val expectedStatus = ProtectionStatus(isAccessibilityEnabled = true, isAdminEnabled = false)
        val navigator =
            object : SettingsNavigator {
                override fun openAccessibilitySettings(): NavigationResult = NavigationResult.Opened

                override fun openDeviceAdminSettings(): NavigationResult =
                    NavigationResult.Unavailable(SettingsTarget.DEVICE_ADMIN)
            }
        val controller = DashboardController(statusReader = { expectedStatus }, navigator = navigator)

        assertEquals(expectedStatus, controller.loadStatus())
        assertEquals(NavigationResult.Opened, controller.onPowerBlockerAction())
        assertEquals(
            NavigationResult.Unavailable(SettingsTarget.DEVICE_ADMIN),
            controller.onAdminProtectionAction(),
        )

        val initial = controller.loadGuardSettings()
        assertEquals(LockScreenShadeMode.ALLOW_SHADE, initial.shadeMode)
        assertTrue(initial.volumeFloorEnabled)
        assertEquals(70, initial.volumeFloorPercent)
        assertTrue(initial.startOnBootEnabled)

        controller.onShadeModeSelected(LockScreenShadeMode.SHIELD_TOGGLES)
        controller.onVolumeFloorPercentChanged(55)
        controller.onVolumeFloorToggled(false)
        controller.onStartOnBootToggled(false)

        val updated = controller.loadGuardSettings()
        assertEquals(LockScreenShadeMode.SHIELD_TOGGLES, updated.shadeMode)
        assertFalse(updated.volumeFloorEnabled)
        assertEquals(55, updated.volumeFloorPercent)
        assertFalse(updated.startOnBootEnabled)
    }
}
