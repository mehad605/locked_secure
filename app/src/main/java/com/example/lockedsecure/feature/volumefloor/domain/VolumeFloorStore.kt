package com.example.lockedsecure.feature.volumefloor.domain

/**
 * Persistence contract for the optional lock-screen volume-floor toggle, user-configured floor
 * percentage, and active [LockVolumeSession].
 */
interface VolumeFloorStore {
    /** Returns true when the lock-screen volume floor guard is enabled. */
    fun isEnabled(): Boolean

    /** Persists whether the lock-screen volume floor guard is enabled. */
    fun setEnabled(enabled: Boolean)

    /** Reads the user-configured minimum volume percentage (`10..100`, default `70`). */
    fun readFloorPercent(): Int = VolumeFloorPolicy.DEFAULT_FLOOR_PERCENT

    /** Persists the user-configured minimum volume percentage (`10..100`). */
    fun writeFloorPercent(percent: Int) = Unit

    /** Reads the currently persisted lock-screen volume session, or null when unlocked. */
    fun readSession(): LockVolumeSession?

    /** Persists [session], or clears it when `null`. */
    fun writeSession(session: LockVolumeSession?)
}
