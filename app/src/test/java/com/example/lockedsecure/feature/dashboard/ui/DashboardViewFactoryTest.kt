package com.example.lockedsecure.feature.dashboard.ui

import android.app.Activity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.SeekBar
import android.widget.TextView
import com.example.lockedsecure.feature.dashboard.domain.GuardSettings
import com.example.lockedsecure.feature.dashboard.domain.ProtectionStatus
import com.example.lockedsecure.feature.powerblocker.domain.LockScreenShadeMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Unit tests for [DashboardViewFactory] verifying Core Contract C7 visual text/states,
 * button click dispatch, custom volume floor slider, and Start-on-Boot toggle.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30])
class DashboardViewFactoryTest {
    @Test
    fun rendersUnprotectedAndPartialProtectionStates() {
        val activity = Robolectric.buildActivity(Activity::class.java).create().get()
        val ui =
            DashboardViewFactory.create(
                activity,
                DashboardCallbacks(onOpenAccessibility = {}, onOpenAdmin = {}),
            )

        ui.render(ProtectionStatus(isAccessibilityEnabled = false, isAdminEnabled = false))
        val textsOff = collectTexts(ui.rootView)
        assertTrue(textsOff.containsAll(listOf("LOCKEDSECURE", "ANTI-THEFT SHIELD", "Shield Offline")))
        assertTrue(textsOff.contains("Power Blocker: Unprotected"))
        assertTrue(textsOff.contains("Uninstall Protection: Unprotected"))
        assertTrue(textsOff.containsAll(listOf("Enable Power Blocker", "Enable Admin Protection")))

        ui.render(ProtectionStatus(isAccessibilityEnabled = true, isAdminEnabled = false))
        val textsAcc = collectTexts(ui.rootView)
        assertTrue(textsAcc.containsAll(listOf("Shield Offline", "Power Blocker: Protected")))
        assertTrue(textsAcc.containsAll(listOf("Blocker Service Enabled", "Enable Admin Protection")))
    }

    @Test
    fun rendersFullyProtectedStateAndDispatchesClicks() {
        val activity = Robolectric.buildActivity(Activity::class.java).create().get()
        var accessibilityClicks = 0
        var adminClicks = 0
        val ui =
            DashboardViewFactory.create(
                context = activity,
                callbacks =
                    DashboardCallbacks(
                        onOpenAccessibility = { accessibilityClicks++ },
                        onOpenAdmin = { adminClicks++ },
                    ),
            )

        ui.render(ProtectionStatus(isAccessibilityEnabled = true, isAdminEnabled = true))
        val textsFull = collectTexts(ui.rootView)
        assertTrue(textsFull.containsAll(listOf("Shield Active", "Power Blocker: Protected")))
        assertTrue(textsFull.contains("Uninstall Protection: Protected"))
        assertTrue(textsFull.containsAll(listOf("Blocker Service Enabled", "Admin Protection Enabled")))

        val buttons = collectButtons(ui.rootView)
        assertEquals(2, buttons.size)
        buttons[0].performClick()
        buttons[1].performClick()
        assertEquals(1, accessibilityClicks)
        assertEquals(1, adminClicks)
    }

    @Test
    fun rendersAndDispatchesGuardModesVolumeFloorAndStartOnBoot() {
        val activity = Robolectric.buildActivity(Activity::class.java).create().get()
        val selectedModes = mutableListOf<LockScreenShadeMode>()
        val volumeFloorToggles = mutableListOf<Boolean>()
        val startOnBootToggles = mutableListOf<Boolean>()
        val callbacks =
            DashboardCallbacks(
                onOpenAccessibility = {},
                onOpenAdmin = {},
                onSelectShadeMode = { selectedModes += it },
                onToggleVolumeFloor = { volumeFloorToggles += it },
                onToggleStartOnBoot = { startOnBootToggles += it },
            )
        val ui = DashboardViewFactory.create(activity, callbacks)
        ui.renderSettings(GuardSettings(LockScreenShadeMode.ALLOW_SHADE, true, 75, true))

        val expected =
            listOf("LOCK-SCREEN GUARDS", "Notification Tray", "Volume Floor", "75%", "STARTUP", "Start on Boot")
        assertTrue(collectTexts(ui.rootView).containsAll(expected))
        assertNotNull(findSeekBar(ui.rootView))

        findTextView(ui.rootView, "Shield Toggles")?.performClick()
        findTextView(ui.rootView, "Block Tray")?.performClick()
        findTextView(ui.rootView, "Off")?.performClick()
        val onPills = collectTextViews(ui.rootView, "On")
        assertEquals(2, onPills.size)
        onPills[0].performClick()
        onPills[1].performClick()

        val expectedModes =
            listOf(LockScreenShadeMode.SHIELD_TOGGLES, LockScreenShadeMode.BLOCK_SHADE, LockScreenShadeMode.ALLOW_SHADE)
        assertEquals(expectedModes, selectedModes)
        assertEquals(listOf(false), volumeFloorToggles)
        assertEquals(listOf(false), startOnBootToggles)
    }

    private fun findSeekBar(root: View): SeekBar? {
        var found: SeekBar? = root as? SeekBar
        if (found == null && root is ViewGroup) {
            for (i in 0 until root.childCount) {
                found = findSeekBar(root.getChildAt(i))
                if (found != null) break
            }
        }
        return found
    }

    private fun findTextView(
        root: View,
        target: String,
    ): TextView? = collectTextViews(root, target).firstOrNull()

    private fun collectTextViews(
        root: View,
        target: String,
    ): List<TextView> {
        val result = mutableListOf<TextView>()
        if (root is TextView && root.text?.toString() == target) {
            result.add(root)
        }
        if (root is ViewGroup) {
            for (i in 0 until root.childCount) {
                result.addAll(collectTextViews(root.getChildAt(i), target))
            }
        }
        return result
    }

    private fun collectTexts(root: View): Set<String> {
        val result = mutableSetOf<String>()
        if (root is TextView && root.text != null) {
            result.add(root.text.toString())
        }
        if (root is ViewGroup) {
            for (i in 0 until root.childCount) {
                result.addAll(collectTexts(root.getChildAt(i)))
            }
        }
        return result
    }

    private fun collectButtons(root: View): List<Button> {
        val result = mutableListOf<Button>()
        if (root is Button) {
            result.add(root)
        }
        if (root is ViewGroup) {
            for (i in 0 until root.childCount) {
                result.addAll(collectButtons(root.getChildAt(i)))
            }
        }
        return result
    }
}
