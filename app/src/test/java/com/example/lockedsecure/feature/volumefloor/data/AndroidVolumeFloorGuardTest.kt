package com.example.lockedsecure.feature.volumefloor.data

import android.content.Context
import android.media.AudioManager
import android.view.KeyEvent
import androidx.test.core.app.ApplicationProvider
import com.example.lockedsecure.feature.volumefloor.domain.LockVolumeSession
import com.example.lockedsecure.feature.volumefloor.domain.VolumeFloorStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * Behavioral Robolectric tests for [AndroidVolumeFloorGuard] verifying pre-lock 70% floor,
 * lower pre-lock baselines, ringer-mode restoration, incoming-ring enforcement, and call bypass.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30])
class AndroidVolumeFloorGuardTest {
    private lateinit var context: Context
    private lateinit var audioManager: AudioManager
    private lateinit var store: FakeVolumeFloorStore
    private lateinit var guard: AndroidVolumeFloorGuard

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        shadowOf(audioManager).setStreamMaxVolume(15)
        audioManager.mode = AudioManager.MODE_NORMAL
        audioManager.ringerMode = AudioManager.RINGER_MODE_NORMAL
        store = FakeVolumeFloorStore()
        guard = AndroidVolumeFloorGuard(context, store)
    }

    @Test
    fun clampsBelowSeventyPercentAndAllowsRaisingToMaxWhenPreLockAboveSeventy() {
        setAllStreams(15)
        guard.beginSessionIfNeeded()

        // Lowering to 11 (ceil(15 * 0.70)) is allowed
        audioManager.setStreamVolume(AudioManager.STREAM_RING, 11, 0)
        guard.enforceIfLocked(isLocked = true)
        assertEquals(11, audioManager.getStreamVolume(AudioManager.STREAM_RING))

        // Lowering below 70% snaps straight back to 11
        audioManager.setStreamVolume(AudioManager.STREAM_RING, 3, 0)
        audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, 2, 0)
        guard.enforceIfLocked(isLocked = true)
        assertEquals(11, audioManager.getStreamVolume(AudioManager.STREAM_RING))
        assertEquals(11, audioManager.getStreamVolume(AudioManager.STREAM_MUSIC))

        // Raising up to 100% is always allowed
        audioManager.setStreamVolume(AudioManager.STREAM_RING, 15, 0)
        guard.enforceIfLocked(isLocked = true)
        assertEquals(15, audioManager.getStreamVolume(AudioManager.STREAM_RING))
    }

    @Test
    fun usesExactPreLockVolumeAsFloorWhenBelowSeventyPercent() {
        // Pre-lock at 5/15 (~33%, below 70%) -> lower limit becomes 5
        setAllStreams(5)
        guard.beginSessionIfNeeded()

        // Raising to 15 (100%) is allowed while locked
        audioManager.setStreamVolume(AudioManager.STREAM_RING, 15, 0)
        guard.enforceIfLocked(isLocked = true)
        assertEquals(15, audioManager.getStreamVolume(AudioManager.STREAM_RING))

        // Lowering back down to 5 is allowed, but dropping to 4 clamps back to 5
        audioManager.setStreamVolume(AudioManager.STREAM_RING, 4, 0)
        guard.enforceIfLocked(isLocked = true)
        assertEquals(5, audioManager.getStreamVolume(AudioManager.STREAM_RING))
    }

    @Test
    fun restoresNormalRingerFromVibrateAndKeepsEnforcingDuringIncomingRingtone() {
        setAllStreams(15)
        guard.beginSessionIfNeeded()

        // Incoming call ringing (MODE_RINGTONE) must NOT disable the volume floor
        audioManager.mode = AudioManager.MODE_RINGTONE
        audioManager.ringerMode = AudioManager.RINGER_MODE_VIBRATE
        audioManager.setStreamVolume(AudioManager.STREAM_RING, 0, 0)
        guard.enforceIfLocked(isLocked = true)

        assertEquals(AudioManager.RINGER_MODE_NORMAL, audioManager.ringerMode)
        assertEquals(11, audioManager.getStreamVolume(AudioManager.STREAM_RING))
    }

    @Test
    fun bypassesEnforcementDuringActiveVoiceCallAndWhenUnlocked() {
        setAllStreams(15)
        guard.beginSessionIfNeeded()

        audioManager.mode = AudioManager.MODE_IN_CALL
        audioManager.setStreamVolume(AudioManager.STREAM_RING, 2, 0)
        guard.enforceIfLocked(isLocked = true)
        assertEquals(2, audioManager.getStreamVolume(AudioManager.STREAM_RING))

        // Unlocking clears session and allows lowering freely
        audioManager.mode = AudioManager.MODE_NORMAL
        guard.enforceIfLocked(isLocked = false)
        assertEquals(2, audioManager.getStreamVolume(AudioManager.STREAM_RING))
        assertEquals(null, store.readSession())
    }

    @Test
    fun blocksVolumeDownKeyAtFloorAndPairsActionUpCleanly() {
        setAllStreams(11)
        guard.beginSessionIfNeeded()

        val down = KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_VOLUME_DOWN)
        val up = KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_VOLUME_DOWN)
        assertTrue(guard.handleKeyEvent(down, isLocked = true))
        assertTrue(guard.handleKeyEvent(up, isLocked = true))

        // Volume Up is never blocked
        val volUp = KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_VOLUME_UP)
        assertFalse(guard.handleKeyEvent(volUp, isLocked = true))
    }

    @Test
    fun respectsCustomUserConfiguredFloorPercentageEndToEnd() {
        store.writeFloorPercent(50)
        setAllStreams(15)
        guard.beginSessionIfNeeded()

        // ceil(15 * 0.50) = 8
        audioManager.setStreamVolume(AudioManager.STREAM_RING, 3, 0)
        guard.enforceIfLocked(isLocked = true)
        assertEquals(8, audioManager.getStreamVolume(AudioManager.STREAM_RING))
    }

    private fun setAllStreams(level: Int) {
        audioManager.setStreamVolume(AudioManager.STREAM_RING, level, 0)
        audioManager.setStreamVolume(AudioManager.STREAM_NOTIFICATION, level, 0)
        audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, level, 0)
    }

    private class FakeVolumeFloorStore : VolumeFloorStore {
        private var enabled: Boolean = true
        private var floorPercent: Int = 70
        private var session: LockVolumeSession? = null

        override fun isEnabled(): Boolean = enabled

        override fun setEnabled(enabled: Boolean) {
            this.enabled = enabled
        }

        override fun readFloorPercent(): Int = floorPercent

        override fun writeFloorPercent(percent: Int) {
            floorPercent = percent
        }

        override fun readSession(): LockVolumeSession? = session

        override fun writeSession(session: LockVolumeSession?) {
            this.session = session
        }
    }
}
