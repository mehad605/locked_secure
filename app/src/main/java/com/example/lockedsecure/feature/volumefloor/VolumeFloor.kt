package com.example.lockedsecure.feature.volumefloor

import android.app.NotificationManager
import android.content.Context
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.view.KeyEvent
import android.widget.Toast
import com.example.lockedsecure.R

data class LockVolumeSession(
    val ringFloor: Int,
    val notificationFloor: Int,
    val musicFloor: Int,
    val preLockWasNormal: Boolean,
    val bootCount: Int,
)

object VolumeFloorPolicy {
    const val DEFAULT_FLOOR_PERCENT = 70
    const val MIN_FLOOR_PERCENT = 10
    const val MAX_FLOOR_PERCENT = 100
    const val STEP_PERCENT = 5

    fun sanitizePercent(percent: Int): Int = percent.coerceIn(MIN_FLOOR_PERCENT, MAX_FLOOR_PERCENT)

    fun computeFloor(preLockVolume: Int, maxVolume: Int, floorPercent: Int = DEFAULT_FLOOR_PERCENT): Int {
        if (maxVolume <= 0 || preLockVolume <= 0) return 0
        val threshold = (maxVolume * sanitizePercent(floorPercent) + 99) / 100
        return minOf(preLockVolume, threshold).coerceIn(0, maxVolume)
    }

    fun resolveRestoreTarget(currentVolume: Int, floor: Int): Int? = if (floor > 0 && currentVolume < floor) floor else null

    fun shouldRestoreNormalRinger(session: LockVolumeSession, currentIsNormal: Boolean): Boolean = session.preLockWasNormal && session.ringFloor > 0 && !currentIsNormal

    fun ensureSession(
        existing: LockVolumeSession?,
        currentBootCount: Int,
        capture: () -> LockVolumeSession,
    ): LockVolumeSession = if (existing != null && existing.bootCount == currentBootCount) existing else capture()
}

interface VolumeFloorStore {
    fun isEnabled(): Boolean
    fun setEnabled(enabled: Boolean)
    fun readFloorPercent(): Int = VolumeFloorPolicy.DEFAULT_FLOOR_PERCENT
    fun writeFloorPercent(percent: Int) = Unit
    fun readSession(): LockVolumeSession?
    fun writeSession(session: LockVolumeSession?)
}

class AndroidVolumeFloorStore(context: Context) : VolumeFloorStore {
    private val prefs =
        context.applicationContext
            .createDeviceProtectedStorageContext()
            .getSharedPreferences("lockedsecure_volume_prefs", Context.MODE_PRIVATE)

    override fun isEnabled(): Boolean = prefs.getBoolean("volume_floor_enabled", true)
    override fun setEnabled(enabled: Boolean) = prefs.edit().putBoolean("volume_floor_enabled", enabled).apply()
    override fun readFloorPercent(): Int = VolumeFloorPolicy.sanitizePercent(prefs.getInt("volume_floor_percent", VolumeFloorPolicy.DEFAULT_FLOOR_PERCENT))
    override fun writeFloorPercent(percent: Int) = prefs.edit().putInt("volume_floor_percent", VolumeFloorPolicy.sanitizePercent(percent)).apply()

    override fun readSession(): LockVolumeSession? {
        if (!prefs.getBoolean("session_active", false)) return null
        return LockVolumeSession(
            prefs.getInt("session_ring_floor", 0),
            prefs.getInt("session_notif_floor", 0),
            prefs.getInt("session_music_floor", 0),
            prefs.getBoolean("session_was_normal", false),
            prefs.getInt("session_boot_count", -1),
        )
    }

    override fun writeSession(session: LockVolumeSession?) {
        val e = prefs.edit()
        if (session == null) {
            e.putBoolean("session_active", false)
        } else {
            e.putBoolean("session_active", true)
                .putInt("session_ring_floor", session.ringFloor)
                .putInt("session_notif_floor", session.notificationFloor)
                .putInt("session_music_floor", session.musicFloor)
                .putBoolean("session_was_normal", session.preLockWasNormal)
                .putInt("session_boot_count", session.bootCount)
        }
        e.apply()
    }
}

class AndroidVolumeFloorGuard(
    context: Context,
    private val store: VolumeFloorStore,
) {
    private val appContext = context.applicationContext
    private val audioManager = appContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    private val notifManager = appContext.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
    private val mainHandler = Handler(Looper.getMainLooper())

    private var cachedSession: LockVolumeSession? = null
    private var preferredKeyStream: Int? = null
    private var lastFailedEnforceMs = -300L
    private var lastToastUptimeMs = -3_500L
    private var swallowingVolDown = false
    private var applyingEnforcement = false

    fun isInActiveCall(): Boolean {
        val mode = audioManager?.mode ?: AudioManager.MODE_NORMAL
        return mode == AudioManager.MODE_IN_CALL || mode == AudioManager.MODE_IN_COMMUNICATION
    }

    fun beginSessionIfNeeded() {
        val am = audioManager ?: return
        if (!store.isEnabled()) return
        val bootCount = runCatching { Settings.Global.getInt(appContext.contentResolver, Settings.Global.BOOT_COUNT, 0) }.getOrDefault(0)
        val existing = cachedSession ?: store.readSession()
        val session = VolumeFloorPolicy.ensureSession(existing, bootCount) {
            val pct = store.readFloorPercent()
            val isNormal = am.ringerMode == AudioManager.RINGER_MODE_NORMAL
            val floor = { s: Int -> VolumeFloorPolicy.computeFloor(am.getStreamVolume(s), am.getStreamMaxVolume(s), pct) }
            LockVolumeSession(
                if (isNormal) floor(AudioManager.STREAM_RING) else 0,
                if (isNormal) floor(AudioManager.STREAM_NOTIFICATION) else 0,
                floor(AudioManager.STREAM_MUSIC),
                isNormal,
                bootCount,
            )
        }
        cachedSession = session
        if (existing != session) store.writeSession(session)
    }

    fun endSession() {
        val had = cachedSession != null || swallowingVolDown || preferredKeyStream != null
        cachedSession = null
        preferredKeyStream = null
        swallowingVolDown = false
        if (had || store.readSession() != null) store.writeSession(null)
    }

    fun handleKeyEvent(event: KeyEvent, isLocked: Boolean, isStillLocked: () -> Boolean = { isLocked }): Boolean {
        val am = audioManager
        if (event.keyCode != KeyEvent.KEYCODE_VOLUME_DOWN || !isLocked || !store.isEnabled() || am == null || isInActiveCall()) {
            if (event.keyCode == KeyEvent.KEYCODE_VOLUME_DOWN) swallowingVolDown = false
            return false
        }
        if (event.action == KeyEvent.ACTION_UP) {
            return swallowingVolDown.also { swallowingVolDown = false }
        }
        beginSessionIfNeeded()
        val session = cachedSession ?: return false
        val ringNow = am.getStreamVolume(AudioManager.STREAM_RING)
        val musicNow = am.getStreamVolume(AudioManager.STREAM_MUSIC)
        val ringAtFloor = session.ringFloor > 0 && ringNow <= session.ringFloor
        val musicAtFloor = session.musicFloor > 0 && musicNow <= session.musicFloor
        val target = if (am.isMusicActive) AudioManager.STREAM_MUSIC else preferredKeyStream
        val blocked = when (target) {
            AudioManager.STREAM_MUSIC -> musicAtFloor
            AudioManager.STREAM_RING -> ringAtFloor
            else -> (session.ringFloor > 0 || session.musicFloor > 0) &&
                (session.ringFloor == 0 || ringAtFloor) &&
                (session.musicFloor == 0 || musicAtFloor)
        }
        if (blocked) {
            swallowingVolDown = true
            showFloorToast()
        } else {
            val verify = Runnable {
                if (!isStillLocked()) return@Runnable
                if (am.getStreamVolume(AudioManager.STREAM_RING) < ringNow) {
                    preferredKeyStream = AudioManager.STREAM_RING
                } else if (am.getStreamVolume(AudioManager.STREAM_MUSIC) < musicNow) {
                    preferredKeyStream = AudioManager.STREAM_MUSIC
                }
                enforceIfLocked(true)
            }
            mainHandler.postDelayed(verify, 60L)
            mainHandler.postDelayed(verify, 200L)
        }
        return blocked
    }

    fun enforceIfLocked(isLocked: Boolean) {
        if (!isLocked) {
            endSession()
            return
        }
        val am = audioManager ?: return
        val now = SystemClock.uptimeMillis()
        if (!store.isEnabled() || isInActiveCall() || applyingEnforcement || now - lastFailedEnforceMs < 300L) return
        beginSessionIfNeeded()
        val session = cachedSession ?: return
        applyingEnforcement = true
        var restored = false
        var failed = false
        try {
            val mode = am.ringerMode
            if (VolumeFloorPolicy.shouldRestoreNormalRinger(session, mode == AudioManager.RINGER_MODE_NORMAL) &&
                (mode != AudioManager.RINGER_MODE_SILENT || notifManager?.isNotificationPolicyAccessGranted == true)
            ) {
                if (runCatching {
                        am.ringerMode = AudioManager.RINGER_MODE_NORMAL
                        am.ringerMode == AudioManager.RINGER_MODE_NORMAL
                    }.getOrDefault(false)
                ) {
                    restored = true
                } else {
                    failed = true
                }
            }
            fun clamp(stream: Int, floor: Int): Boolean {
                val cur = am.getStreamVolume(stream)
                val target = VolumeFloorPolicy.resolveRestoreTarget(cur, floor) ?: return false
                return if (runCatching {
                        am.setStreamVolume(stream, target, 0)
                        am.getStreamVolume(stream) > cur
                    }.getOrDefault(false)
                ) {
                    restored = true
                    true
                } else {
                    failed = true
                    false
                }
            }
            val ringRestored = clamp(AudioManager.STREAM_RING, session.ringFloor)
            clamp(AudioManager.STREAM_NOTIFICATION, session.notificationFloor)
            val musicRestored = clamp(AudioManager.STREAM_MUSIC, session.musicFloor)
            if (ringRestored) {
                preferredKeyStream = AudioManager.STREAM_RING
            } else if (musicRestored) {
                preferredKeyStream = AudioManager.STREAM_MUSIC
            }
        } finally {
            applyingEnforcement = false
        }
        if (restored) {
            showFloorToast()
        } else if (failed) {
            lastFailedEnforceMs = now
        }
    }

    private fun showFloorToast() {
        val now = SystemClock.uptimeMillis()
        if (now - lastToastUptimeMs >= 3_500L) {
            lastToastUptimeMs = now
            Toast.makeText(appContext, R.string.toast_volume_floor_active, Toast.LENGTH_SHORT).show()
        }
    }
}
