package com.example.lockedsecure.feature.powerblocker.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pure JVM unit tests for [QuickSettingsShieldCalculator] covering AOSP, Realme UI, MIUI,
 * and Infinix XOS shade layouts plus unlock/emergency-call safety exclusions.
 */
class QuickSettingsShieldCalculatorTest {
    private val calculator = PowerBlockerFactory.createShieldCalculator()

    private val screenW = 720
    private val screenH = 1600
    private val statusBarH = 64

    @Test
    fun hidesWhenShadeIsClosedOrOnlyStatusBarIsVisible() {
        val statusBarOnly =
            listOf(
                node(id = "com.android.systemui:id/qs_header", bounds = rect(0, 64)),
                node(id = "com.android.systemui:id/quick_qs_panel", bounds = rect(0, 0), visible = false),
            )

        assertEquals(
            ShieldLayoutResult.Hide,
            calculator.calculate(screenW, screenH, statusBarH, statusBarOnly),
        )
    }

    @Test
    fun shieldsOnlyTopQuickTogglesRowLeavingNotificationsTouchable() {
        val firstPullShade =
            listOf(
                node(id = "com.android.systemui:id/notification_panel", bounds = rect(0, 1600)),
                node(id = "com.android.systemui:id/quick_qs_panel", bounds = rect(64, 380)),
                node(id = "com.android.systemui:id/notification_stack_scroller", bounds = rect(400, 1520)),
            )

        val result = calculator.calculate(screenW, screenH, statusBarH, firstPullShade)
        assertEquals(ShieldLayoutResult.Show(ScreenRect(0, 64, screenW, 392)), result)
    }

    @Test
    fun shieldsRealmeExpandedTogglesWithoutCollapsingTrayOrCoveringTopClock() {
        val realmeExpandedShade =
            listOf(
                node(id = "com.android.systemui:id/qs_frame", bounds = rect(0, 1536)),
                node(id = "com.android.systemui:id/quick_settings_container", bounds = rect(0, 1421)),
                node(id = "com.android.systemui:id/qs_expand", bounds = rect(0, 425)),
                node(id = "com.android.systemui:id/qs_footer", bounds = rect(425, 589)),
                node(id = "com.android.systemui:id/quick_settings_panel", bounds = rect(589, 1277)),
                node(id = "com.android.systemui:id/qs_bottom", bounds = rect(1277, 1421)),
                node(id = "com.android.systemui:id/brightness_slider", bounds = rect(1301, 1381)),
            )

        val result = calculator.calculate(screenW, screenH, statusBarH, realmeExpandedShade)
        assertEquals(ShieldLayoutResult.Show(ScreenRect(0, 417, screenW, 1433)), result)
    }

    @Test
    fun ignoresAlwaysPresentEmptyQsFrameOnBareLockScreen() {
        val realmeBareLockScreen =
            listOf(
                node(id = "com.android.systemui:id/notification_panel", bounds = rect(0, 1536)),
                node(id = "com.android.systemui:id/qs_frame", bounds = rect(0, 1536)),
                node(id = "com.android.systemui:id/notification_stack_scroller", bounds = rect(0, 1440)),
                node(id = "com.android.systemui:id/wifi_combo", desc = "Wi-Fi signal full.", bounds = rect(20, 44)),
            )

        assertEquals(
            ShieldLayoutResult.Hide,
            calculator.calculate(screenW, screenH, statusBarH, realmeBareLockScreen),
        )
    }

    @Test
    fun shieldsFullScreenControlCenterWhileKeepingTrayOpen() {
        val miuiControlCenter =
            listOf(
                node(
                    id = "com.android.systemui:id/control_center",
                    cls = "com.android.systemui.controlcenter.ControlCenterPanel",
                    bounds = rect(80, 1480),
                ),
            )

        assertEquals(
            ShieldLayoutResult.Show(ScreenRect(0, 72, screenW, 1472)),
            calculator.calculate(screenW, screenH, statusBarH, miuiControlCenter),
        )
    }

    @Test
    fun shieldsEvenSmallEarlyQuickSettingsNodesBelowStatusBar() {
        val earlySlideNode =
            listOf(
                node(id = "com.android.systemui:id/quick_qs_panel", bounds = rect(64, 110)),
            )

        assertEquals(
            ShieldLayoutResult.Show(ScreenRect(0, 64, screenW, 122)),
            calculator.calculate(screenW, screenH, statusBarH, earlySlideNode),
        )
    }

    @Test
    fun detachesImmediatelyWhenUnlockBouncerOrEmergencyCallIsVisible() {
        val bouncerVisible =
            listOf(
                node(id = "com.android.systemui:id/quick_qs_panel", bounds = rect(64, 380)),
                node(id = "com.android.systemui:id/keyguard_pin_view", bounds = rect(600, 1500)),
            )

        assertEquals(
            ShieldLayoutResult.ForceDetach,
            calculator.calculate(screenW, screenH, statusBarH, bouncerVisible),
        )
    }

    @Test
    fun fallsBackToSensitiveTileLabelsForCustomOemIds() {
        val oemTiles =
            listOf(
                node(id = "com.android.systemui:id/custom_x", desc = "Wi-Fi, On", bounds = rect(100, 240)),
                node(id = "com.android.systemui:id/custom_y", desc = "Mobile data", bounds = rect(100, 240)),
                node(id = "com.android.systemui:id/custom_z", desc = "Vibrate", bounds = rect(260, 400)),
                node(id = "com.android.systemui:id/notification_stack_scroller", bounds = rect(420, 1500)),
            )

        val result = calculator.calculate(screenW, screenH, statusBarH, oemTiles)
        assertTrue(result is ShieldLayoutResult.Show)
        assertEquals(ScreenRect(0, 92, screenW, 412), (result as ShieldLayoutResult.Show).rect)
    }

    private fun rect(
        top: Int,
        bottom: Int,
    ): ScreenRect = ScreenRect(0, top, screenW, bottom)

    private fun node(
        id: String? = null,
        cls: String? = "android.view.ViewGroup",
        desc: String? = null,
        bounds: ScreenRect = rect(0, 200),
        visible: Boolean = true,
    ): ShadeNodeSnapshot =
        ShadeNodeSnapshot(
            viewId = id,
            className = cls,
            contentDescription = desc,
            text = null,
            bounds = bounds,
            isVisibleToUser = visible,
        )
}
