package com.nexo.nativeapp.nativeengine

import java.io.Closeable
import java.util.concurrent.CountDownLatch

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
    private val closeCompleted = CountDownLatch(1)

    fun add(resource: Closeable): Boolean {
        val accepted = synchronized(lock) {
            if (closed) {
                pendingRejectedCloses++
                false
            } else if (resources.any { it === resource }) {
                // Treat repeated registration of the same instance as idempotent;
                // never close an object that is still owned by this group.
                true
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
            if (closed) null
            else {
                closed = true
                closing = true
                resources.asReversed().toList().also { resources.clear() }
            }
        }
        if (owned == null) {
            // A concurrent caller must not mistake "close has started" for
            // "all owned resources have finished closing".
            awaitCloseCompletion()
            check(cleanupSucceeded()) {
                "One or more Native VPN session resources failed or are still pending cleanup."
            }
            return
        }

        var succeeded = true
        try {
            owned.forEach { resource ->
                if (runCatching { resource.close() }.isFailure) succeeded = false
            }
        } finally {
            synchronized(lock) {
                if (!succeeded) cleanupFailed = true
                closing = false
            }
            closeCompleted.countDown()
        }
        check(cleanupSucceeded()) {
            "One or more Native VPN session resources failed or are still pending cleanup."
        }
    }

    /** Waits for the first close caller without losing the caller's interrupt. */
    private fun awaitCloseCompletion() {
        var interrupted = false
        while (true) {
            try {
                closeCompleted.await()
                break
            } catch (_: InterruptedException) {
                interrupted = true
            }
        }
        if (interrupted) Thread.currentThread().interrupt()
    }

    /** True only while new work can still be admitted to this session. */
    val isAccepting: Boolean
        get() = synchronized(lock) { !closed && !closing }

    /**
     * Moves an already-owned resource to the end of registration order.
     * Use only when a dependency becomes known after startup (for example, Xray
     * must pass its protection handshake before TUN establishment, but must still
     * stop before the TUN is released). Close order remains reverse registration.
     */
    fun moveToEnd(resource: Closeable): Boolean = synchronized(lock) {
        if (closed || closing) return@synchronized false
        val index = resources.indexOfFirst { it === resource }
        if (index < 0) return@synchronized false
        if (index != resources.lastIndex) {
            resources.removeAt(index)
            resources.add(resource)
        }
        true
    }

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
