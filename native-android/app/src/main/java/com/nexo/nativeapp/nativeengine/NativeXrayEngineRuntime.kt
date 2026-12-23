package com.nexo.nativeapp.nativeengine

import java.io.FileDescriptor
import java.util.concurrent.atomic.AtomicBoolean

interface NativeXrayProcessRuntime {
    fun start(
        sessionConfig: NativeXraySessionConfig,
        broker: NativeXraySocketProtectionBroker,
        ownsGeneration: () -> Boolean = { true },
        onUnexpectedExit: (Int) -> Unit = {},
    ): Boolean
    fun stop(): Boolean
}

interface NativeTun2SocksRuntime {
    fun start(
        tunFileDescriptor: FileDescriptor,
        sessionConfig: NativeXraySessionConfig,
        ownsGeneration: () -> Boolean = { true },
        onUnexpectedExit: (Int) -> Unit = {},
    ): Boolean
    fun stop(): Boolean
}

/**
 * Orders Xray before tun2socks and tears them down in reverse order.
 * The caller still owns VpnService, TUN establishment, and the original TUN FD.
 */
class NativeXrayEngineRuntime(
    private val xray: NativeXrayProcessRuntime,
    private val tun2socks: NativeTun2SocksRuntime,
) {
    private val lock = Any()
    @Volatile private var active = false
    private val unexpectedExit = AtomicBoolean(false)

    fun start(
        sessionConfig: NativeXraySessionConfig,
        broker: NativeXraySocketProtectionBroker,
        tunFileDescriptor: FileDescriptor,
        ownsGeneration: () -> Boolean = { true },
        onUnexpectedExit: (Component, Int, Boolean) -> Unit = { _, _, _ -> },
    ): Boolean = synchronized(lock) {
        check(!active) { "A Native Xray engine session is already active." }
        unexpectedExit.set(false)
        try {
            if (!ownsGeneration()) {
                val closed = runCatching { broker.close() }.isSuccess
                if (!closed) throw IllegalStateException("The unused Xray socket broker could not be closed.")
                return@synchronized false
            }

            val xrayStarted = xray.start(
                sessionConfig,
                broker,
                ownsGeneration,
            ) { exitCode ->
                unexpectedExit.set(true)
                val forwarderStopped = runCatching { tun2socks.stop() }.getOrDefault(false)
                active = !forwarderStopped
                runCatching { onUnexpectedExit(Component.XRAY, exitCode, forwarderStopped) }
            }
            if (!xrayStarted) {
                if (!stopAfterFailedStart()) throw IllegalStateException("A failed Xray start left native processes active.")
                return@synchronized false
            }

            if (!ownsGeneration()) {
                if (!stopAfterFailedStart()) throw IllegalStateException("A cancelled Xray start left native processes active.")
                return@synchronized false
            }

            val forwarderStarted = tun2socks.start(
                tunFileDescriptor,
                sessionConfig,
                ownsGeneration,
            ) { exitCode ->
                unexpectedExit.set(true)
                val xrayStopped = runCatching { xray.stop() }.getOrDefault(false)
                active = !xrayStopped
                runCatching { onUnexpectedExit(Component.TUN2SOCKS, exitCode, xrayStopped) }
            }
            if (!forwarderStarted) {
                if (!stopAfterFailedStart()) throw IllegalStateException("A failed tun2socks start left native processes active.")
                return@synchronized false
            }

            active = true
            if (unexpectedExit.get() || !ownsGeneration()) {
                if (!stopAfterFailedStart()) throw IllegalStateException("The Native session failed during startup and could not be stopped.")
                return@synchronized false
            }
            true
        } catch (failure: Throwable) {
            val cleaned = runCatching { stopAfterFailedStart() }.getOrDefault(false)
            if (!cleaned) {
                failure.addSuppressed(IllegalStateException("The partially started Native engine session did not stop cleanly."))
            }
            throw failure
        }
    }

    fun stop(): Boolean = synchronized(lock) {
        val forwarderStopped = runCatching { tun2socks.stop() }.getOrDefault(false)
        if (!forwarderStopped) return@synchronized false
        val xrayStopped = runCatching { xray.stop() }.getOrDefault(false)
        if (xrayStopped) active = false
        xrayStopped
    }

    private fun stopAfterFailedStart(): Boolean {
        val forwarderStopped = runCatching { tun2socks.stop() }.getOrDefault(false)
        if (!forwarderStopped) {
            active = true
            return false
        }
        val xrayStopped = runCatching { xray.stop() }.getOrDefault(false)
        active = !xrayStopped
        return xrayStopped
    }

    enum class Component {
        XRAY,
        TUN2SOCKS,
    }
}
