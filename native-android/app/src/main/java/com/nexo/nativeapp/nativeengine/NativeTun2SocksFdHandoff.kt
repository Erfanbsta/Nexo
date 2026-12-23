package com.nexo.nativeapp.nativeengine

import android.net.LocalSocket
import android.net.LocalSocketAddress
import java.io.File
import java.io.FileDescriptor

/**
 * Transfers the service-owned Android TUN descriptor to the pinned tun2socks
 * executable using its filesystem Unix-socket SCM_RIGHTS contract.
 *
 * The native receiver expects one descriptor attached to command byte 32.
 * This write has no acknowledgement; callers must still prove the authenticated
 * packet path before reporting the VPN connected. The caller retains ownership of
 * [descriptor] for the entire session.
 */
internal class NativeTun2SocksFdHandoff(
    privateDir: File,
    socketPath: File,
    private val connectTimeoutMillis: Int = DEFAULT_CONNECT_TIMEOUT_MILLIS,
    private val maxAttempts: Int = DEFAULT_MAX_ATTEMPTS,
    private val retryDelayMillis: Long = DEFAULT_RETRY_DELAY_MILLIS,
    private val socketNamespace: LocalSocketAddress.Namespace = LocalSocketAddress.Namespace.FILESYSTEM,
    private val pause: (Long) -> Unit = { Thread.sleep(it) },
) {
    private val root = privateDir.canonicalFile
    private val path = socketPath.canonicalFile

    init {
        require(root.isDirectory) { "Private Native runtime directory is unavailable." }
        require(path.isAbsolute && path.parentFile == root && path.name.startsWith(SOCKET_PREFIX)) {
            "tun2socks FD socket must be a generated child of the private runtime directory."
        }
        require(connectTimeoutMillis in 1..MAX_CONNECT_TIMEOUT_MILLIS)
        require(maxAttempts in 1..MAX_ATTEMPTS_LIMIT)
        require(retryDelayMillis in 0..MAX_RETRY_DELAY_MILLIS)
    }

    /**
     * Returns true only if the FD write completed and both session ownership and
     * child liveness still hold immediately afterward. A true result is transfer
     * completion, not proof that tun2socks accepted packets or is forwarding.
     */
    fun send(
        descriptor: FileDescriptor,
        ownsSession: () -> Boolean,
        workerAlive: () -> Boolean,
    ): Boolean {
        require(descriptor.valid()) { "Native TUN descriptor is invalid." }
        repeat(maxAttempts) { attempt ->
            if (!ownsSession() || !workerAlive()) return false
            val socket = LocalSocket()
            try {
                // LocalSocket exposes a connect-timeout overload; SO_TIMEOUT only
                // bounds reads after connection and does not protect connect() itself.
                socket.connect(
                    LocalSocketAddress(
                        if (socketNamespace == LocalSocketAddress.Namespace.FILESYSTEM) path.absolutePath else path.name,
                        socketNamespace,
                    ),
                    connectTimeoutMillis,
                )
                socket.soTimeout = connectTimeoutMillis
                socket.setFileDescriptorsForSend(arrayOf(descriptor))
                socket.outputStream.write(COMMAND_SEND_TUN_FD)
                socket.outputStream.flush()
                // SCM_RIGHTS is attached to the next write only.
                socket.setFileDescriptorsForSend(null)
                socket.shutdownOutput()
                return ownsSession() && workerAlive()
            } catch (_: Exception) {
                runCatching { socket.setFileDescriptorsForSend(null) }
                if (!ownsSession() || !workerAlive()) return false
                if (attempt + 1 < maxAttempts) {
                    try {
                        pause(retryDelayMillis)
                    } catch (_: InterruptedException) {
                        Thread.currentThread().interrupt()
                        return false
                    }
                }
            } finally {
                runCatching { socket.close() }
            }
        }
        return false
    }

    companion object {
        const val COMMAND_SEND_TUN_FD = 32
        private const val SOCKET_PREFIX = "nexo-tun-fd-"
        private const val DEFAULT_CONNECT_TIMEOUT_MILLIS = 1_000
        private const val MAX_CONNECT_TIMEOUT_MILLIS = 1_000
        private const val DEFAULT_MAX_ATTEMPTS = 10
        private const val MAX_ATTEMPTS_LIMIT = 10
        private const val DEFAULT_RETRY_DELAY_MILLIS = 250L
        private const val MAX_RETRY_DELAY_MILLIS = 250L
    }
}
