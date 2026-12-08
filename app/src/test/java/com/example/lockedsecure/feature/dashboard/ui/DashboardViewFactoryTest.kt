package com.example.lockedsecure.feature.dashboard.ui

import android.app.Activity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.TextView
import com.example.lockedsecure.feature.dashboard.domain.ProtectionStatus
import com.example.lockedsecure.feature.powerblocker.domain.LockScreenShadeMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Unit tests for [DashboardViewFactory] verifying Core Contract C7 visual text/states and
 * button click dispatch across all protection combinations.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30])
class DashboardViewFactoryTest {
    @Test
    fun rendersUnprotectedAndPartialProtectionStates() {
        val activity = Robolectric.buildActivity(Activity::class.java).create().get()
        val ui = DashboardViewFactory.create(activity, onOpenAccessibility = {}, onOpenAdmin = {})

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
                onOpenAccessibility = { accessibilityClicks++ },
                onOpenAdmin = { adminClicks++ },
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
    fun rendersAndSelectsAllLockScreenShadeModes() {
        val activity = Robolectric.buildActivity(Activity::class.java).create().get()
        val selectedModes = mutableListOf<LockScreenShadeMode>()
        val volumeFloorToggles = mutableListOf<Boolean>()
        val ui =
            DashboardViewFactory.create(
                context = activity,
                onOpenAccessibility = {},
                onOpenAdmin = {},
                onSelectShadeMode = { selectedModes += it },
                onToggleVolumeFloor = { volumeFloorToggles += it },
            )

        ui.renderShadeMode(LockScreenShadeMode.ALLOW_SHADE)
        ui.renderVolumeFloor(true)
        assertTrue(collectTexts(ui.rootView).contains("LOCK-SCREEN GUARDS (OPTIONAL)"))
        assertTrue(collectTexts(ui.rootView).contains("Volume Floor While Locked"))
        assertTrue(collectTexts(ui.rootView).any { it.contains("power menu blocking only") })

        findTextView(ui.rootView, "Shield Toggles")?.performClick()
        findTextView(ui.rootView, "Block Tray")?.performClick()
        findTextView(ui.rootView, "Off")?.performClick()
        findTextView(ui.rootView, "On")?.performClick()
        assertEquals(
            listOf(
                LockScreenShadeMode.SHIELD_TOGGLES,
                LockScreenShadeMode.BLOCK_SHADE,
                LockScreenShadeMode.ALLOW_SHADE,
            ),
            selectedModes,
        )
        assertEquals(listOf(false), volumeFloorToggles)
    }

    private fun findTextView(
        root: View,
        target: String,
    ): TextView? {
        var found: TextView? = if (root is TextView && root.text?.toString() == target) root else null
        if (found == null && root is ViewGroup) {
            for (i in 0 until root.childCount) {
                found = findTextView(root.getChildAt(i), target)
                if (found != null) break
            }
        }
        return found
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
