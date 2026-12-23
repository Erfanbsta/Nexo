package com.nexo.nativeapp.nativeengine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.Closeable
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

class NativeServiceResourceOwnerTest {
    @Test
    fun installsOnlyOneResourceAndClosesItExactlyOnce() {
        val owner = NativeServiceResourceOwner()
        val first = CountingResource()
        val rejected = CountingResource()

        assertTrue(owner.install(first))
        assertFalse(owner.install(rejected))
        assertEquals(1, rejected.closes.get())

        assertTrue(owner.close())
        assertTrue(owner.close())

        assertEquals(1, first.closes.get())
        assertTrue(owner.isClosedForTest())
    }

    @Test
    fun resourceOfferedAfterStopIsImmediatelyClosed() {
        val owner = NativeServiceResourceOwner()
        assertTrue(owner.close())
        val late = CountingResource()

        assertFalse(owner.install(late))
        assertEquals(1, late.closes.get())
    }

    @Test
    fun closeFailureDoesNotAllowAResourceToBeInstalledAgain() {
        val owner = NativeServiceResourceOwner()
        val failing = CountingResource(fail = true)
        assertTrue(owner.install(failing))

        assertFalse(owner.close())
        val late = CountingResource()

        assertFalse(owner.install(late))
        assertEquals(1, failing.closes.get())
        assertFalse(owner.cleanupSucceededForTest())
        assertEquals(1, late.closes.get())
    }

    @Test
    fun repeatedCloseWaitsForOwnedResourceCleanup() {
        val owner = NativeServiceResourceOwner()
        val enteredClose = CountDownLatch(1)
        val releaseClose = CountDownLatch(1)
        assertTrue(owner.install(Closeable {
            enteredClose.countDown()
            releaseClose.await()
        }))
        val pool = Executors.newFixedThreadPool(2)
        try {
            val closing = pool.submit<Boolean> { owner.close() }
            assertTrue(enteredClose.await(2, TimeUnit.SECONDS))
            val repeated = pool.submit<Boolean> { owner.close() }
            assertFalse("repeated close returned before owned cleanup finished", repeated.isDone)
            releaseClose.countDown()
            assertTrue(closing.get(2, TimeUnit.SECONDS))
            assertTrue(repeated.get(2, TimeUnit.SECONDS))
        } finally {
            releaseClose.countDown()
            pool.shutdownNow()
        }
    }

    @Test
    fun closeWithoutAnInstalledResourceCompletesImmediately() {
        val owner = NativeServiceResourceOwner()
        assertTrue(owner.close())
        assertTrue(owner.close())
        assertTrue(owner.cleanupSucceededForTest())
    }

    @Test
    fun rejectedLateResourceCloseFailureIsRetained() {
        val owner = NativeServiceResourceOwner()
        assertTrue(owner.close())
        val late = CountingResource(fail = true)

        assertFalse(owner.install(late))
        assertEquals(1, late.closes.get())
        assertFalse(owner.close())
        assertFalse(owner.cleanupSucceededForTest())
    }

    @Test
    fun closeReportsPendingRejectedResourceCleanupAsUnsuccessful() {
        val owner = NativeServiceResourceOwner()
        assertTrue(owner.close())
        val enteredClose = CountDownLatch(1)
        val releaseClose = CountDownLatch(1)
        val candidate = Closeable {
            enteredClose.countDown()
            releaseClose.await()
        }
        val pool = Executors.newSingleThreadExecutor()
        try {
            val install = pool.submit<Boolean> { owner.install(candidate) }
            assertTrue(enteredClose.await(2, TimeUnit.SECONDS))
            assertFalse(owner.close())
            releaseClose.countDown()
            assertFalse(install.get(2, TimeUnit.SECONDS))
            assertTrue(owner.close())
        } finally {
            releaseClose.countDown()
            pool.shutdownNow()
        }
    }

    @Test
    fun lateSessionGroupCleanupFailureIsVisibleOnRepeatedOwnerClose() {
        val owner = NativeServiceResourceOwner()
        val group = NativeVpnSessionResourceGroup()
        assertTrue(owner.install(group))

        // The first service teardown sees an empty, successfully closed group.
        assertTrue(owner.close())

        // A startup operation that was already in flight is rejected after close.
        val late = Closeable { error("simulated late resource cleanup failure") }
        assertFalse(group.add(late))
        assertFalse(group.cleanupSucceeded())

        // The one-shot owner must re-check the group instead of returning its
        // earlier cached success result.
        assertFalse(owner.close())
        assertFalse(owner.cleanupSucceededForTest())
    }

    @Test
    fun concurrentCloseAndInstallNeverLeakTheCandidate() {
        val owner = NativeServiceResourceOwner()
        val ready = CountDownLatch(1)
        val release = CountDownLatch(1)
        val pool = Executors.newFixedThreadPool(2)
        val candidate = CountingResource()
        try {
            val install = pool.submit<Boolean> {
                ready.countDown()
                release.await()
                owner.install(candidate)
            }
            val close = pool.submit {
                ready.await()
                owner.close()
                release.countDown()
            }
            close.get(2, TimeUnit.SECONDS)
            install.get(2, TimeUnit.SECONDS)
            owner.close()
            assertEquals(1, candidate.closes.get())
        } finally {
            release.countDown()
            pool.shutdownNow()
        }
    }


    @Test
    fun concurrentInstallersCannotBothBecomeServiceOwner() {
        val owner = NativeServiceResourceOwner()
        val gate = CountDownLatch(1)
        val pool = Executors.newFixedThreadPool(2)
        val first = CountingResource()
        val second = CountingResource()
        try {
            val firstResult = pool.submit<Boolean> {
                gate.await()
                owner.install(first)
            }
            val secondResult = pool.submit<Boolean> {
                gate.await()
                owner.install(second)
            }
            gate.countDown()
            val accepted = listOf(
                firstResult.get(2, TimeUnit.SECONDS),
                secondResult.get(2, TimeUnit.SECONDS),
            ).count { it }
            assertEquals(1, accepted)
            owner.close()
            assertEquals(1, first.closes.get())
            assertEquals(1, second.closes.get())
        } finally {
            owner.close()
            pool.shutdownNow()
        }
    }

    private class CountingResource(private val fail: Boolean = false) : Closeable {
        val closes = AtomicInteger()
        override fun close() {
            closes.incrementAndGet()
            if (fail) error("simulated close failure")
        }
    }
    @Test
    fun concurrentCloseWaitsForOwnedResourceCleanup() {
        val owner = NativeServiceResourceOwner()
        val closeEntered = CountDownLatch(1)
        val releaseClose = CountDownLatch(1)
        val secondStarted = CountDownLatch(1)
        val pool = Executors.newFixedThreadPool(2)
        try {
            assertTrue(owner.install(Closeable {
                closeEntered.countDown()
                releaseClose.await()
            }))
            val first = pool.submit<Boolean> { owner.close() }
            assertTrue(closeEntered.await(2, TimeUnit.SECONDS))

            val second = pool.submit<Boolean> {
                secondStarted.countDown()
                owner.close()
            }
            assertTrue(secondStarted.await(2, TimeUnit.SECONDS))
            assertFalse("second close returned before owned cleanup finished", second.isDone)

            releaseClose.countDown()
            assertTrue(first.get(2, TimeUnit.SECONDS))
            assertTrue(second.get(2, TimeUnit.SECONDS))
        } finally {
            releaseClose.countDown()
            pool.shutdownNow()
        }
    }

}
