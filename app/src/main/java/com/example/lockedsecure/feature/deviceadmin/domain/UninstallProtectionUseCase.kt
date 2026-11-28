package com.example.lockedsecure.feature.deviceadmin.domain

/**
 * Enforces Device Owner anti-tamper protections (uninstall blocking and Safe Mode restriction)
 * when the application is enabled as a Device Administrator.
 */
interface UninstallProtectionUseCase {
    /**
     * Activates uninstall blocking and Safe Mode blocking if the app is configured as Device Owner.
     */
    fun activateIfDeviceOwner(): UninstallProtectionResult
}

/**
 * Default implementation of [UninstallProtectionUseCase].
 */
internal class DefaultUninstallProtectionUseCase(
    private val gateway: DevicePolicyGateway,
) : UninstallProtectionUseCase {
    override fun activateIfDeviceOwner(): UninstallProtectionResult {
        if (!gateway.isDeviceOwner()) {
            return UninstallProtectionResult.NotDeviceOwner
        }
        return gateway
            .blockAppUninstall()
            .mapCatching { gateway.blockSafeBoot().getOrThrow() }
            .fold(
                onSuccess = { UninstallProtectionResult.Activated },
                onFailure = { error -> UninstallProtectionResult.Failed(error.message) },
            )
    }
}

/**
 * Factory creating the default [UninstallProtectionUseCase] while keeping implementations internal.
 */
object DeviceAdminFactory {
    /**
     * Creates an [UninstallProtectionUseCase] backed by [gateway].
     */
    fun createUseCase(gateway: DevicePolicyGateway): UninstallProtectionUseCase =
        DefaultUninstallProtectionUseCase(gateway)
}
