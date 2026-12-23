package com.nexo.nativeapp.nativeengine

import android.os.ParcelFileDescriptor
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.io.FileDescriptor
import java.util.concurrent.atomic.AtomicInteger
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class NativeProtectedSocketBrokerTest {
    @Test
    fun handlesHandshakeProtectAndDnsThroughOneOwnedBroker() {
        val protectedDescriptors = AtomicInteger()
        val resolver = NativePhysicalNetworkDnsResolver { query -> successfulResponse(query) }
        val broker = NativeProtectedSocketBroker(
            protectFd = { fd: FileDescriptor ->
                assertTrue(fd.valid())
                protectedDescriptors.incrementAndGet()
                true
            },
            dnsResolver = resolver,
        )
        val pipe = ParcelFileDescriptor.createPipe()
        try {
            val client = NativeProtectedSocketClient(broker.socketName, timeoutMillis = 3_000)
            assertTrue(client.handshake(pipe[0].fileDescriptor))
            assertTrue(broker.awaitVerified(3_000))
            assertTrue(client.protect(pipe[0].fileDescriptor))
            val query = dnsQuery()
            assertArrayEquals(successfulResponse(query), client.resolve(query))
            assertEquals(2, protectedDescriptors.get())
        } finally {
            pipe.forEach { runCatching { it.close() } }
            broker.close()
        }
        assertTrue(broker.awaitClosed(3_000))
        (resolver as? java.io.Closeable)?.close()
    }

    @Test
    fun doesNotAcknowledgeOrVerifyWhenDescriptorProtectionFails() {
        val broker = NativeProtectedSocketBroker(protectFd = { false })
        val pipe = ParcelFileDescriptor.createPipe()
        try {
            val client = NativeProtectedSocketClient(broker.socketName, timeoutMillis = 3_000)
            assertFalse(client.handshake(pipe[0].fileDescriptor))
            assertFalse(broker.awaitVerified(100))
        } finally {
            pipe.forEach { runCatching { it.close() } }
            broker.close()
        }
        assertTrue(broker.awaitClosed(3_000))
    }

    private fun successfulResponse(query: ByteArray): ByteArray = query.copyOf().also {
        it[2] = 0x81.toByte()
        it[3] = 0x80.toByte()
        it[6] = 0
        it[7] = 0
    }

    private fun dnsQuery(): ByteArray = byteArrayOf(
        0x12, 0x34, 0x01, 0x00,
        0, 1, 0, 0, 0, 0, 0, 0,
        3, 'w'.code.toByte(), 'w'.code.toByte(), 'w'.code.toByte(),
        7, 'e'.code.toByte(), 'x'.code.toByte(), 'a'.code.toByte(), 'm'.code.toByte(),
        'p'.code.toByte(), 'l'.code.toByte(), 'e'.code.toByte(),
        3, 'c'.code.toByte(), 'o'.code.toByte(), 'm'.code.toByte(), 0,
        0, 1, 0, 1,
    )
}
