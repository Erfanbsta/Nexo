package com.nexo.nativeapp.nativeengine

import org.json.JSONArray
import org.json.JSONObject
import java.math.BigDecimal
import java.util.Locale

/**
 * Validates the pinned Xray SocketConfig JSON contract without claiming that
 * privileged or platform-specific socket options are available on Android.
 */
internal object NativeXraySocketPolicy {
    private val fields = setOf(
        "mark", "tcpFastOpen", "tproxy", "acceptProxyProtocol", "domainStrategy",
        "dialerProxy", "tcpKeepAliveInterval", "tcpKeepAliveIdle", "tcpCongestion",
        "tcpWindowClamp", "tcpMaxSeg", "penetrate", "tcpUserTimeout", "v6only",
        "interface", "tcpMptcp", "customSockopt", "addressPortStrategy",
        "happyEyeballs", "trustedXForwardedFor",
    )

    fun validate(stream: JSONObject) {
        val sockopt = field(stream, "sockopt") ?: return
        require(sockopt is JSONObject) { "Xray sockopt must be an object." }
        validateObject(sockopt)
    }

    private fun validateObject(value: JSONObject) {
        value.keys().forEach { key ->
            require(fields.any { it.equals(key, ignoreCase = true) }) { "Unsupported pinned Xray sockopt field." }
        }
        integer(value, "mark", Int.MIN_VALUE.toLong(), Int.MAX_VALUE.toLong())
        validateTfo(field(value, "tcpFastOpen"))
        enum(value, "tproxy", setOf("", "tproxy", "redirect"))
        bool(value, "acceptProxyProtocol")
        enum(value, "domainStrategy", DOMAIN_STRATEGIES)
        string(value, "dialerProxy")
        integer(value, "tcpKeepAliveInterval", Int.MIN_VALUE.toLong(), Int.MAX_VALUE.toLong())
        integer(value, "tcpKeepAliveIdle", Int.MIN_VALUE.toLong(), Int.MAX_VALUE.toLong())
        string(value, "tcpCongestion")
        integer(value, "tcpWindowClamp", Int.MIN_VALUE.toLong(), Int.MAX_VALUE.toLong())
        integer(value, "tcpMaxSeg", Int.MIN_VALUE.toLong(), Int.MAX_VALUE.toLong())
        bool(value, "penetrate")
        integer(value, "tcpUserTimeout", Int.MIN_VALUE.toLong(), Int.MAX_VALUE.toLong())
        bool(value, "v6only")
        string(value, "interface")
        bool(value, "tcpMptcp")
        enum(value, "addressPortStrategy", ADDRESS_PORT_STRATEGIES)
        field(value, "customSockopt")?.let(::validateCustomSockopts)
        field(value, "happyEyeballs")?.let(::validateHappyEyeballs)
        field(value, "trustedXForwardedFor")?.let(::validateStringArray)
    }

    private fun validateTfo(value: Any?) {
        if (value == null) return
        when (value) {
            is Boolean -> Unit
            is Number -> {
                val numeric = runCatching { BigDecimal(value.toString()) }.getOrNull()
                require(numeric != null && numeric >= BigDecimal(Int.MIN_VALUE)) {
                    "Xray tcpFastOpen must be a boolean or a finite number no lower than Int32 minimum."
                }
            }
            else -> throw IllegalArgumentException("Xray tcpFastOpen must be a boolean or integer.")
        }
    }

    private fun validateCustomSockopts(value: Any) {
        require(value is JSONArray) { "Xray customSockopt must be an array." }
        for (index in 0 until value.length()) {
            val item = value.opt(index)
            require(item is JSONObject) { "Xray customSockopt entries must be objects." }
            val allowed = setOf("system", "network", "level", "opt", "value", "type")
            item.keys().forEach { key -> require(allowed.any { it.equals(key, ignoreCase = true) }) { "Unsupported customSockopt field." } }
            listOf("system", "network", "level", "opt", "value", "type").forEach { key ->
                string(item, key)
            }
            val level = field(item, "level") as? String
            val option = field(item, "opt") as? String
            val rawValue = field(item, "value") as? String
            val type = field(item, "type") as? String
            require(!option.isNullOrEmpty()) { "customSockopt opt is required." }
            require(option.toLongOrNull() in Int.MIN_VALUE.toLong()..Int.MAX_VALUE.toLong()) {
                "customSockopt opt must be a signed integer string."
            }
            if (!level.isNullOrEmpty()) {
                require(level.toLongOrNull() in Int.MIN_VALUE.toLong()..Int.MAX_VALUE.toLong()) {
                    "customSockopt level must be a signed integer string."
                }
            }
            require(rawValue != null) { "customSockopt value is required." }
            require(type == "int" || type == "str") { "customSockopt type must be int or str." }
            if (type == "int") {
                require(rawValue.toLongOrNull() in Int.MIN_VALUE.toLong()..Int.MAX_VALUE.toLong()) {
                    "customSockopt integer value must be a signed integer string."
                }
            }
        }
    }

    private fun validateHappyEyeballs(value: Any) {
        require(value is JSONObject) { "Xray happyEyeballs must be an object." }
        val allowed = setOf("prioritizeIPv6", "tryDelayMs", "interleave", "maxConcurrentTry")
        value.keys().forEach { key -> require(allowed.any { it.equals(key, ignoreCase = true) }) { "Unsupported happyEyeballs field." } }
        bool(value, "prioritizeIPv6")
        unsignedInteger(value, "tryDelayMs")
        integer(value, "interleave", 0, UInt.MAX_VALUE.toLong())
        integer(value, "maxConcurrentTry", 0, UInt.MAX_VALUE.toLong())
    }

    private fun unsignedInteger(value: JSONObject, name: String) {
        val item = field(value, name) ?: return
        require(item is Number) { "Xray sockopt $name must be an unsigned integer." }
        val parsed = runCatching { BigDecimal(item.toString()) }.getOrNull()
        require(parsed != null && parsed.scale() <= 0 &&
            parsed >= BigDecimal.ZERO &&
            parsed <= BigDecimal("18446744073709551615")) {
            "Xray sockopt $name is outside its pinned uint64 range."
        }
    }

    private fun validateStringArray(value: Any) {
        require(value is JSONArray) { "Xray trustedXForwardedFor must be an array." }
        for (index in 0 until value.length()) {
            require(value.opt(index) is String) { "Xray trustedXForwardedFor entries must be strings." }
        }
    }

    private fun field(value: JSONObject, name: String): Any? {
        val matches = value.keys().asSequence().filter { it.equals(name, ignoreCase = true) }.toList()
        require(matches.size <= 1) { "Conflicting Xray sockopt field aliases." }
        return matches.singleOrNull()?.let(value::opt)?.takeUnless { it === JSONObject.NULL }
    }

    private fun string(value: JSONObject, name: String) {
        val item = field(value, name)
        require(item == null || item is String) { "Xray sockopt $name must be a string." }
    }

    private fun bool(value: JSONObject, name: String) {
        val item = field(value, name)
        require(item == null || item is Boolean) { "Xray sockopt $name must be a boolean." }
    }

    private fun enum(value: JSONObject, name: String, allowed: Set<String>) {
        val item = field(value, name) ?: return
        require(item is String && item.lowercase(Locale.ROOT) in allowed) {
            "Unsupported Xray sockopt $name value."
        }
    }

    private fun integer(
        value: JSONObject,
        name: String,
        min: Long,
        max: Long,
    ) {
        val item = field(value, name) ?: return
        require(item is Number) { "Xray sockopt $name must be an integer." }
        val parsed = item.toLongExactOrNull()
        require(parsed != null && parsed >= min && parsed <= max) {
            "Xray sockopt $name is outside its pinned integer range."
        }
    }

    private fun Number.toLongExactOrNull(): Long? = runCatching {
        BigDecimal(toString()).longValueExact()
    }.getOrNull()

    private val DOMAIN_STRATEGIES = setOf(
        "", "asis", "useip", "useipv4", "useipv6", "useipv4v6", "useipv6v4",
        "forceip", "forceipv4", "forceipv6", "forceipv4v6", "forceipv6v4",
    )
    private val ADDRESS_PORT_STRATEGIES = setOf(
        "", "none", "srvportonly", "srvaddressonly", "srvportandaddress",
        "txtportonly", "txtaddressonly", "txtportandaddress",
    )
}
