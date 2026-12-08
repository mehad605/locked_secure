package com.example.lockedsecure.feature.volumefloor.data

import android.app.NotificationManager
import android.content.Context
import android.media.AudioManager
import android.os.SystemClock
import android.provider.Settings
import android.view.KeyEvent
import android.widget.Toast
import com.example.lockedsecure.R
import com.example.lockedsecure.feature.volumefloor.domain.LockVolumeSession
import com.example.lockedsecure.feature.volumefloor.domain.VolumeFloorPolicy
import com.example.lockedsecure.feature.volumefloor.domain.VolumeFloorStore

/**
 * Enforces the 70% / pre-lock volume floor across `STREAM_RING`, `STREAM_NOTIFICATION`, and
 * `STREAM_MUSIC` while the device is locked, leaving `STREAM_VOICE_CALL` and `STREAM_ALARM`
 * untouched and skipping enforcement during active calls (`AudioManager.mode != MODE_NORMAL`).
 */
class AndroidVolumeFloorGuard(
    context: Context,
    private val store: VolumeFloorStore,
) {
    private val appContext: Context = context.applicationContext
    private val audioManager: AudioManager? =
        appContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    private val notificationManager: NotificationManager? =
        appContext.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager

    private var cachedSession: LockVolumeSession? = null
    private var lastEnforceUptimeMs: Long = 0L
    private var lastToastUptimeMs: Long = 0L
    private var swallowingVolDown: Boolean = false

    /** True when the audio system is busy with a ringtone or voice/VoIP call. */
    fun isCallOrRingActive(): Boolean {
        val mode = audioManager?.mode ?: AudioManager.MODE_NORMAL
        return mode != AudioManager.MODE_NORMAL
    }

    /** Captures pre-lock volume floors once per lock session without overwriting an active session. */
    fun beginSessionIfNeeded() {
        val am = audioManager
        if (!store.isEnabled() || am == null) return
        val bootCount =
            runCatching {
                Settings.Global.getInt(appContext.contentResolver, Settings.Global.BOOT_COUNT, 0)
            }.getOrDefault(0)
        val existing = cachedSession ?: store.readSession()
        val session =
            VolumeFloorPolicy.ensureSession(existing, bootCount) {
                captureSession(am, bootCount)
            }
        cachedSession = session
        if (existing != session) {
            store.writeSession(session)
        }
    }

    /** Clears the active lock session on unlock. */
    fun endSession() {
        cachedSession = null
        swallowingVolDown = false
        store.writeSession(null)
    }

    /**
     * Intercepts hardware `KEYCODE_VOLUME_DOWN` at 0 ms when protected streams are already
     * at or below their locked floor, cleanly pairing `ACTION_DOWN` and `ACTION_UP`.
     */
    fun handleKeyEvent(
        event: KeyEvent,
        isLocked: Boolean,
    ): Boolean {
        val am = audioManager
        val active =
            event.keyCode == KeyEvent.KEYCODE_VOLUME_DOWN &&
                isLocked &&
                store.isEnabled() &&
                am != null &&
                !isCallOrRingActive()
        return when {
            !active -> {
                if (event.keyCode == KeyEvent.KEYCODE_VOLUME_DOWN) swallowingVolDown = false
                false
            }
            event.action == KeyEvent.ACTION_UP -> {
                val consumed = swallowingVolDown
                swallowingVolDown = false
                consumed
            }
            else -> evaluateVolDownPress(am)
        }
    }

    /**
     * Restores ringer mode (if pre-lock was Normal) and clamps any stream that dropped below its
     * session floor. Rate-limited and read-back guarded to prevent feedback loops.
     */
    fun enforceIfLocked(isLocked: Boolean) {
        val am = audioManager ?: return
        val now = SystemClock.uptimeMillis()
        val blocked =
            !isLocked || !store.isEnabled() || isCallOrRingActive() || now - lastEnforceUptimeMs < ENFORCE_COOLDOWN_MS
        if (blocked) return

        beginSessionIfNeeded()
        val session = cachedSession
        if (session != null && applyEnforcement(am, session)) {
            lastEnforceUptimeMs = now
            if (now - lastToastUptimeMs >= TOAST_COOLDOWN_MS) {
                lastToastUptimeMs = now
                Toast.makeText(appContext, R.string.toast_volume_floor_active, Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun evaluateVolDownPress(am: AudioManager): Boolean {
        beginSessionIfNeeded()
        val session = cachedSession ?: return false
        val ringAtFloor =
            session.ringFloor > 0 && am.getStreamVolume(AudioManager.STREAM_RING) <= session.ringFloor
        val musicAtFloor =
            session.musicFloor > 0 && am.getStreamVolume(AudioManager.STREAM_MUSIC) <= session.musicFloor
        val blocked =
            if (am.isMusicActive) {
                musicAtFloor
            } else {
                ringAtFloor && (session.musicFloor == 0 || musicAtFloor)
            }
        if (blocked) {
            swallowingVolDown = true
            val now = SystemClock.uptimeMillis()
            if (now - lastToastUptimeMs >= TOAST_COOLDOWN_MS) {
                lastToastUptimeMs = now
                Toast.makeText(appContext, R.string.toast_volume_floor_active, Toast.LENGTH_SHORT).show()
            }
        }
        return blocked
    }

    private fun applyEnforcement(
        am: AudioManager,
        session: LockVolumeSession,
    ): Boolean {
        var restored = false
        val mode = am.ringerMode
        if (VolumeFloorPolicy.shouldRestoreNormalRinger(session, mode == AudioManager.RINGER_MODE_NORMAL)) {
            val needsDnd = mode == AudioManager.RINGER_MODE_SILENT
            val hasDnd = notificationManager?.isNotificationPolicyAccessGranted == true
            if (!needsDnd || hasDnd) {
                restored =
                    runCatching {
                        am.ringerMode = AudioManager.RINGER_MODE_NORMAL
                        true
                    }.getOrDefault(false) ||
                    restored
            }
        }
        restored = clampStream(am, AudioManager.STREAM_RING, session.ringFloor) || restored
        restored = clampStream(am, AudioManager.STREAM_NOTIFICATION, session.notificationFloor) || restored
        restored = clampStream(am, AudioManager.STREAM_MUSIC, session.musicFloor) || restored
        return restored
    }

    private fun captureSession(
        am: AudioManager,
        bootCount: Int,
    ): LockVolumeSession {
        val ringMax = am.getStreamMaxVolume(AudioManager.STREAM_RING)
        val notifMax = am.getStreamMaxVolume(AudioManager.STREAM_NOTIFICATION)
        val musicMax = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        val isNormal = am.ringerMode == AudioManager.RINGER_MODE_NORMAL
        val ringFloor =
            if (isNormal) {
                VolumeFloorPolicy.computeFloor(am.getStreamVolume(AudioManager.STREAM_RING), ringMax)
            } else {
                0
            }
        val notifFloor =
            if (isNormal) {
                VolumeFloorPolicy.computeFloor(am.getStreamVolume(AudioManager.STREAM_NOTIFICATION), notifMax)
            } else {
                0
            }
        return LockVolumeSession(
            ringFloor = ringFloor,
            notificationFloor = notifFloor,
            musicFloor = VolumeFloorPolicy.computeFloor(am.getStreamVolume(AudioManager.STREAM_MUSIC), musicMax),
            preLockWasNormal = isNormal,
            bootCount = bootCount,
        )
    }

    private fun clampStream(
        am: AudioManager,
        streamType: Int,
        floor: Int,
    ): Boolean {
        val current = am.getStreamVolume(streamType)
        val target = VolumeFloorPolicy.resolveRestoreTarget(current, floor) ?: return false
        return runCatching {
            am.setStreamVolume(streamType, target, 0)
            am.getStreamVolume(streamType) > current
        }.getOrDefault(false)
    }

    private companion object {
        const val ENFORCE_COOLDOWN_MS = 150L
        const val TOAST_COOLDOWN_MS = 3_500L
    }
}
