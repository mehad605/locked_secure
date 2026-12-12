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
    fun detachesImmediatelyWhenUnlockBouncerIsVisible() {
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
    fun doesNotForceDetachWhenLockScreenEmergencyButtonCoexistsWithShade() {
        val realmeShadeWithEmergencyButton =
            listOf(
                node(id = "com.android.systemui:id/emergency_call_button", bounds = ScreenRect(220, 1380, 500, 1460)),
                node(id = "com.android.systemui:id/quick_qs_panel", bounds = rect(64, 380)),
            )

        assertEquals(
            ShieldLayoutResult.Show(ScreenRect(0, 64, screenW, 392)),
            calculator.calculate(screenW, screenH, statusBarH, realmeShadeWithEmergencyButton),
        )
    }

    @Test
    fun fallsBackToSensitiveTileLabelsForCustomOemIds() {
        val oemTiles =
            listOf(
                tileNode("com.android.systemui:id/custom_x", "Wi-Fi, On", ScreenRect(24, 100, 180, 240)),
                tileNode("com.android.systemui:id/custom_y", "Mobile data", ScreenRect(200, 100, 360, 240)),
                tileNode("com.android.systemui:id/custom_z", "Vibrate", ScreenRect(24, 260, 180, 400)),
                node(id = "com.android.systemui:id/notification_stack_scroller", bounds = rect(420, 1500)),
            )

        val result = calculator.calculate(screenW, screenH, statusBarH, oemTiles)
        assertTrue(result is ShieldLayoutResult.Show)
        assertEquals(ScreenRect(0, 92, screenW, 412), (result as ShieldLayoutResult.Show).rect)
    }

    @Test
    fun ignoresLockScreenNotificationMessagesMentioningSensitiveWords() {
        val lockScreenWithNotification =
            listOf(
                tileNode(
                    id = "com.android.systemui:id/expandable_notification_row",
                    desc = "WhatsApp: Please ring me on Wi-Fi when you get home",
                    bounds = rect(420, 580),
                ),
                node(
                    id = "com.android.systemui:id/title",
                    desc = "Wi-Fi connected",
                    bounds = ScreenRect(40, 440, 260, 490),
                ),
                tileNode(
                    id = "com.android.systemui:id/status_wifi",
                    desc = "Wi-Fi full",
                    bounds = ScreenRect(520, 12, 580, 64),
                ),
            )

        assertEquals(
            ShieldLayoutResult.Hide,
            calculator.calculate(screenW, screenH, statusBarH, lockScreenWithNotification),
        )
    }

    private fun rect(
        top: Int,
        bottom: Int,
    ): ScreenRect = ScreenRect(0, top, screenW, bottom)

    private fun tileNode(
        id: String,
        desc: String,
        bounds: ScreenRect,
    ): ShadeNodeSnapshot =
        ShadeNodeSnapshot(
            viewId = id,
            className = "android.view.ViewGroup",
            contentDescription = desc,
            text = null,
            bounds = bounds,
            isVisibleToUser = true,
            isClickable = true,
        )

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
