package com.nexo.nativeapp.nativeengine

import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.ServerSocket
import java.net.Socket
import kotlin.concurrent.thread

class NativeSocks5HttpProbeTest {
    @Test
    fun measuresHttpRoundTripThroughAuthenticatedSocks5Proxy() {
        ServerSocket(0, 1, java.net.InetAddress.getByName("127.0.0.1")).use { server ->
            val serverThread = thread(start = true) {
                server.accept().use { socket -> serveOneProbe(socket) }
            }
            val elapsed = NativeSocks5HttpProbe.measure(server.localPort, "probe-user", "probe-pass")
            serverThread.join(2_000)
            assertTrue("The HTTP round trip must return a non-negative duration.", elapsed >= 0L)
            assertTrue("The fake SOCKS server must finish.", !serverThread.isAlive)
        }
    }

    private fun serveOneProbe(socket: Socket) {
        val input = socket.getInputStream()
        val output = socket.getOutputStream()
        assertTrue(input.readNBytes(3).contentEquals(byteArrayOf(5, 1, 2)))
        output.write(byteArrayOf(5, 2)); output.flush()
        assertTrue(input.read() == 1)
        val userLength = input.read()
        input.readNBytes(userLength)
        val passLength = input.read()
        input.readNBytes(passLength)
        output.write(byteArrayOf(1, 0)); output.flush()
        val request = input.readNBytes(5)
        assertTrue(request[0].toInt() == 5 && request[1].toInt() == 1 && request[3].toInt() == 3)
        val hostLength = request[4].toInt() and 0xff
        input.readNBytes(hostLength + 2)
        output.write(byteArrayOf(5, 0, 0, 1, 127, 0, 0, 1, 0, 80)); output.flush()
        val header = java.io.ByteArrayOutputStream()
        while (true) {
            val next = input.read()
            if (next < 0) break
            header.write(next)
            val bytes = header.toByteArray()
            if (bytes.size >= 4 && bytes.takeLast(4).toByteArray().contentEquals(byteArrayOf(13, 10, 13, 10))) break
        }
        output.write("HTTP/1.1 204 No Content\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".toByteArray())
        output.flush()
    }
}
