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
 *   prevent top-edge pulls outright, and collapses notification-drag half-pulls immediately.
 * - **`Shield Toggles`:** Leaves native pull-down gestures untouched so full and half-pulled
 *   notification drags remain smooth, shows [QuickSettingsShieldOverlay] strictly over detected
 *   Quick Settings tiles, and uses 2-frame hide hysteresis + self-mutation echo suppression to
 *   eliminate overlay flicker/spasms completely.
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

    private val statusBarGuard = StatusBarGuardOverlay(service) {}
    private val shieldOverlay =
        QuickSettingsShieldOverlay(service) {
            dismissShade()
        }

    private var lastMutationInspectMs: Long = -MUTATION_INSPECT_INTERVAL_MS
    private var lastDismissMs: Long = -DISMISS_COOLDOWN_MS
    private var hideConfirmScheduled: Boolean = false

    /** Syncs mode-specific guards for the current lock & mode state without breaking active shields. */
    fun syncArmedState() {
        val mode = config.shadeModeStore.readMode()
        if (mode == LockScreenShadeMode.ALLOW_SHADE || !config.isLockedAndIdle()) {
            detachAll()
            return
        }
        if (mode == LockScreenShadeMode.BLOCK_SHADE) {
            val (width, _, statusBarHeight) = config.shadeInspector.measureDisplay(service)
            statusBarGuard.attach(width, statusBarHeight)
            shieldOverlay.detach()
            cancelPendingHide()
        } else {
            // In Shield Toggles mode, keep native drag-down smooth — no status bar interceptor.
            statusBarGuard.detach()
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
        if (shouldSkipMutationEvent(type, packageName, now)) return
        if (isContentOrScrollEvent(type)) {
            lastMutationInspectMs = now
        }
        refine(fromHideConfirm = false)
    }

    private fun shouldSkipMutationEvent(
        type: Int,
        packageName: String?,
        now: Long,
    ): Boolean =
        when {
            type == AccessibilityEvent.TYPE_WINDOWS_CHANGED ->
                now - shieldOverlay.lastMutationUptimeMs < SELF_MUTATION_GRACE_MS
            isContentOrScrollEvent(type) ->
                !config.shadeInspector.isSystemUiPackage(packageName) ||
                    now - lastMutationInspectMs < MUTATION_INSPECT_INTERVAL_MS
            else -> false
        }

    /** Inspects SystemUI nodes and updates the shield (or collapses the shade in Block Tray mode). */
    fun refine(fromHideConfirm: Boolean = false) {
        val mode = config.shadeModeStore.readMode()
        if (mode == LockScreenShadeMode.ALLOW_SHADE || !config.isLockedAndIdle()) {
            detachAll()
            return
        }
        val (width, height, statusBarHeight) = config.shadeInspector.measureDisplay(service)
        val nodes = config.shadeInspector.captureSystemUiNodes(service, allowDeepFallback = true)
        when (val result = config.shieldCalculator.calculate(width, height, statusBarHeight, nodes)) {
            is ShieldLayoutResult.Show -> handleShowResult(mode, result)
            ShieldLayoutResult.ForceDetach -> detachAll()
            ShieldLayoutResult.Hide -> handleHideResult(fromHideConfirm)
        }
    }

    /** Collapses an open notification/Quick Settings shade immediately. */
    fun dismissShade() {
        cancelPendingHide()
        shieldOverlay.detach()
        lastDismissMs = SystemClock.uptimeMillis()
        val dismissed =
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_DISMISS_NOTIFICATION_SHADE)
        if (!dismissed) {
            service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)
        }
    }

    /** Detaches all overlays immediately (called on unlock, screen off, Off mode, or security UI). */
    fun detachAll() {
        cancelPendingHide()
        statusBarGuard.detach()
        shieldOverlay.detach()
    }

    private fun handleShowResult(
        mode: LockScreenShadeMode,
        result: ShieldLayoutResult.Show,
    ) {
        cancelPendingHide()
        if (mode == LockScreenShadeMode.BLOCK_SHADE) {
            if (SystemClock.uptimeMillis() - lastDismissMs >= DISMISS_COOLDOWN_MS) {
                dismissShade()
            }
        } else {
            shieldOverlay.show(result.rect)
        }
    }

    private fun handleHideResult(fromHideConfirm: Boolean) {
        if (!shieldOverlay.isShowing) {
            cancelPendingHide()
            return
        }
        if (fromHideConfirm) {
            cancelPendingHide()
            shieldOverlay.detach()
        } else if (!hideConfirmScheduled) {
            hideConfirmScheduled = true
            mainHandler.postDelayed(confirmHideRunnable, HIDE_CONFIRM_DELAY_MS)
        }
    }

    private fun cancelPendingHide() {
        if (hideConfirmScheduled) {
            hideConfirmScheduled = false
            mainHandler.removeCallbacks(confirmHideRunnable)
        }
    }

    private companion object {
        const val SELF_MUTATION_GRACE_MS = 100L
        const val MUTATION_INSPECT_INTERVAL_MS = 70L
        const val HIDE_CONFIRM_DELAY_MS = 180L
        const val DISMISS_COOLDOWN_MS = 300L
    }
}

private fun isContentOrScrollEvent(type: Int): Boolean =
    type == AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED || type == AccessibilityEvent.TYPE_VIEW_SCROLLED
