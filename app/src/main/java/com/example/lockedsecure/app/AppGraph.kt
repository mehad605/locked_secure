package com.example.lockedsecure.app

import android.app.Activity
import android.content.ComponentName
import android.content.Context
import com.example.lockedsecure.R
import com.example.lockedsecure.feature.dashboard.data.AndroidProtectionStatusReader
import com.example.lockedsecure.feature.dashboard.data.AndroidSettingsNavigator
import com.example.lockedsecure.feature.dashboard.domain.DashboardController
import com.example.lockedsecure.feature.dashboard.domain.ProtectionStatusReader
import com.example.lockedsecure.feature.deviceadmin.data.AndroidDevicePolicyGateway
import com.example.lockedsecure.feature.deviceadmin.domain.DeviceAdminFactory
import com.example.lockedsecure.feature.deviceadmin.domain.UninstallProtectionUseCase
import com.example.lockedsecure.feature.powerblocker.data.AccessibilityShadeInspector
import com.example.lockedsecure.feature.powerblocker.data.AndroidLockScreenShadeModeStore
import com.example.lockedsecure.feature.powerblocker.data.AndroidLockStateProvider
import com.example.lockedsecure.feature.powerblocker.domain.LockScreenShadeModeStore
import com.example.lockedsecure.feature.powerblocker.domain.LockStateProvider
import com.example.lockedsecure.feature.powerblocker.domain.PowerBlockerFactory
import com.example.lockedsecure.feature.powerblocker.domain.PowerMenuActionPolicy
import com.example.lockedsecure.feature.powerblocker.domain.QuickSettingsShieldCalculator
import com.example.lockedsecure.feature.volumefloor.data.AndroidVolumeFloorGuard
import com.example.lockedsecure.feature.volumefloor.data.AndroidVolumeFloorStore
import com.example.lockedsecure.feature.volumefloor.domain.VolumeFloorStore

/**
 * Manual dependency-injection composition root for LockedSecure.
 *
 * Uses lazy initialization so each Android entry point (Activity, AccessibilityService,
 * DeviceAdminReceiver) allocates only the collaborators it actually needs. Chosen over
 * Hilt/Koin to avoid reflection, code generation, and runtime framework size overhead.
 */
class AppGraph(
    context: Context,
) {
    private val appContext: Context = context.applicationContext

    private val accessibilityComponent: ComponentName by lazy {
        ComponentName(appContext.packageName, ACCESSIBILITY_SERVICE_CLASS)
    }

    private val adminComponent: ComponentName by lazy {
        ComponentName(appContext.packageName, ADMIN_RECEIVER_CLASS)
    }

    /** Platform keyguard lock-state provider. */
    val lockStateProvider: LockStateProvider by lazy {
        AndroidLockStateProvider(appContext)
    }

    /** Direct-Boot-safe persistence store for the lock-screen notification shade mode. */
    val lockScreenShadeModeStore: LockScreenShadeModeStore by lazy {
        AndroidLockScreenShadeModeStore(appContext)
    }

    /** Direct-Boot-safe persistence store for lock-screen volume-floor settings and session. */
    val volumeFloorStore: VolumeFloorStore by lazy {
        AndroidVolumeFloorStore(appContext)
    }

    /** Audio guard enforcing the 70% / pre-lock volume floor while locked. */
    val volumeFloorGuard: AndroidVolumeFloorGuard by lazy {
        AndroidVolumeFloorGuard(appContext, volumeFloorStore)
    }

    /** Policy deciding whether incoming accessibility window events must be dismissed or shielded. */
    val powerMenuActionPolicy: PowerMenuActionPolicy by lazy {
        PowerBlockerFactory.createPolicy(
            lockStateProvider = lockStateProvider,
            shadeModeProvider = lockScreenShadeModeStore::readMode,
        )
    }

    /** Cross-OEM calculator computing the auto-fit Quick Settings shield bounding box. */
    val quickSettingsShieldCalculator: QuickSettingsShieldCalculator by lazy {
        PowerBlockerFactory.createShieldCalculator()
    }

    /** Bounded SystemUI accessibility-node inspector used strictly while locked. */
    val accessibilityShadeInspector: AccessibilityShadeInspector by lazy {
        AccessibilityShadeInspector()
    }

    /** Use case activating Device Owner uninstall and safe-boot blocking when applicable. */
    val uninstallProtectionUseCase: UninstallProtectionUseCase by lazy {
        DeviceAdminFactory.createUseCase(
            AndroidDevicePolicyGateway(appContext, adminComponent),
        )
    }

    /** Platform reader reporting Accessibility Service and Device Admin protection state. */
    val protectionStatusReader: ProtectionStatusReader by lazy {
        AndroidProtectionStatusReader(
            context = appContext,
            accessibilityComponent = accessibilityComponent,
            adminComponent = adminComponent,
        )
    }

    /**
     * Creates a [DashboardController] scoped to [activity] so Settings intents launch cleanly
     * without retaining any Activity reference inside the application graph.
     */
    fun createDashboardController(activity: Activity): DashboardController {
        val navigator =
            AndroidSettingsNavigator(
                activity = activity,
                adminComponent = adminComponent,
                adminExplanation = appContext.getString(R.string.device_admin_add_explanation),
            )
        return DashboardController(
            statusReader = protectionStatusReader,
            navigator = navigator,
            shadeModeStore = lockScreenShadeModeStore,
            volumeFloorStore = volumeFloorStore,
        )
    }

    private companion object {
        const val ACCESSIBILITY_SERVICE_CLASS = "com.example.lockedsecure.PowerMenuBlockerService"
        const val ADMIN_RECEIVER_CLASS = "com.example.lockedsecure.AdminReceiver"
    }
}
