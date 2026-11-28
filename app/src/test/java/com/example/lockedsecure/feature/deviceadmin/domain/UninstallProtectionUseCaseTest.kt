package com.example.lockedsecure.feature.deviceadmin.domain

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Pure JVM unit tests for [UninstallProtectionUseCase] covering all result states.
 */
class UninstallProtectionUseCaseTest {
    @Test
    fun returnsNotDeviceOwnerWithoutCallingBlockUninstall() {
        var blockCalls = 0
        val useCase =
            DeviceAdminFactory.createUseCase(
                object : DevicePolicyGateway {
                    override fun isDeviceOwner(): Boolean = false

                    override fun blockAppUninstall(): Result<Unit> {
                        blockCalls++
                        return Result.success(Unit)
                    }
                },
            )

        assertEquals(UninstallProtectionResult.NotDeviceOwner, useCase.activateIfDeviceOwner())
        assertEquals(0, blockCalls)
    }

    @Test
    fun returnsActivatedWhenDeviceOwnerSucceeds() {
        val useCase =
            DeviceAdminFactory.createUseCase(
                object : DevicePolicyGateway {
                    override fun isDeviceOwner(): Boolean = true

                    override fun blockAppUninstall(): Result<Unit> = Result.success(Unit)
                },
            )

        assertEquals(UninstallProtectionResult.Activated, useCase.activateIfDeviceOwner())
    }

    @Test
    fun returnsFailedWithReasonWhenPlatformThrows() {
        val useCase =
            DeviceAdminFactory.createUseCase(
                object : DevicePolicyGateway {
                    override fun isDeviceOwner(): Boolean = true

                    override fun blockAppUninstall(): Result<Unit> = Result.failure(SecurityException("not authorized"))
                },
            )

        assertEquals(
            UninstallProtectionResult.Failed("not authorized"),
            useCase.activateIfDeviceOwner(),
        )
    }

    @Test
    fun blocksSafeBootWhenDeviceOwnerAndPropagatesFailure() {
        var safeBootBlocked = false
        val okUseCase =
            DeviceAdminFactory.createUseCase(
                object : DevicePolicyGateway {
                    override fun isDeviceOwner(): Boolean = true

                    override fun blockAppUninstall(): Result<Unit> = Result.success(Unit)

                    override fun blockSafeBoot(): Result<Unit> {
                        safeBootBlocked = true
                        return Result.success(Unit)
                    }
                },
            )
        assertEquals(UninstallProtectionResult.Activated, okUseCase.activateIfDeviceOwner())
        assertEquals(true, safeBootBlocked)

        val failUseCase =
            DeviceAdminFactory.createUseCase(
                object : DevicePolicyGateway {
                    override fun isDeviceOwner(): Boolean = true

                    override fun blockAppUninstall(): Result<Unit> = Result.success(Unit)

                    override fun blockSafeBoot(): Result<Unit> =
                        Result.failure(SecurityException("safe boot restriction denied"))
                },
            )
        assertEquals(
            UninstallProtectionResult.Failed("safe boot restriction denied"),
            failUseCase.activateIfDeviceOwner(),
        )
    }
}
