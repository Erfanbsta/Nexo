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
}
