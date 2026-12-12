package com.example.lockedsecure.feature.powerblocker.domain

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pure JVM unit tests for [BootStartupPolicy].
 */
class BootStartupPolicyTest {
    @Test
    fun staysActiveImmediatelyAfterRebootWhenStartOnBootIsEnabled() {
        assertTrue(
            BootStartupPolicy.isActiveForBoot(
                startOnBootEnabled = true,
                currentBootCount = 12,
                authorizedBootCount = -1,
            ),
        )
        assertTrue(
            BootStartupPolicy.isActiveForBoot(
                startOnBootEnabled = true,
                currentBootCount = 12,
                authorizedBootCount = 11,
            ),
        )
    }

    @Test
    fun staysPausedAfterRebootUntilUserOpensAppWhenStartOnBootIsDisabled() {
        assertFalse(
            BootStartupPolicy.isActiveForBoot(
                startOnBootEnabled = false,
                currentBootCount = 12,
                authorizedBootCount = 11,
            ),
        )
        assertTrue(
            BootStartupPolicy.isActiveForBoot(
                startOnBootEnabled = false,
                currentBootCount = 12,
                authorizedBootCount = 12,
            ),
        )
    }
}
