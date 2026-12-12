package com.example.lockedsecure.feature.volumefloor.data

import android.content.Context
import android.content.SharedPreferences
import com.example.lockedsecure.feature.volumefloor.domain.LockVolumeSession
import com.example.lockedsecure.feature.volumefloor.domain.VolumeFloorPolicy
import com.example.lockedsecure.feature.volumefloor.domain.VolumeFloorStore

/**
 * Direct-Boot-safe [VolumeFloorStore] backed by device-protected [SharedPreferences].
 */
class AndroidVolumeFloorStore(
    context: Context,
) : VolumeFloorStore {
    private val prefs: SharedPreferences =
        context.applicationContext
            .createDeviceProtectedStorageContext()
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    override fun isEnabled(): Boolean = prefs.getBoolean(KEY_ENABLED, true)

    override fun setEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_ENABLED, enabled).apply()
    }

    override fun readFloorPercent(): Int =
        VolumeFloorPolicy.sanitizePercent(
            prefs.getInt(KEY_FLOOR_PERCENT, VolumeFloorPolicy.DEFAULT_FLOOR_PERCENT),
        )

    override fun writeFloorPercent(percent: Int) {
        prefs.edit().putInt(KEY_FLOOR_PERCENT, VolumeFloorPolicy.sanitizePercent(percent)).apply()
    }

    override fun readSession(): LockVolumeSession? {
        if (!prefs.getBoolean(KEY_SESSION_ACTIVE, false)) return null
        return LockVolumeSession(
            ringFloor = prefs.getInt(KEY_RING_FLOOR, 0),
            notificationFloor = prefs.getInt(KEY_NOTIF_FLOOR, 0),
            musicFloor = prefs.getInt(KEY_MUSIC_FLOOR, 0),
            preLockWasNormal = prefs.getBoolean(KEY_WAS_NORMAL, false),
            bootCount = prefs.getInt(KEY_BOOT_COUNT, -1),
        )
    }

    override fun writeSession(session: LockVolumeSession?) {
        val editor = prefs.edit()
        if (session == null) {
            editor.putBoolean(KEY_SESSION_ACTIVE, false)
        } else {
            editor
                .putBoolean(KEY_SESSION_ACTIVE, true)
                .putInt(KEY_RING_FLOOR, session.ringFloor)
                .putInt(KEY_NOTIF_FLOOR, session.notificationFloor)
                .putInt(KEY_MUSIC_FLOOR, session.musicFloor)
                .putBoolean(KEY_WAS_NORMAL, session.preLockWasNormal)
                .putInt(KEY_BOOT_COUNT, session.bootCount)
        }
        editor.apply()
    }

    private companion object {
        const val PREFS_NAME = "lockedsecure_volume_prefs"
        const val KEY_ENABLED = "volume_floor_enabled"
        const val KEY_FLOOR_PERCENT = "volume_floor_percent"
        const val KEY_SESSION_ACTIVE = "session_active"
        const val KEY_RING_FLOOR = "session_ring_floor"
        const val KEY_NOTIF_FLOOR = "session_notif_floor"
        const val KEY_MUSIC_FLOOR = "session_music_floor"
        const val KEY_WAS_NORMAL = "session_was_normal"
        const val KEY_BOOT_COUNT = "session_boot_count"
    }
}
