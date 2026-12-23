package com.nexo.nativeapp.nativeengine

import java.io.Closeable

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
    private val closeOnce = NativeCloseOnce()

    val isClosed: Boolean
        get() = closeOnce.isClosed

    val isAlive: Boolean
        get() = !closeOnce.isClosed && NativeProcessCompat.isAlive(process)

    override fun close() {
        closeOnce.close {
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
    }

    internal fun isAliveForTest(): Boolean = NativeProcessCompat.isAlive(process)
}
