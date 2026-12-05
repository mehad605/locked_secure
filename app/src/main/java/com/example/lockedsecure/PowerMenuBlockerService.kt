package com.example.lockedsecure

import android.accessibilityservice.AccessibilityService
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.accessibility.AccessibilityEvent
import com.example.lockedsecure.app.LockedSecureApp
import com.example.lockedsecure.feature.powerblocker.data.AccessibilityShadeInspector
import com.example.lockedsecure.feature.powerblocker.data.QuickSettingsShieldOverlay
import com.example.lockedsecure.feature.powerblocker.data.StatusBarGuardOverlay
import com.example.lockedsecure.feature.powerblocker.domain.LockScreenShadeMode
import com.example.lockedsecure.feature.powerblocker.domain.LockScreenShadeModeStore
import com.example.lockedsecure.feature.powerblocker.domain.LockStateProvider
import com.example.lockedsecure.feature.powerblocker.domain.PowerMenuActionPolicy
import com.example.lockedsecure.feature.powerblocker.domain.PowerMenuDecision
import com.example.lockedsecure.feature.powerblocker.domain.PowerMenuEvent
import com.example.lockedsecure.feature.powerblocker.domain.QuickSettingsShieldCalculator
import com.example.lockedsecure.feature.powerblocker.domain.ScreenRect
import com.example.lockedsecure.feature.powerblocker.domain.ShieldLayoutResult

/**
 * Direct-boot-aware accessibility service entry point that blocks the system power menu and
 * optionally protects lock-screen Quick Settings toggles via a 0 ms top status-bar pull proxy.
 *
 * Kept at `com.example.lockedsecure.PowerMenuBlockerService` to preserve manifest component
 * identity across app upgrades so users do not lose their enabled Accessibility Service state.
 */
class PowerMenuBlockerService : AccessibilityService() {
    private val actionPolicy: PowerMenuActionPolicy by lazy {
        LockedSecureApp.graph(this).powerMenuActionPolicy
    }
    private val lockStateProvider: LockStateProvider by lazy {
        LockedSecureApp.graph(this).lockStateProvider
    }
    private val shadeModeStore: LockScreenShadeModeStore by lazy {
        LockedSecureApp.graph(this).lockScreenShadeModeStore
    }
    private val shieldCalculator: QuickSettingsShieldCalculator by lazy {
        LockedSecureApp.graph(this).quickSettingsShieldCalculator
    }
    private val shadeInspector: AccessibilityShadeInspector by lazy {
        LockedSecureApp.graph(this).accessibilityShadeInspector
    }
    private val statusBarGuard: StatusBarGuardOverlay by lazy {
        StatusBarGuardOverlay(this, ::handleStatusBarPullDown)
    }
    private val shieldOverlay: QuickSettingsShieldOverlay by lazy {
        QuickSettingsShieldOverlay(this) {
            shieldOverlay.hide()
            val dismissed =
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                    performGlobalAction(GLOBAL_ACTION_DISMISS_NOTIFICATION_SHADE)
            if (!dismissed) performGlobalAction(GLOBAL_ACTION_BACK)
        }
    }

    private var receiverRegistered: Boolean = false
    private var preferQuickSettingsAction: Boolean = false
    private var canFallbackToQuickSettings: Boolean = false
    private val mainHandler = Handler(Looper.getMainLooper())
    private val settleRefineRunnable = Runnable { refineQuickSettingsShield(allowDeepFallback = true) }

    private val lockLifecycleReceiver =
        object : BroadcastReceiver() {
            override fun onReceive(
                context: Context?,
                intent: Intent?,
            ) {
                when (intent?.action) {
                    Intent.ACTION_SCREEN_ON -> syncStatusBarGuard()
                    Intent.ACTION_USER_PRESENT,
                    Intent.ACTION_SCREEN_OFF,
                    -> detachAllOverlays()
                }
            }
        }

    override fun onServiceConnected() {
        super.onServiceConnected()
        if (receiverRegistered) return
        val filter =
            IntentFilter().apply {
                addAction(Intent.ACTION_SCREEN_ON)
                addAction(Intent.ACTION_USER_PRESENT)
                addAction(Intent.ACTION_SCREEN_OFF)
            }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(lockLifecycleReceiver, filter, RECEIVER_NOT_EXPORTED)
        } else {
            registerReceiver(lockLifecycleReceiver, filter)
        }
        receiverRegistered = true
        syncStatusBarGuard()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val type = event?.eventType ?: return
        if (type == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            handleWindowStateChanged(event)
        } else if (type == AccessibilityEvent.TYPE_WINDOWS_CHANGED) {
            val activeGuard =
                shadeModeStore.readMode() != LockScreenShadeMode.ALLOW_SHADE &&
                    lockStateProvider.isDeviceLocked()
            if (!activeGuard) {
                detachAllOverlays()
            } else if (shieldOverlay.isShowing && !canFallbackToQuickSettings) {
                refineQuickSettingsShield(allowDeepFallback = false)
            }
        }
    }

    override fun onInterrupt() {
        detachAllOverlays()
    }

    override fun onDestroy() {
        detachAllOverlays()
        if (receiverRegistered) {
            receiverRegistered = false
            runCatching { unregisterReceiver(lockLifecycleReceiver) }
        }
        super.onDestroy()
    }

    private fun handleWindowStateChanged(event: AccessibilityEvent) {
        val domainEvent =
            PowerMenuEvent(
                isWindowStateChanged = true,
                packageName = event.packageName?.toString(),
                className = event.className?.toString(),
                eventText = event.text?.joinToString(separator = " ")?.ifBlank { null },
            )
        when (actionPolicy.evaluate(domainEvent)) {
            PowerMenuDecision.BLOCK_AND_DISMISS -> {
                shieldOverlay.hide()
                performGlobalAction(GLOBAL_ACTION_BACK)
            }
            PowerMenuDecision.DISMISS_QUICK_SETTINGS -> {
                shieldOverlay.hide()
                val dismissed =
                    Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                        performGlobalAction(GLOBAL_ACTION_DISMISS_NOTIFICATION_SHADE)
                if (!dismissed) performGlobalAction(GLOBAL_ACTION_BACK)
            }
            PowerMenuDecision.SHIELD_QUICK_SETTINGS -> refineQuickSettingsShield(allowDeepFallback = true)
            PowerMenuDecision.ALLOW -> {
                syncStatusBarGuard()
                if (shieldOverlay.isShowing && !canFallbackToQuickSettings) {
                    refineQuickSettingsShield(allowDeepFallback = false)
                }
            }
        }
    }

    private fun handleStatusBarPullDown() {
        val mode = shadeModeStore.readMode()
        if (!lockStateProvider.isDeviceLocked() || mode == LockScreenShadeMode.ALLOW_SHADE) {
            detachAllOverlays()
            return
        }
        if (mode == LockScreenShadeMode.SHIELD_TOGGLES) {
            val (width, height, statusBarHeight) = shadeInspector.measureDisplay(this)
            val displayKey = "${width}x$height"
            val initialRect =
                shadeModeStore.readCachedShieldRect(displayKey)
                    ?: ScreenRect(0, statusBarHeight, width, (height * DEFAULT_TOGGLE_BAND_RATIO).toInt())
            // Arm the toggle shield BEFORE SystemUI opens the tray (true 0 ms protection).
            shieldOverlay.show(initialRect)
            val action =
                if (preferQuickSettingsAction) GLOBAL_ACTION_QUICK_SETTINGS else GLOBAL_ACTION_NOTIFICATIONS
            canFallbackToQuickSettings = !preferQuickSettingsAction
            performGlobalAction(action)
            mainHandler.removeCallbacks(settleRefineRunnable)
            val delay = if (preferQuickSettingsAction) QS_SETTLE_DELAY_MS else NOTIF_SETTLE_DELAY_MS
            mainHandler.postDelayed(settleRefineRunnable, delay)
        }
    }

    private fun syncStatusBarGuard() {
        val needsGuard =
            shadeModeStore.readMode() != LockScreenShadeMode.ALLOW_SHADE &&
                lockStateProvider.isDeviceLocked()
        if (!needsGuard) {
            detachAllOverlays()
            return
        }
        val (width, _, statusBarHeight) = shadeInspector.measureDisplay(this)
        statusBarGuard.attach(width, statusBarHeight)
    }

    private fun refineQuickSettingsShield(allowDeepFallback: Boolean) {
        val activeShieldMode =
            shadeModeStore.readMode() == LockScreenShadeMode.SHIELD_TOGGLES &&
                lockStateProvider.isDeviceLocked()
        if (!activeShieldMode) {
            shieldOverlay.detach()
            return
        }
        val (width, height, statusBarHeight) = shadeInspector.measureDisplay(this)
        val nodes = shadeInspector.captureSystemUiNodes(this, allowDeepFallback = allowDeepFallback)
        when (val result = shieldCalculator.calculate(width, height, statusBarHeight, nodes)) {
            is ShieldLayoutResult.Show -> {
                canFallbackToQuickSettings = false
                shadeModeStore.writeCachedShieldRect("${width}x$height", result.rect)
                shieldOverlay.show(result.rect)
            }
            ShieldLayoutResult.Hide -> {
                if (canFallbackToQuickSettings) {
                    // OEM ignored GLOBAL_ACTION_NOTIFICATIONS on keyguard (e.g., Realme UI 2.0);
                    // keep shield armed at 0 ms and fall back to GLOBAL_ACTION_QUICK_SETTINGS.
                    canFallbackToQuickSettings = false
                    preferQuickSettingsAction = true
                    performGlobalAction(GLOBAL_ACTION_QUICK_SETTINGS)
                    mainHandler.removeCallbacks(settleRefineRunnable)
                    mainHandler.postDelayed(settleRefineRunnable, QS_SETTLE_DELAY_MS)
                } else {
                    shieldOverlay.hide()
                }
            }
        }
    }

    private fun detachAllOverlays() {
        canFallbackToQuickSettings = false
        mainHandler.removeCallbacks(settleRefineRunnable)
        statusBarGuard.detach()
        shieldOverlay.detach()
    }

    private companion object {
        const val DEFAULT_TOGGLE_BAND_RATIO = 0.42f
        const val NOTIF_SETTLE_DELAY_MS = 220L
        const val QS_SETTLE_DELAY_MS = 500L
    }
}
