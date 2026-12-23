package com.nexo.nativeapp.nativeengine

import java.io.Closeable
import java.util.concurrent.CountDownLatch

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
    // Keep observing a closed session group: a startup thread can finish rejecting
    // a late resource after the first owner.close() has already returned.
    private var ownedCleanupVerifier: (() -> Boolean)? = null
    private val ownedCloseCompleted = CountDownLatch(1)

    fun install(candidate: Closeable): Boolean {
        val accepted = synchronized(lock) {
            if (closed || resource != null) {
                pendingRejectedCloses++
                false
            } else {
                resource = candidate
                ownedCleanupVerifier = (candidate as? NativeVpnSessionResourceGroup)?.let { group ->
                    { group.cleanupSucceeded() }
                }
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
        val decision = synchronized(lock) {
            if (closed) {
                false to null
            } else {
                closed = true
                val owned = resource
                resource = null
                ownedClosePending = owned != null
                true to owned
            }
        }
        val isFirstCloser = decision.first
        val owned = decision.second
        if (!isFirstCloser) {
            // Repeated/concurrent close must observe the final owned-resource result.
            awaitOwnedClose()
            return synchronized(lock) { cleanupSucceededLocked() }
        }

        val succeeded = owned?.let { runCatching { it.close() }.isSuccess } ?: true
        synchronized(lock) {
            ownedClosePending = false
            if (!succeeded) cleanupFailed = true
        }
        ownedCloseCompleted.countDown()
        return synchronized(lock) { cleanupSucceededLocked() }
    }

    private fun awaitOwnedClose() {
        var interrupted = false
        while (true) {
            try {
                ownedCloseCompleted.await()
                break
            } catch (_: InterruptedException) {
                interrupted = true
            }
        }
        if (interrupted) Thread.currentThread().interrupt()
    }

    private fun closeCandidate(candidate: Closeable) {
        val succeeded = runCatching { candidate.close() }.isSuccess
        synchronized(lock) {
            if (!succeeded) cleanupFailed = true
            pendingRejectedCloses--
        }
    }

    private fun cleanupSucceededLocked(): Boolean =
        !cleanupFailed && !ownedClosePending && pendingRejectedCloses == 0 &&
            (ownedCleanupVerifier?.invoke() != false)

    internal fun isClosedForTest(): Boolean = synchronized(lock) { closed }

    internal fun cleanupSucceededForTest(): Boolean =
        synchronized(lock) { cleanupSucceededLocked() }
}
