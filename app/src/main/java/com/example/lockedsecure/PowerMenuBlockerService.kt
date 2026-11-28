package com.example.lockedsecure

import android.accessibilityservice.AccessibilityService
import android.os.Build
import android.view.accessibility.AccessibilityEvent
import com.example.lockedsecure.app.LockedSecureApp
import com.example.lockedsecure.feature.powerblocker.domain.PowerMenuActionPolicy
import com.example.lockedsecure.feature.powerblocker.domain.PowerMenuDecision
import com.example.lockedsecure.feature.powerblocker.domain.PowerMenuEvent

/**
 * Direct-boot-aware accessibility service entry point that intercepts and dismisses the system
 * power menu and expanded Quick Settings / Control Center panels while the keyguard is locked.
 *
 * Kept at `com.example.lockedsecure.PowerMenuBlockerService` to preserve manifest component
 * identity across app upgrades so users do not lose their enabled Accessibility Service state.
 */
class PowerMenuBlockerService : AccessibilityService() {
    private val actionPolicy: PowerMenuActionPolicy by lazy {
        LockedSecureApp.graph(this).powerMenuActionPolicy
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        val domainEvent =
            PowerMenuEvent(
                isWindowStateChanged = event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED,
                packageName = event.packageName?.toString(),
                className = event.className?.toString(),
                eventText = event.text?.joinToString(separator = " ")?.ifBlank { null },
            )
        when (actionPolicy.evaluate(domainEvent)) {
            PowerMenuDecision.BLOCK_AND_DISMISS -> performGlobalAction(GLOBAL_ACTION_BACK)
            PowerMenuDecision.DISMISS_QUICK_SETTINGS -> dismissQuickSettingsShade()
            PowerMenuDecision.ALLOW -> Unit
        }
    }

    override fun onInterrupt() {
        // No transient feedback or held resources to release on interrupt.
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
}
