package com.example.lockedsecure.feature.powerblocker.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pure JVM unit tests for the power-menu blocker domain logic (zero Android framework dependency).
 */
class PowerMenuActionPolicyTest {
    @Test
    fun lazyLockStateIsNotQueriedForIrrelevantWindows() {
        var lockQueries = 0
        val policy =
            PowerBlockerFactory.createPolicy(
                lockStateProvider = {
                    lockQueries++
                    true
                },
            )

        val decision =
            policy.evaluate(
                PowerMenuEvent(
                    isWindowStateChanged = true,
                    packageName = "com.android.launcher",
                    className = "com.android.launcher.Launcher",
                ),
            )

        assertEquals(PowerMenuDecision.ALLOW, decision)
        assertEquals("Lock state should not be queried for non-power-menu events", 0, lockQueries)
    }

    @Test
    fun blocksMatchingPowerMenuOnlyWhenLocked() {
        var locked = true
        val policy = PowerBlockerFactory.createPolicy(lockStateProvider = { locked })
        val event =
            PowerMenuEvent(
                isWindowStateChanged = true,
                packageName = "com.android.systemui",
                className = "com.android.systemui.globalactions.GlobalActionsDialogLite",
            )

        assertEquals(PowerMenuDecision.BLOCK_AND_DISMISS, policy.evaluate(event))

        locked = false
        assertEquals(PowerMenuDecision.ALLOW, policy.evaluate(event))
    }

    @Test
    fun customDetectorCanBeSubstitutedBehindInterface() {
        val customDetector = PowerMenuDetector { it.className == "CustomShutdownSheet" }
        val policy =
            PowerBlockerFactory.createPolicy(
                lockStateProvider = { true },
                detector = customDetector,
            )

        assertTrue(
            policy.evaluate(
                PowerMenuEvent(true, "com.oem.ui", "CustomShutdownSheet"),
            ) == PowerMenuDecision.BLOCK_AND_DISMISS,
        )
        assertFalse(
            policy.evaluate(
                PowerMenuEvent(true, "com.android.systemui", "GlobalActionsDialog"),
            ) == PowerMenuDecision.BLOCK_AND_DISMISS,
        )
    }

    @Test
    fun routesQuickSettingsAccordingToSelectedShadeModeAndSkipsKeyguardSurfaces() {
        var locked = true
        var mode = LockScreenShadeMode.SHIELD_TOGGLES
        val policy =
            PowerBlockerFactory.createPolicy(
                lockStateProvider = { locked },
                shadeModeProvider = { mode },
            )
        val qsEvent =
            PowerMenuEvent(
                isWindowStateChanged = true,
                packageName = "com.android.systemui",
                className = "android.widget.FrameLayout",
                eventText = "Quick settings.",
            )

        assertEquals(PowerMenuDecision.SHIELD_QUICK_SETTINGS, policy.evaluate(qsEvent))

        mode = LockScreenShadeMode.BLOCK_SHADE
        assertEquals(PowerMenuDecision.DISMISS_QUICK_SETTINGS, policy.evaluate(qsEvent))

        mode = LockScreenShadeMode.ALLOW_SHADE
        assertEquals(PowerMenuDecision.ALLOW, policy.evaluate(qsEvent))

        mode = LockScreenShadeMode.BLOCK_SHADE
        locked = false
        assertEquals(PowerMenuDecision.ALLOW, policy.evaluate(qsEvent))

        locked = true
        val bouncerEvent =
            PowerMenuEvent(
                isWindowStateChanged = true,
                packageName = "com.android.systemui",
                className = "com.android.systemui.keyguard.KeyguardBouncer",
                eventText = "Quick settings",
            )
        assertEquals(PowerMenuDecision.ALLOW, policy.evaluate(bouncerEvent))
    }
}
