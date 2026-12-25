package com.nexo.nativeapp.nativeengine

import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.io.IOException
import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit

/**
 * DNS resolver pinned to an eligible non-VPN Android Network. Network.getAllByName()
 * uses that Network's resolver configuration (including system Private DNS); it never
 * uses process-global InetAddress resolution. This is intentionally A/AAAA-only:
 * unsupported record types receive an empty NOERROR response, not an unsafe fallback.
 *
 * Calls are bounded by a small worker pool and a Future timeout. No raw query or
 * resolved address is logged. The owning service must close this resolver at teardown.
 */
internal class AndroidPhysicalNetworkDnsResolver(
    private val connectivity: ConnectivityManager,
    private val resolveNetwork: () -> Network?,
    private val timeoutMillis: Long = DEFAULT_TIMEOUT_MILLIS,
) : NativePhysicalNetworkDnsResolver, java.io.Closeable {

    private val workers = ThreadPoolExecutor(
        DNS_WORKER_COUNT,
        DNS_WORKER_COUNT,
        0L,
        TimeUnit.MILLISECONDS,
        ArrayBlockingQueue(DNS_QUEUE_CAPACITY),
        { task -> Thread(task, "nexo-physical-dns").apply { isDaemon = true } },
        ThreadPoolExecutor.AbortPolicy(),
    )

    init {
        require(timeoutMillis in 1..MAX_TIMEOUT_MILLIS)
    }

    override fun resolve(query: ByteArray): ByteArray {
        val question = NativeDnsWire.parseQuestion(query)
        val network = selectPhysicalNetwork()
            ?: throw IOException("No validated physical default Network is available.")
        val future = try {
            workers.submit<ByteArray> {
                val records = when (question.type) {
                    TYPE_A, TYPE_AAAA -> network.getAllByName(question.hostname)
                    else -> emptyArray()
                }
                buildResponse(query, question, records)
            }
        } catch (_: RejectedExecutionException) {
            throw IOException("Physical Network DNS resolver is at capacity.")
        }
        return try {
            future.get(timeoutMillis, TimeUnit.MILLISECONDS)
        } catch (e: InterruptedException) {
            future.cancel(true)
            Thread.currentThread().interrupt()
            throw IOException("Physical Network DNS resolution was interrupted.", e)
        } catch (e: java.util.concurrent.TimeoutException) {
            future.cancel(true)
            throw IOException("Physical Network DNS resolution timed out.", e)
        } catch (e: java.util.concurrent.ExecutionException) {
            throw IOException("Physical Network DNS resolution failed.", e.cause ?: e)
        }
    }

    private fun selectPhysicalNetwork(): Network? {
        val network = resolveNetwork()
        val capabilities = network?.let(connectivity::getNetworkCapabilities)
        val eligible = capabilities?.let {
            NativeVpnUnderlyingNetworkPolicy.isEligiblePhysicalDnsNetwork(
                hasInternet = it.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET),
                isValidated = it.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED),
                isVpnTransport = it.hasTransport(NetworkCapabilities.TRANSPORT_VPN),
            )
        } == true
        return network.takeIf { eligible }
    }

    private fun buildResponse(query: ByteArray, question: NativeDnsWire.Question, records: Array<InetAddress>): ByteArray {
        val answers = records.filter { address ->
            (question.type == TYPE_A && address is Inet4Address) ||
                (question.type == TYPE_AAAA && address is Inet6Address)
        }.take(MAX_ANSWERS)
        val output = ByteArrayOutputStream(query.size + answers.size * 32)
        DataOutputStream(output).use { out ->
            out.writeShort(u16(query, 0))
            out.writeShort(0x8180) // standard recursive response, successful
            out.writeShort(1)
            out.writeShort(answers.size)
            out.writeShort(0)
            out.writeShort(0)
            out.write(query, 12, question.end - 12)
            answers.forEach { address ->
                val bytes = address.address
                out.writeShort(0xc00c) // owner name points to the echoed QNAME
                out.writeShort(question.type)
                out.writeShort(1) // IN
                out.writeInt(RECORD_TTL_SECONDS)
                out.writeShort(bytes.size)
                out.write(bytes)
            }
        }
        val response = output.toByteArray()
        if (response.size > NativeProtectedSocketProtocol.MAX_DNS_MESSAGE_BYTES) {
            throw IOException("Physical DNS response exceeds broker frame limit.")
        }
        NativeDnsWire.validateResponse(query, response)
        return response
    }

    override fun close() {
        workers.shutdownNow()
    }

    /** Bounded teardown check for the service-owned resource group. */
    fun awaitClosed(timeoutMillis: Long): Boolean {
        require(timeoutMillis in 0..MAX_CLOSE_TIMEOUT_MILLIS)
        return workers.awaitTermination(timeoutMillis, TimeUnit.MILLISECONDS)
    }

    private fun u16(bytes: ByteArray, offset: Int): Int =
        ((bytes[offset].toInt() and 0xff) shl 8) or (bytes[offset + 1].toInt() and 0xff)

    companion object {
        private const val TYPE_A = 1
        private const val TYPE_AAAA = 28
        private const val DNS_WORKER_COUNT = 2
        private const val DNS_QUEUE_CAPACITY = 4
        private const val MAX_ANSWERS = 32
        private const val RECORD_TTL_SECONDS = 60
        private const val DEFAULT_TIMEOUT_MILLIS = 8_000L
        private const val MAX_TIMEOUT_MILLIS = 12_000L
        private const val MAX_CLOSE_TIMEOUT_MILLIS = 3_000L
    }
}
