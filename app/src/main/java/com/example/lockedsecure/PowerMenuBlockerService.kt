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
import com.example.lockedsecure.feature.powerblocker.data.LockScreenShadeGuard
import com.example.lockedsecure.feature.powerblocker.data.ShadeGuardConfig
import com.example.lockedsecure.feature.powerblocker.domain.PowerMenuDecision
import com.example.lockedsecure.feature.powerblocker.domain.PowerMenuEvent

class PowerMenuBlockerService : AccessibilityService() {
    private val graph by lazy { LockedSecureApp.graph(this) }
    private val shadeGuard by lazy {
        LockScreenShadeGuard(
            this,
            ShadeGuardConfig(
                graph.lockScreenShadeModeStore,
                graph.quickSettingsShieldCalculator,
                graph.accessibilityShadeInspector,
            ) { graph.lockStateProvider.isDeviceLocked() && !graph.volumeFloorGuard.isInActiveCall() },
        )
    }

    private var receiverRegistered = false
    private var observerRegistered = false
    private val mainHandler = Handler(Looper.getMainLooper())

    private val volumeSettingsObserver = object : ContentObserver(mainHandler) {
        override fun onChange(selfChange: Boolean, uri: Uri?) {
            if (selfChange || !graph.bootStartupStore.isActiveForCurrentBoot()) return
            val path = uri?.toString().orEmpty()
            if (uri == null || uri == Settings.System.CONTENT_URI || path.contains("volume") || path.contains("ringer")) {
                graph.volumeFloorGuard.enforceIfLocked(graph.lockStateProvider.isDeviceLocked())
            }
        }
    }

    private val lockLifecycleReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (!graph.bootStartupStore.isActiveForCurrentBoot()) return
            when (intent?.action) {
                Intent.ACTION_SCREEN_OFF -> {
                    updateEventSubscription(locked = true)
                    graph.volumeFloorGuard.beginSessionIfNeeded()
                    shadeGuard.detachAll()
                }
                Intent.ACTION_SCREEN_ON -> syncLockState()
                Intent.ACTION_USER_PRESENT -> {
                    updateEventSubscription(locked = false)
                    graph.volumeFloorGuard.endSession()
                    shadeGuard.detachAll()
                }
                "android.media.VOLUME_CHANGED_ACTION", AudioManager.RINGER_MODE_CHANGED_ACTION ->
                    graph.volumeFloorGuard.enforceIfLocked(graph.lockStateProvider.isDeviceLocked())
            }
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        runCatching {
            val info = serviceInfo ?: return@runCatching
            val req = AccessibilityServiceInfo.FLAG_REPORT_VIEW_IDS or
                AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS or
                AccessibilityServiceInfo.FLAG_REQUEST_FILTER_KEY_EVENTS
            if (info.flags and req != req) {
                info.flags = info.flags or req
                serviceInfo = info
            }
        }
        graph.onBootAuthorized = ::activateIfAuthorized
        activateIfAuthorized()
    }

    override fun onKeyEvent(event: KeyEvent?): Boolean = if (event != null && graph.bootStartupStore.isActiveForCurrentBoot()) {
        graph.volumeFloorGuard.handleKeyEvent(event, graph.lockStateProvider.isDeviceLocked()) {
            graph.lockStateProvider.isDeviceLocked()
        }
    } else {
        false
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val type = event?.eventType ?: return
        if (!graph.bootStartupStore.isActiveForCurrentBoot()) return
        when (type) {
            AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED -> handleWindowStateChanged(event)
            AccessibilityEvent.TYPE_TOUCH_INTERACTION_START ->
                if (graph.lockStateProvider.isDeviceLocked()) shadeGuard.startActiveGestureProbe()
            AccessibilityEvent.TYPE_WINDOWS_CHANGED,
            AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED,
            AccessibilityEvent.TYPE_VIEW_SCROLLED,
            -> if (graph.lockStateProvider.isDeviceLocked()) {
                shadeGuard.onShadeMutationEvent(type, event.packageName?.toString())
            } else {
                updateEventSubscription(locked = false)
                graph.volumeFloorGuard.endSession()
                shadeGuard.detachAll()
            }
        }
    }

    override fun onInterrupt() = shadeGuard.detachAll()

    override fun onDestroy() {
        graph.onBootAuthorized = null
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
        if (!graph.bootStartupStore.isActiveForCurrentBoot()) {
            shadeGuard.detachAll()
            return
        }
        registerPlatformMonitors()
        syncLockState()
    }

    private fun syncLockState() {
        val locked = graph.lockStateProvider.isDeviceLocked()
        updateEventSubscription(locked)
        if (locked) {
            graph.volumeFloorGuard.beginSessionIfNeeded()
            shadeGuard.syncArmedState()
        } else {
            graph.volumeFloorGuard.endSession()
            shadeGuard.detachAll()
        }
    }

    private fun updateEventSubscription(locked: Boolean) {
        runCatching {
            val info = serviceInfo ?: return@runCatching
            if (applyEventSubscription(info, locked)) {
                serviceInfo = info
            }
        }
    }

    private fun handleWindowStateChanged(event: AccessibilityEvent) {
        val pkg = event.packageName?.toString()
        val domainEvent = PowerMenuEvent(
            true,
            pkg,
            event.className?.toString(),
            event.text?.joinToString(" ")?.ifBlank { null },
        )
        when (graph.powerMenuActionPolicy.evaluate(domainEvent)) {
            PowerMenuDecision.BLOCK_AND_DISMISS -> {
                shadeGuard.detachAll()
                performGlobalAction(GLOBAL_ACTION_BACK)
            }
            PowerMenuDecision.DISMISS_QUICK_SETTINGS -> shadeGuard.dismissShade()
            PowerMenuDecision.SHIELD_QUICK_SETTINGS -> shadeGuard.refine(fromHideConfirm = false)
            PowerMenuDecision.ALLOW -> when {
                !graph.lockStateProvider.isDeviceLocked() -> {
                    updateEventSubscription(locked = false)
                    graph.volumeFloorGuard.endSession()
                    shadeGuard.detachAll()
                }
                pkg != null && !graph.accessibilityShadeInspector.isSystemUiPackage(pkg) && pkg != packageName && pkg != "android" ->
                    shadeGuard.detachAll(keepWakeSensor = true)
                else -> shadeGuard.syncArmedState()
            }
        }
    }

    @SuppressLint("UnspecifiedRegisterReceiverFlag")
    private fun registerPlatformMonitors() {
        if (!receiverRegistered) {
            val filter = IntentFilter().apply {
                addAction(Intent.ACTION_SCREEN_ON)
                addAction(Intent.ACTION_SCREEN_OFF)
                addAction(Intent.ACTION_USER_PRESENT)
                addAction("android.media.VOLUME_CHANGED_ACTION")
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
                contentResolver.registerContentObserver(Settings.System.CONTENT_URI, true, volumeSettingsObserver)
                observerRegistered = true
            }
        }
    }

    internal companion object {
        const val UNLOCKED_EVENT_TYPES = AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
        const val LOCKED_EVENT_TYPES = AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED or
            AccessibilityEvent.TYPE_WINDOWS_CHANGED or
            AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED or
            AccessibilityEvent.TYPE_VIEW_SCROLLED
        const val LOCKED_TIMEOUT_MS = 40L
        const val UNLOCKED_TIMEOUT_MS = 150L

        fun applyEventSubscription(info: AccessibilityServiceInfo, locked: Boolean): Boolean {
            val targetEvents = if (locked) LOCKED_EVENT_TYPES else UNLOCKED_EVENT_TYPES
            val targetTimeout = if (locked) LOCKED_TIMEOUT_MS else UNLOCKED_TIMEOUT_MS
            if (info.eventTypes == targetEvents && info.notificationTimeout == targetTimeout) return false
            info.eventTypes = targetEvents
            info.notificationTimeout = targetTimeout
            return true
        }
    }
}
