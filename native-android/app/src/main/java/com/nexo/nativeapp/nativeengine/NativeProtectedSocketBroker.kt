package com.nexo.nativeapp.nativeengine

import android.net.LocalServerSocket
import android.net.LocalSocket
import android.net.VpnService
import android.os.ParcelFileDescriptor
import android.os.Process
import android.system.Os
import android.system.OsConstants
import java.io.Closeable
import java.io.IOException
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.SynchronousQueue
import java.util.concurrent.TimeUnit

/**
 * Service-owned source-matched H/P socket protector for the Native runtime.
 *
 * It only acknowledges a descriptor after peer UID validation, exact SCM_RIGHTS
 * cardinality, descriptor duplication and VpnService.protect(fd) success.
 * DNS command D is accepted only when an explicitly owned physical-Network resolver
 * is injected; missing resolver or any invalid request fails closed.
 *
 * The service-owned startup transaction registers this broker through
 * NativeProtectedRuntimeResources. Activity consent/binding/connect UI and
 * physical-device traffic acceptance remain outstanding.
 */
internal class NativeProtectedSocketBroker(
    private val protectFd: (Int) -> Boolean,
    private val maxWorkers: Int = DEFAULT_MAX_WORKERS,
    private val socketTimeoutMillis: Int = DEFAULT_SOCKET_TIMEOUT_MILLIS,
    private val dnsResolver: NativePhysicalNetworkDnsResolver? = null,
) : Closeable {
    /** Production constructor: descriptor protection is delegated to the sole VPN service. */
    constructor(
        service: VpnService,
        maxWorkers: Int = DEFAULT_MAX_WORKERS,
        socketTimeoutMillis: Int = DEFAULT_SOCKET_TIMEOUT_MILLIS,
        dnsResolver: NativePhysicalNetworkDnsResolver? = null,
    ) : this(service::protect, maxWorkers, socketTimeoutMillis, dnsResolver)
    val socketName: String = "nexo-protect-${UUID.randomUUID()}"
    // Validate constructor inputs before opening the listener or starting threads.
    private val validatedMaxWorkers = maxWorkers.also {
        require(it in 1..MAX_WORKERS) { "Native protection broker worker limit is invalid." }
    }
    private val validatedSocketTimeoutMillis = socketTimeoutMillis.also {
        require(it in 1..MAX_SOCKET_TIMEOUT_MILLIS) { "Native protection broker socket timeout is invalid." }
    }
    private val server = LocalServerSocket(socketName)
    private val verified = CountDownLatch(1)
    private val admission = Any()
    private val clients = mutableSetOf<LocalSocket>()
    @Volatile private var closed = false

    private val requests = ThreadPoolExecutor(
        0,
        validatedMaxWorkers,
        10,
        TimeUnit.SECONDS,
        SynchronousQueue(),
        { task -> Thread(task, "nexo-native-protect").apply { isDaemon = true } },
    )
    private val acceptThread = Thread({ acceptLoop() }, "nexo-native-protect-accept").apply {
        isDaemon = true
        try {
            start()
        } catch (failure: Throwable) {
            // The LocalServerSocket is already bound at this point. If the
            // accept thread cannot start, release that endpoint immediately;
            // otherwise constructor failure would strand an abstract socket.
            runCatching { server.close() }
            requests.shutdownNow()
            throw failure
        }
    }

    /** Xray must not start until its H/FD protection handshake has positively completed. */
    fun awaitVerified(timeoutMillis: Long = DEFAULT_VERIFY_TIMEOUT_MILLIS): Boolean {
        require(timeoutMillis in 1..MAX_VERIFY_TIMEOUT_MILLIS)
        return verified.await(timeoutMillis, TimeUnit.MILLISECONDS) && !closed
    }

    private fun acceptLoop() {
        while (!closed) {
            try {
                val client = server.accept()
                val admitted = synchronized(admission) {
                    if (closed) false
                    else {
                        clients.add(client)
                        try {
                            requests.execute { handleClient(client) }
                            true
                        } catch (_: RejectedExecutionException) {
                            clients.remove(client)
                            false
                        }
                    }
                }
                if (!admitted) shutdownAndClose(client)
            } catch (_: IOException) {
                // close() shuts down the listener to unblock accept().
            } catch (_: RuntimeException) {
                if (!closed) close()
            }
        }
    }

    private fun handleClient(socket: LocalSocket) {
        try {
            socket.soTimeout = validatedSocketTimeoutMillis
            if (socket.peerCredentials.uid != Process.myUid()) return
            val command = socket.inputStream.read()
            if (command == -1 || closed) return
            val descriptors = socket.ancillaryFileDescriptors.orEmpty()
            try {
                if (closed) return
                when (NativeProtectedSocketProtocol.decodeCommand(command)) {
                    NativeProtectedSocketProtocol.Command.HANDSHAKE,
                    NativeProtectedSocketProtocol.Command.PROTECT -> {
                        if (!NativeProtectedSocketProtocol.acceptsDescriptorCount(
                                NativeProtectedSocketProtocol.decodeCommand(command), descriptors.size,
                            )) {
                            writeAck(socket, NativeProtectedSocketProtocol.ACK_REJECTED)
                            return
                        }
                        val protected = runCatching {
                            ParcelFileDescriptor.dup(descriptors.single()).use { owned ->
                                protectFd(owned.fd)
                            }
                        }.getOrDefault(false)
                        writeAck(
                            socket,
                            if (protected) NativeProtectedSocketProtocol.ACK_PROTECTED
                            else NativeProtectedSocketProtocol.ACK_REJECTED,
                        )
                        if (protected && command == NativeProtectedSocketProtocol.COMMAND_HANDSHAKE) {
                            verified.countDown()
                        }
                    }
                    NativeProtectedSocketProtocol.Command.DNS -> {
                        // D carries no descriptors and has no ACK byte: the protocol
                        // response is the bounded length-prefixed DNS answer itself.
                        if (!NativeProtectedSocketProtocol.acceptsDescriptorCount(
                            NativeProtectedSocketProtocol.Command.DNS, descriptors.size,
                        )) return
                        val resolver = dnsResolver ?: return
                        val query = NativeProtectedSocketProtocol.readDnsPayload(
                            java.io.DataInputStream(socket.inputStream),
                        ).also(NativeDnsWire::validateQuery)
                        val answer = resolver.resolve(query)
                        val frame = NativeProtectedSocketProtocol.encodeDnsResponse(query, answer)
                        socket.outputStream.write(frame)
                        socket.outputStream.flush()
                    }
                }
            } finally {
                descriptors.forEach { fd -> runCatching { Os.close(fd) } }
            }
        } catch (_: Exception) {
            // EOF, malformed frame, peer rejection and timeout never count as success.
        } finally {
            finishClient(socket)
        }
    }

    private fun writeAck(socket: LocalSocket, value: Int) {
        if (!closed) socket.outputStream.write(value)
    }

    private fun finishClient(socket: LocalSocket) {
        if (synchronized(admission) { clients.remove(socket) }) {
            runCatching { socket.close() }
        }
    }

    override fun close() {
        val owned = synchronized(admission) {
            if (closed) return
            closed = true
            clients.toList().also { clients.clear() }
        }
        runCatching { Os.shutdown(server.fileDescriptor, OsConstants.SHUT_RDWR) }
        runCatching { server.close() }
        owned.forEach(::shutdownAndClose)
        requests.shutdownNow()
        acceptThread.interrupt()
    }

    private fun shutdownAndClose(socket: LocalSocket) {
        runCatching { Os.shutdown(socket.fileDescriptor, OsConstants.SHUT_RDWR) }
        runCatching { socket.close() }
    }

    /** Bounded shutdown check useful to service cleanup and instrumentation tests. */
    fun awaitClosed(timeoutMillis: Long = DEFAULT_CLOSE_TIMEOUT_MILLIS): Boolean {
        require(timeoutMillis in 0..MAX_CLOSE_TIMEOUT_MILLIS)
        if (!closed) return false
        val deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(timeoutMillis)
        if (!requests.awaitTermination(timeoutMillis, TimeUnit.MILLISECONDS)) return false
        val remainingNanos = deadline - System.nanoTime()
        if (remainingNanos <= 0L) {
            return !acceptThread.isAlive && synchronized(admission) { clients.isEmpty() }
        }
        val remainingMillis = TimeUnit.NANOSECONDS.toMillis(remainingNanos)
        val remainingSubMillisNanos =
            (remainingNanos - TimeUnit.MILLISECONDS.toNanos(remainingMillis)).toInt()
        // Thread.join(0) means wait forever, not "do not wait". Preserve the
        // caller's deadline even when less than one millisecond remains.
        acceptThread.join(remainingMillis, remainingSubMillisNanos)
        return !acceptThread.isAlive && synchronized(admission) { clients.isEmpty() }
    }

    companion object {
        private const val DEFAULT_MAX_WORKERS = 8
        private const val MAX_WORKERS = 16
        private const val DEFAULT_SOCKET_TIMEOUT_MILLIS = 2_000
        private const val MAX_SOCKET_TIMEOUT_MILLIS = 10_000
        private const val DEFAULT_VERIFY_TIMEOUT_MILLIS = 3_000L
        private const val MAX_VERIFY_TIMEOUT_MILLIS = 10_000L
        private const val DEFAULT_CLOSE_TIMEOUT_MILLIS = 3_000L
        private const val MAX_CLOSE_TIMEOUT_MILLIS = 3_000L
    }
}
