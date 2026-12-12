package com.example.lockedsecure.feature.volumefloor.data

import android.app.NotificationManager
import android.content.Context
import android.media.AudioManager
import android.provider.Settings
import com.example.lockedsecure.feature.volumefloor.domain.LockVolumeSession
import com.example.lockedsecure.feature.volumefloor.domain.VolumeFloorPolicy

/**
 * Internal Android `AudioManager` stream clamping and session-capture helper for
 * [AndroidVolumeFloorGuard].
 */
internal object AudioStreamEnforcer {
    enum class Outcome {
        NONE,
        RESTORED,
        FAILED,
    }

    fun shouldBlockVolDown(
        musicActive: Boolean,
        preferredKeyStream: Int?,
        session: LockVolumeSession,
        ringNow: Int,
        musicNow: Int,
    ): Boolean {
        val ringAtFloor = session.ringFloor > 0 && ringNow <= session.ringFloor
        val musicAtFloor = session.musicFloor > 0 && musicNow <= session.musicFloor
        val targetStream =
            when {
                musicActive -> AudioManager.STREAM_MUSIC
                preferredKeyStream != null -> preferredKeyStream
                else -> null
            }
        return when (targetStream) {
            AudioManager.STREAM_MUSIC -> musicAtFloor
            AudioManager.STREAM_RING -> ringAtFloor
            else -> allActiveFloorsReached(session, ringAtFloor, musicAtFloor)
        }
    }

    fun enforceAllStreams(
        am: AudioManager,
        notificationManager: NotificationManager?,
        session: LockVolumeSession,
        currentPreferredStream: Int?,
    ): Pair<Outcome, Int?> {
        val ringerOutcome = restoreNormalRingerIfNeeded(am, notificationManager, session)
        val ringOutcome = clampStreamVolume(am, AudioManager.STREAM_RING, session.ringFloor)
        val notifOutcome = clampStreamVolume(am, AudioManager.STREAM_NOTIFICATION, session.notificationFloor)
        val musicOutcome = clampStreamVolume(am, AudioManager.STREAM_MUSIC, session.musicFloor)
        val nextPreferred = resolvePreferredStream(currentPreferredStream, ringOutcome, musicOutcome)
        val outcomes = listOf(ringerOutcome, ringOutcome, notifOutcome, musicOutcome)
        val overall =
            when {
                outcomes.any { it == Outcome.RESTORED } -> Outcome.RESTORED
                outcomes.any { it == Outcome.FAILED } -> Outcome.FAILED
                else -> Outcome.NONE
            }
        return overall to nextPreferred
    }

    fun readBootCount(context: Context): Int =
        runCatching {
            Settings.Global.getInt(context.contentResolver, Settings.Global.BOOT_COUNT, 0)
        }.getOrDefault(0)

    fun captureVolumeSession(
        am: AudioManager,
        bootCount: Int,
        floorPercent: Int = VolumeFloorPolicy.DEFAULT_FLOOR_PERCENT,
    ): LockVolumeSession {
        val ringMax = am.getStreamMaxVolume(AudioManager.STREAM_RING)
        val notifMax = am.getStreamMaxVolume(AudioManager.STREAM_NOTIFICATION)
        val musicMax = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        val isNormal = am.ringerMode == AudioManager.RINGER_MODE_NORMAL
        val ringFloor =
            if (isNormal) {
                VolumeFloorPolicy.computeFloor(am.getStreamVolume(AudioManager.STREAM_RING), ringMax, floorPercent)
            } else {
                0
            }
        val notifFloor =
            if (isNormal) {
                VolumeFloorPolicy.computeFloor(
                    am.getStreamVolume(AudioManager.STREAM_NOTIFICATION),
                    notifMax,
                    floorPercent,
                )
            } else {
                0
            }
        return LockVolumeSession(
            ringFloor = ringFloor,
            notificationFloor = notifFloor,
            musicFloor =
                VolumeFloorPolicy.computeFloor(am.getStreamVolume(AudioManager.STREAM_MUSIC), musicMax, floorPercent),
            preLockWasNormal = isNormal,
            bootCount = bootCount,
        )
    }

    private fun allActiveFloorsReached(
        session: LockVolumeSession,
        ringAtFloor: Boolean,
        musicAtFloor: Boolean,
    ): Boolean {
        val hasAnyFloor = session.ringFloor > 0 || session.musicFloor > 0
        val ringSatisfied = session.ringFloor == 0 || ringAtFloor
        val musicSatisfied = session.musicFloor == 0 || musicAtFloor
        return hasAnyFloor && ringSatisfied && musicSatisfied
    }

    private fun resolvePreferredStream(
        current: Int?,
        ringOutcome: Outcome,
        musicOutcome: Outcome,
    ): Int? =
        when {
            ringOutcome == Outcome.RESTORED -> AudioManager.STREAM_RING
            musicOutcome == Outcome.RESTORED -> AudioManager.STREAM_MUSIC
            else -> current
        }

    private fun restoreNormalRingerIfNeeded(
        am: AudioManager,
        notificationManager: NotificationManager?,
        session: LockVolumeSession,
    ): Outcome {
        val mode = am.ringerMode
        val shouldRestore =
            VolumeFloorPolicy.shouldRestoreNormalRinger(session, mode == AudioManager.RINGER_MODE_NORMAL)
        val allowedByDnd =
            mode != AudioManager.RINGER_MODE_SILENT ||
                notificationManager?.isNotificationPolicyAccessGranted == true
        if (!shouldRestore || !allowedByDnd) return Outcome.NONE
        val succeeded =
            runCatching {
                am.ringerMode = AudioManager.RINGER_MODE_NORMAL
                am.ringerMode == AudioManager.RINGER_MODE_NORMAL
            }.getOrDefault(false)
        return if (succeeded) Outcome.RESTORED else Outcome.FAILED
    }

    private fun clampStreamVolume(
        am: AudioManager,
        streamType: Int,
        floor: Int,
    ): Outcome {
        val current = am.getStreamVolume(streamType)
        val target = VolumeFloorPolicy.resolveRestoreTarget(current, floor) ?: return Outcome.NONE
        val succeeded =
            runCatching {
                am.setStreamVolume(streamType, target, 0)
                am.getStreamVolume(streamType) > current
            }.getOrDefault(false)
        return if (succeeded) Outcome.RESTORED else Outcome.FAILED
    }
}
