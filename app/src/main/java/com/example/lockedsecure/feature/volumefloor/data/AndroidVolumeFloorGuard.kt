package com.example.lockedsecure.feature.volumefloor.data

import android.app.NotificationManager
import android.content.Context
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.KeyEvent
import android.widget.Toast
import com.example.lockedsecure.R
import com.example.lockedsecure.feature.volumefloor.domain.LockVolumeSession
import com.example.lockedsecure.feature.volumefloor.domain.VolumeFloorPolicy
import com.example.lockedsecure.feature.volumefloor.domain.VolumeFloorStore

/**
 * Enforces the 70% / pre-lock volume floor across `STREAM_RING`, `STREAM_NOTIFICATION`, and
 * `STREAM_MUSIC` while the device is locked, leaving `STREAM_VOICE_CALL` and `STREAM_ALARM`
 * untouched and bypassing enforcement only during active voice/VoIP calls.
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
    private val mainHandler = Handler(Looper.getMainLooper())

    private var cachedSession: LockVolumeSession? = null
    private var preferredKeyStream: Int? = null
    private var lastFailedEnforceMs: Long = -FAILED_RETRY_BACKOFF_MS
    private var lastToastUptimeMs: Long = -TOAST_COOLDOWN_MS
    private var swallowingVolDown: Boolean = false
    private var applyingEnforcement: Boolean = false

    /** True only during an active voice/VoIP call — NOT while ringing (`MODE_RINGTONE`). */
    fun isInActiveCall(): Boolean {
        val mode = audioManager?.mode ?: AudioManager.MODE_NORMAL
        return mode == AudioManager.MODE_IN_CALL || mode == AudioManager.MODE_IN_COMMUNICATION
    }

    /** Captures pre-lock volume floors once per lock session without overwriting an active session. */
    fun beginSessionIfNeeded() {
        val am = audioManager
        if (!store.isEnabled() || am == null) return
        val bootCount = AudioStreamEnforcer.readBootCount(appContext)
        val existing = cachedSession ?: store.readSession()
        val session =
            VolumeFloorPolicy.ensureSession(existing, bootCount) {
                AudioStreamEnforcer.captureVolumeSession(am, bootCount, store.readFloorPercent())
            }
        cachedSession = session
        if (existing != session) {
            store.writeSession(session)
        }
    }

    /** Clears the active lock session on unlock (fast no-op when already cleared). */
    fun endSession() {
        val hasCached = cachedSession != null || swallowingVolDown || preferredKeyStream != null
        cachedSession = null
        preferredKeyStream = null
        swallowingVolDown = false
        if (hasCached || store.readSession() != null) {
            store.writeSession(null)
        }
    }

    /**
     * Intercepts hardware `KEYCODE_VOLUME_DOWN` at 0 ms when the controlled stream is at or below
     * its locked floor, pairing `ACTION_DOWN` and `ACTION_UP` and scheduling post-key verification
     * when a stream is stepping down toward its floor.
     */
    fun handleKeyEvent(
        event: KeyEvent,
        isLocked: Boolean,
        isStillLocked: () -> Boolean = { isLocked },
    ): Boolean {
        val am = audioManager
        val active =
            event.keyCode == KeyEvent.KEYCODE_VOLUME_DOWN &&
                isLocked &&
                store.isEnabled() &&
                am != null &&
                !isInActiveCall()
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
            else -> evaluateVolDownPress(am, isStillLocked)
        }
    }

    /**
     * Restores ringer mode (if pre-lock was Normal) and clamps any protected stream that dropped
     * below its session floor. Idempotent when streams are already at or above floor.
     */
    fun enforceIfLocked(isLocked: Boolean) {
        if (!isLocked) {
            endSession()
            return
        }
        val am = audioManager
        val now = SystemClock.uptimeMillis()
        val canEnforce =
            am != null &&
                store.isEnabled() &&
                !isInActiveCall() &&
                !applyingEnforcement &&
                now - lastFailedEnforceMs >= FAILED_RETRY_BACKOFF_MS
        if (!canEnforce) return

        beginSessionIfNeeded()
        val session = cachedSession
        if (session != null) {
            runEnforcement(am, session, now)
        }
    }

    private fun runEnforcement(
        am: AudioManager,
        session: LockVolumeSession,
        now: Long,
    ) {
        applyingEnforcement = true
        val (outcome, detectedStream) =
            try {
                AudioStreamEnforcer.enforceAllStreams(am, notificationManager, session, preferredKeyStream)
            } finally {
                applyingEnforcement = false
            }
        preferredKeyStream = detectedStream
        when (outcome) {
            AudioStreamEnforcer.Outcome.RESTORED -> showFloorToast()
            AudioStreamEnforcer.Outcome.FAILED -> lastFailedEnforceMs = now
            AudioStreamEnforcer.Outcome.NONE -> Unit
        }
    }

    private fun evaluateVolDownPress(
        am: AudioManager,
        isStillLocked: () -> Boolean,
    ): Boolean {
        beginSessionIfNeeded()
        val session = cachedSession ?: return false
        val ringNow = am.getStreamVolume(AudioManager.STREAM_RING)
        val musicNow = am.getStreamVolume(AudioManager.STREAM_MUSIC)
        val blocked =
            AudioStreamEnforcer.shouldBlockVolDown(
                musicActive = am.isMusicActive,
                preferredKeyStream = preferredKeyStream,
                session = session,
                ringNow = ringNow,
                musicNow = musicNow,
            )
        if (blocked) {
            swallowingVolDown = true
            showFloorToast()
        } else {
            schedulePostKeyCheck(am, ringNow, musicNow, isStillLocked)
        }
        return blocked
    }

    private fun schedulePostKeyCheck(
        am: AudioManager,
        ringBefore: Int,
        musicBefore: Int,
        isStillLocked: () -> Boolean,
    ) {
        val verify =
            Runnable {
                if (!isStillLocked()) return@Runnable
                val ringAfter = am.getStreamVolume(AudioManager.STREAM_RING)
                val musicAfter = am.getStreamVolume(AudioManager.STREAM_MUSIC)
                if (ringAfter < ringBefore) {
                    preferredKeyStream = AudioManager.STREAM_RING
                } else if (musicAfter < musicBefore) {
                    preferredKeyStream = AudioManager.STREAM_MUSIC
                }
                enforceIfLocked(true)
            }
        mainHandler.postDelayed(verify, POST_KEY_CHECK_FAST_MS)
        mainHandler.postDelayed(verify, POST_KEY_CHECK_SETTLE_MS)
    }

    private fun showFloorToast() {
        val now = SystemClock.uptimeMillis()
        if (now - lastToastUptimeMs >= TOAST_COOLDOWN_MS) {
            lastToastUptimeMs = now
            Toast.makeText(appContext, R.string.toast_volume_floor_active, Toast.LENGTH_SHORT).show()
        }
    }

    private companion object {
        const val FAILED_RETRY_BACKOFF_MS = 300L
        const val POST_KEY_CHECK_FAST_MS = 60L
        const val POST_KEY_CHECK_SETTLE_MS = 200L
        const val TOAST_COOLDOWN_MS = 3_500L
    }
}
