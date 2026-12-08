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
import com.example.lockedsecure.feature.powerblocker.domain.ScreenRect
import com.example.lockedsecure.feature.powerblocker.domain.ShieldLayoutResult
import kotlin.math.roundToInt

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
 * Coordinates the 0 ms top status-bar pull proxy, pre-armed invisible QS peek barrier (closing
 * notification-drag half-pull workarounds), and auto-fit frosted Quick-Toggle Shield.
 */
class LockScreenShadeGuard(
    private val service: AccessibilityService,
    private val config: ShadeGuardConfig,
) {
    private val mainHandler = Handler(Looper.getMainLooper())
    private val settleRefineRunnable = Runnable { refine(allowDeepFallback = true) }

    private val statusBarGuard = StatusBarGuardOverlay(service, ::handleStatusBarPullDown)
    private val shieldOverlay =
        QuickSettingsShieldOverlay(service) {
            rearmPeekOrDetach()
            dismissShade()
        }

    private var preferQuickSettingsAction: Boolean = false
    private var canFallbackToQuickSettings: Boolean = false
    private var lastContentInspectMs: Long = 0L

    /** Syncs top-bar and invisible peek-band guards for the current lock & mode state. */
    fun syncArmedState() {
        val active =
            config.shadeModeStore.readMode() != LockScreenShadeMode.ALLOW_SHADE &&
                config.isLockedAndIdle()
        if (!active) {
            detachAll()
            return
        }
        val (width, height, statusBarHeight) = config.shadeInspector.measureDisplay(service)
        statusBarGuard.attach(width, statusBarHeight)
        if (!shieldOverlay.isShowing) {
            shieldOverlay.arm(peekBandRect(width, height, statusBarHeight))
        }
    }

    /** Handles `TYPE_WINDOWS_CHANGED` and strictly-gated `TYPE_WINDOW_CONTENT_CHANGED` events. */
    fun onShadeMutationEvent(
        type: Int,
        packageName: String?,
    ) {
        val active =
            config.shadeModeStore.readMode() != LockScreenShadeMode.ALLOW_SHADE &&
                config.isLockedAndIdle()
        if (!active) {
            detachAll()
            return
        }
        if (type == AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED) {
            val now = SystemClock.uptimeMillis()
            val skip =
                !config.shadeInspector.isSystemUiPackage(packageName) ||
                    now - lastContentInspectMs < CONTENT_INSPECT_DEBOUNCE_MS
            if (skip) return
            lastContentInspectMs = now
        }
        if (!canFallbackToQuickSettings) {
            refine(allowDeepFallback = false)
        }
    }

    /** Refines shield bounds (or dismisses in Block Tray mode) from live SystemUI nodes. */
    fun refine(allowDeepFallback: Boolean) {
        val mode = config.shadeModeStore.readMode()
        if (mode == LockScreenShadeMode.ALLOW_SHADE || !config.isLockedAndIdle()) {
            detachAll()
            return
        }
        val (width, height, statusBarHeight) = config.shadeInspector.measureDisplay(service)
        val nodes = config.shadeInspector.captureSystemUiNodes(service, allowDeepFallback = allowDeepFallback)
        when (val result = config.shieldCalculator.calculate(width, height, statusBarHeight, nodes)) {
            is ShieldLayoutResult.Show -> {
                canFallbackToQuickSettings = false
                if (mode == LockScreenShadeMode.BLOCK_SHADE) {
                    dismissShade()
                } else {
                    config.shadeModeStore.writeCachedShieldRect("${width}x$height", result.rect)
                    shieldOverlay.show(result.rect)
                }
            }
            ShieldLayoutResult.ForceDetach -> detachAll()
            ShieldLayoutResult.Hide -> applyHiddenShade(mode)
        }
    }

    /** Collapses any open notification/Quick Settings shade and returns to armed peek state. */
    fun dismissShade() {
        rearmPeekOrDetach()
        val dismissed =
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_DISMISS_NOTIFICATION_SHADE)
        if (!dismissed) {
            service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)
        }
    }

    /** Detaches all overlays immediately (called on unlock, screen off, Off mode, or security UI). */
    fun detachAll() {
        canFallbackToQuickSettings = false
        mainHandler.removeCallbacks(settleRefineRunnable)
        statusBarGuard.detach()
        shieldOverlay.detach()
    }

    private fun handleStatusBarPullDown() {
        val mode = config.shadeModeStore.readMode()
        if (mode == LockScreenShadeMode.ALLOW_SHADE || !config.isLockedAndIdle()) {
            detachAll()
            return
        }
        if (mode == LockScreenShadeMode.SHIELD_TOGGLES) {
            val (width, height, statusBarHeight) = config.shadeInspector.measureDisplay(service)
            val initialRect =
                config.shadeModeStore.readCachedShieldRect("${width}x$height")
                    ?: peekBandRect(width, height, statusBarHeight)
            shieldOverlay.show(initialRect)
            val action =
                if (preferQuickSettingsAction) {
                    AccessibilityService.GLOBAL_ACTION_QUICK_SETTINGS
                } else {
                    AccessibilityService.GLOBAL_ACTION_NOTIFICATIONS
                }
            canFallbackToQuickSettings = !preferQuickSettingsAction
            service.performGlobalAction(action)
            mainHandler.removeCallbacks(settleRefineRunnable)
            val delay = if (preferQuickSettingsAction) QS_SETTLE_DELAY_MS else NOTIF_SETTLE_DELAY_MS
            mainHandler.postDelayed(settleRefineRunnable, delay)
        }
    }

    private fun applyHiddenShade(mode: LockScreenShadeMode) {
        if (canFallbackToQuickSettings && mode == LockScreenShadeMode.SHIELD_TOGGLES) {
            canFallbackToQuickSettings = false
            preferQuickSettingsAction = true
            service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_QUICK_SETTINGS)
            mainHandler.removeCallbacks(settleRefineRunnable)
            mainHandler.postDelayed(settleRefineRunnable, QS_SETTLE_DELAY_MS)
        } else {
            rearmPeekOrDetach()
        }
    }

    private fun rearmPeekOrDetach() {
        val active =
            config.shadeModeStore.readMode() != LockScreenShadeMode.ALLOW_SHADE &&
                config.isLockedAndIdle()
        if (active) {
            val (width, height, statusBarHeight) = config.shadeInspector.measureDisplay(service)
            shieldOverlay.arm(peekBandRect(width, height, statusBarHeight))
        } else {
            detachAll()
        }
    }

    private fun peekBandRect(
        width: Int,
        height: Int,
        statusBarHeight: Int,
    ): ScreenRect {
        val peekHeightPx = (PEEK_BAND_DP * service.resources.displayMetrics.density).roundToInt()
        val bottom = (statusBarHeight + peekHeightPx).coerceAtMost((height * MAX_PEEK_RATIO).toInt())
        return ScreenRect(0, statusBarHeight, width, bottom)
    }

    private companion object {
        const val PEEK_BAND_DP = 128f
        const val MAX_PEEK_RATIO = 0.28f
        const val CONTENT_INSPECT_DEBOUNCE_MS = 140L
        const val NOTIF_SETTLE_DELAY_MS = 220L
        const val QS_SETTLE_DELAY_MS = 500L
    }
}
