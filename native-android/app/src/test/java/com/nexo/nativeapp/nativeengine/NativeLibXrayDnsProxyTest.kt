package com.nexo.nativeapp.nativeengine

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.io.IOException

class NativeLibXrayDnsProxyTest {
    @Test
    fun resolverFailureReturnsCorrelatedServfailInsteadOfTimingOut() {
        val resolver = object : NativePhysicalNetworkDnsResolver {
            override fun resolve(query: ByteArray): ByteArray {
                throw IOException("physical DNS unavailable")
            }
        }
        val proxy = NativeLibXrayDnsProxy(resolver)
        try {
            val port = proxy.endpoint.substringAfterLast(':').toInt()
            val request = dnsQuery()
            DatagramSocket().use { client ->
                client.soTimeout = 2_000
                client.send(
                    DatagramPacket(
                        request,
                        request.size,
                        InetSocketAddress(InetAddress.getByAddress(byteArrayOf(127, 0, 0, 1)), port),
                    ),
                )
                val response = DatagramPacket(ByteArray(512), 512)
                client.receive(response)
                val bytes = response.data.copyOf(response.length)
                NativeDnsWire.validateResponse(request, bytes)
                assertEquals(0x82, bytes[3].toInt() and 0xff)
            }
        } finally {
            proxy.close()
        }
    }

    @Test
    fun forwardsLoopbackDnsDatagramsToTheInjectedPhysicalResolver() {
        val expected = byteArrayOf(0, 1, 0x81.toByte(), 0x80.toByte(), 0, 1)
        var closed = false
        val resolver = object : NativePhysicalNetworkDnsResolver {
            override fun resolve(query: ByteArray): ByteArray {
                assertArrayEquals(byteArrayOf(0, 1, 1, 0, 0, 1), query)
                return expected
            }

            override fun close() {
                closed = true
            }
        }
        val proxy = NativeLibXrayDnsProxy(resolver)
        try {
            val port = proxy.endpoint.substringAfterLast(':').toInt()
            DatagramSocket().use { client ->
                client.soTimeout = 2_000
                val request = byteArrayOf(0, 1, 1, 0, 0, 1)
                client.send(
                    DatagramPacket(
                        request,
                        request.size,
                        InetSocketAddress(InetAddress.getByName("127.0.0.1"), port),
                    ),
                )
                val response = DatagramPacket(ByteArray(512), 512)
                client.receive(response)
                assertArrayEquals(expected, response.data.copyOf(response.length))
            }
        } finally {
            proxy.close()
        }
        assertTrue(closed)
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
