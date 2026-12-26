package com.nexo.nativeapp.nativeengine

import com.nexo.nativeapp.domain.ProfileReference
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.net.InetSocketAddress
import java.net.Socket
import java.nio.charset.StandardCharsets
import java.util.concurrent.TimeUnit

/**
 * Measures an HTTP round trip through each profile's actual Xray outbound.
 * Each probe runs in an isolated child process with a loopback SOCKS inbound.
 * The UI only invokes this while Nexo is disconnected, so the probe process
 * deliberately receives no VpnService protection-broker environment variable.
 */
class NativeXrayOutboundLatencyTester(
    private val resolver: NativeProfileConfigResolver,
    private val assembler: NativeXrayConfigAssembler,
    private val validator: NativeXrayConfigValidator,
    private val assetInstaller: NativeXrayAssetInstaller,
    private val processSupervisor: NativeRuntimeChildProcess,
    private val privateDirectory: File,
) {
    suspend fun measure(profiles: List<ProfileReference>): Map<String, Long> = coroutineScope {
        val limit = Semaphore(MAX_CONCURRENT_PROBES)
        profiles.map { profile ->
            async {
                limit.withPermit { profile.id to measureOne(profile.id) }
            }
        }.awaitAll().toMap()
    }

    private suspend fun measureOne(profileId: String): Long = withContext(Dispatchers.IO) {
        var child: NativeRuntimeProcessResource? = null
        var configFile: File? = null
        var result = UNREACHABLE
        try {
            val raw = resolver.resolve(profileId)
            val session = assembler.assemble(raw)
            if (validator.validate(session.json) != NativeXrayConfigValidator.ValidationResult.Valid) {
                return@withContext UNREACHABLE
            }
            if (!privateDirectory.isDirectory && !privateDirectory.mkdirs()) {
                throw IOException("Private latency-test directory is unavailable.")
            }
            val file = File.createTempFile(CONFIG_PREFIX, CONFIG_SUFFIX, privateDirectory)
            configFile = file
            check(file.setReadable(false, false) && file.setWritable(false, false) &&
                file.setReadable(true, true) && file.setWritable(true, true)) {
                "Could not restrict temporary Xray probe config permissions."
            }
            val probeJson = session.latencyProbeJson()
            val bytes = probeJson.toByteArray(Charsets.UTF_8)
            try {
                file.outputStream().use { output ->
                    output.write(bytes)
                    output.fd.sync()
                }
            } finally {
                bytes.fill(0)
            }
            val environment = mutableMapOf<String, String>()
            assetInstaller.configureEnvironment(environment)
            // No FLUTTER_VLESS_PROTECT_SOCKET: the Xray Android overlay enables
            // its VpnService hook only when this variable is supplied.
            child = processSupervisor.startOwned(
                executableName = XRAY_EXECUTABLE,
                arguments = listOf("run", "-config", file.absolutePath),
                environmentOverrides = environment,
            )
            awaitSocksListener(session.localSocksPort, child)
            result = session.withSocksCredentials { username, password ->
                NativeSocks5HttpProbe.measure(
                    proxyPort = session.localSocksPort,
                    username = username,
                    password = password,
                )
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            result = UNREACHABLE
        } finally {
            val childClosed = runCatching { child?.close() }.isSuccess
            val configDeleted = runCatching {
                configFile?.let { !it.exists() || it.delete() } ?: true
            }.getOrDefault(false)
            if (!childClosed || !configDeleted) result = UNREACHABLE
        }
        result
    }

    private suspend fun awaitSocksListener(port: Int, child: NativeRuntimeProcessResource) {
        val deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(STARTUP_TIMEOUT_MILLIS)
        var lastFailure: IOException? = null
        while (System.nanoTime() < deadline) {
            currentCoroutineContext().ensureActive()
            check(child.isAlive) { "Xray exited before its SOCKS listener became ready." }
            try {
                Socket().use { it.connect(InetSocketAddress(LOOPBACK, port), CONNECT_TIMEOUT_MILLIS) }
                return
            } catch (failure: IOException) {
                lastFailure = failure
            }
            delay(RETRY_DELAY_MILLIS)
        }
        throw IOException("Xray SOCKS listener did not become ready.", lastFailure)
    }

    private companion object {
        const val UNREACHABLE = -1L
        private const val XRAY_EXECUTABLE = "libxray.so"
        private const val LOOPBACK = "127.0.0.1"
        private const val CONFIG_PREFIX = "nexo-ping-"
        private const val CONFIG_SUFFIX = ".json"
        private const val MAX_CONCURRENT_PROBES = 2
        private const val STARTUP_TIMEOUT_MILLIS = 5_000L
        private const val CONNECT_TIMEOUT_MILLIS = 250
        private const val RETRY_DELAY_MILLIS = 50L
    }
}

/** SOCKS5 CONNECT with remote DNS, followed by a bounded HTTP 204 round trip. */
internal object NativeSocks5HttpProbe {
    private const val HOST = "connectivitycheck.gstatic.com"
    private const val PATH = "/generate_204"
    private const val MAX_HEADER_BYTES = 16 * 1024
    private const val TIMEOUT_MILLIS = 6_000

    fun measure(proxyPort: Int, username: String, password: String): Long {
        require(proxyPort in 1..65_535)
        val user = username.toByteArray(StandardCharsets.UTF_8)
        val pass = password.toByteArray(StandardCharsets.UTF_8)
        val host = HOST.toByteArray(StandardCharsets.US_ASCII)
        require(user.size in 1..255 && pass.size in 1..255)
        val started = System.nanoTime()
        Socket().use { socket ->
            socket.connect(InetSocketAddress("127.0.0.1", proxyPort), TIMEOUT_MILLIS)
            socket.soTimeout = TIMEOUT_MILLIS
            val input = socket.getInputStream()
            val output = socket.getOutputStream()
            output.write(byteArrayOf(5, 1, 2))
            output.flush()
            val method = readExactly(input, 2)
            check(method[0].toInt() == 5 && method[1].toInt() == 2)

            output.write(byteArrayOf(1, user.size.toByte()))
            output.write(user)
            output.write(pass.size)
            output.write(pass)
            output.flush()
            val auth = readExactly(input, 2)
            check(auth[0].toInt() == 1 && auth[1].toInt() == 0)

            output.write(byteArrayOf(5, 1, 0, 3, host.size.toByte()))
            output.write(host)
            output.write(byteArrayOf(0, 80))
            output.flush()
            val reply = readExactly(input, 4)
            check(reply[0].toInt() == 5 && reply[1].toInt() == 0) {
                "Xray outbound could not reach the latency endpoint."
            }
            when (reply[3].toInt() and 0xff) {
                1 -> readExactly(input, 4)
                3 -> readExactly(input, readExactly(input, 1)[0].toInt() and 0xff)
                4 -> readExactly(input, 16)
                else -> throw IOException("Xray SOCKS returned an invalid address type.")
            }
            readExactly(input, 2)
            val request = "GET $PATH HTTP/1.1\r\nHost: $HOST\r\nAccept: */*\r\n" +
                "Cache-Control: no-cache\r\nConnection: close\r\n\r\n"
            output.write(request.toByteArray(StandardCharsets.US_ASCII))
            output.flush()
            val status = readAsciiLine(input)
            check(status.startsWith("HTTP/1.1 204 ") || status == "HTTP/1.1 204") {
                "Latency endpoint returned an unexpected HTTP status."
            }
            var total = status.length + 2
            while (true) {
                val line = readAsciiLine(input)
                total += line.length + 2
                check(total <= MAX_HEADER_BYTES) { "Latency response headers exceeded the size limit." }
                if (line.isEmpty()) break
            }
        }
        TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started).coerceAtLeast(0L)
    }

    private fun readExactly(input: java.io.InputStream, count: Int): ByteArray {
        val bytes = ByteArray(count)
        var offset = 0
        while (offset < count) {
            val read = input.read(bytes, offset, count - offset)
            if (read < 0) throw IOException("SOCKS response ended unexpectedly.")
            offset += read
        }
        return bytes
    }

    private fun readAsciiLine(input: java.io.InputStream): String {
        val bytes = ByteArrayOutputStream()
        while (bytes.size() <= MAX_HEADER_BYTES) {
            val next = input.read()
            if (next < 0) throw IOException("Latency endpoint closed before completing its response.")
            if (next == 10) {
                val line = bytes.toByteArray()
                val length = if (line.isNotEmpty() && line.last() == 13.toByte()) line.size - 1 else line.size
                return String(line, 0, length, StandardCharsets.US_ASCII)
            }
            bytes.write(next)
        }
        throw IOException("Latency response line exceeded the size limit.")
    }
}
