package com.nexo.nativeapp.nativeengine

import android.net.LocalSocket
import android.net.LocalSocketAddress
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.FileDescriptor
import java.io.IOException

/**
 * Small Android LocalSocket client for the protected-socket broker protocol.
 *
 * This is primarily an integration/test adapter: the pinned Xray and tun2socks
 * executables speak this protocol themselves. Each request gets a fresh socket so
 * ancillary descriptors cannot accidentally bleed into a later command.
 */
internal class NativeProtectedSocketClient(
    private val socketName: String,
    private val timeoutMillis: Int = DEFAULT_TIMEOUT_MILLIS,
) {
    init {
        require(socketName.isNotBlank() && socketName.length <= MAX_SOCKET_NAME_LENGTH)
        require(timeoutMillis in 1..MAX_TIMEOUT_MILLIS)
    }

    /** Sends one FD with H and succeeds only on the broker's explicit positive ACK. */
    fun handshake(descriptor: FileDescriptor): Boolean = sendProtectedDescriptor(
        NativeProtectedSocketProtocol.COMMAND_HANDSHAKE,
        descriptor,
    )

    /** Sends one FD with P and succeeds only on the broker's explicit positive ACK. */
    fun protect(descriptor: FileDescriptor): Boolean = sendProtectedDescriptor(
        NativeProtectedSocketProtocol.COMMAND_PROTECT,
        descriptor,
    )

    /** Sends a bounded DNS query using D and validates the correlated response. */
    fun resolve(query: ByteArray): ByteArray {
        NativeDnsWire.validateQuery(query)
        val socket = connect()
        try {
            val output = DataOutputStream(socket.outputStream)
            output.writeByte(NativeProtectedSocketProtocol.COMMAND_DNS)
            output.write(NativeProtectedSocketProtocol.encodeDnsLength(query.size))
            output.write(query)
            output.flush()
            return NativeProtectedSocketProtocol.readDnsResponse(
                query,
                DataInputStream(socket.inputStream),
            )
        } finally {
            runCatching { socket.close() }
        }
    }

    private fun sendProtectedDescriptor(command: Int, descriptor: FileDescriptor): Boolean {
        val socket = connect()
        try {
            socket.setFileDescriptorsForSend(arrayOf(descriptor))
            socket.outputStream.write(command)
            socket.outputStream.flush()
            // The ancillary FD is attached to the next write only. Clear it before
            // any subsequent operation, even when reading the ACK fails.
            socket.setFileDescriptorsForSend(null)
            return NativeProtectedSocketProtocol.isPositiveProtectionAck(
                socket.inputStream.read(),
            )
        } catch (failure: Exception) {
            runCatching { socket.setFileDescriptorsForSend(null) }
            throw failure
        } finally {
            runCatching { socket.close() }
        }
    }

    private fun connect(): LocalSocket = LocalSocket().apply {
        soTimeout = timeoutMillis
        try {
            // SO_TIMEOUT only bounds reads; use LocalSocket's timeout overload
            // so a missing/stalled broker cannot hang the caller during connect.
            connect(
                LocalSocketAddress(socketName, LocalSocketAddress.Namespace.ABSTRACT),
                timeoutMillis,
            )
        } catch (failure: Exception) {
            runCatching { close() }
            throw IOException("Could not connect to the Native protection broker.", failure)
        }
    }

    companion object {
        private const val DEFAULT_TIMEOUT_MILLIS = 12_000
        private const val MAX_TIMEOUT_MILLIS = 12_000
        private const val MAX_SOCKET_NAME_LENGTH = 100
    }
}
