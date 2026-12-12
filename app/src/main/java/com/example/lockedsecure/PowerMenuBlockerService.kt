package com.example.lockedsecure

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.annotation.SuppressLint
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
import com.example.lockedsecure.feature.powerblocker.domain.BootStartupStore
import com.example.lockedsecure.feature.powerblocker.domain.LockStateProvider
import com.example.lockedsecure.feature.powerblocker.domain.PowerMenuActionPolicy
import com.example.lockedsecure.feature.powerblocker.domain.PowerMenuDecision
import com.example.lockedsecure.feature.powerblocker.domain.PowerMenuEvent
import com.example.lockedsecure.feature.volumefloor.data.AndroidVolumeFloorGuard

/**
 * Direct-boot-aware accessibility service blocking the lock-screen power menu, guarding both
 * full and half-pulled Quick Settings shades, and enforcing the configurable lock-screen volume
 * floor — respecting the user's `Start on Boot` preference.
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
    private val bootStartupStore: BootStartupStore by lazy {
        LockedSecureApp.graph(this).bootStartupStore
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
                    graph.lockStateProvider.isDeviceLocked() && !volumeFloorGuard.isInActiveCall()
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
                if (selfChange || !bootStartupStore.isActiveForCurrentBoot()) return
                val path = uri?.toString().orEmpty()
                val relevant =
                    uri == null ||
                        uri == Settings.System.CONTENT_URI ||
                        path.contains("volume") ||
                        path.contains("ringer")
                if (relevant) {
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
                if (!bootStartupStore.isActiveForCurrentBoot()) return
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
        ensureRequiredFlags()
        LockedSecureApp.graph(this).onBootAuthorized = { activateIfAuthorized() }
        activateIfAuthorized()
    }

    override fun onKeyEvent(event: KeyEvent?): Boolean =
        if (event != null && bootStartupStore.isActiveForCurrentBoot()) {
            volumeFloorGuard.handleKeyEvent(
                event = event,
                isLocked = lockStateProvider.isDeviceLocked(),
                isStillLocked = { lockStateProvider.isDeviceLocked() },
            )
        } else {
            false
        }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val type = event?.eventType ?: return
        if (!bootStartupStore.isActiveForCurrentBoot()) return
        when (type) {
            AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED -> handleWindowStateChanged(event)
            AccessibilityEvent.TYPE_TOUCH_INTERACTION_START -> {
                if (lockStateProvider.isDeviceLocked()) shadeGuard.startActiveGestureProbe()
            }
            AccessibilityEvent.TYPE_WINDOWS_CHANGED,
            AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED,
            AccessibilityEvent.TYPE_VIEW_SCROLLED,
            -> {
                if (lockStateProvider.isDeviceLocked()) {
                    shadeGuard.onShadeMutationEvent(type, event.packageName?.toString())
                } else {
                    volumeFloorGuard.endSession()
                    shadeGuard.detachAll()
                }
            }
        }
    }

    override fun onInterrupt() {
        shadeGuard.detachAll()
    }

    override fun onDestroy() {
        LockedSecureApp.graph(this).onBootAuthorized = null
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

    private fun activateIfAuthorized() {
        if (!bootStartupStore.isActiveForCurrentBoot()) {
            shadeGuard.detachAll()
            return
        }
        registerPlatformMonitors()
        if (lockStateProvider.isDeviceLocked()) {
            volumeFloorGuard.beginSessionIfNeeded()
            shadeGuard.syncArmedState()
        } else {
            volumeFloorGuard.endSession()
            shadeGuard.detachAll()
        }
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
            PowerMenuDecision.SHIELD_QUICK_SETTINGS -> shadeGuard.refine(fromHideConfirm = false)
            PowerMenuDecision.ALLOW -> {
                if (!lockStateProvider.isDeviceLocked()) {
                    volumeFloorGuard.endSession()
                    shadeGuard.detachAll()
                } else if (isForeignLockActivity(pkg, packageName, shadeInspector.isSystemUiPackage(pkg))) {
                    shadeGuard.detachAll(keepWakeSensor = true)
                } else {
                    shadeGuard.syncArmedState()
                }
            }
        }
    }

    @SuppressLint("UnspecifiedRegisterReceiverFlag")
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
                registerReceiver(lockLifecycleReceiver, filter, RECEIVER_EXPORTED)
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

private const val ANDROID_SYSTEM_PACKAGE = "android"

private fun isForeignLockActivity(
    pkg: String?,
    ownPackage: String,
    isSystemUi: Boolean,
): Boolean = pkg != null && !isSystemUi && pkg != ownPackage && pkg != ANDROID_SYSTEM_PACKAGE

private fun AccessibilityService.ensureRequiredFlags() {
    runCatching {
        val info = serviceInfo ?: return
        val requiredFlags =
            AccessibilityServiceInfo.FLAG_REPORT_VIEW_IDS or
                AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS or
                AccessibilityServiceInfo.FLAG_REQUEST_FILTER_KEY_EVENTS
        if (info.flags and requiredFlags != requiredFlags) {
            info.flags = info.flags or requiredFlags
            serviceInfo = info
        }
    }
}
