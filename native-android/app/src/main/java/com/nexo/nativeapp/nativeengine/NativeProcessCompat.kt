package com.nexo.nativeapp.nativeengine

import java.util.WeakHashMap
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * Keeps process lifecycle code compatible with minSdk 23. Timed Process.waitFor,
 * Process.isAlive and destroyForcibly are not available on every supported API.
 *
 * At most one daemon reaper waits for any given Process instance, even when
 * multiple cleanup paths concurrently request a bounded wait.
 */
internal object NativeProcessCompat {
    private val reaperLock = Any()
    private val reapers = WeakHashMap<Process, CountDownLatch>()

    fun isAlive(process: Process): Boolean = try {
        process.exitValue()
        false
    } catch (_: IllegalThreadStateException) {
        true
    }

    fun destroyForcibly(process: Process) {
        val method = runCatching {
            Process::class.java.getMethod("destroyForcibly")
        }.getOrNull()
        if (method == null) {
            process.destroy()
            return
        }
        runCatching { method.invoke(process) }.onFailure { process.destroy() }
    }

    fun awaitExit(process: Process, timeoutMillis: Long): Boolean {
        require(timeoutMillis >= 0)
        if (!isAlive(process)) return true
        val completed = reaperFor(process)
        return try {
            completed.await(timeoutMillis, TimeUnit.MILLISECONDS) || !isAlive(process)
        } catch (interrupted: InterruptedException) {
            Thread.currentThread().interrupt()
            false
        }
    }

    private fun reaperFor(process: Process): CountDownLatch = synchronized(reaperLock) {
        reapers[process]?.let { return@synchronized it }
        CountDownLatch(1).also { completed ->
            reapers[process] = completed
            try {
                Thread({
                    try {
                        runCatching { process.waitFor() }
                    } finally {
                        completed.countDown()
                        synchronized(reaperLock) { reapers.remove(process) }
                    }
                }, "nexo-process-reaper").apply {
                    isDaemon = true
                    start()
                }
            } catch (failure: Throwable) {
                reapers.remove(process)
                throw failure
            }
        }
    }

    internal fun reaperCountForTest(): Int = synchronized(reaperLock) { reapers.size }
}
