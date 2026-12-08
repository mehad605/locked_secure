package com.example.lockedsecure.feature.volumefloor.domain

/**
 * Immutable snapshot of per-stream volume floors captured once when a lock session begins.
 *
 * Persisted with [bootCount] so repeated screen-off events while already locked never overwrite
 * the original pre-lock floor, while a device reboot invalidates stale sessions cleanly.
 */
data class LockVolumeSession(
    val ringFloor: Int,
    val notificationFloor: Int,
    val musicFloor: Int,
    val preLockWasNormal: Boolean,
    val bootCount: Int,
)

/**
 * Pure Kotlin volume-floor policy enforcing the lock-screen rule:
 *
 * - If pre-lock volume is >= 70%, the lower limit while locked is 70% (`ceil(max * 0.70)`).
 * - If pre-lock volume is < 70%, the lower limit becomes that exact pre-lock level.
 * - Volume may always be increased up to 100%, never lowered below the session floor.
 */
object VolumeFloorPolicy {
    private const val FLOOR_PERCENT = 70
    private const val PERCENT_SCALE = 100
    private const val CEIL_OFFSET = 99

    /**
     * Computes the integer volume-step floor for a stream with [preLockVolume] and [maxVolume].
     */
    fun computeFloor(
        preLockVolume: Int,
        maxVolume: Int,
    ): Int {
        if (maxVolume <= 0 || preLockVolume <= 0) return 0
        val seventyPercentStep = (maxVolume * FLOOR_PERCENT + CEIL_OFFSET) / PERCENT_SCALE
        return minOf(preLockVolume, seventyPercentStep).coerceIn(0, maxVolume)
    }

    /**
     * Returns [floor] if [currentVolume] dropped below the locked floor and must be restored,
     * or `null` if [currentVolume] is allowed (including any increase up to 100%).
     */
    fun resolveRestoreTarget(
        currentVolume: Int,
        floor: Int,
    ): Int? = if (floor > 0 && currentVolume < floor) floor else null

    /**
     * Returns true when ringer mode left Normal (e.g. Vibrate or Silent) despite a non-zero
     * Normal pre-lock ring session.
     */
    fun shouldRestoreNormalRinger(
        session: LockVolumeSession,
        currentIsNormal: Boolean,
    ): Boolean = session.preLockWasNormal && session.ringFloor > 0 && !currentIsNormal

    /**
     * Starts a new [LockVolumeSession] only if [existing] is null or from an earlier boot.
     * Preserves an active session across multiple screen-off/screen-on cycles while still locked.
     */
    fun ensureSession(
        existing: LockVolumeSession?,
        currentBootCount: Int,
        capture: () -> LockVolumeSession,
    ): LockVolumeSession =
        if (existing != null && existing.bootCount == currentBootCount) {
            existing
        } else {
            capture()
        }
}
