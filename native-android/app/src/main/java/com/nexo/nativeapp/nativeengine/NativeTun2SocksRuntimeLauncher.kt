package com.nexo.nativeapp.nativeengine

import java.io.File
import java.util.UUID

/**
 * Owns the tun2socks child and its filesystem control socket path. The socket is
 * removed only after the child has stopped, so a live worker never loses its
 * startup/FD-receive endpoint during cleanup.
 */
internal class NativeTun2SocksForwarderResource(
    val socketPath: File,
    val process: NativeRuntimeProcessResource,
) : java.io.Closeable {
    private val closeOnce = NativeCloseOnce()

    val isAlive: Boolean
        get() = !closeOnce.isClosed && process.isAlive

    override fun close() {
        closeOnce.close {
            // Always attempt to unlink the private control socket, even when stopping
            // the child fails. Preserve both failures so cleanup diagnostics do not
            // hide a leaked endpoint behind the process-stop exception.
            var cleanupFailure: Throwable? = null
            try {
                process.close()
            } catch (failure: Throwable) {
                cleanupFailure = failure
            }
            try {
                if (socketPath.exists()) {
                    check(socketPath.delete()) {
                        "Could not remove the private tun2socks FD socket."
                    }
                }
            } catch (failure: Throwable) {
                val previous = cleanupFailure
                if (previous == null) cleanupFailure = failure
                else previous.addSuppressed(failure)
            }
            cleanupFailure?.let { throw it }
        }
    }
}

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
    ): NativeTun2SocksForwarderResource {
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
        val forwarder = NativeTun2SocksForwarderResource(socketPath, child)
        if (!sessionResources.add(forwarder)) {
            error("Native VPN session stopped before tun2socks ownership was accepted.")
        }
        return forwarder
    }

    companion object {
        private const val TUN2SOCKS_EXECUTABLE = "libtun2socks.so"
        private const val SOCKET_PREFIX = "nexo-tun-fd-"
    }
}
