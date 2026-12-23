package com.nexo.nativeapp.nativeengine

import android.os.ParcelFileDescriptor
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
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
    fun descriptorCannotBeRetrievedAfterClose() {
        val (readEnd, writeEnd) = ParcelFileDescriptor.createPipe()
        writeEnd.close()
        val resource = NativeTunInterfaceResource(readEnd)
        resource.close()

        assertTrue(runCatching { resource.fileDescriptor }.isFailure)
    }
}
