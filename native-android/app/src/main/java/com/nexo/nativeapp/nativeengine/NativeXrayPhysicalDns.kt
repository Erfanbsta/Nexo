package com.nexo.nativeapp.nativeengine

import android.net.DnsResolver
import android.net.Network
import android.os.Build
import android.os.CancellationSignal
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.util.Locale
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** Performs DNS queries on a selected physical Android Network, never the VPN default route. */
internal object NativeXrayPhysicalDns {
    fun query(network: Network, query: ByteArray, allowedEndpointNames: Set<String>? = null): ByteArray {
        require(isQueryAllowed(query, allowedEndpointNames)) { "Physical DNS is unavailable for this query" }
        if (Build.VERSION.SDK_INT < 29) {
            return addressQuery(query) { network.getAllByName(it).map { address -> address.address } }
        }

        val completed = CountDownLatch(1)
        val cancellation = CancellationSignal()
        var answer: ByteArray? = null
        try {
            DnsResolver.getInstance().rawQuery(
                network,
                query,
                DnsResolver.FLAG_EMPTY,
                { executor -> executor.run() },
                cancellation,
                object : DnsResolver.Callback<ByteArray> {
                    override fun onAnswer(result: ByteArray, rcode: Int) {
                        answer = result
                        completed.countDown()
                    }

                    override fun onError(error: DnsResolver.DnsException) {
                        completed.countDown()
                    }
                },
            )
            check(completed.await(DNS_TIMEOUT_SECONDS, TimeUnit.SECONDS)) { "Physical DNS timeout" }
            return checkNotNull(answer) { "Physical DNS failed" }
        } finally {
            cancellation.cancel()
        }
    }

    /** null permits config-mode physical DNS; an empty set explicitly denies all physical DNS. */
    internal fun isQueryAllowed(query: ByteArray, allowedEndpointNames: Set<String>?): Boolean {
        if (query.size !in DNS_HEADER_BYTES..MAX_DNS_PACKET_BYTES) return false
        if (allowedEndpointNames == null) return true
        if (allowedEndpointNames.isEmpty()) return false
        return runCatching {
            fun u16(offset: Int) =
                ((query[offset].toInt() and 255) shl 8) or (query[offset + 1].toInt() and 255)

            require(query.size in 17..MAX_DNS_PACKET_BYTES)
            require((u16(2) and DNS_OPCODE_MASK) == 0)
            require(u16(4) == 1 && u16(6) == 0 && u16(8) == 0)
            var offset = DNS_HEADER_BYTES
            val labels = mutableListOf<String>()
            while (true) {
                require(offset < query.size)
                val size = query[offset++].toInt() and 255
                if (size == 0) break
                require(size in 1..63 && offset + size <= query.size)
                val label = String(query, offset, size, Charsets.US_ASCII)
                require(label.all { it in 'a'..'z' || it in 'A'..'Z' || it in '0'..'9' || it == '-' })
                labels.add(label)
                offset += size
            }
            require(offset + DNS_QUESTION_TRAILER_BYTES <= query.size)
            require(u16(offset) in SUPPORTED_ADDRESS_TYPES && u16(offset + 2) == DNS_CLASS_IN)
            offset += DNS_QUESTION_TRAILER_BYTES
            // Permit only an empty EDNS OPT record, not extra questions or data records.
            when (u16(10)) {
                0 -> require(offset == query.size)
                1 -> require(
                    offset + EDNS_EMPTY_RECORD_BYTES == query.size &&
                        query[offset].toInt() == 0 &&
                        u16(offset + 1) == DNS_TYPE_OPT &&
                        u16(offset + 9) == 0,
                )
                else -> throw IllegalArgumentException("Unexpected DNS records")
            }
            val name = labels.joinToString(".").lowercase(Locale.ROOT)
            require(name.length in 1..MAX_DNS_NAME_LENGTH)
            allowedEndpointNames.any { it.removeSuffix(".").lowercase(Locale.ROOT) == name }
        }.getOrDefault(false)
    }

    /** Android 23–28 exposes network-scoped address lookup only; non-address queries fail closed. */
    internal fun addressQuery(query: ByteArray, lookup: (String) -> List<ByteArray>): ByteArray {
        require(query.size >= DNS_HEADER_BYTES && query[4].toInt() == 0 && query[5].toInt() == 1)
        var offset = DNS_HEADER_BYTES
        val labels = mutableListOf<String>()
        while (true) {
            require(offset < query.size)
            val length = query[offset++].toInt() and 255
            if (length == 0) break
            require(length <= 63 && offset + length <= query.size)
            labels.add(String(query, offset, length, Charsets.US_ASCII))
            offset += length
        }
        require(offset + DNS_QUESTION_TRAILER_BYTES <= query.size)
        val type = ((query[offset].toInt() and 255) shl 8) or (query[offset + 1].toInt() and 255)
        val clazz = ((query[offset + 2].toInt() and 255) shl 8) or (query[offset + 3].toInt() and 255)
        offset += DNS_QUESTION_TRAILER_BYTES
        val supported = clazz == DNS_CLASS_IN && type in SUPPORTED_ADDRESS_TYPES
        val addresses = if (supported) {
            lookup(labels.joinToString(".")).filter { it.size == if (type == DNS_TYPE_A) IPV4_BYTES else IPV6_BYTES }
        } else {
            emptyList()
        }
        val bytes = ByteArrayOutputStream()
        DataOutputStream(bytes).use { output ->
            output.write(query, 0, 2)
            output.writeShort(if (supported) DNS_RESPONSE_FLAGS else DNS_NOT_IMPLEMENTED_FLAGS)
            output.writeShort(1)
            output.writeShort(addresses.size)
            output.writeInt(0)
            output.write(query, DNS_HEADER_BYTES, offset - DNS_HEADER_BYTES)
            addresses.forEach { address ->
                output.writeShort(DNS_NAME_POINTER)
                output.writeShort(type)
                output.writeShort(DNS_CLASS_IN)
                output.writeInt(0)
                output.writeShort(address.size)
                output.write(address)
            }
        }
        return bytes.toByteArray()
    }

    private const val DNS_TIMEOUT_SECONDS = 10L
    private const val MAX_DNS_PACKET_BYTES = 4096
    private const val DNS_HEADER_BYTES = 12
    private const val DNS_QUESTION_TRAILER_BYTES = 4
    private const val EDNS_EMPTY_RECORD_BYTES = 11
    private const val DNS_OPCODE_MASK = 0xf800
    private const val DNS_CLASS_IN = 1
    private const val DNS_TYPE_A = 1
    private const val DNS_TYPE_OPT = 41
    private const val DNS_NOT_IMPLEMENTED_FLAGS = 0x8184
    private const val DNS_RESPONSE_FLAGS = 0x8180
    private const val DNS_NAME_POINTER = 0xc00c
    private const val IPV4_BYTES = 4
    private const val IPV6_BYTES = 16
    private const val MAX_DNS_NAME_LENGTH = 253
    private val SUPPORTED_ADDRESS_TYPES = setOf(DNS_TYPE_A, 28)
}
