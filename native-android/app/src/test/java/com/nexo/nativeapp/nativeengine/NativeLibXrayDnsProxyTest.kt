package com.nexo.nativeapp.nativeengine

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress

class NativeLibXrayDnsProxyTest {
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
}
