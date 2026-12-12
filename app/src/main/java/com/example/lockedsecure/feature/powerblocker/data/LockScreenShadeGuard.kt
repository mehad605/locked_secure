package com.example.lockedsecure.feature.powerblocker.data

import android.accessibilityservice.AccessibilityService
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import com.example.lockedsecure.feature.powerblocker.domain.LockScreenShadeMode
import com.example.lockedsecure.feature.powerblocker.domain.LockScreenShadeModeStore
import com.example.lockedsecure.feature.powerblocker.domain.QuickSettingsShieldCalculator
import com.example.lockedsecure.feature.powerblocker.domain.ScreenRect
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
 * Coordinates universal **0 ms** lock-screen shade protection across every pull entry point:
 *
 * - **Top status-bar pull (`0 .. statusBarHeight`):** [StatusBarGuardOverlay] intercepts at 0 ms.
 * - **Upper-screen pull & notification-drag half-pull (`statusBarHeight .. 24%`):**
 *   [QuickSettingsShieldOverlay] stays invisibly `ARMED` (`alpha = 0f`, zero badge flash on bare
 *   lock screen) over the non-interactive clock / top Quick Settings row. Any downward swipe
 *   anywhere in the top 24% fires 0 ms pull-down protection, and any half-pulled Silent / Wi-Fi /
 *   Data tile slides behind the already-attached 0 ms barrier so it can never be tapped even for
 *   1 ms — while notifications below (`> 24%`), fingerprint, PIN, and emergency call stay untouched.
 * - **Bottom-right `1x1` [TouchWakeOverlay]:** Wakes a bounded 75 ms probe on notification drags
 *   below 24% to reveal the frosted badge (`Shield Toggles`) or collapse the shade (`Block Tray`).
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
    private val settleRefineRunnable = Runnable { refine(fromSettle = true) }
    private val activeProbeRunnable: Runnable =
        object : Runnable {
            override fun run() {
                val now = SystemClock.uptimeMillis()
                val active =
                    ShadeInspectorHelpers.isGuardActive(
                        config.shadeModeStore.readMode(),
                        config.isLockedAndIdle(),
                    )
                if (!active || now > probeDeadlineMs || now < pullSettleUntilMs) {
                    clearTimers(stopProbe = true)
                    return
                }
                refine()
                if (probeActive && SystemClock.uptimeMillis() <= probeDeadlineMs) {
                    mainHandler.postDelayed(this, ACTIVE_PROBE_INTERVAL_MS)
                } else {
                    clearTimers(stopProbe = true)
                }
            }
        }

    private val statusBarGuard = StatusBarGuardOverlay(service, ::handleStatusBarPullDown)
    private val touchWakeOverlay = TouchWakeOverlay(service, ::startActiveGestureProbe)
    private val shieldOverlay =
        QuickSettingsShieldOverlay(
            context = service,
            callbacks =
                ShieldOverlayCallbacks(
                    onSwipeUpToDismiss = ::dismissShade,
                    onPullDownFromArmed = ::handleStatusBarPullDown,
                    onTapWhileArmed = ::startActiveGestureProbe,
                ),
        )

    private var cachedDisplay: Triple<Int, Int, Int>? = null
    private var preferQuickSettingsAction: Boolean = false
    private var canFallbackToQuickSettings: Boolean = false
    private var pullSettleUntilMs: Long = 0L
    private var lastMutationInspectMs: Long = -MUTATION_INSPECT_INTERVAL_MS
    private var lastDismissMs: Long = -DISMISS_COOLDOWN_MS
    private var hideConfirmScheduled: Boolean = false
    private var probeDeadlineMs: Long = 0L
    private var probeActive: Boolean = false

    /** Syncs top-bar, invisible 0 ms top-row barrier, and touch-wake sensor for lock & mode state. */
    fun syncArmedState() {
        val mode = config.shadeModeStore.readMode()
        if (!ShadeInspectorHelpers.isGuardActive(mode, config.isLockedAndIdle())) {
            detachAll()
            return
        }
        val display = cachedDisplay ?: config.shadeInspector.measureDisplay(service).also { cachedDisplay = it }
        statusBarGuard.attach(display.first, display.third)
        touchWakeOverlay.attach()
        if (mode == LockScreenShadeMode.BLOCK_SHADE || !shieldOverlay.isShowing) {
            shieldOverlay.arm(ShadeInspectorHelpers.armedBandRect(display, service.resources.displayMetrics.density))
            clearTimers(stopProbe = false)
        }
    }

    /** Starts or extends a bounded 75 ms probe loop for notification-drag half-pulls below 24%. */
    fun startActiveGestureProbe() {
        val mode = config.shadeModeStore.readMode()
        if (!ShadeInspectorHelpers.isGuardActive(mode, config.isLockedAndIdle())) {
            detachAll()
            return
        }
        val now = SystemClock.uptimeMillis()
        if (now < pullSettleUntilMs || shieldOverlay.isShowing) return
        probeDeadlineMs = now + ACTIVE_PROBE_DURATION_MS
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
        if (!ShadeInspectorHelpers.isGuardActive(mode, config.isLockedAndIdle())) {
            detachAll()
            return
        }
        val now = SystemClock.uptimeMillis()
        val isSysUi = packageName == null || config.shadeInspector.isSystemUiPackage(packageName)
        val skip =
            now < pullSettleUntilMs ||
                ShadeInspectorHelpers.shouldSkipMutation(
                    type,
                    isSysUi,
                    now,
                    shieldOverlay.lastMutationUptimeMs,
                    lastMutationInspectMs,
                )
        if (skip) return
        if (ShadeInspectorHelpers.isContentOrScrollEvent(type)) {
            lastMutationInspectMs = now
            if (!shieldOverlay.isShowing) probeDeadlineMs = now + ACTIVE_PROBE_DURATION_MS
        }
        refine()
    }

    /** Inspects SystemUI nodes and updates the shield (or collapses the shade in Block Tray mode). */
    fun refine(
        fromHideConfirm: Boolean = false,
        fromSettle: Boolean = false,
    ) {
        val mode = config.shadeModeStore.readMode()
        if (!ShadeInspectorHelpers.isGuardActive(mode, config.isLockedAndIdle())) {
            detachAll()
            return
        }
        val display = cachedDisplay ?: config.shadeInspector.measureDisplay(service).also { cachedDisplay = it }
        val nodes = config.shadeInspector.captureSystemUiNodes(service, allowDeepFallback = true)
        when (val result = config.shieldCalculator.calculate(display.first, display.second, display.third, nodes)) {
            is ShieldLayoutResult.Show -> {
                clearTimers(stopProbe = true)
                canFallbackToQuickSettings = false
                pullSettleUntilMs = 0L
                if (mode != LockScreenShadeMode.BLOCK_SHADE) {
                    config.shadeModeStore.writeCachedShieldRect("${display.first}x${display.second}", result.rect)
                    shieldOverlay.show(result.rect)
                } else if (SystemClock.uptimeMillis() - lastDismissMs >= DISMISS_COOLDOWN_MS) {
                    dismissShade()
                }
            }
            ShieldLayoutResult.ForceDetach -> detachAll(keepWakeSensor = true)
            ShieldLayoutResult.Hide -> handleHideResult(mode, display, fromHideConfirm, fromSettle)
        }
    }

    /** Collapses an open notification/Quick Settings shade and returns cleanly to armed 0 ms state. */
    fun dismissShade() {
        clearTimers(stopProbe = true)
        canFallbackToQuickSettings = false
        pullSettleUntilMs = 0L
        val mode = config.shadeModeStore.readMode()
        if (ShadeInspectorHelpers.isGuardActive(mode, config.isLockedAndIdle())) {
            val display = cachedDisplay ?: config.shadeInspector.measureDisplay(service).also { cachedDisplay = it }
            shieldOverlay.arm(ShadeInspectorHelpers.armedBandRect(display, service.resources.displayMetrics.density))
        } else {
            shieldOverlay.detach()
        }
        lastDismissMs = SystemClock.uptimeMillis()
        val dismissed =
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_DISMISS_NOTIFICATION_SHADE)
        if (!dismissed) {
            service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)
        }
    }

    /** Detaches active overlays (optionally keeping the status-bar & touch-wake guards alive while locked). */
    fun detachAll(keepWakeSensor: Boolean = false) {
        clearTimers(stopProbe = true)
        canFallbackToQuickSettings = false
        pullSettleUntilMs = 0L
        shieldOverlay.detach()
        if (!keepWakeSensor) {
            cachedDisplay = null
            touchWakeOverlay.detach()
            statusBarGuard.detach()
        }
    }

    private fun handleStatusBarPullDown() {
        val mode = config.shadeModeStore.readMode()
        if (!ShadeInspectorHelpers.isGuardActive(mode, config.isLockedAndIdle())) {
            detachAll()
            return
        }
        if (mode != LockScreenShadeMode.SHIELD_TOGGLES) return
        val display = cachedDisplay ?: config.shadeInspector.measureDisplay(service).also { cachedDisplay = it }
        val initialRect =
            config.shadeModeStore.readCachedShieldRect("${display.first}x${display.second}")
                ?: ScreenRect(0, display.third, display.first, (display.second * DEFAULT_TOGGLE_BAND_RATIO).toInt())
        clearTimers(stopProbe = true)
        shieldOverlay.show(initialRect)
        val action =
            if (preferQuickSettingsAction) {
                AccessibilityService.GLOBAL_ACTION_QUICK_SETTINGS
            } else {
                AccessibilityService.GLOBAL_ACTION_NOTIFICATIONS
            }
        canFallbackToQuickSettings = !preferQuickSettingsAction
        val delay = if (preferQuickSettingsAction) QS_SETTLE_DELAY_MS else NOTIF_SETTLE_DELAY_MS
        pullSettleUntilMs = SystemClock.uptimeMillis() + delay + SETTLE_GRACE_PAD_MS
        service.performGlobalAction(action)
        mainHandler.postDelayed(settleRefineRunnable, delay)
    }

    private fun handleHideResult(
        mode: LockScreenShadeMode,
        display: Triple<Int, Int, Int>,
        fromHideConfirm: Boolean,
        fromSettle: Boolean,
    ) {
        if (fromSettle && canFallbackToQuickSettings && mode == LockScreenShadeMode.SHIELD_TOGGLES) {
            canFallbackToQuickSettings = false
            preferQuickSettingsAction = true
            pullSettleUntilMs = SystemClock.uptimeMillis() + QS_SETTLE_DELAY_MS + SETTLE_GRACE_PAD_MS
            service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_QUICK_SETTINGS)
            mainHandler.removeCallbacks(settleRefineRunnable)
            mainHandler.postDelayed(settleRefineRunnable, QS_SETTLE_DELAY_MS)
            return
        }
        if (!shieldOverlay.isShowing || fromHideConfirm || fromSettle) {
            clearTimers(stopProbe = false)
            pullSettleUntilMs = 0L
            shieldOverlay.arm(ShadeInspectorHelpers.armedBandRect(display, service.resources.displayMetrics.density))
        } else if (!hideConfirmScheduled) {
            hideConfirmScheduled = true
            mainHandler.postDelayed(confirmHideRunnable, HIDE_CONFIRM_DELAY_MS)
        }
    }

    private fun clearTimers(stopProbe: Boolean) {
        mainHandler.removeCallbacks(settleRefineRunnable)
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
        const val DEFAULT_TOGGLE_BAND_RATIO = 0.42f
        const val NOTIF_SETTLE_DELAY_MS = 220L
        const val QS_SETTLE_DELAY_MS = 500L
        const val SETTLE_GRACE_PAD_MS = 80L
        const val ACTIVE_PROBE_INTERVAL_MS = 75L
        const val ACTIVE_PROBE_DURATION_MS = 950L
        const val HIDE_CONFIRM_DELAY_MS = 180L
        const val DISMISS_COOLDOWN_MS = 300L
        const val MUTATION_INSPECT_INTERVAL_MS = 65L
    }
}
