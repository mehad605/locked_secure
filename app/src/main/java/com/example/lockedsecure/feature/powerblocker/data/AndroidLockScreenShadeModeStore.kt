package com.example.lockedsecure.feature.powerblocker.data

import android.content.Context
import android.content.SharedPreferences
import com.example.lockedsecure.feature.powerblocker.domain.LockScreenShadeMode
import com.example.lockedsecure.feature.powerblocker.domain.LockScreenShadeModeStore

/**
 * Direct-Boot-safe [LockScreenShadeModeStore] backed by device-protected [SharedPreferences].
 *
 * Uses `createDeviceProtectedStorageContext()` (available on API 24+, matching `minSdk = 24`)
 * so `PowerMenuBlockerService` can read the selected mode immediately after a reboot before
 * the user's first unlock without throwing `IllegalStateException`.
 */
class AndroidLockScreenShadeModeStore(
    context: Context,
) : LockScreenShadeModeStore {
    private val prefs: SharedPreferences =
        context.applicationContext
            .createDeviceProtectedStorageContext()
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    override fun readMode(): LockScreenShadeMode {
        val raw = prefs.getString(KEY_SHADE_MODE, null)
        return LockScreenShadeMode.fromStorageKey(raw)
    }

    override fun writeMode(mode: LockScreenShadeMode) {
        prefs.edit().putString(KEY_SHADE_MODE, mode.storageKey).apply()
    }

    private companion object {
        const val PREFS_NAME = "lockedsecure_device_prefs"
        const val KEY_SHADE_MODE = "lock_screen_shade_mode"
    }
}
