package com.example.lockedsecure.feature.powerblocker.domain

/**
 * Decision produced by [PowerMenuActionPolicy] for an incoming [PowerMenuEvent].
 */
enum class PowerMenuDecision {
    /** Dismiss the system power/shutdown dialog immediately because the device is locked. */
    BLOCK_AND_DISMISS,

    /** Collapse an expanded Quick Settings / Control Center shade while the device is locked. */
    DISMISS_QUICK_SETTINGS,

    /** Allow the shade to remain open while shielding Quick Settings tiles with an auto-fit overlay. */
    SHIELD_QUICK_SETTINGS,

    /** Leave the window untouched (either not a blocked surface or device is unlocked). */
    ALLOW,
}

/**
 * Combines [PowerMenuDetector], [QuickSettingsDetector], and [LockStateProvider] to decide
 * whether a window event must be dismissed while the screen is locked.
 */
interface PowerMenuActionPolicy {
    /**
     * Evaluates [event] against the current lock state and returns the required [PowerMenuDecision].
     */
    fun evaluate(event: PowerMenuEvent): PowerMenuDecision
}

/**
 * Default policy: dismisses detected power menus and Quick Settings panels strictly while the
 * keyguard is locked.
 *
 * Lock state is queried lazily only after a detector matches so ordinary window transitions
 * avoid an unnecessary IPC call to `KeyguardManager`.
 */
internal class DefaultPowerMenuActionPolicy(
    private val detector: PowerMenuDetector,
    private val lockStateProvider: LockStateProvider,
    private val quickSettingsDetector: QuickSettingsDetector = DefaultQuickSettingsDetector(),
    private val shadeModeProvider: () -> LockScreenShadeMode = { LockScreenShadeMode.SHIELD_TOGGLES },
) : PowerMenuActionPolicy {
    override fun evaluate(event: PowerMenuEvent): PowerMenuDecision {
        val candidateDecision =
            when {
                detector.isPowerMenu(event) -> PowerMenuDecision.BLOCK_AND_DISMISS
                quickSettingsDetector.isQuickSettings(event) -> shadeDecision(shadeModeProvider())
                else -> PowerMenuDecision.ALLOW
            }
        return if (candidateDecision != PowerMenuDecision.ALLOW && lockStateProvider.isDeviceLocked()) {
            candidateDecision
        } else {
            PowerMenuDecision.ALLOW
        }
    }

    private fun shadeDecision(mode: LockScreenShadeMode): PowerMenuDecision =
        when (mode) {
            LockScreenShadeMode.SHIELD_TOGGLES -> PowerMenuDecision.SHIELD_QUICK_SETTINGS
            LockScreenShadeMode.BLOCK_SHADE -> PowerMenuDecision.DISMISS_QUICK_SETTINGS
            LockScreenShadeMode.ALLOW_SHADE -> PowerMenuDecision.ALLOW
        }
}

/**
 * Factory creating the default [PowerMenuActionPolicy] and [QuickSettingsShieldCalculator]
 * without exposing internal implementations.
 */
object PowerBlockerFactory {
    /**
     * Creates a [PowerMenuActionPolicy] wired with the default cross-OEM detectors and [shadeModeProvider].
     */
    fun createPolicy(
        lockStateProvider: LockStateProvider,
        detector: PowerMenuDetector = DefaultPowerMenuDetector(),
        quickSettingsDetector: QuickSettingsDetector = DefaultQuickSettingsDetector(),
        shadeModeProvider: () -> LockScreenShadeMode = { LockScreenShadeMode.SHIELD_TOGGLES },
    ): PowerMenuActionPolicy =
        DefaultPowerMenuActionPolicy(
            detector = detector,
            lockStateProvider = lockStateProvider,
            quickSettingsDetector = quickSettingsDetector,
            shadeModeProvider = shadeModeProvider,
        )

    /**
     * Creates the default cross-OEM [QuickSettingsShieldCalculator].
     */
    fun createShieldCalculator(): QuickSettingsShieldCalculator = DefaultQuickSettingsShieldCalculator()
}
