package com.nexo.nativeapp.nativeengine

import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.math.BigInteger
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.SocketTimeoutException
import java.util.UUID
import java.util.concurrent.ThreadLocalRandom
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext

/**
 * Measures DNS response latency for MasterDNS resolver endpoints.
 *
 * This is intentionally separate from libXray pingBatch: it probes a small, evenly-spaced
 * sample of configured DNS resolvers with a fresh query below the tunnel domain. It measures
 * resolver round-trip time, not authenticated end-to-end tunnel throughput.
 */
internal class NativeMasterDnsResolverLatencyTester {
    suspend fun measure(profile: NativeMasterDnsProfile): Long = withContext(Dispatchers.IO) {
        val endpoints = sample(profile.resolvers)
            .mapNotNull(::parseEndpoint)
            .distinct()
        if (endpoints.isEmpty()) return@withContext UNREACHABLE

        val queryDomain = "nexo-ping-${UUID.randomUUID().toString().take(8)}.${profile.domains.first()}"
            .takeIf { it.length <= MAX_DOMAIN_LENGTH }
            ?: profile.domains.first()

        val results = coroutineScope {
            endpoints.map { endpoint ->
                async(Dispatchers.IO) { probe(endpoint, queryDomain) }
            }.awaitAll()
        }
        results.filterNotNull().minOrNull() ?: UNREACHABLE
    }

    private fun probe(endpoint: InetSocketAddress, domain: String): Long? {
        val id = ThreadLocalRandom.current().nextInt(0x10000)
        val query = buildDnsQuery(id, domain)
        return try {
            DatagramSocket().use { socket ->
                socket.soTimeout = PROBE_TIMEOUT_MILLIS
                socket.connect(endpoint)
                val started = System.nanoTime()
                socket.send(DatagramPacket(query, query.size))
                val buffer = ByteArray(MAX_DNS_PACKET_BYTES)
                val response = DatagramPacket(buffer, buffer.size)
                socket.receive(response)
                val elapsedMillis = (System.nanoTime() - started) / NANOS_PER_MILLI
                if (!isDnsResponse(response.data, response.length, id)) null
                else elapsedMillis.coerceAtLeast(1L)
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: SocketTimeoutException) {
            null
        } catch (_: Exception) {
            null
        }
    }

    private fun sample(resolvers: List<String>): List<String> {
        if (resolvers.size <= MAX_PING_RESOLVERS) return resolvers
        return (0 until MAX_PING_RESOLVERS).map { index ->
            resolvers[index * (resolvers.lastIndex) / (MAX_PING_RESOLVERS - 1)]
        }.distinct()
    }

    private fun parseEndpoint(value: String): InetSocketAddress? = runCatching {
        val cidr = CIDR_RESOLVER.matchEntire(value)
        val host: String
        val port: Int
        if (cidr != null) {
            val rawAddress = cidr.groupValues[1].removePrefix("[").removeSuffix("]")
            val prefix = cidr.groupValues[2].toInt()
            port = cidr.groupValues[3].takeIf(String::isNotEmpty)?.toInt() ?: DNS_PORT
            host = firstUsableAddress(rawAddress, prefix)
        } else if (value.startsWith("[") && "]:" in value) {
            host = value.substringAfter("[").substringBefore("]")
            port = value.substringAfter("]:").toInt()
        } else if (value.count { it == ':' } == 1) {
            host = value.substringBeforeLast(':')
            port = value.substringAfterLast(':').toInt()
        } else {
            host = value
            port = DNS_PORT
        }
        require(port in 1..65535)
        InetSocketAddress(InetAddress.getByName(host), port)
    }.getOrNull()

    private fun firstUsableAddress(host: String, prefix: Int): String {
        val address = InetAddress.getByName(host)
        val bytes = address.address
        val bits = bytes.size * 8
        require(prefix in 0..bits)
        val allBits = BigInteger.ONE.shiftLeft(bits).subtract(BigInteger.ONE)
        val hostBits = BigInteger.ONE.shiftLeft(bits - prefix).subtract(BigInteger.ONE)
        val network = BigInteger(1, bytes).and(allBits.xor(hostBits))
        val candidate = if (bits - prefix > 0) network.add(BigInteger.ONE) else network
        val encoded = candidate.toByteArray()
        val normalized = ByteArray(bytes.size)
        val copyLength = minOf(encoded.size, normalized.size)
        encoded.copyInto(normalized, normalized.size - copyLength, encoded.size - copyLength)
        return InetAddress.getByAddress(normalized).hostAddress
    }

    internal companion object {
        const val UNREACHABLE = -1L
        private const val DNS_PORT = 53
        private const val PROBE_TIMEOUT_MILLIS = 1_500
        private const val MAX_PING_RESOLVERS = 8
        private const val MAX_DNS_PACKET_BYTES = 4_096
        private const val MAX_DOMAIN_LENGTH = 253
        private const val NANOS_PER_MILLI = 1_000_000L
        private val CIDR_RESOLVER = Regex("^(.+)/(\\d{1,3})(?::(\\d{1,5}))?$")

        internal fun buildDnsQuery(id: Int, domain: String): ByteArray {
            require(id in 0..0xffff)
            val output = ByteArrayOutputStream()
            DataOutputStream(output).use { data ->
                data.writeShort(id)
                data.writeShort(0x0100) // recursion desired
                data.writeShort(1) // one question
                data.writeShort(0)
                data.writeShort(0)
                data.writeShort(0)
                domain.split('.').forEach { label ->
                    val bytes = label.toByteArray(Charsets.US_ASCII)
                    require(bytes.isNotEmpty() && bytes.size <= 63)
                    data.writeByte(bytes.size)
                    data.write(bytes)
                }
                data.writeByte(0)
                data.writeShort(1) // A
                data.writeShort(1) // IN
            }
            return output.toByteArray()
        }

        internal fun isDnsResponse(packet: ByteArray, length: Int, expectedId: Int): Boolean {
            if (length < 12) return false
            val id = ((packet[0].toInt() and 0xff) shl 8) or (packet[1].toInt() and 0xff)
            val flags = ((packet[2].toInt() and 0xff) shl 8) or (packet[3].toInt() and 0xff)
            val questions = ((packet[4].toInt() and 0xff) shl 8) or (packet[5].toInt() and 0xff)
            return id == expectedId && flags and 0x8000 != 0 && questions == 1
        }
    }
}
