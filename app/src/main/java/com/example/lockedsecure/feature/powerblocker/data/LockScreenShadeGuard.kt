package com.example.lockedsecure.feature.powerblocker.data

import android.accessibilityservice.AccessibilityService
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.accessibility.AccessibilityEvent
import com.example.lockedsecure.feature.powerblocker.domain.LockScreenShadeMode
import com.example.lockedsecure.feature.powerblocker.domain.LockScreenShadeModeStore
import com.example.lockedsecure.feature.powerblocker.domain.QuickSettingsShieldCalculator
import com.example.lockedsecure.feature.powerblocker.domain.ShieldLayoutResult

/**
 * Collaborator bundle for [LockScreenShadeGuard].
 */
class ShadeGuardConfig(
    val shadeModeStore: LockScreenShadeModeStore,
    val shieldCalculator: QuickSettingsShieldCalculator,
    val shadeInspector: AccessibilityShadeInspector,
    val isLockedAndIdle: () -> Boolean,
)

/**
 * Coordinates lock-screen shade protection across both `Block Tray` and `Shield Toggles` modes:
 *
 * - **`Block Tray`:** Attaches the invisible 0 ms [StatusBarGuardOverlay] over the status bar to
 *   prevent top-edge pulls outright, and uses [TouchWakeOverlay] + active gesture probing to
 *   collapse notification-drag half-pulls immediately.
 * - **`Shield Toggles`:** Leaves native pull-down gestures 100% untouched while [TouchWakeOverlay]
 *   triggers a bounded 75 ms gesture probe on `ACTION_OUTSIDE` — landing [QuickSettingsShieldOverlay]
 *   during the pull, stopping the probe as soon as the shield lands, and applying 2-frame hide
 *   hysteresis (180 ms) to eliminate flicker.
 */
class LockScreenShadeGuard(
    private val service: AccessibilityService,
    private val config: ShadeGuardConfig,
) {
    private val mainHandler = Handler(Looper.getMainLooper())
    private val confirmHideRunnable =
        Runnable {
            hideConfirmScheduled = false
            refine(fromHideConfirm = true)
        }
    private val activeProbeRunnable = Runnable { runActiveProbeStep() }

    private val statusBarGuard = StatusBarGuardOverlay(service) {}
    private val touchWakeOverlay = TouchWakeOverlay(service, ::startActiveGestureProbe)
    private val shieldOverlay = QuickSettingsShieldOverlay(service) { dismissShade() }

    private var cachedDisplay: Triple<Int, Int, Int>? = null
    private var lastMutationInspectMs: Long = -MUTATION_INSPECT_INTERVAL_MS
    private var lastDismissMs: Long = -DISMISS_COOLDOWN_MS
    private var hideConfirmScheduled: Boolean = false
    private var probeDeadlineMs: Long = 0L
    private var probeActive: Boolean = false

    /** Syncs mode-specific guards for the current lock & mode state without breaking active shields. */
    fun syncArmedState() {
        val mode = config.shadeModeStore.readMode()
        if (mode == LockScreenShadeMode.ALLOW_SHADE || !config.isLockedAndIdle()) {
            detachAll()
            return
        }
        touchWakeOverlay.attach()
        if (mode == LockScreenShadeMode.BLOCK_SHADE) {
            val display = cachedDisplay ?: config.shadeInspector.measureDisplay(service).also { cachedDisplay = it }
            statusBarGuard.attach(display.first, display.third)
            shieldOverlay.detach()
            clearTimers(stopProbe = false)
        } else {
            statusBarGuard.detach()
        }
    }

    /** Starts or extends a bounded 75 ms probe loop when the user touches or drags on lock screen. */
    fun startActiveGestureProbe() {
        val mode = config.shadeModeStore.readMode()
        if (mode == LockScreenShadeMode.ALLOW_SHADE || !config.isLockedAndIdle()) {
            detachAll()
            return
        }
        probeDeadlineMs = SystemClock.uptimeMillis() + ACTIVE_PROBE_DURATION_MS
        if (!probeActive) {
            probeActive = true
            mainHandler.removeCallbacks(activeProbeRunnable)
            mainHandler.post(activeProbeRunnable)
        }
    }

    /** Handles `TYPE_WINDOWS_CHANGED`, `TYPE_WINDOW_CONTENT_CHANGED`, and `TYPE_VIEW_SCROLLED`. */
    fun onShadeMutationEvent(
        type: Int,
        packageName: String?,
    ) {
        val mode = config.shadeModeStore.readMode()
        if (mode == LockScreenShadeMode.ALLOW_SHADE || !config.isLockedAndIdle()) {
            detachAll()
            return
        }
        val now = SystemClock.uptimeMillis()
        val isSysUi = packageName == null || config.shadeInspector.isSystemUiPackage(packageName)
        val skip =
            shouldSkipMutation(
                type = type,
                isSystemUi = isSysUi,
                now = now,
                lastOverlayMutationMs = shieldOverlay.lastMutationUptimeMs,
                lastContentInspectMs = lastMutationInspectMs,
            )
        if (skip) return
        if (isContentOrScrollEvent(type)) {
            lastMutationInspectMs = now
            if (!shieldOverlay.isShowing) {
                probeDeadlineMs = now + ACTIVE_PROBE_DURATION_MS
            }
        }
        refine(fromHideConfirm = false)
    }

    /** Inspects SystemUI nodes and updates the shield (or collapses the shade in Block Tray mode). */
    fun refine(fromHideConfirm: Boolean = false) {
        val mode = config.shadeModeStore.readMode()
        if (!isGuardActive(mode, config.isLockedAndIdle())) {
            detachAll()
            return
        }
        val display = cachedDisplay ?: config.shadeInspector.measureDisplay(service).also { cachedDisplay = it }
        val nodes = config.shadeInspector.captureSystemUiNodes(service, allowDeepFallback = true)
        when (val result = config.shieldCalculator.calculate(display.first, display.second, display.third, nodes)) {
            is ShieldLayoutResult.Show -> {
                clearTimers(stopProbe = true)
                if (mode != LockScreenShadeMode.BLOCK_SHADE) {
                    config.shadeModeStore.writeCachedShieldRect("${display.first}x${display.second}", result.rect)
                    shieldOverlay.show(result.rect)
                } else if (SystemClock.uptimeMillis() - lastDismissMs >= DISMISS_COOLDOWN_MS) {
                    dismissShade()
                }
            }
            ShieldLayoutResult.ForceDetach -> detachAll(keepWakeSensor = true)
            ShieldLayoutResult.Hide -> handleHideResult(fromHideConfirm)
        }
    }

    /** Collapses an open notification/Quick Settings shade immediately. */
    fun dismissShade() {
        clearTimers(stopProbe = true)
        shieldOverlay.detach()
        lastDismissMs = SystemClock.uptimeMillis()
        val dismissed =
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_DISMISS_NOTIFICATION_SHADE)
        if (!dismissed) {
            service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)
        }
    }

    /** Detaches active overlays (optionally keeping the touch-wake sensor alive while still locked). */
    fun detachAll(keepWakeSensor: Boolean = false) {
        clearTimers(stopProbe = true)
        shieldOverlay.detach()
        if (!keepWakeSensor) {
            cachedDisplay = null
            touchWakeOverlay.detach()
            statusBarGuard.detach()
        }
    }

    private fun runActiveProbeStep() {
        val now = SystemClock.uptimeMillis()
        val active =
            config.shadeModeStore.readMode() != LockScreenShadeMode.ALLOW_SHADE &&
                config.isLockedAndIdle()
        if (!active || now > probeDeadlineMs) {
            clearTimers(stopProbe = true)
            return
        }
        refine(fromHideConfirm = false)
        if (probeActive && SystemClock.uptimeMillis() <= probeDeadlineMs) {
            mainHandler.postDelayed(activeProbeRunnable, ACTIVE_PROBE_INTERVAL_MS)
        } else {
            clearTimers(stopProbe = true)
        }
    }

    private fun handleHideResult(fromHideConfirm: Boolean) {
        if (!shieldOverlay.isShowing) {
            clearTimers(stopProbe = false)
            return
        }
        if (fromHideConfirm) {
            clearTimers(stopProbe = false)
            shieldOverlay.detach()
        } else if (!hideConfirmScheduled) {
            hideConfirmScheduled = true
            mainHandler.postDelayed(confirmHideRunnable, HIDE_CONFIRM_DELAY_MS)
        }
    }

    private fun clearTimers(stopProbe: Boolean) {
        if (hideConfirmScheduled) {
            hideConfirmScheduled = false
            mainHandler.removeCallbacks(confirmHideRunnable)
        }
        if (stopProbe && probeActive) {
            probeActive = false
            mainHandler.removeCallbacks(activeProbeRunnable)
        }
    }

    private companion object {
        const val ACTIVE_PROBE_INTERVAL_MS = 75L
        const val ACTIVE_PROBE_DURATION_MS = 950L
        const val HIDE_CONFIRM_DELAY_MS = 180L
        const val DISMISS_COOLDOWN_MS = 300L
    }
}

private const val SELF_MUTATION_GRACE_MS = 100L
private const val MUTATION_INSPECT_INTERVAL_MS = 65L

private fun shouldSkipMutation(
    type: Int,
    isSystemUi: Boolean,
    now: Long,
    lastOverlayMutationMs: Long,
    lastContentInspectMs: Long,
): Boolean =
    when {
        type == AccessibilityEvent.TYPE_WINDOWS_CHANGED -> now - lastOverlayMutationMs < SELF_MUTATION_GRACE_MS
        isContentOrScrollEvent(type) -> !isSystemUi || now - lastContentInspectMs < MUTATION_INSPECT_INTERVAL_MS
        else -> false
    }

private fun isGuardActive(
    mode: LockScreenShadeMode,
    lockedAndIdle: Boolean,
): Boolean = mode != LockScreenShadeMode.ALLOW_SHADE && lockedAndIdle

private fun isContentOrScrollEvent(type: Int): Boolean =
    type == AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED || type == AccessibilityEvent.TYPE_VIEW_SCROLLED
