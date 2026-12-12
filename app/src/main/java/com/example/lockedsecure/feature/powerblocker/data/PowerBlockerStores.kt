package com.example.lockedsecure.feature.powerblocker.data

import android.app.KeyguardManager
import android.content.Context
import android.provider.Settings
import com.example.lockedsecure.feature.powerblocker.domain.BootStartupPolicy
import com.example.lockedsecure.feature.powerblocker.domain.BootStartupStore
import com.example.lockedsecure.feature.powerblocker.domain.LockScreenShadeMode
import com.example.lockedsecure.feature.powerblocker.domain.LockScreenShadeModeStore
import com.example.lockedsecure.feature.powerblocker.domain.LockStateProvider
import com.example.lockedsecure.feature.powerblocker.domain.ScreenRect

class AndroidLockStateProvider(
    context: Context,
) : LockStateProvider {
    private val appContext = context.applicationContext

    override fun isDeviceLocked(): Boolean = (appContext.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager)?.isKeyguardLocked == true
}

class AndroidBootStartupStore(
    context: Context,
) : BootStartupStore {
    private val appContext = context.applicationContext
    private val prefs =
        appContext.createDeviceProtectedStorageContext().getSharedPreferences(
            "lockedsecure_boot_prefs",
            Context.MODE_PRIVATE,
        )
    private val currentBootCount by lazy {
        runCatching {
            Settings.Global.getInt(
                appContext.contentResolver,
                Settings.Global.BOOT_COUNT,
                0,
            )
        }.getOrDefault(0)
    }

    @Volatile private var cachedStartOnBoot = prefs.getBoolean("start_on_boot_enabled", true)

    @Volatile private var cachedAuthorizedBoot = prefs.getInt("authorized_boot_count", -1)

    override fun isStartOnBootEnabled(): Boolean = cachedStartOnBoot

    override fun setStartOnBootEnabled(enabled: Boolean) {
        cachedStartOnBoot = enabled
        cachedAuthorizedBoot = currentBootCount
        prefs
            .edit()
            .putBoolean(
                "start_on_boot_enabled",
                enabled,
            ).putInt("authorized_boot_count", currentBootCount)
            .apply()
    }

    override fun authorizeCurrentBoot() {
        if (cachedAuthorizedBoot != currentBootCount) {
            cachedAuthorizedBoot = currentBootCount
            prefs.edit().putInt("authorized_boot_count", currentBootCount).apply()
        }
    }

    override fun isActiveForCurrentBoot(): Boolean = BootStartupPolicy.isActiveForBoot(cachedStartOnBoot, currentBootCount, cachedAuthorizedBoot)
}

class AndroidLockScreenShadeModeStore(
    context: Context,
) : LockScreenShadeModeStore {
    private val prefs =
        context.applicationContext.createDeviceProtectedStorageContext().getSharedPreferences(
            "lockedsecure_device_prefs",
            Context.MODE_PRIVATE,
        )

    override fun readMode(): LockScreenShadeMode = LockScreenShadeMode.fromStorageKey(prefs.getString("lock_screen_shade_mode", null))

    override fun writeMode(mode: LockScreenShadeMode) = prefs.edit().putString("lock_screen_shade_mode", mode.storageKey).apply()

    override fun readCachedShieldRect(displayKey: String): ScreenRect? {
        val parts = prefs.getString("cached_shield_rect_$displayKey", null)?.split(',')?.mapNotNull { it.toIntOrNull() }
        return if (parts?.size ==
            4
        ) {
            ScreenRect(parts[0], parts[1], parts[2], parts[3]).takeIf { it.isNonEmpty }
        } else {
            null
        }
    }

    override fun writeCachedShieldRect(
        displayKey: String,
        rect: ScreenRect,
    ) {
        if (rect.isNonEmpty) {
            prefs
                .edit()
                .putString(
                    "cached_shield_rect_$displayKey",
                    "${rect.left},${rect.top},${rect.right},${rect.bottom}",
                ).apply()
        }
    }
}
