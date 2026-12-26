package com.nexo.nativeapp.nativeengine

import org.json.JSONArray
import org.json.JSONObject
import java.net.InetAddress
import java.net.ServerSocket
import java.security.SecureRandom

/**
 * Adds the private loopback SOCKS ingress required by the tun2socks forwarder.
 * The generated credentials are ephemeral and must only be written to app-private
 * files; neither the JSON nor the YAML config may be logged. The selected port is
 * checked by bind-and-release, so the eventual process owner must handle a bind race
 * by stopping the failed attempt and assembling a fresh session config.
 */
class NativeXrayConfigAssembler(
    private val secureRandom: SecureRandom = SecureRandom(),
    private val portAllocator: () -> Int = ::allocateLoopbackPort,
) {
    fun assemble(
        rawConfig: String,
        mtu: Int = DEFAULT_TUN_MTU,
        dnsPolicy: NativeXrayDnsPolicy = NativeXrayDnsPolicy.ProfileDefault,
        customRoutingRules: List<NativeXrayRoutingRule> = emptyList(),
    ): NativeXraySessionConfig {
        require(mtu in MIN_TUN_MTU..MAX_TUN_MTU) { "TUN MTU is outside the supported safe range." }
        require(rawConfig.isNotBlank()) { "Xray config is empty." }
        require(rawConfig.toByteArray(Charsets.UTF_8).size <= MAX_INPUT_CONFIG_BYTES) {
            "Xray config exceeds the session assembly size limit."
        }
        require(customRoutingRules.size <= NativeXrayRoutingPolicy.MAX_RULES) {
            "Too many custom routing rules."
        }
        val config = JSONObject(rawConfig)
        canonicalize(config, setOf("inbounds", "outbounds", "routing", "fakedns", "dns"))
        config.optJSONObject("dns")?.let { canonicalize(it, setOf("servers", "hosts")) }
        NativeXrayAddressPoolPolicy.validate(config)
        if (dnsPolicy.serverAddress != null) applyDnsPolicy(config, dnsPolicy)
        config.optJSONArray("inbounds")?.let { inbounds ->
            for (index in 0 until inbounds.length()) {
                inbounds.optJSONObject(index)?.let { canonicalize(it, setOf("tag", "protocol", "listen", "port", "settings")) }
            }
        }
        config.optJSONArray("outbounds")?.let { outbounds ->
            for (index in 0 until outbounds.length()) {
                outbounds.optJSONObject(index)?.let { canonicalize(it, setOf("tag", "protocol")) }
            }
        }
        config.optJSONObject("routing")?.let { canonicalize(it, setOf("rules")) }
        val outbounds = config.optJSONArray("outbounds")
            ?: throw IllegalArgumentException("Xray config has no outbound list.")
        require(outbounds.length() > 0) { "Xray config has no outbound entries." }
        val outboundTags = mutableSetOf<String>()
        for (index in 0 until outbounds.length()) {
            val outbound = outbounds.optJSONObject(index)
                ?: throw IllegalArgumentException("Xray outbound at index $index is invalid.")
            require(outbound.optString("protocol").isNotBlank()) {
                "Xray outbound at index $index has no protocol."
            }
            val tag = (outbound.opt("tag") as? String)?.takeIf { it.isNotBlank() }
            require(tag == null || outboundTags.add(tag)) {
                "Xray outbound tags must be unique."
            }
        }

        val inbounds = when {
            !config.has("inbounds") -> JSONArray().also { config.put("inbounds", it) }
            config.opt("inbounds") is JSONArray -> config.getJSONArray("inbounds")
            else -> throw IllegalArgumentException("Xray inbound list is invalid.")
        }
        val inboundTags = mutableSetOf<String>()
        for (index in 0 until inbounds.length()) {
            val inbound = inbounds.optJSONObject(index)
                ?: throw IllegalArgumentException("Xray inbound at index $index is invalid.")
            require(inbound.optString("protocol").isNotBlank()) {
                "Xray inbound at index $index has no protocol."
            }
            val tag = (inbound.opt("tag") as? String)?.takeIf { it.isNotBlank() }
            require(tag == null || inboundTags.add(tag)) {
                "Xray inbound tags must be unique."
            }
            // Every imported Xray inbound must declare a valid listening port/range.
            require(parseInboundPortRange(inbound.opt("port")) != null) {
                "Xray inbound at index $index has no valid listening port."
            }
        }
        // Validate imported inbounds before allocating the local session port.
        val port = (0 until MAX_PORT_ATTEMPTS).firstNotNullOfOrNull {
            portAllocator().takeIf { candidate ->
                candidate in 1..65_535 && (0 until inbounds.length()).none { index ->
                    inboundUsesPort(inbounds.optJSONObject(index)?.opt("port"), candidate)
                }
            }
        } ?: throw IllegalStateException("A free loopback SOCKS port could not be allocated.")
        val inboundTag = generateUniqueTag(inboundTags)
        val username = randomHex(CREDENTIAL_BYTES)
        val password = randomHex(CREDENTIAL_BYTES)

        // A profile may place a direct/freedom outbound first. The VPN ingress
        // must never silently fall back to a direct or block outbound: doing so can
        // bypass the selected proxy while Android still reports an active VPN.
        // If there is no proxy-capable outbound, reject this profile fail-closed.
        val proxyCandidates = (0 until outbounds.length())
            .map { outbounds.optJSONObject(it) ?: throw IllegalArgumentException("Xray outbound at index $it is invalid.") }
            .filter { it.optString("protocol").lowercase() in PROXY_OUTBOUND_PROTOCOLS }
        val explicitlyNamedProxy = proxyCandidates.singleOrNull {
            (it.opt("tag") as? String) == DEFAULT_PROXY_OUTBOUND_TAG
        }
        val defaultOutbound = explicitlyNamedProxy ?: proxyCandidates.singleOrNull()
            ?: throw IllegalArgumentException(
                "Native VPN ingress requires exactly one proxy-capable outbound or an explicit '$DEFAULT_PROXY_OUTBOUND_TAG' tag."
            )
        val outboundTag = (defaultOutbound.opt("tag") as? String)?.takeIf { it.isNotBlank() }
            ?: generateOutboundTag(outbounds).also { defaultOutbound.put("tag", it) }

        val directOutboundTag = if (customRoutingRules.any { it.action == NativeXrayRoutingRule.Action.DIRECT }) {
            resolvePolicyOutbound(outbounds, protocol = "freedom", preferredTag = "direct", prefix = DIRECT_OUTBOUND_TAG_PREFIX)
        } else null
        val blockOutboundTag = if (customRoutingRules.any { it.action == NativeXrayRoutingRule.Action.BLOCK }) {
            resolvePolicyOutbound(outbounds, protocol = "blackhole", preferredTag = "block", prefix = BLOCK_OUTBOUND_TAG_PREFIX)
        } else null

        val socksInbound = JSONObject()
            .put("tag", inboundTag)
            .put("listen", LOOPBACK_ADDRESS)
            .put("port", port)
            .put("protocol", "socks")
            .put(
                "settings",
                JSONObject()
                    .put("auth", "password")
                    .put(
                        "accounts",
                        JSONArray().put(JSONObject().put("user", username).put("pass", password)),
                    )
                    .put("udp", true)
                    .put("ip", LOOPBACK_ADDRESS)
                    .put("userLevel", 0),
            )
        inbounds.put(socksInbound)

        val routing = when {
            !config.has("routing") -> JSONObject().also { config.put("routing", it) }
            config.opt("routing") is JSONObject -> config.getJSONObject("routing")
            else -> throw IllegalArgumentException("Xray routing section is invalid.")
        }
        val existingRules = when {
            !routing.has("rules") -> JSONArray()
            routing.opt("rules") is JSONArray -> routing.getJSONArray("rules")
            else -> throw IllegalArgumentException("Xray routing rules are invalid.")
        }
        // JSONArray.put(index, value) replaces an existing element on Android;
        // build a fresh array so the session rules never erase imported policy.
        val rules = JSONArray()
        // Xray evaluates routing rules in order. The virtual-DNS exception must
        // remain first, but imported profile and user-customized rules must run before
        // the session's SOCKS catch-all. Otherwise the catch-all would shadow every
        // custom domain/IP/GeoIP/GeoSite rule and silently disable split routing.
        // Keep imported rules byte-for-byte and in their original order.
        // System DNS uses the upstream Android virtual resolver address. Only A/AAAA
        // are sent to Xray's existing root DNS client; unsupported record types are
        // refused rather than sent to a public resolver or the physical network.
        val dnsOutboundTag = generateUniqueOutboundTag(outbounds)
        rules.put(
            0,
            JSONObject()
                .put("type", "field")
                .put("inboundTag", JSONArray().put(inboundTag))
                .put("ip", JSONArray().put("$VIRTUAL_DNS_SERVER/32"))
                .put("port", "53")
                .put("network", "tcp,udp")
                .put("outboundTag", dnsOutboundTag),
        )
        // Explicit Native user policy is scoped to the generated TUN ingress and
        // precedes imported profile rules. Imported rules remain untouched and ordered.
        customRoutingRules.forEach { customRule ->
            val targetTag = when (customRule.action) {
                NativeXrayRoutingRule.Action.PROXY -> outboundTag
                NativeXrayRoutingRule.Action.DIRECT -> requireNotNull(directOutboundTag)
                NativeXrayRoutingRule.Action.BLOCK -> requireNotNull(blockOutboundTag)
            }
            rules.put(
                JSONObject()
                    .put("type", "field")
                    .put("inboundTag", JSONArray().put(inboundTag))
                    .put(customRule.field, JSONArray().put(customRule.value))
                    .put("outboundTag", targetTag),
            )
        }
        for (index in 0 until existingRules.length()) {
            rules.put(existingRules.get(index))
        }
        // Last-resort proxy fallback for the private SOCKS ingress. It must be
        // after imported routing policy so explicit user choices take precedence.
        rules.put(
            JSONObject()
                .put("type", "field")
                .put("inboundTag", JSONArray().put(inboundTag))
                .put("outboundTag", outboundTag),
        )
        routing.put("rules", rules)

        outbounds.put(
            JSONObject()
                .put("tag", dnsOutboundTag)
                .put("protocol", "dns")
                .put(
                    "settings",
                    JSONObject().put(
                        "rules",
                        JSONArray()
                            .put(JSONObject().put("action", "hijack").put("qType", "28"))
                            .put(JSONObject().put("action", "hijack").put("qType", "1"))
                            .put(JSONObject().put("action", "return").put("rCode", 5)),
                    ),
                ),
        )

        return NativeXraySessionConfig(config.toString(), port, username, password, mtu, inboundTag, outboundTag)
    }


    /**
     * Applies only an explicit user-selected resolver. ProfileDefault never calls
     * this method, preserving every imported DNS server and policy field.
     *
     * For hostname-based custom DoH endpoints, Xray's static DNS hosts map pins
     * the endpoint hostname to the validated numeric bootstrap IP while retaining
     * the hostname in the HTTPS URL for TLS certificate/SNI validation.
     */
    private fun applyDnsPolicy(config: JSONObject, policy: NativeXrayDnsPolicy) {
        val address = requireNotNull(policy.serverAddress)
        val dns = when {
            !config.has("dns") -> JSONObject().also { config.put("dns", it) }
            config.opt("dns") is JSONObject -> config.getJSONObject("dns")
            else -> throw IllegalArgumentException("Xray DNS section is invalid.")
        }
        canonicalize(dns, setOf("servers", "hosts"))
        dns.put("servers", JSONArray().put(address))

        val bootstrapHost = policy.bootstrapHost ?: return
        val bootstrapIp = requireNotNull(policy.bootstrapIp)
        val hosts = when {
            !dns.has("hosts") -> JSONObject().also { dns.put("hosts", it) }
            dns.opt("hosts") is JSONObject -> dns.getJSONObject("hosts")
            else -> throw IllegalArgumentException("Xray DNS hosts map is invalid.")
        }
        val existingKey = hosts.keys().asSequence().firstOrNull {
            it.removeSuffix(".").equals(bootstrapHost.removeSuffix("."), ignoreCase = true)
        }
        if (existingKey != null) {
            val existing = hosts.opt(existingKey)
            val matches = when (existing) {
                is String -> existing == bootstrapIp
                is JSONArray -> existing.length() == 1 && existing.optString(0) == bootstrapIp
                else -> false
            }
            require(matches) {
                "Custom DNS bootstrap conflicts with an imported Xray DNS host mapping."
            }
        } else {
            hosts.put(bootstrapHost, bootstrapIp)
        }
    }

    private fun canonicalize(value: JSONObject, fields: Set<String>) {
        val seen = mutableSetOf<String>()
        for (key in value.keys().asSequence().toList()) {
            val canonical = fields.firstOrNull { it.equals(key, ignoreCase = true) } ?: continue
            require(key.all { it.code < 128 }) { "Unsupported Xray config field spelling." }
            require(seen.add(canonical)) { "Conflicting Xray config field aliases." }
            if (key != canonical) {
                val child = value.get(key)
                value.remove(key)
                value.put(canonical, child)
            }
        }
    }

    private fun inboundUsesPort(value: Any?, candidate: Int): Boolean =
        parseInboundPortRange(value)?.contains(candidate) == true

    /** Null means the inbound has no port; malformed non-null values are rejected. */
    private fun parseInboundPortRange(value: Any?): IntRange? {
        if (value == null || value === JSONObject.NULL) return null
        val range = when (value) {
            is Number -> {
                val port = value.toInt()
                require(value.toDouble() == port.toDouble() && port in 1..65_535) {
                    "Xray inbound port is invalid."
                }
                port..port
            }
            is String -> {
                require(value.isNotBlank() && value.all { it.isDigit() || it == '-' }) {
                    "Xray inbound port range is invalid."
                }
                val parts = value.split('-')
                require(parts.size in 1..2 && parts.all { it.isNotEmpty() }) {
                    "Xray inbound port range is invalid."
                }
                val start = parts[0].toIntOrNull()
                val end = parts.getOrNull(1)?.toIntOrNull() ?: start
                require(start != null && end != null && start in 1..65_535 && end in start..65_535) {
                    "Xray inbound port range is invalid."
                }
                start..end
            }
            else -> throw IllegalArgumentException("Xray inbound port is invalid.")
        }
        return range
    }

    private fun generateUniqueTag(existing: Set<String>): String {
        repeat(MAX_TAG_ATTEMPTS) {
            val candidate = "$INBOUND_TAG_PREFIX${randomHex(TAG_BYTES)}"
            if (candidate !in existing) return candidate
        }
        throw IllegalStateException("A unique local SOCKS inbound tag could not be generated.")
    }

    private fun resolvePolicyOutbound(
        outbounds: JSONArray,
        protocol: String,
        preferredTag: String,
        prefix: String,
    ): String {
        val preferred = (0 until outbounds.length())
            .mapNotNull { outbounds.optJSONObject(it) }
            .firstOrNull { it.optString("tag") == preferredTag && it.optString("protocol") == protocol }
        if (preferred != null) return preferredTag

        val candidates = (0 until outbounds.length())
            .mapNotNull(outbounds::optJSONObject)
            .filter { it.optString("protocol") == protocol }
        if (candidates.size == 1) {
            val candidate = candidates.single()
            val existingTag = candidate.optString("tag").takeIf { it.isNotBlank() }
            if (existingTag != null) return existingTag
            return generateUniqueOutboundTag(outbounds, prefix).also { candidate.put("tag", it) }
        }

        val tag = generateUniqueOutboundTag(outbounds, prefix)
        outbounds.put(JSONObject().put("tag", tag).put("protocol", protocol))
        return tag
    }

    private fun generateUniqueOutboundTag(
        outbounds: JSONArray,
        prefix: String = DNS_OUTBOUND_TAG_PREFIX,
    ): String {
        val existing = (0 until outbounds.length())
            .mapNotNull { outbounds.optJSONObject(it)?.optString("tag") }
            .toSet()
        repeat(MAX_TAG_ATTEMPTS) {
            val candidate = "$prefix${randomHex(TAG_BYTES)}"
            if (candidate !in existing) return candidate
        }
        throw IllegalStateException("A unique Native policy outbound tag could not be generated.")
    }

    private fun generateOutboundTag(outbounds: JSONArray): String {
        val existing = (0 until outbounds.length()).mapNotNull { outbounds.optJSONObject(it)?.optString("tag") }.toSet()
        repeat(MAX_TAG_ATTEMPTS) {
            val candidate = "$OUTBOUND_TAG_PREFIX${randomHex(TAG_BYTES)}"
            if (candidate !in existing) return candidate
        }
        throw IllegalStateException("A unique default outbound tag could not be generated.")
    }

    private fun randomHex(byteCount: Int): String {
        val bytes = ByteArray(byteCount).also(secureRandom::nextBytes)
        return buildString(byteCount * 2) {
            bytes.forEach { value ->
                val unsigned = value.toInt() and 0xff
                append(HEX[unsigned ushr 4])
                append(HEX[unsigned and 0x0f])
            }
        }
    }

    companion object {
        private const val LOOPBACK_ADDRESS = "127.0.0.1"
        private const val INBOUND_TAG_PREFIX = "nexo-socks-"
        private const val OUTBOUND_TAG_PREFIX = "nexo-default-"
        private const val DNS_OUTBOUND_TAG_PREFIX = "nexo-system-dns-"
        private const val DIRECT_OUTBOUND_TAG_PREFIX = "nexo-direct-"
        private const val BLOCK_OUTBOUND_TAG_PREFIX = "nexo-block-"
        private const val VIRTUAL_DNS_SERVER = "10.0.85.53"
        private const val DEFAULT_PROXY_OUTBOUND_TAG = "proxy"
        private const val CREDENTIAL_BYTES = 32
        private const val TAG_BYTES = 6
        private const val MAX_INPUT_CONFIG_BYTES = 2 * 1024 * 1024
        const val DEFAULT_TUN_MTU = 1500
        const val MIN_TUN_MTU = 1280
        const val MAX_TUN_MTU = 9000
        private const val MAX_PORT_ATTEMPTS = 16
        private const val MAX_TAG_ATTEMPTS = 16
        private val PROXY_OUTBOUND_PROTOCOLS = setOf(
            "http", "socks", "vless", "vmess", "trojan", "shadowsocks", "hysteria", "wireguard", "masque",
        )
        private const val HEX = "0123456789abcdef"

        private fun allocateLoopbackPort(): Int =
            ServerSocket(0, 1, InetAddress.getByName(LOOPBACK_ADDRESS)).use { it.localPort }
    }
}

/** Redacted session handoff; do not log the JSON or the generated tun2socks YAML. */
class NativeXraySessionConfig internal constructor(
    val json: String,
    val localSocksPort: Int,
    private val localSocksUsername: String,
    private val localSocksPassword: String,
    val mtu: Int,
    private val localSocksInboundTag: String = "",
    private val selectedProxyOutboundTag: String = "",
) {
    internal val latencyProbeOutboundTag: String get() = selectedProxyOutboundTag
    internal val tunInboundTag: String get() = localSocksInboundTag

    /**
     * Converts the prepared session ingress to Xray's native Android TUN inbound.
     * The Android VpnService still owns interface addresses/routes; libXray receives
     * the service-owned descriptor through the root env contract.
     */
    fun libXrayTestJson(assetDirectory: String): String {
        require(assetDirectory.isNotBlank()) { "Xray asset directory is invalid." }
        val config = JSONObject(json)
        val environment = config.optJSONObject("env") ?: JSONObject()
        environment.put("xray.location.asset", assetDirectory)
        environment.put("XRAY_LOCATION_ASSET", assetDirectory)
        config.put("env", environment)
        return config.toString()
    }

    fun libXrayTunJson(tunFd: Int, assetDirectory: String? = null): String {
        require(tunFd >= 0) { "Android TUN file descriptor is invalid." }
        val config = JSONObject(json)
        val inbounds = config.optJSONArray("inbounds")
            ?: throw IllegalStateException("Prepared Xray config has no inbound list.")
        val index = (0 until inbounds.length()).firstOrNull { item ->
            inbounds.optJSONObject(item)?.optString("tag") == localSocksInboundTag
        } ?: throw IllegalStateException("Prepared Xray TUN ingress could not be found.")
        val tunSettings = JSONObject()
            .put("name", "nexo")
            .put("mtu", mtu)
            .put("gateway", JSONArray().put("26.26.26.1/30").put("fd26:26:26::1/126"))
            .put("dns", JSONArray().put("10.0.85.53"))
        inbounds.put(
            index,
            JSONObject()
                .put("tag", localSocksInboundTag)
                .put("port", 0)
                .put("protocol", "tun")
                .put("settings", tunSettings),
        )
        val environment = config.optJSONObject("env") ?: JSONObject()
        environment.put("xray.tun.fd", tunFd.toString())
        assetDirectory?.let { directory ->
            require(directory.isNotBlank()) { "Xray asset directory is invalid." }
            environment.put("xray.location.asset", directory)
            environment.put("XRAY_LOCATION_ASSET", directory)
        }
        config.put("env", environment)
        return config.toString()
    }

    /**
     * Creates a probe-only config that pins the generated local SOCKS ingress to
     * the selected proxy outbound. Imported routing rules remain untouched but
     * cannot accidentally send the latency endpoint through DIRECT/BLOCK.
     */
    fun latencyProbeJson(): String {
        val probeConfig = JSONObject(json)
        val routing = probeConfig.optJSONObject("routing")
            ?: JSONObject().also { probeConfig.put("routing", it) }
        val existingRules = routing.optJSONArray("rules") ?: JSONArray()
        val rules = JSONArray().put(
            JSONObject()
                .put("type", "field")
                .put("inboundTag", JSONArray().put(localSocksInboundTag))
                .put("outboundTag", selectedProxyOutboundTag),
        )
        for (index in 0 until existingRules.length()) {
            rules.put(existingRules.get(index))
        }
        routing.put("rules", rules)
        return probeConfig.toString()
    }

    @Deprecated("Active VPN sessions use libXray's native TUN inbound.")
    fun tun2SocksYaml(): String =
        "proxy: 'socks5://$localSocksUsername:$localSocksPassword@127.0.0.1:$localSocksPort'\n" +
            "mtu: $mtu\n" +
            "loglevel: error\n"

    internal fun <T> withSocksCredentials(block: (String, String) -> T): T =
        block(localSocksUsername, localSocksPassword)

    override fun toString(): String = "NativeXraySessionConfig(localSocksPort=$localSocksPort)"
}
