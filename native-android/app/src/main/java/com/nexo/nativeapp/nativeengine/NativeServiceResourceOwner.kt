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
    private var cleanupSucceeded = true

    fun install(candidate: Closeable): Boolean {
        val accepted = synchronized(lock) {
            if (closed || resource != null) {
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
            if (closed) return cleanupSucceeded
            closed = true
            resource.also { resource = null }
        }
        val succeeded = owned?.let { runCatching { it.close() }.isSuccess } ?: true
        if (!succeeded) {
            synchronized(lock) { cleanupSucceeded = false }
        }
        return synchronized(lock) { cleanupSucceeded }
    }

    private fun closeCandidate(candidate: Closeable) {
        if (runCatching { candidate.close() }.isFailure) {
            synchronized(lock) { cleanupSucceeded = false }
        }
    }

    internal fun isClosedForTest(): Boolean = synchronized(lock) { closed }

    internal fun cleanupSucceededForTest(): Boolean =
        synchronized(lock) { cleanupSucceeded }
}
