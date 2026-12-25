package com.nexo.nativeapp.nativeengine

import java.util.concurrent.CountDownLatch

/**
 * Runs one resource cleanup exactly once and makes concurrent callers wait for
 * its real outcome. A failed first close remains visible to every later caller.
 */
internal class NativeCloseOnce {
    private val lock = Any()
    private val completed = CountDownLatch(1)
    private var started = false
    private var failure: Throwable? = null

    val isClosed: Boolean
        get() = synchronized(lock) { started }

    fun close(action: () -> Unit) {
        val ownsCleanup = synchronized(lock) {
            if (started) false else {
                started = true
                true
            }
        }

        if (ownsCleanup) {
            try {
                action()
            } catch (cleanupFailure: Throwable) {
                synchronized(lock) { failure = cleanupFailure }
                throw cleanupFailure
            } finally {
                completed.countDown()
            }
            return
        }

        awaitCompletion()
        val previousFailure = synchronized(lock) { failure }
        if (previousFailure != null) {
            throw IllegalStateException("Resource cleanup previously failed.", previousFailure)
        }
    }

    private fun awaitCompletion() {
        var interrupted = false
        while (true) {
            try {
                completed.await()
                break
            } catch (_: InterruptedException) {
                interrupted = true
            }
        }
        if (interrupted) Thread.currentThread().interrupt()
    }
}
