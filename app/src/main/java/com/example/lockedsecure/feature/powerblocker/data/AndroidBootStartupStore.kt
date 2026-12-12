package com.example.lockedsecure.feature.powerblocker.data

import android.content.Context
import android.content.SharedPreferences
import android.provider.Settings
import com.example.lockedsecure.feature.powerblocker.domain.BootStartupPolicy
import com.example.lockedsecure.feature.powerblocker.domain.BootStartupStore

/**
 * Direct-Boot-safe [BootStartupStore] backed by device-protected [SharedPreferences] and
 * `Settings.Global.BOOT_COUNT`, caching boot state in memory to avoid per-event Binder IPC.
 */
class AndroidBootStartupStore(
    context: Context,
) : BootStartupStore {
    private val appContext: Context = context.applicationContext
    private val prefs: SharedPreferences =
        appContext
            .createDeviceProtectedStorageContext()
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val currentBootCount: Int by lazy { readCurrentBootCount() }

    @Volatile
    private var cachedStartOnBoot: Boolean = prefs.getBoolean(KEY_START_ON_BOOT, true)

    @Volatile
    private var cachedAuthorizedBoot: Int = prefs.getInt(KEY_AUTHORIZED_BOOT_COUNT, NO_AUTHORIZED_BOOT)

    override fun isStartOnBootEnabled(): Boolean = cachedStartOnBoot

    override fun setStartOnBootEnabled(enabled: Boolean) {
        cachedStartOnBoot = enabled
        cachedAuthorizedBoot = currentBootCount
        prefs
            .edit()
            .putBoolean(KEY_START_ON_BOOT, enabled)
            .putInt(KEY_AUTHORIZED_BOOT_COUNT, currentBootCount)
            .apply()
    }

    override fun authorizeCurrentBoot() {
        if (cachedAuthorizedBoot != currentBootCount) {
            cachedAuthorizedBoot = currentBootCount
            prefs.edit().putInt(KEY_AUTHORIZED_BOOT_COUNT, currentBootCount).apply()
        }
    }

    override fun isActiveForCurrentBoot(): Boolean =
        BootStartupPolicy.isActiveForBoot(
            startOnBootEnabled = cachedStartOnBoot,
            currentBootCount = currentBootCount,
            authorizedBootCount = cachedAuthorizedBoot,
        )

    private fun readCurrentBootCount(): Int =
        runCatching {
            Settings.Global.getInt(appContext.contentResolver, Settings.Global.BOOT_COUNT, 0)
        }.getOrDefault(0)

    private companion object {
        const val PREFS_NAME = "lockedsecure_boot_prefs"
        const val KEY_START_ON_BOOT = "start_on_boot_enabled"
        const val KEY_AUTHORIZED_BOOT_COUNT = "authorized_boot_count"
        const val NO_AUTHORIZED_BOOT = -1
    }
}
