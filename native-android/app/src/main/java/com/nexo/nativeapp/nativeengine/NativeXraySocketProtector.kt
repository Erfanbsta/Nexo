package com.nexo.nativeapp.nativeengine

import android.net.ConnectivityManager
import android.net.LocalServerSocket
import android.net.LocalSocket
import android.net.Network
import android.net.NetworkCapabilities
import android.net.VpnService
import android.os.ParcelFileDescriptor
import android.os.Process
import android.system.Os
import android.system.OsConstants
import java.io.Closeable
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.FileDescriptor
import java.io.IOException
import java.net.IDN
import java.util.Locale
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.SynchronousQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit

/**
 * Owns only the Xray socket-protection broker for an already-owned VpnService session.
 * It does not create a VpnService, establish a TUN, or start an engine process.
 *
 * The pinned runtime uses SCM_RIGHTS descriptors and the FLUTTER_VLESS_PROTECT_SOCKET
 * process environment key. Keep that exact key until the runtime itself is rebuilt.
 */
class NativeXraySocketProtector(
    private val service: VpnService,
    private val protectFd: (Int) -> Boolean = service::protect,
    private val physicalNetworkProvider: () -> Network? = { findPhysicalNetwork(service) },
) : NativeXraySocketProtectionBroker {
    val socketName: String = "nexo-xray-protect-${UUID.randomUUID()}"
    private val server = LocalServerSocket(socketName)
    private val verified = CountDownLatch(1)
    private val admission = Any()
    private val clients = mutableSetOf<LocalSocket>()
    private val requests = ThreadPoolExecutor(
        0,
        MAX_CLIENTS,
        CLIENT_KEEP_ALIVE_SECONDS,
        TimeUnit.SECONDS,
        SynchronousQueue(),
        { task -> Thread(task, "nexo-xray-protect-client").apply { isDaemon = true } },
    )

    @Volatile private var closed = false
    @Volatile private var allowedPhysicalDnsNames: Set<String>? = emptySet()

    private val worker = Thread({ serve() }, "nexo-xray-socket-protector").apply {
        isDaemon = true
        start()
    }

    /** Must complete before the TUN is installed or the session is reported ready. */
    override fun awaitVerified(): Boolean = verified.await(HANDSHAKE_TIMEOUT_SECONDS, TimeUnit.SECONDS) && !closed

    /**
     * Physical DNS is denied by default. null explicitly permits config-mode physical DNS;
     * a non-empty set allows only address lookups for the named proxy endpoints.
     */
    fun allowPhysicalDnsForEndpointNames(names: Set<String>?) {
        check(!closed) { "Xray socket protector is closed." }
        require(names == null || names.size <= MAX_ALLOWED_DNS_NAMES) {
            "Too many proxy endpoint names were supplied for physical DNS."
        }
        allowedPhysicalDnsNames = names?.map { rawName ->
            val name = rawName.removeSuffix(".")
            require(name.isNotBlank() && name.length <= MAX_DNS_NAME_LENGTH && name.none { it.isWhitespace() }) {
                "Proxy endpoint hostname is invalid."
            }
            IDN.toASCII(name, IDN.USE_STD3_ASCII_RULES).lowercase(Locale.ROOT)
        }?.toSet()
    }

    /** Adds the exact environment key compiled into the pinned Xray runtime. */
    override fun configureXrayEnvironment(environment: MutableMap<String, String>) {
        check(!closed) { "Xray socket protector is closed." }
        environment[PROTECT_SOCKET_ENV] = socketName
    }

    /** Resolves a proxy endpoint only on a physical Network before TUN routing is active. */
    fun resolveBootstrapHostname(hostname: String): List<String> {
        check(!closed) { "Xray socket protector is closed." }
        require(hostname.isNotBlank() && hostname.length <= MAX_DNS_NAME_LENGTH && hostname.none { it.isWhitespace() }) {
            "Proxy endpoint hostname is invalid."
        }
        val network = physicalNetworkProvider()
            ?: throw IllegalStateException("No physical network is available for endpoint bootstrap.")
        val normalizedHostname = if (':' in hostname) hostname else IDN.toASCII(
            hostname.removeSuffix("."),
            IDN.USE_STD3_ASCII_RULES,
        )
        return network.getAllByName(normalizedHostname)
            .mapNotNull { it.hostAddress }
            .distinct()
            .take(MAX_BOOTSTRAP_ADDRESSES)
            .also { require(it.isNotEmpty()) { "Proxy endpoint hostname did not resolve." } }
    }

    private fun serve() {
        while (!closed) {
            try {
                val accepted = server.accept()
                val admitted = synchronized(admission) {
                    if (closed) false
                    else {
                        clients.add(accepted)
                        try {
                            requests.execute { serveClient(accepted) }
                            true
                        } catch (_: Exception) {
                            clients.remove(accepted)
                            false
                        }
                    }
                }
                if (!admitted) shutdownAndClose(accepted)
            } catch (_: Exception) {
                // close() shuts down the listening descriptor to wake accept().
            }
        }
    }

    private fun serveClient(accepted: LocalSocket) {
        try {
            accepted.use { socket ->
                socket.soTimeout = CLIENT_READ_TIMEOUT_MILLIS
                val command = socket.inputStream.read()
                val descriptors = socket.ancillaryFileDescriptors.orEmpty()
                try {
                    if (command < 0 || socket.peerCredentials.uid != Process.myUid()) return@use
                    if (closed) return@use
                    when (command) {
                        COMMAND_HANDSHAKE, COMMAND_PROTECT -> {
                            val protected = descriptors.size == 1 && runCatching {
                                ParcelFileDescriptor.dup(descriptors.single()).use { owned ->
                                    protectFd(owned.fd)
                                }
                            }.getOrDefault(false)
                            socket.outputStream.write(if (protected) ACK_ACCEPTED else ACK_REJECTED)
                            socket.outputStream.flush()
                            if (command == COMMAND_HANDSHAKE && protected) verified.countDown()
                        }

                        COMMAND_DNS -> {
                            if (descriptors.isNotEmpty()) return@use
                            val input = DataInputStream(socket.inputStream)
                            val querySize = input.readUnsignedShort()
                            require(querySize in DNS_MIN_PACKET_BYTES..DNS_MAX_PACKET_BYTES)
                            val query = ByteArray(querySize).also { input.readFully(it) }
                            val permittedNames = allowedPhysicalDnsNames
                            if (!NativeXrayPhysicalDns.isQueryAllowed(query, permittedNames)) return@use
                            val network = physicalNetworkProvider() ?: return@use
                            val answer = NativeXrayPhysicalDns.query(network, query, permittedNames)
                            if (closed || !NativeXrayPhysicalDns.isQueryAllowed(query, allowedPhysicalDnsNames)) return@use
                            require(answer.size in DNS_MIN_PACKET_BYTES..DNS_MAX_PACKET_BYTES)
                            DataOutputStream(socket.outputStream).apply {
                                writeShort(answer.size)
                                write(answer)
                                flush()
                            }
                        }

                        else -> {
                            socket.outputStream.write(ACK_REJECTED)
                            socket.outputStream.flush()
                        }
                    }
                } finally {
                    descriptors.forEach { descriptor -> runCatching { Os.close(descriptor) } }
                }
            }
        } catch (_: Exception) {
            // EOF, timeout, rejected descriptors and shutdown never produce a positive ACK.
        } finally {
            synchronized(admission) { clients.remove(accepted) }
        }
    }

    override fun close() {
        val owned = synchronized(admission) {
            if (closed) return
            closed = true
            verified.countDown()
            clients.toList()
        }
        runCatching { Os.shutdown(server.fileDescriptor, OsConstants.SHUT_RDWR) }
        runCatching { server.close() }
        owned.forEach(::shutdownAndClose)
        requests.shutdownNow()
        worker.interrupt()
    }

    /** Bounded lifecycle observation for the owning service and tests. */
    fun awaitClosed(timeoutMillis: Long = DEFAULT_CLOSE_TIMEOUT_MILLIS): Boolean {
        require(timeoutMillis in 0..MAX_CLOSE_TIMEOUT_MILLIS)
        if (!closed) return false
        val deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(timeoutMillis)
        val remaining = (deadline - System.nanoTime()).coerceAtLeast(0)
        if (!requests.awaitTermination(remaining, TimeUnit.NANOSECONDS)) return false
        val waitMillis = TimeUnit.NANOSECONDS.toMillis((deadline - System.nanoTime()).coerceAtLeast(0))
        if (waitMillis > 0) worker.join(waitMillis)
        return !worker.isAlive && synchronized(admission) { clients.isEmpty() }
    }

    private fun shutdownAndClose(socket: LocalSocket) {
        runCatching { Os.shutdown(socket.fileDescriptor, OsConstants.SHUT_RDWR) }
        runCatching { socket.close() }
    }

    companion object {
        const val PROTECT_SOCKET_ENV = "FLUTTER_VLESS_PROTECT_SOCKET"
        private const val MAX_CLIENTS = 8
        private const val CLIENT_KEEP_ALIVE_SECONDS = 10L
        private const val CLIENT_READ_TIMEOUT_MILLIS = 2_000
        private const val HANDSHAKE_TIMEOUT_SECONDS = 3L
        private const val DEFAULT_CLOSE_TIMEOUT_MILLIS = 3_000L
        private const val MAX_CLOSE_TIMEOUT_MILLIS = 3_000L
        private const val DNS_MIN_PACKET_BYTES = 12
        private const val DNS_MAX_PACKET_BYTES = 4_096
        private const val MAX_DNS_NAME_LENGTH = 253
        private const val MAX_BOOTSTRAP_ADDRESSES = 16
        private const val MAX_ALLOWED_DNS_NAMES = 64

        private const val COMMAND_HANDSHAKE = 'H'.code
        private const val COMMAND_PROTECT = 'P'.code
        private const val COMMAND_DNS = 'D'.code
        private const val ACK_ACCEPTED = 1
        private const val ACK_REJECTED = 0

        private fun findPhysicalNetwork(service: VpnService): Network? {
            val manager = service.getSystemService(ConnectivityManager::class.java) ?: return null
            val candidates = (listOfNotNull(manager.activeNetwork) + manager.allNetworks).distinct()
            val physical = candidates.filter { network ->
                val capabilities = manager.getNetworkCapabilities(network)
                capabilities != null &&
                    !capabilities.hasTransport(NetworkCapabilities.TRANSPORT_VPN) &&
                    capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            }
            return physical.firstOrNull {
                manager.getNetworkCapabilities(it)?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) == true
            } ?: physical.firstOrNull()
        }
    }
}
