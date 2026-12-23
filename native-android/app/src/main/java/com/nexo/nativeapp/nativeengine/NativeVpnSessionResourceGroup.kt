package com.nexo.nativeapp.nativeengine

import java.io.Closeable

/**
 * Aggregates every resource belonging to one VPN session.
 *
 * Resources are closed in reverse registration order. Register foundational
 * resources first (broker, then TUN), and dependent processes last, so children
 * stop before the TUN is released and the broker/resolver closes last.
 * Closing is terminal; late resources are immediately closed and never revive
 * a stopped/revoked session.
 */
internal class NativeVpnSessionResourceGroup : Closeable {
    private val lock = Any()
    private val resources = mutableListOf<Closeable>()
    private var closed = false
    private var closing = false
    private var cleanupFailed = false
    private var pendingRejectedCloses = 0

    fun add(resource: Closeable): Boolean {
        val accepted = synchronized(lock) {
            if (closed) {
                pendingRejectedCloses++
                false
            } else {
                resources += resource
                true
            }
        }
        if (!accepted) closeRejected(resource)
        return accepted
    }

    override fun close() {
        val owned = synchronized(lock) {
            if (closed) return
            closed = true
            closing = true
            resources.asReversed().also { resources.clear() }
        }
        var succeeded = true
        owned.forEach { resource ->
            if (runCatching { resource.close() }.isFailure) succeeded = false
        }
        val cleanupSucceeded = synchronized(lock) {
            if (!succeeded) cleanupFailed = true
            closing = false
            !cleanupFailed && pendingRejectedCloses == 0
        }
        check(cleanupSucceeded) {
            "One or more Native VPN session resources failed or are still pending cleanup."
        }
    }

    /** True only while new work can still be admitted to this session. */
    val isAccepting: Boolean
        get() = synchronized(lock) { !closed && !closing }

    /** Check identity ownership without exposing the mutable resource collection. */
    fun owns(resource: Closeable): Boolean = synchronized(lock) {
        !closed && !closing && resources.any { it === resource }
    }

    /** False while cleanup is pending or after any owned/late resource failed to close. */
    fun cleanupSucceeded(): Boolean = synchronized(lock) {
        !cleanupFailed && !closing && pendingRejectedCloses == 0
    }

    internal fun isClosedForTest(): Boolean = synchronized(lock) { closed }

    private fun closeRejected(resource: Closeable) {
        val succeeded = runCatching { resource.close() }.isSuccess
        synchronized(lock) {
            if (!succeeded) cleanupFailed = true
            pendingRejectedCloses--
        }
    }
}
