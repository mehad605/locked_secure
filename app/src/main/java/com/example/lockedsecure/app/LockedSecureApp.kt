package com.example.lockedsecure.app

import android.app.Activity
import android.app.Application
import android.content.ComponentName
import android.content.Context
import android.content.pm.ApplicationInfo
import android.os.StrictMode
import com.example.lockedsecure.R
import com.example.lockedsecure.feature.dashboard.data.AndroidProtectionStatusReader
import com.example.lockedsecure.feature.dashboard.data.AndroidSettingsNavigator
import com.example.lockedsecure.feature.dashboard.domain.DashboardController
import com.example.lockedsecure.feature.dashboard.domain.GuardStores
import com.example.lockedsecure.feature.dashboard.domain.ProtectionStatusReader
import com.example.lockedsecure.feature.powerblocker.data.AccessibilityShadeInspector
import com.example.lockedsecure.feature.powerblocker.data.AndroidBootStartupStore
import com.example.lockedsecure.feature.powerblocker.data.AndroidLockScreenShadeModeStore
import com.example.lockedsecure.feature.powerblocker.data.AndroidLockStateProvider
import com.example.lockedsecure.feature.powerblocker.domain.BootStartupStore
import com.example.lockedsecure.feature.powerblocker.domain.LockScreenShadeModeStore
import com.example.lockedsecure.feature.powerblocker.domain.LockStateProvider
import com.example.lockedsecure.feature.powerblocker.domain.PowerBlockerFactory
import com.example.lockedsecure.feature.powerblocker.domain.PowerMenuActionPolicy
import com.example.lockedsecure.feature.powerblocker.domain.QuickSettingsShieldCalculator
import com.example.lockedsecure.feature.volumefloor.AndroidVolumeFloorGuard
import com.example.lockedsecure.feature.volumefloor.AndroidVolumeFloorStore
import com.example.lockedsecure.feature.volumefloor.VolumeFloorStore

class LockedSecureApp : Application() {
    val appGraph: AppGraph by lazy { AppGraph(this) }

    override fun onCreate() {
        super.onCreate()
        if ((applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0) {
            StrictMode.setThreadPolicy(StrictMode.ThreadPolicy.Builder().detectAll().penaltyLog().build())
            StrictMode.setVmPolicy(StrictMode.VmPolicy.Builder().detectLeakedClosableObjects().detectActivityLeaks().penaltyLog().build())
        }
    }

    companion object {
        fun graph(context: Context): AppGraph = (context.applicationContext as? LockedSecureApp)?.appGraph ?: AppGraph(context.applicationContext)
    }
}

class AppGraph(context: Context) {
    private val appContext = context.applicationContext
    private val accessibilityComponent by lazy { ComponentName(appContext.packageName, "com.example.lockedsecure.PowerMenuBlockerService") }
    private val adminComponent by lazy { ComponentName(appContext.packageName, "com.example.lockedsecure.AdminReceiver") }

    val lockStateProvider: LockStateProvider by lazy { AndroidLockStateProvider(appContext) }
    val bootStartupStore: BootStartupStore by lazy { AndroidBootStartupStore(appContext) }
    var onBootAuthorized: (() -> Unit)? = null

    fun authorizeCurrentBoot() {
        bootStartupStore.authorizeCurrentBoot()
        onBootAuthorized?.invoke()
    }

    val lockScreenShadeModeStore: LockScreenShadeModeStore by lazy { AndroidLockScreenShadeModeStore(appContext) }
    val volumeFloorStore: VolumeFloorStore by lazy { AndroidVolumeFloorStore(appContext) }
    val volumeFloorGuard: AndroidVolumeFloorGuard by lazy { AndroidVolumeFloorGuard(appContext, volumeFloorStore) }
    val powerMenuActionPolicy: PowerMenuActionPolicy by lazy {
        PowerBlockerFactory.createPolicy(lockStateProvider, shadeModeProvider = lockScreenShadeModeStore::readMode)
    }
    val quickSettingsShieldCalculator: QuickSettingsShieldCalculator by lazy { PowerBlockerFactory.createShieldCalculator() }
    val accessibilityShadeInspector: AccessibilityShadeInspector by lazy { AccessibilityShadeInspector() }
    val protectionStatusReader: ProtectionStatusReader by lazy {
        AndroidProtectionStatusReader(appContext, accessibilityComponent, adminComponent)
    }

    fun createDashboardController(activity: Activity): DashboardController = DashboardController(
        protectionStatusReader,
        AndroidSettingsNavigator(activity, adminComponent, appContext.getString(R.string.device_admin_add_explanation)),
        GuardStores(lockScreenShadeModeStore, volumeFloorStore, bootStartupStore),
    )
}
