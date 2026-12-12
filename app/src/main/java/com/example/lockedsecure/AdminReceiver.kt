package com.example.lockedsecure

import android.app.admin.DeviceAdminReceiver
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.UserManager
import android.widget.Toast

class AdminReceiver : DeviceAdminReceiver() {
    override fun onEnabled(
        context: Context,
        intent: Intent,
    ) {
        super.onEnabled(context, intent)
        val app = context.applicationContext
        val dpm = app.getSystemService(Context.DEVICE_POLICY_SERVICE) as? DevicePolicyManager ?: return
        if (!dpm.isDeviceOwnerApp(app.packageName)) return
        val admin = ComponentName(app, AdminReceiver::class.java)
        try {
            dpm.setUninstallBlocked(admin, app.packageName, true)
            dpm.addUserRestriction(admin, UserManager.DISALLOW_SAFE_BOOT)
            Toast.makeText(context, R.string.toast_uninstall_protection_activated, Toast.LENGTH_SHORT).show()
        } catch (e: SecurityException) {
            showFailure(context, e.message)
        } catch (e: IllegalArgumentException) {
            showFailure(context, e.message)
        }
    }

    private fun showFailure(
        context: Context,
        reason: String?,
    ) {
        val msg = context.getString(R.string.toast_uninstall_restriction_failed, reason.orEmpty())
        Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
    }
}
