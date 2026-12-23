package com.nexo.nativeapp.nativeengine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

class NativeCloseOnceTest {
    @Test
    fun concurrentCloseWaitsForFirstCleanupAndDoesNotRunActionTwice() {
        val closeOnce = NativeCloseOnce()
        val entered = CountDownLatch(1)
        val release = CountDownLatch(1)
        val secondStarted = CountDownLatch(1)
        val actions = AtomicInteger()
        val pool = Executors.newFixedThreadPool(2)
        try {
            val first = pool.submit {
                closeOnce.close {
                    actions.incrementAndGet()
                    entered.countDown()
                    release.await()
                }
            }
            assertTrue(entered.await(2, TimeUnit.SECONDS))

            val second = pool.submit {
                secondStarted.countDown()
                closeOnce.close { actions.incrementAndGet() }
            }
            assertTrue(secondStarted.await(2, TimeUnit.SECONDS))
            assertFalse("second close returned before cleanup completed", second.isDone)

            release.countDown()
            first.get(2, TimeUnit.SECONDS)
            second.get(2, TimeUnit.SECONDS)

            assertEquals(1, actions.get())
            assertTrue(closeOnce.isClosed)
        } finally {
            release.countDown()
            pool.shutdownNow()
        }
    }

    @Test
    fun laterCloseReportsFailureFromFirstCleanup() {
        val closeOnce = NativeCloseOnce()
        val actions = AtomicInteger()

        val firstFailure = runCatching {
            closeOnce.close {
                actions.incrementAndGet()
                error("simulated cleanup failure")
            }
        }.exceptionOrNull()
        val laterFailure = runCatching {
            closeOnce.close { actions.incrementAndGet() }
        }.exceptionOrNull()

        assertTrue(firstFailure is IllegalStateException)
        assertTrue(laterFailure is IllegalStateException)
        assertEquals(1, actions.get())
        assertTrue(closeOnce.isClosed)
    }
}
