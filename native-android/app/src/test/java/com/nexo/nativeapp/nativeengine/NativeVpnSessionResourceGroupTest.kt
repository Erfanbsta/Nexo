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

class NativeVpnSessionResourceGroupTest {
    @Test
    fun closesResourcesInReverseRegistrationOrder() {
        val group = NativeVpnSessionResourceGroup()
        val closed = mutableListOf<Int>()
        assertTrue(group.add(Closeable { closed += 1 }))
        assertTrue(group.add(Closeable { closed += 2 }))
        assertTrue(group.add(Closeable { closed += 3 }))

        group.close()

        assertEquals(listOf(3, 2, 1), closed)
        assertTrue(group.cleanupSucceeded())
    }

    @Test
    fun duplicateIdentityRegistrationIsIdempotentAndClosesOnce() {
        val group = NativeVpnSessionResourceGroup()
        val closes = AtomicInteger()
        val resource = Closeable { closes.incrementAndGet() }

        assertTrue(group.add(resource))
        assertTrue(group.add(resource))
        assertEquals(0, closes.get())
        assertTrue(group.owns(resource))

        group.close()

        assertEquals(1, closes.get())
        assertTrue(group.cleanupSucceeded())
    }

    @Test
    fun exposesOwnershipOnlyWhileSessionIsAcceptingResources() {
        val group = NativeVpnSessionResourceGroup()
        val resource = Closeable { }

        assertTrue(group.isAccepting)
        assertTrue(group.add(resource))
        assertTrue(group.owns(resource))

        group.close()

        assertFalse(group.isAccepting)
        assertFalse(group.owns(resource))
    }

    @Test
    fun lateResourcesAreClosedAndCannotReviveGroup() {
        val group = NativeVpnSessionResourceGroup()
        group.close()
        val closes = AtomicInteger()

        assertFalse(group.add(Closeable { closes.incrementAndGet() }))

        assertEquals(1, closes.get())
        assertTrue(group.isClosedForTest())
        assertTrue(group.cleanupSucceeded())
    }

    @Test
    fun closeFailureDoesNotPreventRemainingResourcesFromClosing() {
        val group = NativeVpnSessionResourceGroup()
        val later = AtomicInteger()
        group.add(Closeable { later.incrementAndGet() })
        group.add(Closeable { error("simulated close failure") })

        assertTrue(runCatching { group.close() }.isFailure)

        assertEquals(1, later.get())
        assertFalse(group.cleanupSucceeded())
    }

    @Test
    fun cleanupIsNotReportedSuccessfulWhileLateResourceIsClosing() {
        val group = NativeVpnSessionResourceGroup()
        group.close()
        val entered = CountDownLatch(1)
        val release = CountDownLatch(1)
        val pool = Executors.newSingleThreadExecutor()
        try {
            val adding = pool.submit<Boolean> {
                group.add(Closeable {
                    entered.countDown()
                    release.await()
                })
            }
            assertTrue(entered.await(2, TimeUnit.SECONDS))
            assertFalse(group.cleanupSucceeded())
            release.countDown()
            assertFalse(adding.get(2, TimeUnit.SECONDS))
            assertTrue(group.cleanupSucceeded())
        } finally {
            release.countDown()
            pool.shutdownNow()
        }
    }
    @Test
    fun concurrentCloseWaitsUntilTheFirstCleanupFinishes() {
        val group = NativeVpnSessionResourceGroup()
        val closeEntered = CountDownLatch(1)
        val releaseClose = CountDownLatch(1)
        val secondStarted = CountDownLatch(1)
        val pool = Executors.newFixedThreadPool(2)
        try {
            group.add(Closeable {
                closeEntered.countDown()
                releaseClose.await()
            })
            val first = pool.submit { group.close() }
            assertTrue(closeEntered.await(2, TimeUnit.SECONDS))

            val second = pool.submit {
                secondStarted.countDown()
                group.close()
            }
            assertTrue(secondStarted.await(2, TimeUnit.SECONDS))
            assertFalse("second close returned while the first resource was still closing", second.isDone)

            releaseClose.countDown()
            first.get(2, TimeUnit.SECONDS)
            second.get(2, TimeUnit.SECONDS)
            assertTrue(group.cleanupSucceeded())
        } finally {
            releaseClose.countDown()
            pool.shutdownNow()
        }
    }


    @Test
    fun movingXrayAfterTunMakesXrayStopBeforeTun() {
        val group = NativeVpnSessionResourceGroup()
        val closed = mutableListOf<String>()
        val broker = Closeable { closed += "broker" }
        val xray = Closeable { closed += "xray" }
        val tun = Closeable { closed += "tun" }
        val forwarder = Closeable { closed += "forwarder" }

        assertTrue(group.add(broker))
        assertTrue(group.add(xray))
        assertTrue(group.add(tun))
        assertTrue(group.moveToEnd(xray))
        assertTrue(group.add(forwarder))

        group.close()

        assertEquals(listOf("forwarder", "xray", "tun", "broker"), closed)
    }

    @Test
    fun movingResourceAlreadyAtEndDoesNotDuplicateItsClose() {
        val group = NativeVpnSessionResourceGroup()
        val closes = AtomicInteger()
        val first = Closeable { closes.incrementAndGet() }
        val last = Closeable { closes.incrementAndGet() }
        assertTrue(group.add(first))
        assertTrue(group.add(last))

        assertTrue(group.moveToEnd(last))
        group.close()

        assertEquals(2, closes.get())
        assertTrue(group.cleanupSucceeded())
    }

    @Test
    fun rejectedLateResourceCloseFailureIsRetainedBySessionGroup() {
        val group = NativeVpnSessionResourceGroup()
        group.close()
        val closes = AtomicInteger()
        val rejected = Closeable {
            closes.incrementAndGet()
            error("simulated rejected-resource close failure")
        }

        assertFalse(group.add(rejected))

        assertEquals(1, closes.get())
        assertFalse(group.cleanupSucceeded())
        assertFalse(runCatching { group.close() }.isSuccess)
    }

    @Test
    fun moveToEndRejectsUnownedOrClosedResources() {
        val group = NativeVpnSessionResourceGroup()
        val owned = Closeable { }
        val foreign = Closeable { }
        assertTrue(group.add(owned))
        assertFalse(group.moveToEnd(foreign))
        group.close()
        assertFalse(group.moveToEnd(owned))
    }

}
