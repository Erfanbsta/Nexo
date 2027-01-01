package com.nexo.nativeapp.nativeengine

import org.json.JSONArray
import org.json.JSONObject
import java.math.BigInteger
import java.util.Locale

/**
 * Bounded preflight for the pinned Xray v26.12.31 DNS/router JSON contracts and Nexo's
 * session-owned TUN routing rules. Xray remains authoritative for deep semantics.
 */
internal object NativeXrayDnsRoutingPolicy {
    private val dnsQueryStrategies = setOf("useip", "use_ip", "use-ip", "useip4", "useipv4", "use_ip4", "use_ipv4", "use_ip_v4", "use-ip4", "use-ipv4", "use-ip-v4", "useip6", "useipv6", "use_ip6", "use_ipv6", "use_ip_v6", "use-ip6", "use-ipv6", "use-ip-v6", "usesys", "usesystem", "use_sys", "use_system", "use-sys", "use-system")
    private val routingStrategies = setOf("asis", "ipifnonmatch", "ipondemand")
    private val balancingStrategies = setOf("random", "roundrobin")

    fun validate(config: JSONObject) {
        require(!config.has("dns") || config.opt("dns") is JSONObject) {
            "Xray DNS section must be an object."
        }
        require(!config.has("routing") || config.opt("routing") is JSONObject) {
            "Xray routing section must be an object."
        }
        validateDns(config.optJSONObject("dns"))
        validateRouting(config.optJSONObject("routing"), config.optJSONArray("outbounds"))
    }

    private fun validateDns(dns: JSONObject?) {
        if (dns == null) return
        val queryStrategy = dns.opt("queryStrategy")
        require(queryStrategy == null || queryStrategy is String &&
            (queryStrategy.isEmpty() || queryStrategy.lowercase(Locale.ROOT) in dnsQueryStrategies)) {
            "Xray DNS queryStrategy is unsupported."
        }
        listOf("disableCache", "serveStale", "disableFallback", "disableFallbackIfMatch",
            "enableParallelQuery", "useSystemHosts").forEach { key ->
            val value = dns.opt(key)
            require(value == null || value is Boolean) { "Xray DNS $key must be Boolean." }
        }
        val ttl = dns.opt("serveExpiredTTL")
        require(ttl == null || isUInt32(ttl)) { "Xray DNS serveExpiredTTL is outside uint32 bounds." }
        val script = dns.opt("script")
        require(script == null || script is String) { "Xray DNS script must be a string." }
        val servers = dns.opt("servers")
        require(servers == null || servers is JSONArray) { "Xray DNS servers must be an array." }
        if (servers is JSONArray) {
            for (i in 0 until servers.length()) validateNameServer(servers.opt(i), i)
        }
        if (script is String && script.isNotEmpty()) {
            require(dns.opt("disableFallback") != true &&
                dns.opt("disableFallbackIfMatch") != true &&
                dns.opt("enableParallelQuery") != true) {
                "Xray DNS script cannot be combined with fallback controls or parallel queries."
            }
        }
        if (script is String && script.isNotEmpty() && servers is JSONArray) {
            for (i in 0 until servers.length()) {
                val server = servers.opt(i)
                if (server !is JSONObject) continue
                require(!hasNonEmpty(server, "domains") &&
                    server.opt("skipFallback") != true &&
                    server.opt("finalQuery") != true) {
                    "Xray DNS script cannot be combined with per-server domains, skipFallback or finalQuery."
                }
            }
        }
        val hosts = dns.opt("hosts")
        require(hosts == null || hosts is JSONObject) { "Xray DNS hosts must be an object." }
        if (hosts is JSONObject) validateHosts(hosts)
        val clientIp = dns.opt("clientIp")
        require(clientIp == null || clientIp is String) { "Xray DNS clientIp must be an IP string." }
        val tag = dns.opt("tag")
        require(tag == null || tag is String) { "Xray DNS tag must be a string." }
    }

    /**
     * Xray accepts a nameserver as an address string or as its advanced object form.
     * Validate the JSON envelope here; address/domain semantics remain with Xray.
     */
    private fun validateNameServer(value: Any?, index: Int) {
        when (value) {
            is String -> require(value.isNotBlank()) {
                "Xray DNS server at index $index must not be blank."
            }
            is JSONObject -> {
                val address = value.opt("address")
                require(address is String && address.isNotBlank()) {
                    "Xray DNS server at index $index requires a non-empty address."
                }
                listOf("id", "clientIp", "queryStrategy", "tag").forEach { key ->
                    require(!value.has(key) || value.opt(key) is String) {
                        "Xray DNS server $key must be a string."
                    }
                }
                val queryStrategy = value.opt("queryStrategy")
                require(queryStrategy == null || queryStrategy is String &&
                    (queryStrategy.isEmpty() || queryStrategy.lowercase(Locale.ROOT) in dnsQueryStrategies)) {
                    "Xray DNS server queryStrategy is unsupported."
                }
                listOf("skipFallback", "finalQuery", "disableCache", "serveStale").forEach { key ->
                    require(!value.has(key) || value.opt(key) is Boolean) {
                        "Xray DNS server $key must be Boolean."
                    }
                }
                listOf("domains", "expectedIPs", "expectIPs", "unexpectedIPs").forEach { key ->
                    require(!value.has(key) || isStringList(value.opt(key))) {
                        "Xray DNS server $key must be a string or an array of strings."
                    }
                }
                require(!value.has("port") || isUInt16(value.opt("port"))) {
                    "Xray DNS server port is outside uint16 bounds."
                }
                require(!value.has("timeoutMs") || isUInt64(value.opt("timeoutMs"))) {
                    "Xray DNS server timeoutMs is outside uint64 bounds."
                }
                require(!value.has("serveExpiredTTL") || isUInt32(value.opt("serveExpiredTTL"))) {
                    "Xray DNS server serveExpiredTTL is outside uint32 bounds."
                }
            }
            else -> throw IllegalArgumentException(
                "Xray DNS server at index $index must be an address string or object.",
            )
        }
    }

    private fun validateHosts(hosts: JSONObject) {
        for (key in hosts.keys()) {
            val value = hosts.opt(key)
            require((value is String && value.isNotBlank()) || isStringArray(value)) {
                "Xray DNS host mapping must be an address string or an array of strings."
            }
        }
    }

    private fun isStringList(value: Any?): Boolean = value is String || isStringArray(value)

    private fun isStringArray(value: Any?): Boolean {
        val array = value as? JSONArray ?: return false
        return (0 until array.length()).all { array.opt(it) is String }
    }

    private fun unsignedInteger(value: Any?, maximum: BigInteger): Boolean {
        val number = value as? Number ?: return false
        val literal = number.toString()
        if (!literal.matches(Regex("[0-9]+"))) return false
        val integer = runCatching { BigInteger(literal) }.getOrNull() ?: return false
        return integer <= maximum
    }

    private fun isUInt16(value: Any?): Boolean =
        unsignedInteger(value, BigInteger.valueOf(65_535L))

    private fun isUInt64(value: Any?): Boolean =
        unsignedInteger(value, BigInteger("18446744073709551615"))

    private fun validateRouting(routing: JSONObject?, outbounds: JSONArray?) {
        if (routing == null) return
        val strategy = routing.opt("domainStrategy")
        require(strategy == null || strategy is String &&
            (strategy.isEmpty() || strategy.lowercase(Locale.ROOT) in routingStrategies)) {
            "Xray routing domainStrategy is unsupported."
        }
        val script = routing.opt("script")
        require(script == null || script is String) { "Xray routing script must be a string." }
        val rules = routing.opt("rules")
        require(rules == null || rules is JSONArray) { "Xray routing rules must be an array." }
        val balancers = routing.opt("balancers")
        require(balancers == null || balancers is JSONArray) { "Xray balancers must be an array." }
        if (script is String && script.isNotEmpty()) {
            // Nexo always injects TUN DNS interception and catch-all field rules.
            // Pinned Xray forbids combining routing script with rules/domainStrategy.
            require((rules == null || (rules as JSONArray).length() == 0) && strategy == null) {
                "Xray routing script cannot be combined with Nexo's session routing rules or domainStrategy."
            }
            // Even a standalone script cannot express Nexo's mandatory TUN fallback safely.
            throw IllegalArgumentException("Routing scripts are not supported by the current Nexo TUN session policy.")
        }

        val outboundTags = mutableSetOf<String>()
        if (outbounds != null) for (i in 0 until outbounds.length()) {
            val outbound = outbounds.optJSONObject(i) ?: continue
            val tag = outbound.opt("tag") as? String
            if (!tag.isNullOrBlank()) require(outboundTags.add(tag)) { "Xray outbound tags must be unique." }
        }

        val balancerTags = mutableSetOf<String>()
        if (balancers is JSONArray) for (i in 0 until balancers.length()) {
            val balancer = balancers.optJSONObject(i)
                ?: throw IllegalArgumentException("Xray balancer at index $i must be an object.")
            val tag = balancer.opt("tag") as? String
            require(!tag.isNullOrBlank() && balancerTags.add(tag)) { "Xray balancer tags must be non-empty and unique." }
            val selectors = balancer.opt("selector")
            require(selectors is JSONArray && selectors.length() > 0) { "Xray balancer selector must be a non-empty array." }
            for (j in 0 until selectors.length()) {
                val selector = selectors.opt(j)
                require(selector is String && selector.isNotBlank()) {
                    "Xray balancer selectors must be non-empty strings."
                }
            }
            val strategyObject = balancer.opt("strategy")
            require(strategyObject == null || strategyObject is JSONObject) { "Xray balancer strategy must be an object." }
            if (strategyObject is JSONObject) {
                val type = strategyObject.opt("type")
                require(type == null || type is String &&
                    (type.isBlank() || type.lowercase(Locale.ROOT) in balancingStrategies)) {
                    "Xray balancer strategy type is unsupported."
                }
            }
            val fallback = balancer.opt("fallbackTag")
            require(fallback == null || fallback is String && fallback.isEmpty()) { "Xray balancer fallbackTag requires an observatory, which is not integrated into the native session lifecycle." }
        }

        if (rules is JSONArray) for (i in 0 until rules.length()) {
            val rule = rules.optJSONObject(i)
                ?: throw IllegalArgumentException("Xray routing rule at index $i must be an object.")
            val userLevel = rule.opt("userLevel")
            require(userLevel == null || isValidUserLevel(userLevel)) {
                "Xray routing userLevel must be an integer or a valid comma-separated uint16 range list."
            }
            val outboundTag = rule.opt("outboundTag")
            val balancerTag = rule.opt("balancerTag")
            // The pinned parser gives outboundTag precedence when both are present.
            // Preserve that behavior rather than inventing a different target rule.
            when {
                outboundTag is String && outboundTag.isNotBlank() ->
                    require(outboundTag in outboundTags) { "Xray routing rule references an unknown outboundTag." }
                balancerTag is String && balancerTag.isNotBlank() ->
                    require(balancerTag in balancerTags) { "Xray routing rule references an unknown balancerTag." }
                else -> throw IllegalArgumentException("Xray routing rule has no valid target.")
            }
        }
    }

    /**
     * Xray v26.12.31 models userLevel as PortList. Nexo removes profile-supplied
     * root env overrides, so env: references are deliberately not accepted here.
     */
    private fun isValidUserLevel(value: Any): Boolean = when (value) {
        is Number -> {
            val number = value.toDouble()
            number.isFinite() && number >= 0.0 && number <= 65_535.0 &&
                number == kotlin.math.floor(number)
        }
        is String -> {
            val entries = value.split(',')
            entries.isNotEmpty() && entries.all { raw ->
                val item = raw.trim()
                if (item.isEmpty()) {
                    false
                } else {
                    val parts = item.split('-')
                    if (parts.size !in 1..2) {
                        false
                    } else {
                        val start = parts[0].toLongOrNull()
                        val end = parts.getOrNull(1)?.toLongOrNull() ?: start
                        start != null && end != null &&
                            start in 0L..65_535L && end in start..65_535L
                    }
                }
            }
        }
        else -> false
    }

    private fun hasNonEmpty(value: JSONObject, key: String): Boolean {
        val item = value.opt(key)
        return when (item) {
            is JSONArray -> item.length() > 0
            is String -> item.isNotBlank()
            else -> item != null && item != JSONObject.NULL
        }
    }

    private fun isUInt32(value: Any): Boolean =
        unsignedInteger(value, BigInteger("4294967295"))
}
