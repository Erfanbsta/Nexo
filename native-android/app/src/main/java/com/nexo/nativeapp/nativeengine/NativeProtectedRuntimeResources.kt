package com.nexo.nativeapp.nativeengine

import android.net.ConnectivityManager
import android.net.VpnService
import java.io.Closeable
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Owns the physical-Network DNS resolver and protected-socket broker as one runtime
 * resource group. Construct this once per Native VPN service session, after consent
 * and only when the service is ready to own the protected-socket endpoint.
 *
 * Shutdown order is deliberate: stop accepting/servicing broker requests first,
 * then terminate the resolver workers. This prevents new DNS work being admitted
 * while the resolver is being torn down. This class does not create a TUN or launch
 * Xray/tun2socks; the service adapter must still coordinate those resources.
 */
internal class NativeProtectedRuntimeResources private constructor(
    private val resolver: AndroidPhysicalNetworkDnsResolver,
    private val broker: NativeProtectedSocketBroker,
) : Closeable {
    private val closed = AtomicBoolean(false)

    val socketName: String
        get() = broker.socketName

    /** Runtime startup must not proceed until the broker positively protects H's FD. */
    fun awaitProtectionHandshake(timeoutMillis: Long = DEFAULT_HANDSHAKE_TIMEOUT_MILLIS): Boolean =
        !closed.get() && broker.awaitVerified(timeoutMillis)

    /** Closes broker admission/sockets before stopping physical DNS workers. Idempotent. */
    override fun close() {
        if (!closed.compareAndSet(false, true)) return
        try {
            broker.close()
        } finally {
            resolver.close()
        }
    }

    /** Test/service cleanup hook; true only after broker threads and clients are gone. */
    fun awaitClosed(timeoutMillis: Long = DEFAULT_CLOSE_TIMEOUT_MILLIS): Boolean {
        require(timeoutMillis in 0..MAX_CLOSE_TIMEOUT_MILLIS)
        if (!closed.get()) return false
        val deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(timeoutMillis)
        if (!broker.awaitClosed(timeoutMillis)) return false
        val remainingNanos = (deadline - System.nanoTime()).coerceAtLeast(0L)
        val remainingMillis = TimeUnit.NANOSECONDS.toMillis(remainingNanos)
        return resolver.awaitClosed(remainingMillis)
    }

    companion object {
        private const val DEFAULT_HANDSHAKE_TIMEOUT_MILLIS = 3_000L
        private const val DEFAULT_CLOSE_TIMEOUT_MILLIS = 3_000L
        private const val MAX_CLOSE_TIMEOUT_MILLIS = 3_000L

        /**
         * Build the pair atomically. If the broker cannot bind its local socket,
         * the resolver executor is immediately shut down and never escapes.
         */
        fun create(
            service: VpnService,
            connectivity: ConnectivityManager,
        ): NativeProtectedRuntimeResources {
            val resolver = AndroidPhysicalNetworkDnsResolver(connectivity)
            return try {
                val broker = NativeProtectedSocketBroker(service, dnsResolver = resolver)
                NativeProtectedRuntimeResources(resolver, broker)
            } catch (failure: Throwable) {
                resolver.close()
                throw failure
            }
        }
    }
}
