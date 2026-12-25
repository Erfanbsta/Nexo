package com.nexo.nativeapp.nativeengine

import android.os.ParcelFileDescriptor
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class NativeTunInterfaceResourceTest {
    @Test
    fun ownsAndClosesEstablishedDescriptorExactlyOnce() {
        val (readEnd, writeEnd) = ParcelFileDescriptor.createPipe()
        writeEnd.close()
        val resource = NativeTunInterfaceResource(readEnd)

        assertTrue(resource.fileDescriptor.valid())
        assertFalse(resource.isClosed)

        resource.close()
        resource.close()

        assertTrue(resource.isClosed)
        assertFalse(readEnd.fileDescriptor.valid())
    }

    @Test
    fun closeWaitsUntilDescriptorTransferCriticalSectionCompletes() {
        val (readEnd, writeEnd) = ParcelFileDescriptor.createPipe()
        writeEnd.close()
        val resource = NativeTunInterfaceResource(readEnd)
        val entered = CountDownLatch(1)
        val release = CountDownLatch(1)
        val closed = CountDownLatch(1)
        val transfer = Thread {
            resource.withFileDescriptor { descriptor ->
                entered.countDown()
                check(release.await(3, TimeUnit.SECONDS))
                assertTrue(descriptor.valid())
            }
        }
        val closer = Thread {
            resource.close()
            closed.countDown()
        }
        try {
            transfer.start()
            assertTrue(entered.await(2, TimeUnit.SECONDS))
            closer.start()
            assertFalse("close must wait while SCM_RIGHTS transfer owns the descriptor lock",
                closed.await(100, TimeUnit.MILLISECONDS))
            release.countDown()
            transfer.join(2_000)
            closer.join(2_000)
            assertFalse(transfer.isAlive)
            assertFalse(closer.isAlive)
            assertTrue(resource.isClosed)
            assertFalse(readEnd.fileDescriptor.valid())
        } finally {
            release.countDown()
            transfer.interrupt()
            closer.interrupt()
            runCatching { readEnd.close() }
        }
    }

    @Test
    fun descriptorCannotBeRetrievedAfterClose() {
        val (readEnd, writeEnd) = ParcelFileDescriptor.createPipe()
        writeEnd.close()
        val resource = NativeTunInterfaceResource(readEnd)
        resource.close()

        assertTrue(runCatching { resource.fileDescriptor }.isFailure)
    }
}
