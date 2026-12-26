package com.nexo.nativeapp.nativeengine

import java.io.File

/**
 * Starts the pinned Xray runtime only after its private config and protected broker
 * are owned by the same live session. The positive H handshake is mandatory before
 * this method returns; process liveness alone is never treated as readiness.
 *
 * Call off the main thread. The caller must still establish TUN, start tun2socks,
 * transfer the TUN FD and prove an authenticated packet path before CONNECTED.
 */
internal class NativeXrayRuntimeLauncher(
    private val processSupervisor: NativeRuntimeChildProcess,
    private val assetInstaller: NativeXrayAssetInstaller,
    private val configValidator: NativeXrayConfigValidator,
) {
    fun startOwned(
        configResource: NativeRuntimeConfigFileResource,
        protectedResources: NativeProtectedRuntimeResources,
        sessionResources: NativeVpnSessionResourceGroup,
        handshakeTimeoutMillis: Long = DEFAULT_HANDSHAKE_TIMEOUT_MILLIS,
    ): NativeRuntimeProcessResource {
        require(handshakeTimeoutMillis in 1..MAX_HANDSHAKE_TIMEOUT_MILLIS)
        check(sessionResources.isAccepting &&
            sessionResources.owns(configResource) &&
            sessionResources.owns(protectedResources)
        ) {
            "Xray config and protected broker must belong to the active Native VPN session."
        }

        // Config validation also probes the pinned Xray version and both packaged
        // executables. Reuse that result rather than launching a duplicate version
        // subprocess immediately before the same config-test operation.
        val configFile = configResource.fileForLaunch().canonicalFile
        val validation = configValidator.validate(configFile.readText(Charsets.UTF_8))
        check(validation == NativeXrayConfigValidator.ValidationResult.Valid) {
            "Xray rejected the private Native session config before launch."
        }
        val runtimeEnvironment = mutableMapOf<String, String>()
        assetInstaller.configureEnvironment(runtimeEnvironment)
        // Compatibility key required by the pinned native AAR protection overlay. The
        // producer-branded name does not imply a Flutter runtime dependency.
        runtimeEnvironment[NativeRuntimeChildProcess.PROTECT_SOCKET_ENVIRONMENT_KEY] = protectedResources.socketName

        val child = processSupervisor.startOwned(
            executableName = XRAY_EXECUTABLE,
            arguments = listOf("run", "-config", configFile.absolutePath),
            environmentOverrides = runtimeEnvironment,
        )
        if (!sessionResources.add(child)) {
            error("Native VPN session stopped before Xray process ownership was accepted.")
        }

        try {
            check(child.isAlive) { "Xray exited before its protection handshake." }
            check(protectedResources.awaitProtectionHandshake(handshakeTimeoutMillis)) {
                "Xray did not complete the protected-socket H handshake."
            }
            check(child.isAlive) { "Xray exited immediately after its protection handshake." }
            return child
        } catch (failure: Throwable) {
            runCatching { child.close() }.onFailure(failure::addSuppressed)
            throw failure
        }
    }

    companion object {
        private const val XRAY_EXECUTABLE = "libxray.so"
        private const val DEFAULT_HANDSHAKE_TIMEOUT_MILLIS = 3_000L
        private const val MAX_HANDSHAKE_TIMEOUT_MILLIS = 3_000L
    }
}
