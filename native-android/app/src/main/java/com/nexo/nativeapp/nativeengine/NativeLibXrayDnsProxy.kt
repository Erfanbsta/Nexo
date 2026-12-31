package com.nexo.nativeapp.nativeengine

import java.io.Closeable
import java.io.IOException
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.SocketException
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Loopback DNS bridge for libXray's Go system resolver.
 *
 * This proxy owns the AndroidPhysicalNetworkDnsResolver. Requests are resolved
 * on the currently validated physical Network, preserving Android Private DNS policy. No query
 * is sent through the VPN TUN or to a hard-coded public resolver.
 */
internal class NativeLibXrayDnsProxy(
    private val resolver: NativePhysicalNetworkDnsResolver,
) : Closeable {
    private val closed = AtomicBoolean(false)
    private val socket = DatagramSocket(null).apply {
        reuseAddress = false
        bind(InetSocketAddress(LOOPBACK, 0))
        soTimeout = RECEIVE_TIMEOUT_MILLIS
    }
    private val worker = Thread(::serve, "nexo-libxray-dns").apply {
        isDaemon = true
        start()
    }

    val endpoint: String
        get() = "127.0.0.1:${socket.localPort}"

    private fun serve() {
        val buffer = ByteArray(NativeDnsWire.MAX_MESSAGE_BYTES)
        while (!closed.get()) {
            val request = DatagramPacket(buffer, buffer.size)
            try {
                socket.receive(request)
            } catch (_: SocketException) {
                if (closed.get()) break
                continue
            } catch (_: IOException) {
                if (closed.get()) break
                continue
            }
            val query = request.data.copyOfRange(request.offset, request.offset + request.length)
            try {
                val response = resolver.resolve(query)
                if (response.isNotEmpty() && response.size <= NativeDnsWire.MAX_MESSAGE_BYTES && !closed.get()) {
                    socket.send(DatagramPacket(response, response.size, request.socketAddress))
                }
            } catch (_: Exception) {
                // Fail closed: never fall back to process-global or public DNS.
                // For a valid request, return SERVFAIL instead of leaving the
                // libXray resolver waiting for its own timeout. Malformed requests
                // cannot be reflected because serverFailureResponse validates them.
                val failureResponse = runCatching {
                    NativeDnsWire.serverFailureResponse(query)
                }.getOrNull()
                if (failureResponse != null && !closed.get()) {
                    runCatching {
                        socket.send(
                            DatagramPacket(failureResponse, failureResponse.size, request.socketAddress),
                        )
                    }
                }
            } finally {
                query.fill(0)
            }
        }
        buffer.fill(0)
    }

    override fun close() {
        if (!closed.compareAndSet(false, true)) return
        socket.close()
        // Interrupt an in-flight resolver Future.get, then stop its bounded worker pool.
        worker.interrupt()
        try {
            resolver.close()
        } finally {
            worker.join(CLOSE_TIMEOUT_MILLIS)
        }
        check(!worker.isAlive) { "libXray loopback DNS proxy did not stop within its deadline." }
    }

    private companion object {
        val LOOPBACK: InetAddress = InetAddress.getByAddress(byteArrayOf(127, 0, 0, 1))
        private const val RECEIVE_TIMEOUT_MILLIS = 500
        private const val CLOSE_TIMEOUT_MILLIS = 1_500L
    }
}
