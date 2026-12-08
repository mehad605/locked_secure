package com.example.lockedsecure.feature.dashboard.ui

import android.view.View
import com.example.lockedsecure.feature.dashboard.domain.ProtectionStatus
import com.example.lockedsecure.feature.powerblocker.domain.LockScreenShadeMode

/**
 * Public UI boundary for the LockedSecure dashboard screen.
 *
 * Allows swapping the visual rendering implementation (e.g., native Android Views vs. Compose)
 * without touching `MainActivity`, domain controllers, or tests.
 */
interface DashboardUi {
    /** Root view hierarchy to attach as the Activity content view. */
    val rootView: View

    /** Renders the latest [status] snapshot onto the dashboard controls. */
    fun render(status: ProtectionStatus)

    /** Renders the currently active [mode] on the lock-screen shade selector. */
    fun renderShadeMode(mode: LockScreenShadeMode)

    /** Renders whether the lock-screen 70% / pre-lock volume floor guard is enabled. */
    fun renderVolumeFloor(enabled: Boolean)
}
