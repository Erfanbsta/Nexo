package com.nexo.nativeapp.nativeengine

import java.io.File
import java.util.UUID

/** A started forwarder whose process resource is already registered in the session. */
internal data class NativeTun2SocksForwarder(
    val socketPath: File,
    val process: NativeRuntimeProcessResource,
)

/**
 * Starts the pinned tun2socks binary with the exact private socket/config arguments.
 * The service performs the descriptor handoff only after this child is session-owned.
 */
internal class NativeTun2SocksRuntimeLauncher(
    private val processSupervisor: NativeRuntimeChildProcess,
    private val privateDirectory: File,
) {
    private val root = privateDirectory.canonicalFile

    init {
        require(root.isDirectory) { "Private Native runtime directory is unavailable." }
    }

    fun startOwned(
        configResource: NativeRuntimeConfigFileResource,
        xrayProcess: NativeRuntimeProcessResource,
        sessionResources: NativeVpnSessionResourceGroup,
    ): NativeTun2SocksForwarder {
        check(sessionResources.isAccepting &&
            sessionResources.owns(configResource) &&
            sessionResources.owns(xrayProcess) &&
            xrayProcess.isAlive
        ) {
            "tun2socks requires an active session-owned Xray process and config."
        }
        val config = configResource.fileForLaunch().canonicalFile
        check(config.parentFile == root && config.name == NativeRuntimeConfigFile.TUN2SOCKS_CONFIG_FILE_NAME) {
            "tun2socks config must be the owned private session YAML."
        }
        val socketPath = File(root, SOCKET_PREFIX + UUID.randomUUID()).canonicalFile
        check(socketPath.parentFile == root && !socketPath.exists()) {
            "Could not reserve a private tun2socks FD socket path."
        }
        val child = processSupervisor.startOwned(
            executableName = TUN2SOCKS_EXECUTABLE,
            arguments = listOf("-sock-path", socketPath.absolutePath, "-config", config.absolutePath),
        )
        if (!sessionResources.add(child)) {
            error("Native VPN session stopped before tun2socks ownership was accepted.")
        }
        return NativeTun2SocksForwarder(socketPath, child)
    }

    companion object {
        private const val TUN2SOCKS_EXECUTABLE = "libtun2socks.so"
        private const val SOCKET_PREFIX = "nexo-tun-fd-"
    }
}
