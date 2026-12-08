package com.example.lockedsecure

import android.accessibilityservice.AccessibilityService
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.database.ContentObserver
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.KeyEvent
import android.view.accessibility.AccessibilityEvent
import com.example.lockedsecure.app.LockedSecureApp
import com.example.lockedsecure.feature.powerblocker.data.AccessibilityShadeInspector
import com.example.lockedsecure.feature.powerblocker.data.LockScreenShadeGuard
import com.example.lockedsecure.feature.powerblocker.data.ShadeGuardConfig
import com.example.lockedsecure.feature.powerblocker.domain.LockStateProvider
import com.example.lockedsecure.feature.powerblocker.domain.PowerMenuActionPolicy
import com.example.lockedsecure.feature.powerblocker.domain.PowerMenuDecision
import com.example.lockedsecure.feature.powerblocker.domain.PowerMenuEvent
import com.example.lockedsecure.feature.volumefloor.data.AndroidVolumeFloorGuard

/**
 * Direct-boot-aware accessibility service blocking the lock-screen power menu, guarding both
 * full and half-pulled Quick Settings shades at 0 ms, and enforcing the 70% / pre-lock volume floor.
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
    private val shadeInspector: AccessibilityShadeInspector by lazy {
        LockedSecureApp.graph(this).accessibilityShadeInspector
    }
    private val volumeFloorGuard: AndroidVolumeFloorGuard by lazy {
        LockedSecureApp.graph(this).volumeFloorGuard
    }
    private val shadeGuard: LockScreenShadeGuard by lazy {
        val graph = LockedSecureApp.graph(this)
        val config =
            ShadeGuardConfig(
                shadeModeStore = graph.lockScreenShadeModeStore,
                shieldCalculator = graph.quickSettingsShieldCalculator,
                shadeInspector = graph.accessibilityShadeInspector,
                isLockedAndIdle = {
                    graph.lockStateProvider.isDeviceLocked() && !volumeFloorGuard.isCallOrRingActive()
                },
            )
        LockScreenShadeGuard(this, config)
    }

    private var receiverRegistered: Boolean = false
    private var observerRegistered: Boolean = false
    private val mainHandler = Handler(Looper.getMainLooper())

    private val volumeSettingsObserver =
        object : ContentObserver(mainHandler) {
            override fun onChange(
                selfChange: Boolean,
                uri: Uri?,
            ) {
                val path = uri?.toString().orEmpty()
                if (path.contains("volume_") || path.contains("mode_ringer")) {
                    volumeFloorGuard.enforceIfLocked(lockStateProvider.isDeviceLocked())
                }
            }
        }

    private val lockLifecycleReceiver =
        object : BroadcastReceiver() {
            override fun onReceive(
                context: Context?,
                intent: Intent?,
            ) {
                when (intent?.action) {
                    Intent.ACTION_SCREEN_OFF -> {
                        volumeFloorGuard.beginSessionIfNeeded()
                        shadeGuard.detachAll()
                    }
                    Intent.ACTION_SCREEN_ON -> handleScreenOn()
                    Intent.ACTION_USER_PRESENT -> {
                        volumeFloorGuard.endSession()
                        shadeGuard.detachAll()
                    }
                    VOLUME_CHANGED_ACTION,
                    AudioManager.RINGER_MODE_CHANGED_ACTION,
                    -> volumeFloorGuard.enforceIfLocked(lockStateProvider.isDeviceLocked())
                }
            }
        }

    override fun onServiceConnected() {
        super.onServiceConnected()
        registerPlatformMonitors()
        if (lockStateProvider.isDeviceLocked()) {
            volumeFloorGuard.beginSessionIfNeeded()
            shadeGuard.syncArmedState()
        }
    }

    override fun onKeyEvent(event: KeyEvent?): Boolean =
        if (event != null) {
            volumeFloorGuard.handleKeyEvent(event, lockStateProvider.isDeviceLocked())
        } else {
            false
        }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val type = event?.eventType ?: return
        if (type == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            handleWindowStateChanged(event)
        } else if (
            type == AccessibilityEvent.TYPE_WINDOWS_CHANGED ||
            type == AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED
        ) {
            shadeGuard.onShadeMutationEvent(type, event.packageName?.toString())
        }
    }

    override fun onInterrupt() {
        shadeGuard.detachAll()
    }

    override fun onDestroy() {
        shadeGuard.detachAll()
        if (receiverRegistered) {
            receiverRegistered = false
            runCatching { unregisterReceiver(lockLifecycleReceiver) }
        }
        if (observerRegistered) {
            observerRegistered = false
            runCatching { contentResolver.unregisterContentObserver(volumeSettingsObserver) }
        }
        super.onDestroy()
    }

    private fun handleScreenOn() {
        if (lockStateProvider.isDeviceLocked()) {
            volumeFloorGuard.beginSessionIfNeeded()
            shadeGuard.syncArmedState()
        } else {
            volumeFloorGuard.endSession()
            shadeGuard.detachAll()
        }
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
                shadeGuard.detachAll()
                performGlobalAction(GLOBAL_ACTION_BACK)
            }
            PowerMenuDecision.DISMISS_QUICK_SETTINGS -> shadeGuard.dismissShade()
            PowerMenuDecision.SHIELD_QUICK_SETTINGS -> shadeGuard.refine(allowDeepFallback = true)
            PowerMenuDecision.ALLOW -> {
                if (pkg != null && !shadeInspector.isSystemUiPackage(pkg)) {
                    shadeGuard.detachAll()
                } else {
                    shadeGuard.syncArmedState()
                }
            }
        }
    }

    private fun registerPlatformMonitors() {
        if (!receiverRegistered) {
            val filter =
                IntentFilter().apply {
                    addAction(Intent.ACTION_SCREEN_ON)
                    addAction(Intent.ACTION_SCREEN_OFF)
                    addAction(Intent.ACTION_USER_PRESENT)
                    addAction(VOLUME_CHANGED_ACTION)
                    addAction(AudioManager.RINGER_MODE_CHANGED_ACTION)
                }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                registerReceiver(lockLifecycleReceiver, filter, RECEIVER_NOT_EXPORTED)
            } else {
                registerReceiver(lockLifecycleReceiver, filter)
            }
            receiverRegistered = true
        }
        if (!observerRegistered) {
            runCatching {
                contentResolver.registerContentObserver(
                    Settings.System.CONTENT_URI,
                    true,
                    volumeSettingsObserver,
                )
                observerRegistered = true
            }
        }
    }

    private companion object {
        const val VOLUME_CHANGED_ACTION = "android.media.VOLUME_CHANGED_ACTION"
    }
}
