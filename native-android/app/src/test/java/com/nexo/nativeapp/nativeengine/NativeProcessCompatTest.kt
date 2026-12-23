package com.nexo.nativeapp.nativeengine

import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class NativeProcessCompatTest {
    @get:Rule val temporaryFolder = TemporaryFolder()

    @Test
    fun zeroTimeoutIsNonBlockingAndDoesNotMeanWaitForever() {
        val process = sleepingProcess()
        try {
            val started = System.nanoTime()
            assertFalse(NativeProcessCompat.awaitExit(process, 0))
            val elapsedMillis = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started)
            assertTrue("zero-timeout wait unexpectedly blocked for ${elapsedMillis}ms", elapsedMillis < 500)
        } finally {
            assertTrue(NativeProcessCompat.terminateAndReap(process, 3_000))
        }
    }

    @Test
    fun terminateAndReapConfirmsTheChildHasExited() {
        val process = sleepingProcess()
        assertTrue(NativeProcessCompat.isAlive(process))
        assertTrue(NativeProcessCompat.terminateAndReap(process, 3_000))
        assertFalse(NativeProcessCompat.isAlive(process))
    }

    @Test
    fun interruptedBoundedWaitRestoresInterruptFlag() {
        val process = sleepingProcess()
        val entered = CountDownLatch(1)
        val finished = CountDownLatch(1)
        val returnedFalse = AtomicBoolean(false)
        val interruptRestored = AtomicBoolean(false)
        val waiter = Thread {
            entered.countDown()
            returnedFalse.set(!NativeProcessCompat.awaitExit(process, 30_000))
            interruptRestored.set(Thread.currentThread().isInterrupted)
            finished.countDown()
        }
        try {
            waiter.start()
            assertTrue(entered.await(2, TimeUnit.SECONDS))
            // Ensure awaitExit has had time to enter its latch wait before interrupting.
            Thread.sleep(50)
            waiter.interrupt()
            assertTrue(finished.await(2, TimeUnit.SECONDS))
            assertTrue(returnedFalse.get())
            assertTrue(interruptRestored.get())
        } finally {
            assertTrue(NativeProcessCompat.terminateAndReap(process, 3_000))
            waiter.join(2_000)
        }
    }

    private fun sleepingProcess(): Process {
        val script = File(temporaryFolder.root, "sleep.sh")
        script.writeText("#!/bin/sh\nexec sleep 10\n")
        assertTrue(script.setExecutable(true))
        return ProcessBuilder(script.absolutePath).start()
    }
}
