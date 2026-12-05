package com.example.lockedsecure

import android.accessibilityservice.AccessibilityService
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.accessibility.AccessibilityEvent
import com.example.lockedsecure.app.LockedSecureApp
import com.example.lockedsecure.feature.powerblocker.data.AccessibilityShadeInspector
import com.example.lockedsecure.feature.powerblocker.data.QuickSettingsShieldOverlay
import com.example.lockedsecure.feature.powerblocker.domain.LockScreenShadeMode
import com.example.lockedsecure.feature.powerblocker.domain.LockScreenShadeModeStore
import com.example.lockedsecure.feature.powerblocker.domain.LockStateProvider
import com.example.lockedsecure.feature.powerblocker.domain.PowerMenuActionPolicy
import com.example.lockedsecure.feature.powerblocker.domain.PowerMenuDecision
import com.example.lockedsecure.feature.powerblocker.domain.PowerMenuEvent
import com.example.lockedsecure.feature.powerblocker.domain.QuickSettingsShieldCalculator
import com.example.lockedsecure.feature.powerblocker.domain.ShieldLayoutResult

/**
 * Direct-boot-aware accessibility service entry point that blocks the system power menu and
 * instantly shields Quick Settings toggles while the keyguard is locked.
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
    private val shieldOverlay: QuickSettingsShieldOverlay by lazy {
        QuickSettingsShieldOverlay(this) {
            shieldOverlay.hide()
            dismissQuickSettingsShade()
        }
    }

    private var receiverRegistered: Boolean = false
    private var lastInspectUptimeMs: Long = 0L
    private val mainHandler = Handler(Looper.getMainLooper())
    private val trailingSyncRunnable = Runnable { syncQuickSettingsShield(force = true) }

    private val lockLifecycleReceiver =
        object : BroadcastReceiver() {
            override fun onReceive(
                context: Context?,
                intent: Intent?,
            ) {
                when (intent?.action) {
                    Intent.ACTION_SCREEN_ON -> {
                        val shouldWarm =
                            shadeModeStore.readMode() == LockScreenShadeMode.SHIELD_TOGGLES &&
                                lockStateProvider.isDeviceLocked()
                        if (shouldWarm) shieldOverlay.preWarm()
                    }
                    Intent.ACTION_USER_PRESENT,
                    Intent.ACTION_SCREEN_OFF,
                    -> {
                        mainHandler.removeCallbacks(trailingSyncRunnable)
                        shieldOverlay.detach()
                    }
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
        if (shadeModeStore.readMode() == LockScreenShadeMode.SHIELD_TOGGLES && lockStateProvider.isDeviceLocked()) {
            shieldOverlay.preWarm()
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val type = event?.eventType ?: return
        if (type == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            handleWindowStateChanged(event)
        } else if (type in SHIELD_UPDATE_EVENT_TYPES) {
            val pkg = event.packageName?.toString()
            if (shieldOverlay.isShowing || shadeInspector.isSystemUiPackage(pkg)) {
                syncQuickSettingsShield(force = !shieldOverlay.isShowing)
            }
        }
    }

    override fun onInterrupt() {
        mainHandler.removeCallbacks(trailingSyncRunnable)
        shieldOverlay.detach()
    }

    override fun onUnbind(intent: Intent?): Boolean {
        cleanupResources()
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        cleanupResources()
        super.onDestroy()
    }

    private fun handleWindowStateChanged(event: AccessibilityEvent) {
        val pkg = event.packageName?.toString()
        val domainEvent =
            PowerMenuEvent(
                isWindowStateChanged = true,
                packageName = pkg,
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
                dismissQuickSettingsShade()
            }
            PowerMenuDecision.SHIELD_QUICK_SETTINGS -> syncQuickSettingsShield(force = true, allowDeepFallback = true)
            PowerMenuDecision.ALLOW -> {
                if (shieldOverlay.isShowing || shadeInspector.isSystemUiPackage(pkg)) {
                    syncQuickSettingsShield(force = true, allowDeepFallback = false)
                }
            }
        }
    }

    private fun syncQuickSettingsShield(
        force: Boolean,
        allowDeepFallback: Boolean = false,
    ) {
        val activeShieldMode =
            shadeModeStore.readMode() == LockScreenShadeMode.SHIELD_TOGGLES &&
                lockStateProvider.isDeviceLocked()
        if (!activeShieldMode) {
            mainHandler.removeCallbacks(trailingSyncRunnable)
            shieldOverlay.detach()
            return
        }
        val now = SystemClock.uptimeMillis()
        if (!force && now - lastInspectUptimeMs < INSPECT_COOLDOWN_MS) {
            mainHandler.removeCallbacks(trailingSyncRunnable)
            mainHandler.postDelayed(trailingSyncRunnable, INSPECT_COOLDOWN_MS)
            return
        }
        mainHandler.removeCallbacks(trailingSyncRunnable)
        lastInspectUptimeMs = now

        val (width, height, statusBarHeight) = shadeInspector.measureDisplay(this)
        val nodes = shadeInspector.captureSystemUiNodes(this, allowDeepFallback = allowDeepFallback)
        when (val result = shieldCalculator.calculate(width, height, statusBarHeight, nodes)) {
            is ShieldLayoutResult.Show -> shieldOverlay.show(result.rect)
            ShieldLayoutResult.Hide -> shieldOverlay.hide()
        }
    }

    private fun dismissQuickSettingsShade() {
        val dismissed =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                performGlobalAction(GLOBAL_ACTION_DISMISS_NOTIFICATION_SHADE)
            } else {
                false
            }
        if (!dismissed) {
            performGlobalAction(GLOBAL_ACTION_BACK)
        }
    }

    private fun cleanupResources() {
        mainHandler.removeCallbacks(trailingSyncRunnable)
        shieldOverlay.detach()
        if (receiverRegistered) {
            receiverRegistered = false
            runCatching { unregisterReceiver(lockLifecycleReceiver) }
        }
    }

    private companion object {
        const val INSPECT_COOLDOWN_MS = 16L
        val SHIELD_UPDATE_EVENT_TYPES =
            setOf(
                AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED,
                AccessibilityEvent.TYPE_WINDOWS_CHANGED,
            )
    }
}
