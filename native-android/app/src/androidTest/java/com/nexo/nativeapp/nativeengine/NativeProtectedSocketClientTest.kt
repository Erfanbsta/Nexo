package com.nexo.nativeapp.nativeengine

import android.net.LocalServerSocket
import android.net.LocalSocket
import android.net.LocalSocketAddress
import android.os.ParcelFileDescriptor
import android.system.Os
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.io.DataInputStream
import java.io.DataOutputStream
import java.util.UUID
import java.util.concurrent.atomic.AtomicReference
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class NativeProtectedSocketClientTest {
    @Test
    fun handshakeTransfersExactlyOneDescriptorAndAcceptsPositiveAck() {
        val name = socketName()
        val server = LocalServerSocket(name)
        val failure = AtomicReference<Throwable?>()
        val worker = Thread {
            try {
                server.accept().use { peer ->
                    peer.soTimeout = 3_000
                    assertEquals(NativeProtectedSocketProtocol.COMMAND_HANDSHAKE, peer.inputStream.read())
                    val descriptors = peer.ancillaryFileDescriptors.orEmpty()
                    assertEquals(1, descriptors.size)
                    descriptors.forEach { Os.close(it) }
                    peer.outputStream.write(NativeProtectedSocketProtocol.ACK_PROTECTED)
                    peer.outputStream.flush()
                }
            } catch (error: Throwable) {
                failure.set(error)
            }
        }
        val pipe = ParcelFileDescriptor.createPipe()
        try {
            worker.start()
            assertTrue(NativeProtectedSocketClient(name, 3_000).handshake(pipe[0].fileDescriptor))
            worker.join(4_000)
            assertTrue("broker test server did not finish", !worker.isAlive)
            failure.get()?.let { throw AssertionError("broker test server failed", it) }
        } finally {
            pipe.forEach { runCatching { it.close() } }
            runCatching { server.close() }
            worker.interrupt()
        }
    }

    @Test
    fun dnsRequestUsesBoundedLengthPrefixAndReturnsCorrelatedAnswer() {
        val name = socketName()
        val server = LocalServerSocket(name)
        val query = dnsQuery()
        val expected = query.copyOf().also {
            it[2] = 0x81.toByte()
            it[3] = 0x80.toByte()
            it[6] = 0
            it[7] = 1
        }
        val failure = AtomicReference<Throwable?>()
        val worker = Thread {
            try {
                server.accept().use { peer ->
                    peer.soTimeout = 3_000
                    val input = DataInputStream(peer.inputStream)
                    assertEquals(NativeProtectedSocketProtocol.COMMAND_DNS, input.readUnsignedByte())
                    assertArrayEquals(query, NativeProtectedSocketProtocol.readDnsPayload(input))
                    val output = DataOutputStream(peer.outputStream)
                    output.write(NativeProtectedSocketProtocol.encodeDnsLength(expected.size))
                    output.write(expected)
                    output.flush()
                }
            } catch (error: Throwable) {
                failure.set(error)
            }
        }
        try {
            worker.start()
            assertArrayEquals(expected, NativeProtectedSocketClient(name, 3_000).resolve(query))
            worker.join(4_000)
            assertTrue("broker test server did not finish", !worker.isAlive)
            failure.get()?.let { throw AssertionError("broker test server failed", it) }
        } finally {
            runCatching { server.close() }
            worker.interrupt()
        }
    }

    private fun socketName(): String = "nexo-test-" + UUID.randomUUID().toString()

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
