package com.nexo.nativeapp.nativeengine

import java.io.Closeable

/**
 * One-shot owner for resources belonging to one Android VPN service instance.
 *
 * A resource group can be installed once. Closing is terminal: late resources
 * are immediately closed rather than resurrecting a revoked/destroyed session.
 * User-provided close code is never invoked while the owner lock is held.
 *
 * Cleanup failures are retained as a safe boolean outcome; callers must not
 * treat a failed close as a successfully released tunnel/runtime.
 */
internal class NativeServiceResourceOwner {
    private val lock = Any()
    private var resource: Closeable? = null
    private var closed = false
    private var cleanupFailed = false
    private var ownedClosePending = false
    private var pendingRejectedCloses = 0

    fun install(candidate: Closeable): Boolean {
        val accepted = synchronized(lock) {
            if (closed || resource != null) {
                pendingRejectedCloses++
                false
            } else {
                resource = candidate
                true
            }
        }
        if (!accepted) closeCandidate(candidate)
        return accepted
    }

    /**
     * Closes the owned group once. Returns false if any owned or rejected
     * candidate failed to close. Repeated calls return the recorded outcome.
     */
    fun close(): Boolean {
        val owned = synchronized(lock) {
            if (closed) return cleanupSucceededLocked()
            closed = true
            resource.also {
                resource = null
                ownedClosePending = it != null
            }
        }
        val succeeded = owned?.let { runCatching { it.close() }.isSuccess } ?: true
        synchronized(lock) {
            ownedClosePending = false
            if (!succeeded) cleanupFailed = true
            cleanupSucceededLocked()
        }.let { return it }
    }

    private fun closeCandidate(candidate: Closeable) {
        val succeeded = runCatching { candidate.close() }.isSuccess
        synchronized(lock) {
            if (!succeeded) cleanupFailed = true
            pendingRejectedCloses--
        }
    }

    private fun cleanupSucceededLocked(): Boolean =
        !cleanupFailed && !ownedClosePending && pendingRejectedCloses == 0

    internal fun isClosedForTest(): Boolean = synchronized(lock) { closed }

    internal fun cleanupSucceededForTest(): Boolean =
        synchronized(lock) { cleanupSucceededLocked() }
}
