package com.example.lockedsecure.feature.dashboard.data

import android.app.Activity
import android.app.admin.DevicePolicyManager
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.provider.Settings
import com.example.lockedsecure.feature.dashboard.domain.NavigationResult
import com.example.lockedsecure.feature.dashboard.domain.ProtectionStatus
import com.example.lockedsecure.feature.dashboard.domain.ProtectionStatusReader
import com.example.lockedsecure.feature.dashboard.domain.SettingsNavigator
import com.example.lockedsecure.feature.dashboard.domain.SettingsTarget

class AndroidProtectionStatusReader(
    context: Context,
    private val accessibilityComponent: ComponentName,
    private val adminComponent: ComponentName,
) : ProtectionStatusReader {
    private val appContext = context.applicationContext

    override fun readStatus(): ProtectionStatus {
        val enabled =
            Settings.Secure
                .getString(appContext.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
                ?.split(':')
                ?.any { ComponentName.unflattenFromString(it) == accessibilityComponent } == true
        val admin =
            (appContext.getSystemService(Context.DEVICE_POLICY_SERVICE) as? DevicePolicyManager)
                ?.isAdminActive(adminComponent) == true
        return ProtectionStatus(enabled, admin)
    }
}

class AndroidSettingsNavigator(
    private val activity: Activity,
    private val adminComponent: ComponentName,
    private val adminExplanation: String,
) : SettingsNavigator {
    override fun openAccessibilitySettings(): NavigationResult = launch(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS), SettingsTarget.ACCESSIBILITY)

    override fun openDeviceAdminSettings(): NavigationResult = launch(
        Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN).apply {
            putExtra(DevicePolicyManager.EXTRA_DEVICE_ADMIN, adminComponent)
            putExtra(DevicePolicyManager.EXTRA_ADD_EXPLANATION, adminExplanation)
        },
        SettingsTarget.DEVICE_ADMIN,
    )

    private fun launch(
        intent: Intent,
        target: SettingsTarget,
    ): NavigationResult = try {
        activity.startActivity(intent)
        NavigationResult.Opened
    } catch (_: ActivityNotFoundException) {
        NavigationResult.Unavailable(target)
    } catch (_: SecurityException) {
        NavigationResult.Unavailable(target)
    }
}
