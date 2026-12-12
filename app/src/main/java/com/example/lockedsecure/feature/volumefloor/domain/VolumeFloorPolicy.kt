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
 * Pure Kotlin volume-floor policy enforcing the configurable lock-screen rule:
 *
 * - If pre-lock volume is >= [floorPercent]%, the lower limit while locked is
 *   `ceil(max * floorPercent / 100)`.
 * - If pre-lock volume is < [floorPercent]%, the lower limit becomes that exact pre-lock level.
 * - Volume may always be increased up to 100%, never lowered below the session floor.
 */
object VolumeFloorPolicy {
    const val DEFAULT_FLOOR_PERCENT = 70
    const val MIN_FLOOR_PERCENT = 10
    const val MAX_FLOOR_PERCENT = 100
    const val STEP_PERCENT = 5

    private const val PERCENT_SCALE = 100
    private const val CEIL_OFFSET = 99

    /** Clamps a user-configured floor percentage into the supported `10..100` range. */
    fun sanitizePercent(percent: Int): Int = percent.coerceIn(MIN_FLOOR_PERCENT, MAX_FLOOR_PERCENT)

    /**
     * Computes the integer volume-step floor for a stream with [preLockVolume], [maxVolume], and
     * user-selected [floorPercent] (defaults to [DEFAULT_FLOOR_PERCENT]).
     */
    fun computeFloor(
        preLockVolume: Int,
        maxVolume: Int,
        floorPercent: Int = DEFAULT_FLOOR_PERCENT,
    ): Int {
        if (maxVolume <= 0 || preLockVolume <= 0) return 0
        val safePercent = sanitizePercent(floorPercent)
        val thresholdStep = (maxVolume * safePercent + CEIL_OFFSET) / PERCENT_SCALE
        return minOf(preLockVolume, thresholdStep).coerceIn(0, maxVolume)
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
