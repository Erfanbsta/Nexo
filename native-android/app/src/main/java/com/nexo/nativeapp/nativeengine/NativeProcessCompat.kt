package com.nexo.nativeapp.nativeengine

import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * Keeps process lifecycle code compatible with minSdk 23. Timed Process.waitFor,
 * Process.isAlive and destroyForcibly are not available on every supported API.
 */
internal object NativeProcessCompat {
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
        val completed = CountDownLatch(1)
        val waiter = Thread({
            runCatching { process.waitFor() }
            completed.countDown()
        }, "nexo-process-reaper").apply {
            isDaemon = true
            start()
        }
        return try {
            completed.await(timeoutMillis, TimeUnit.MILLISECONDS) || !isAlive(process)
        } catch (interrupted: InterruptedException) {
            Thread.currentThread().interrupt()
            false
        }
    }
}
