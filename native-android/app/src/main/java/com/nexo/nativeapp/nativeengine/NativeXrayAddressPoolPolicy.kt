package com.nexo.nativeapp.nativeengine

import org.json.JSONArray
import org.json.JSONObject
import java.math.BigDecimal
import java.net.InetAddress
import java.util.Locale

/**
 * Keeps imported Xray FakeDNS pools away from address ranges reserved by the
 * Native Android TUN and virtual system-DNS adapter.
 *
 * Parsing is numeric-only: InetAddress is called only after lexical validation,
 * so validating a profile never performs an OS DNS lookup.
 */
internal object NativeXrayAddressPoolPolicy {
    fun validate(config: JSONObject) {
        val engine = field(config, "fakedns") ?: return
        val pools = when (engine) {
            is JSONObject -> listOf(engine)
            is JSONArray -> (0 until engine.length()).map { index ->
                engine.optJSONObject(index)
                    ?: throw IllegalArgumentException("Invalid Xray FakeDNS pool.")
            }
            else -> throw IllegalArgumentException("Invalid Xray FakeDNS engine.")
        }
        val networks = pools.map { pool ->
            val cidr = field(pool, "ippool") as? String
                ?: throw IllegalArgumentException("Xray FakeDNS pool CIDR is missing.")
            val network = parseNetwork(cidr)
            val size = (field(pool, "poolsize") as? Number)?.toLongExactOrNull()
                ?: throw IllegalArgumentException("Xray FakeDNS pool size is invalid.")
            val hostBits = network.address.size * 8 - network.prefix
            // Xray needs at least one address unavailable for allocation (network /
            // broadcast semantics for IPv4); reject a pool that consumes the CIDR.
            val capacityExclusive = if (hostBits < Long.SIZE_BITS - 1) {
                1L shl hostBits
            } else {
                null
            }
            require(size in 1..Int.MAX_VALUE.toLong() && (capacityExclusive == null || size < capacityExclusive)) {
                "Xray FakeDNS pool size exceeds its address capacity."
            }
            require(RESERVED_NETWORKS.none(network::overlaps)) {
                "Xray FakeDNS pool overlaps a Native VPN reserved address range."
            }
            network
        }
        for (left in networks.indices) {
            for (right in left + 1 until networks.size) {
                require(!networks[left].overlaps(networks[right])) {
                    "Xray FakeDNS pools must not overlap each other."
                }
            }
        }
    }

    private fun Number.toLongExactOrNull(): Long? =
        runCatching { BigDecimal(toString()).longValueExact() }.getOrNull()

    private fun field(value: JSONObject, name: String): Any? {
        val matches = value.keys().asSequence().filter { normalize(it) == normalize(name) }.toList()
        require(matches.size <= 1) { "Conflicting Xray FakeDNS field aliases." }
        return matches.singleOrNull()?.let(value::opt)?.takeUnless { it === JSONObject.NULL }
    }

    private fun normalize(value: String): String =
        value.replace('ſ', 's').replace('K', 'k').lowercase(Locale.ROOT)

    private data class Network(val address: ByteArray, val prefix: Int) {
        fun overlaps(other: Network): Boolean {
            if (address.size != other.address.size) return false
            for (bit in 0 until minOf(prefix, other.prefix)) {
                val mask = 1 shl (7 - bit % 8)
                if ((address[bit / 8].toInt() and mask) != (other.address[bit / 8].toInt() and mask)) {
                    return false
                }
            }
            return true
        }
    }

    private fun parseNetwork(cidr: String): Network {
        val parts = cidr.split('/')
        require(parts.size == 2 && parts[1].matches(Regex("[0-9]+"))) {
            "Xray FakeDNS pool CIDR is invalid."
        }
        val rawAddress = parts[0]
        val parsed = parseNumericAddress(rawAddress)
        val address = if (rawAddress.contains(':') && parsed.size == 4) {
            ByteArray(10) + byteArrayOf(0xff.toByte(), 0xff.toByte()) + parsed
        } else parsed
        val prefix = parts[1].toIntOrNull()
            ?: throw IllegalArgumentException("Xray FakeDNS pool prefix is invalid.")
        require(prefix in 0..address.size * 8) { "Xray FakeDNS pool prefix is invalid." }
        return Network(address, prefix)
    }

    private fun parseNumericAddress(value: String): ByteArray {
        require(value.isNotBlank() && value.length <= 64 && '%' !in value) {
            "Xray FakeDNS pool address is invalid."
        }
        if (':' in value) {
            require(value.matches(Regex("[0-9A-Fa-f:.]+"))) {
                "Xray FakeDNS IPv6 pool address is invalid."
            }
            return InetAddress.getByName(value).address
        }
        require(value.matches(Regex("(?:[0-9]{1,3}\\.){3}[0-9]{1,3}"))) {
            "Xray FakeDNS IPv4 pool address is invalid."
        }
        val parts = value.split('.')
        val octets = parts.map { it.toIntOrNull() }
        require(
            octets.size == 4 &&
                octets.all { it != null && it in 0..255 } &&
                parts.indices.all { parts[it] == octets[it].toString() },
        ) { "Xray FakeDNS IPv4 pool address is invalid." }
        return octets.map { it!!.toByte() }.toByteArray()
    }

    private val RESERVED_NETWORKS: List<Network> by lazy {
        listOf(
            "10.0.85.0/24",
            "26.26.26.0/30",
            "fd26:26:26::/126",
            "fd00:198:18::/64",
            "::ffff:10.0.85.0/120",
            "::ffff:26.26.26.0/126",
        ).map(::parseNetwork)
    }
}
