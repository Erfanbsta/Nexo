package com.nexo.nativeapp.nativeengine

import java.io.Closeable

/**
 * One-shot owner for resources belonging to one Android VPN service instance.
 *
 * A resource group can be installed once. Closing is terminal: late resources
 * are immediately closed rather than resurrecting a revoked/destroyed session.
 * User-provided close code is never invoked while the owner lock is held.
 */
internal class NativeServiceResourceOwner {
    private val lock = Any()
    private var resource: Closeable? = null
    private var closed = false

    fun install(candidate: Closeable): Boolean {
        val accepted = synchronized(lock) {
            if (closed || resource != null) {
                false
            } else {
                resource = candidate
                true
            }
        }
        if (!accepted) runCatching { candidate.close() }
        return accepted
    }

    fun close() {
        val owned = synchronized(lock) {
            if (closed) return
            closed = true
            resource.also { resource = null }
        }
        runCatching { owned?.close() }
    }

    internal fun isClosedForTest(): Boolean = synchronized(lock) { closed }
}
