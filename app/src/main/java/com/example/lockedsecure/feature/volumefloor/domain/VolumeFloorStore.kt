package com.example.lockedsecure.feature.volumefloor.domain

/**
 * Persistence boundary for the lock-screen volume-floor toggle and active [LockVolumeSession].
 *
 * Platform implementations must use Direct-Boot-safe storage so enforcement survives process
 * restarts while locked and starts cleanly after a reboot before first unlock.
 */
interface VolumeFloorStore {
    /** Returns true if the 70% / pre-lock volume floor is enabled. */
    fun isEnabled(): Boolean

    /** Enables or disables lock-screen volume-floor protection. */
    fun setEnabled(enabled: Boolean)

    /** Reads the active [LockVolumeSession], or null when unlocked. */
    fun readSession(): LockVolumeSession?

    /** Persists [session], or clears the active session when null. */
    fun writeSession(session: LockVolumeSession?)
}
