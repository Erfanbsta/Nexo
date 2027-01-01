package com.nexo.nativeapp.nativeengine

import org.json.JSONArray
import org.json.JSONObject
import java.security.SecureRandom

/** Builds the canonical session-scoped Xray config with its Android-owned TUN inbound. */
class NativeXrayConfigAssembler(
    private val secureRandom: SecureRandom = SecureRandom(),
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
        // Never trust profile-supplied runtime environment overrides. The app adds
        // only its private GeoData directory and service-owned TUN descriptor.
        config.remove("env")
        removeInsecureTlsFlags(config)
        canonicalize(config, setOf("inbounds", "outbounds", "routing", "fakedns", "dns", "api", "metrics", "log", "observatory", "burstObservatory"))
        require(!config.has("observatory") && !config.has("burstObservatory")) {
            "Imported Xray observatory services are not supported; Nexo does not own a health-check lifecycle."
        }
        require(!config.has("api")) {
            "Imported Xray API services are not supported; Nexo does not own an API listener."
        }
        require(!config.has("metrics")) {
            "Imported Xray metrics services are not supported; Nexo does not own a metrics listener."
        }
        if (config.has("log")) {
            val log = config.optJSONObject("log")
                ?: throw IllegalArgumentException("Xray log configuration must be an object.")
            canonicalize(log, setOf("access", "error", "logLevel", "dnsLog", "maskAddress"))
            for (destination in listOf("access", "error")) {
                val value = log.opt(destination)
                require(value == null || value is String && (value.isEmpty() || value == "none")) {
                    "File-based Xray $destination logs are not supported by Nexo."
                }
            }
            val level = log.opt("logLevel")
            require(level == null || level is String &&
                level.lowercase() in setOf("debug", "info", "warning", "error", "none")) {
                "Xray logLevel is unsupported."
            }
            val accessLog = log.opt("access")
            require(accessLog == "none" || level is String && level.equals("none", ignoreCase = true)) {
                "Xray access logging must be explicitly disabled for Nexo profiles."
            }
            val dnsLog = log.opt("dnsLog")
            require(dnsLog == null || dnsLog is Boolean) {
                "Xray dnsLog must be Boolean."
            }
            val maskAddress = log.opt("maskAddress")
            require(maskAddress == null || maskAddress is String) {
                "Xray maskAddress must be a string."
            }
        }
        val importedInbounds = config.opt("inbounds")
        require(importedInbounds == null || importedInbounds is JSONArray && importedInbounds.length() == 0) {
            "Imported Xray inbounds are not supported; Nexo owns the only VPN TUN inbound."
        }
        config.optJSONObject("dns")?.let { canonicalize(it, setOf("servers", "hosts", "clientIp", "tag", "queryStrategy", "script", "disableCache", "serveStale", "serveExpiredTTL", "disableFallback", "disableFallbackIfMatch", "enableParallelQuery", "useSystemHosts")) }
        NativeXrayDnsRoutingPolicy.validate(config)
        NativeXrayAddressPoolPolicy.validate(config)
        NativeXrayMultiplexPolicy.validate(config)
        if (dnsPolicy.serverAddress != null) applyDnsPolicy(config, dnsPolicy)
        config.optJSONArray("outbounds")?.let { outbounds ->
            for (index in 0 until outbounds.length()) {
                outbounds.optJSONObject(index)?.let { canonicalize(it, setOf("tag", "protocol")) }
            }
        }
        // Xray-core removed the nested vnext/servers outbound schema. Migrate
        // supported single-endpoint legacy profiles before the authoritative
        // libXray test; multi-endpoint configs fail closed instead of losing data.
        val migratedOutboundCount = config.optJSONArray("outbounds")
            ?.let(NativeXrayOutboundSettingsMigrator::migrate) ?: 0
        if (migratedOutboundCount > 0) {
            NativeDiagnosticsLogStore.info("Migrated legacy Xray outbound settings to flat schema (outbounds=$migratedOutboundCount).")
        }
        config.optJSONObject("routing")?.let { canonicalize(it, setOf("rules", "domainStrategy", "balancers", "script")) }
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
        require(inbounds.length() == 0) {
            "Imported Xray inbounds are not supported; Nexo owns the only VPN TUN inbound."
        }
        val inboundTag = generateUniqueTag(emptySet())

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
        // Like Xray itself, fall back to the first proxy outbound when none is tagged "proxy".
        val defaultOutbound = explicitlyNamedProxy ?: proxyCandidates.firstOrNull()
            ?: throw IllegalArgumentException("Native VPN ingress requires a proxy-capable outbound.")
        val outboundTag = (defaultOutbound.opt("tag") as? String)?.takeIf { it.isNotBlank() }
            ?: generateOutboundTag(outbounds).also { defaultOutbound.put("tag", it) }

        val directOutboundTag = if (customRoutingRules.any { it.action == NativeXrayRoutingRule.Action.DIRECT }) {
            resolvePolicyOutbound(outbounds, protocol = "freedom", preferredTag = "direct", prefix = DIRECT_OUTBOUND_TAG_PREFIX)
        } else null
        val blockOutboundTag = if (customRoutingRules.any { it.action == NativeXrayRoutingRule.Action.BLOCK }) {
            resolvePolicyOutbound(outbounds, protocol = "blackhole", preferredTag = "block", prefix = BLOCK_OUTBOUND_TAG_PREFIX)
        } else null

        val tunSettings = JSONObject()
            .put("name", "nexo")
            .put("mtu", mtu)
            .put("gateway", JSONArray().put("26.26.26.1/30").put("fd26:26:26::1/126"))
            .put("dns", JSONArray().put("10.0.85.53").put("fd26:26:26::53"))
        inbounds.put(
            JSONObject()
                .put("tag", inboundTag)
                .put("port", 0)
                .put("protocol", "tun")
                .put("settings", tunSettings)
                // TUN connections arrive addressed by IP. Without sniffing, domain and
                // GeoSite routing rules never match. routeOnly keeps the original IP as
                // the destination and uses the sniffed name for routing only.
                .put(
                    "sniffing",
                    JSONObject()
                        .put("enabled", true)
                        .put("destOverride", JSONArray().put("http").put("tls").put("quic"))
                        .put("routeOnly", true),
                ),
        )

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
        // the session's TUN catch-all. Otherwise the catch-all would shadow every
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
        // Last-resort proxy fallback for the native TUN ingress. It must be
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

        return NativeXraySessionConfig(config.toString(), mtu, inboundTag, outboundTag)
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

    /**
     * Xray no longer accepts allowInsecure and rejects the whole config because of it.
     * Dropping it keeps certificate verification on.
     */
    private fun removeInsecureTlsFlags(config: JSONObject) {
        val outbounds = config.optJSONArray("outbounds") ?: return
        for (index in 0 until outbounds.length()) {
            outbounds.optJSONObject(index)?.optJSONObject("streamSettings")
                ?.optJSONObject("tlsSettings")?.remove("allowInsecure")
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

    private fun generateUniqueTag(existing: Set<String>): String {
        repeat(MAX_TAG_ATTEMPTS) {
            val candidate = "$TUN_INBOUND_TAG_PREFIX${randomHex(TAG_BYTES)}"
            if (candidate !in existing) return candidate
        }
        throw IllegalStateException("A unique native TUN inbound tag could not be generated.")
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
        private const val TUN_INBOUND_TAG_PREFIX = "nexo-tun-"
        private const val OUTBOUND_TAG_PREFIX = "nexo-default-"
        private const val DNS_OUTBOUND_TAG_PREFIX = "nexo-system-dns-"
        private const val DIRECT_OUTBOUND_TAG_PREFIX = "nexo-direct-"
        private const val BLOCK_OUTBOUND_TAG_PREFIX = "nexo-block-"
        private const val VIRTUAL_DNS_SERVER = "10.0.85.53"
        private const val DEFAULT_PROXY_OUTBOUND_TAG = "proxy"
        private const val TAG_BYTES = 6
        private const val MAX_INPUT_CONFIG_BYTES = 2 * 1024 * 1024
        const val DEFAULT_TUN_MTU = 1500
        const val MIN_TUN_MTU = 1280
        const val MAX_TUN_MTU = 9000
        private const val MAX_TAG_ATTEMPTS = 16
        private val PROXY_OUTBOUND_PROTOCOLS = setOf(
            "http", "socks", "vless", "vmess", "trojan", "shadowsocks", "hysteria", "wireguard", "masque",
        )
        private const val HEX = "0123456789abcdef"
    }
}

/** Redacted, immutable session config shared by VPN and Proxy Only libXray runtimes. */
class NativeXraySessionConfig internal constructor(
    val json: String,
    val mtu: Int,
    private val nativeTunInboundTag: String = "",
    private val selectedProxyOutboundTag: String = "",
) {
    internal val latencyProbeOutboundTag: String get() = selectedProxyOutboundTag
    internal val tunInboundTag: String get() = nativeTunInboundTag

    /** Config-test uses the same native TUN inbound and routing as runtime, without a TUN FD. */
    fun xrayTestJson(): String = buildLibXrayConfig(tunFd = null, assetDirectory = null)

    fun libXrayTestJson(assetDirectory: String): String {
        require(assetDirectory.isNotBlank()) { "Xray asset directory is invalid." }
        return buildLibXrayConfig(tunFd = null, assetDirectory = assetDirectory)
    }

    fun libXrayTunJson(tunFd: Int, assetDirectory: String? = null): String {
        require(tunFd >= 0) { "Android TUN file descriptor is invalid." }
        return buildLibXrayConfig(tunFd = tunFd, assetDirectory = assetDirectory)
    }

    /** Standalone loopback proxy config; no Android TUN is created. */
    fun libXrayProxyOnlyJson(port: Int, assetDirectory: String): String {
        require(port in 1024..65535 && assetDirectory.isNotBlank())
        val config = JSONObject(json).also { it.remove("env") }
        config.put("inbounds", JSONArray().put(
            JSONObject().put("tag", PROXY_ONLY_INBOUND_TAG).put("listen", "127.0.0.1")
                .put("port", port).put("protocol", "socks")
                .put("settings", JSONObject().put("auth", "noauth").put("udp", true))
                .put("sniffing", JSONObject().put("enabled", true)
                    .put("destOverride", JSONArray().put("http").put("tls").put("quic"))
                    .put("routeOnly", true))
        ))
        val routing = config.optJSONObject("routing") ?: JSONObject().also { config.put("routing", it) }
        val oldRules = routing.optJSONArray("rules") ?: JSONArray()
        val rules = JSONArray()
        for (index in 0 until oldRules.length()) {
            val rule = oldRules.optJSONObject(index) ?: continue
            val tags = rule.optJSONArray("inboundTag")
            val scopedToTun = tags != null && (0 until tags.length()).any { tags.optString(it) == nativeTunInboundTag }
            // The canonical TUN catch-all is replaced by the Proxy Only
            // catch-all appended below. Keeping both would duplicate the same
            // route and make the fallback ordering harder to reason about.
            val isTunFallback = scopedToTun &&
                rule.length() == 3 &&
                rule.optString("type") == "field" &&
                tags?.length() == 1 &&
                rule.optString("outboundTag") == selectedProxyOutboundTag
            if (isTunFallback) continue
            if (scopedToTun) {
                val remapped = JSONObject(rule.toString())
                remapped.put("inboundTag", JSONArray().put(PROXY_ONLY_INBOUND_TAG))
                rules.put(remapped)
            } else {
                rules.put(rule)
            }
        }
        rules.put(JSONObject().put("type", "field")
            .put("inboundTag", JSONArray().put(PROXY_ONLY_INBOUND_TAG))
            .put("outboundTag", selectedProxyOutboundTag))
        routing.put("rules", rules)
        config.put("env", JSONObject().put("xray.location.asset", assetDirectory)
            .put("XRAY_LOCATION_ASSET", assetDirectory))
        return config.toString()
    }

    companion object { private const val PROXY_ONLY_INBOUND_TAG = "nexo-local-proxy" }

    private fun buildLibXrayConfig(tunFd: Int?, assetDirectory: String?): String {
        val config = JSONObject(json)
        val environment = config.optJSONObject("env") ?: JSONObject()
        tunFd?.let { environment.put("xray.tun.fd", it.toString()) }
        assetDirectory?.let { directory ->
            require(directory.isNotBlank()) { "Xray asset directory is invalid." }
            environment.put("xray.location.asset", directory)
            environment.put("XRAY_LOCATION_ASSET", directory)
        }
        if (environment.length() > 0) config.put("env", environment) else config.remove("env")
        return config.toString()
    }

    override fun toString(): String = "NativeXraySessionConfig(mtu=$mtu)"
}
