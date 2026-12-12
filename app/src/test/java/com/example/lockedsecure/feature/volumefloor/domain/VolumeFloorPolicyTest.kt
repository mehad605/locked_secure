package com.example.lockedsecure.feature.volumefloor.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pure JVM unit tests for [VolumeFloorPolicy] locking the exact 70% / pre-lock floor rule.
 */
class VolumeFloorPolicyTest {
    @Test
    fun capsFloorAtSeventyPercentWhenPreLockIsAtOrAboveSeventyPercent() {
        assertEquals(70, VolumeFloorPolicy.computeFloor(preLockVolume = 100, maxVolume = 100))
        assertEquals(70, VolumeFloorPolicy.computeFloor(preLockVolume = 85, maxVolume = 100))
        assertEquals(70, VolumeFloorPolicy.computeFloor(preLockVolume = 70, maxVolume = 100))

        // Typical Android 15-step stream: ceil(15 * 0.70) = 11
        assertEquals(11, VolumeFloorPolicy.computeFloor(preLockVolume = 15, maxVolume = 15))
        assertEquals(11, VolumeFloorPolicy.computeFloor(preLockVolume = 12, maxVolume = 15))
        assertEquals(11, VolumeFloorPolicy.computeFloor(preLockVolume = 11, maxVolume = 15))

        // Typical Android 7-step ring stream: ceil(7 * 0.70) = 5
        assertEquals(5, VolumeFloorPolicy.computeFloor(preLockVolume = 7, maxVolume = 7))
        assertEquals(5, VolumeFloorPolicy.computeFloor(preLockVolume = 5, maxVolume = 7))
    }

    @Test
    fun preservesExactPreLockVolumeAsFloorWhenBelowSeventyPercent() {
        assertEquals(65, VolumeFloorPolicy.computeFloor(preLockVolume = 65, maxVolume = 100))
        assertEquals(30, VolumeFloorPolicy.computeFloor(preLockVolume = 30, maxVolume = 100))
        assertEquals(10, VolumeFloorPolicy.computeFloor(preLockVolume = 10, maxVolume = 15))
        assertEquals(4, VolumeFloorPolicy.computeFloor(preLockVolume = 4, maxVolume = 7))
        assertEquals(0, VolumeFloorPolicy.computeFloor(preLockVolume = 0, maxVolume = 15))
        assertEquals(0, VolumeFloorPolicy.computeFloor(preLockVolume = 5, maxVolume = 0))
    }

    @Test
    fun supportsCustomUserConfiguredFloorPercentagesAndSanitizesBounds() {
        assertEquals(10, VolumeFloorPolicy.sanitizePercent(0))
        assertEquals(100, VolumeFloorPolicy.sanitizePercent(150))

        // Custom 50% floor on 15-step stream: ceil(15 * 0.50) = 8
        assertEquals(8, VolumeFloorPolicy.computeFloor(preLockVolume = 15, maxVolume = 15, floorPercent = 50))
        assertEquals(5, VolumeFloorPolicy.computeFloor(preLockVolume = 5, maxVolume = 15, floorPercent = 50))

        // Custom 90% floor on 100-step scale
        assertEquals(90, VolumeFloorPolicy.computeFloor(preLockVolume = 100, maxVolume = 100, floorPercent = 90))
        assertEquals(75, VolumeFloorPolicy.computeFloor(preLockVolume = 75, maxVolume = 100, floorPercent = 90))
    }

    @Test
    fun allowsIncreasingVolumeUpToMaxAndRestoresOnlyWhenBelowFloor() {
        assertNull(VolumeFloorPolicy.resolveRestoreTarget(currentVolume = 100, floor = 70))
        assertNull(VolumeFloorPolicy.resolveRestoreTarget(currentVolume = 70, floor = 70))
        assertEquals(70, VolumeFloorPolicy.resolveRestoreTarget(currentVolume = 69, floor = 70))
        assertEquals(30, VolumeFloorPolicy.resolveRestoreTarget(currentVolume = 15, floor = 30))
        assertNull(VolumeFloorPolicy.resolveRestoreTarget(currentVolume = 0, floor = 0))
    }

    @Test
    fun restoresNormalRingerOnlyWhenPreLockWasNormalWithPositiveFloor() {
        val normalSession =
            LockVolumeSession(
                ringFloor = 5,
                notificationFloor = 5,
                musicFloor = 11,
                preLockWasNormal = true,
                bootCount = 1,
            )
        assertTrue(VolumeFloorPolicy.shouldRestoreNormalRinger(normalSession, currentIsNormal = false))
        assertFalse(VolumeFloorPolicy.shouldRestoreNormalRinger(normalSession, currentIsNormal = true))

        val silentPreLock = normalSession.copy(ringFloor = 0, preLockWasNormal = false)
        assertFalse(VolumeFloorPolicy.shouldRestoreNormalRinger(silentPreLock, currentIsNormal = false))
    }

    @Test
    fun ensuresActiveSessionIsNeverOverwrittenUntilBootCountChanges() {
        val original =
            LockVolumeSession(
                ringFloor = 5,
                notificationFloor = 5,
                musicFloor = 11,
                preLockWasNormal = true,
                bootCount = 42,
            )
        var captures = 0

        val preserved =
            VolumeFloorPolicy.ensureSession(existing = original, currentBootCount = 42) {
                captures++
                original.copy(ringFloor = 1)
            }
        assertEquals(original, preserved)
        assertEquals(0, captures)

        val afterReboot =
            VolumeFloorPolicy.ensureSession(existing = original, currentBootCount = 43) {
                captures++
                original.copy(ringFloor = 4, bootCount = 43)
            }
        assertEquals(4, afterReboot.ringFloor)
        assertEquals(43, afterReboot.bootCount)
        assertEquals(1, captures)
    }
}
