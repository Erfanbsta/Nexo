package com.nexo.nativeapp.nativeengine

import java.io.Closeable
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Closeable ownership wrapper for one Xray/tun2socks child process.
 *
 * Register this after the TUN and protected broker in the session resource group.
 * Reverse-order teardown then stops the child before releasing its dependencies.
 * A failed stop is surfaced to the resource group; close is not reported successful.
 */
internal class NativeRuntimeProcessResource(
    private val supervisor: NativeRuntimeChildProcess,
    private val process: Process,
) : Closeable {
    private val closed = AtomicBoolean(false)

    val isClosed: Boolean
        get() = closed.get()

    val isAlive: Boolean
        get() = !closed.get() && NativeProcessCompat.isAlive(process)

    override fun close() {
        if (!closed.compareAndSet(false, true)) return
        try {
            supervisor.stop(process)
        } catch (failure: Throwable) {
            // Keep the wrapper terminal: the resource group must retain the failure
            // rather than retrying a potentially partially terminated child forever.
            throw IllegalStateException(
                "Native runtime child cleanup failed; the process may still be alive.",
                failure,
            )
        }
    }

    internal fun isAliveForTest(): Boolean = NativeProcessCompat.isAlive(process)
}
