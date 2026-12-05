package com.example.lockedsecure.feature.powerblocker.data

import android.content.Context
import android.content.SharedPreferences
import com.example.lockedsecure.feature.powerblocker.domain.LockScreenShadeMode
import com.example.lockedsecure.feature.powerblocker.domain.LockScreenShadeModeStore
import com.example.lockedsecure.feature.powerblocker.domain.ScreenRect

/**
 * Direct-Boot-safe [LockScreenShadeModeStore] backed by device-protected [SharedPreferences].
 *
 * Uses `createDeviceProtectedStorageContext()` (available on API 24+, matching `minSdk = 24`)
 * so `PowerMenuBlockerService` can read both the optional tray mode and cached Quick Settings
 * bounds immediately after a reboot before the user's first unlock.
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

    override fun readCachedShieldRect(displayKey: String): ScreenRect? {
        val raw = prefs.getString("$KEY_RECT_PREFIX$displayKey", null) ?: return null
        val parts = raw.split(',').mapNotNull { it.toIntOrNull() }
        return if (parts.size == RECT_PARTS) {
            ScreenRect(parts[0], parts[1], parts[2], parts[3]).takeIf { it.isNonEmpty }
        } else {
            null
        }
    }

    override fun writeCachedShieldRect(
        displayKey: String,
        rect: ScreenRect,
    ) {
        if (!rect.isNonEmpty) return
        val encoded = "${rect.left},${rect.top},${rect.right},${rect.bottom}"
        prefs.edit().putString("$KEY_RECT_PREFIX$displayKey", encoded).apply()
    }

    private companion object {
        const val PREFS_NAME = "lockedsecure_device_prefs"
        const val KEY_SHADE_MODE = "lock_screen_shade_mode"
        const val KEY_RECT_PREFIX = "cached_shield_rect_"
        const val RECT_PARTS = 4
    }
}
