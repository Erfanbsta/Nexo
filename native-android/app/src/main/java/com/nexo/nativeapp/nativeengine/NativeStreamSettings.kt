package com.nexo.nativeapp.nativeengine

import org.json.JSONArray
import org.json.JSONObject

/**
 * Builds Xray streamSettings from the parameter names used by share links, for every converter.
 *
 * Unknown parameters are ignored, as other clients do. `allowInsecure` is also ignored:
 * certificate verification is never switched off, and `pcs` (pinned certificate) is honoured.
 */
internal object NativeStreamSettings {
    private val FINGERPRINTS = setOf(
        "chrome", "firefox", "safari", "ios", "android", "edge", "360", "qq",
        "random", "randomized", "randomizednoalpn", "unsafe",
    )
    private val KCP_OPTIONS = listOf(
        "mtu" to 21L..4_294_967_295L,
        "tti" to 10L..1000L,
        "uplinkCapacity" to 0L..4_294_967_295L,
        "downlinkCapacity" to 0L..4_294_967_295L,
        "cwndMultiplier" to 1L..4_294_967_295L,
        "maxSendingWindow" to 1L..4_294_967_295L,
    )
    private val XHTTP_MODES = setOf("auto", "packet-up", "stream-up", "stream-one")

    fun network(params: Map<String, String>, label: String): String {
        fun normalize(raw: String): String? = when (val value = raw.trim().lowercase()) {
            "" -> null
            "tcp", "raw" -> "tcp"
            "ws", "websocket" -> "ws"
            "grpc", "gun" -> "grpc"
            "httpupgrade" -> "httpupgrade"
            "xhttp", "splithttp" -> "xhttp"
            "kcp", "mkcp" -> "kcp"
            else -> throw IllegalArgumentException("Unsupported $label transport '${safe(value)}'.")
        }
        val type = normalize(params["type"].orEmpty())
        val network = normalize(params["network"].orEmpty())
        require(type == null || network == null || type == network) {
            "Conflicting $label network options."
        }
        return type ?: network ?: "tcp"
    }

    fun security(params: Map<String, String>, default: String): String =
        params["security"].orEmpty().lowercase().ifEmpty { default }

    fun build(params: Map<String, String>, serverHost: String, label: String, defaultSecurity: String = "none"): JSONObject {
        fun value(key: String): String? = params[key]?.takeIf { it.isNotBlank() }
        val network = network(params, label)
        val security = security(params, defaultSecurity)
        require(security in setOf("none", "tls", "reality")) { "Unsupported $label security '${safe(security)}'." }
        require(security != "reality" || network in setOf("tcp", "grpc", "xhttp")) {
            "Xray supports REALITY only with TCP, gRPC or XHTTP."
        }
        val stream = JSONObject().put("network", if (network == "kcp") "mkcp" else network).put("security", security)
        val host = value("host")
        val path = value("path")
        require((host?.length ?: 0) <= 2048 && (path?.length ?: 0) <= 4096) { "$label transport host or path is too long." }
        val headerType = value("headertype")?.lowercase() ?: "none"

        when (network) {
            "tcp" -> {
                require(headerType in setOf("none", "http")) { "Unsupported $label TCP header type." }
                if (headerType == "http") {
                    val request = JSONObject().put("path", list(path ?: "/"))
                    host?.let { request.put("headers", JSONObject().put("Host", list(it))) }
                    stream.put("tcpSettings", JSONObject().put("header", JSONObject().put("type", "http").put("request", request)))
                }
            }
            "ws" -> {
                val ws = JSONObject()
                path?.let { ws.put("path", it) }
                host?.let { ws.put("headers", JSONObject().put("Host", it)) }
                stream.put("wsSettings", ws)
            }
            "grpc" -> {
                val grpc = JSONObject()
                    .put("serviceName", value("servicename") ?: path.orEmpty())
                    .put("multiMode", value("mode").equals("multi", ignoreCase = true))
                value("authority")?.let { grpc.put("authority", it) }
                stream.put("grpcSettings", grpc)
            }
            "httpupgrade" -> {
                val upgrade = JSONObject()
                path?.let { upgrade.put("path", it) }
                host?.let { upgrade.put("host", it) }
                stream.put("httpupgradeSettings", upgrade)
            }
            "xhttp" -> {
                val xhttp = JSONObject()
                path?.let { xhttp.put("path", it) }
                host?.let { xhttp.put("host", it) }
                value("mode")?.lowercase()?.let {
                    require(it in XHTTP_MODES) { "Unsupported $label XHTTP mode." }
                    xhttp.put("mode", it)
                }
                value("extra")?.let { xhttp.put("extra", json(it, "$label XHTTP extra")) }
                stream.put("xhttpSettings", xhttp)
            }
            "kcp" -> {
                val kcp = JSONObject()
                for ((key, range) in KCP_OPTIONS) {
                    val text = value(key.lowercase()) ?: continue
                    val number = requireNotNull(text.toLongOrNull()) { "$label mKCP $key must be an integer." }
                    require(number in range) { "$label mKCP $key is outside the supported range." }
                    kcp.put(key, number)
                }
                stream.put("kcpSettings", kcp)
                // Header and seed obfuscation live in Xray's finalmask.
                val header = when (headerType) {
                    "none" -> ""
                    "srtp", "utp", "dtls", "wireguard", "dns" -> headerType
                    "wechat-video", "wechat" -> "wechat"
                    else -> throw IllegalArgumentException("Unsupported $label mKCP header type.")
                }
                val seed = value("seed")
                if (header.isNotEmpty() || seed != null) {
                    stream.put("finalmask", JSONObject().put("udp", JSONArray().put(
                        JSONObject().put("type", "mkcp-legacy")
                            .put("settings", JSONObject().put("header", header).put("value", seed.orEmpty())),
                    )))
                }
            }
        }
        value("fm")?.let { customFinalMask ->
            val parsed = json(customFinalMask, "$label finalmask")
            val generated = stream.optJSONObject("finalmask")
            if (generated == null) {
                stream.put("finalmask", parsed)
            } else {
                mergeFinalMask(generated, parsed, label)
            }
        }

        val fingerprint = value("fp")?.also {
            require(it.lowercase() in FINGERPRINTS || it.lowercase().startsWith("hello")) { "Unsupported TLS fingerprint." }
        }
        val sni = value("sni")
        val peer = value("peer")
        require(sni == null || peer == null || sni.equals(peer, ignoreCase = true)) { "$label sni and peer options conflict." }
        if (security == "tls") {
            val tls = JSONObject()
            (sni ?: peer ?: host?.substringBefore(',')?.trim())?.let { tls.put("serverName", it) }
            fingerprint?.let { tls.put("fingerprint", it) }
            value("alpn")?.let { alpn ->
                val values = alpn.split(',')
                require(values.all { it.isNotBlank() && it.length <= 255 }) { "Malformed ALPN list." }
                tls.put("alpn", JSONArray(values))
            }
            value("ech")?.let { tls.put("echConfigList", it) }
            value("pcs")?.let { tls.put("pinnedPeerCertSha256", it) }
            value("vcn")?.let { tls.put("verifyPeerCertByName", it) }
            stream.put("tlsSettings", tls)
        }
        if (security == "reality") {
            val reality = JSONObject()
            val publicKey = requireNotNull(value("pbk")) { "Reality $label link is missing the public key (pbk)." }
            val serverName = requireNotNull(sni ?: peer) { "Reality $label link is missing SNI (sni)." }
            reality.put("publicKey", publicKey).put("serverName", serverName).put("fingerprint", fingerprint ?: "chrome")
            value("sid")?.let {
                require(it.length <= 16 && it.length % 2 == 0 && it.matches(Regex("[0-9a-fA-F]+"))) {
                    "Reality short ID must be an even-length hexadecimal value of at most 16 characters."
                }
                reality.put("shortId", it)
            }
            value("spx")?.let { reality.put("spiderX", it) }
            value("pqv")?.let { reality.put("mldsa65Verify", it) }
            stream.put("realitySettings", reality)
        }
        return stream
    }

    /**
     * mKCP's legacy header/seed mapping and user-supplied FinalMask both occupy
     * streamSettings.finalmask. Merge the independent TCP/UDP mask lists instead
     * of replacing one with the other; reject malformed/conflicting fields rather
     * than silently dropping an imported setting.
     */
    private fun mergeFinalMask(existing: JSONObject, incoming: JSONObject, label: String) {
        val seen = mutableSetOf<String>()
        for (key in incoming.keys()) {
            val canonical = when (key.lowercase()) {
                "tcp" -> "tcp"
                "udp" -> "udp"
                "quicparams" -> "quicParams"
                else -> throw IllegalArgumentException("$label finalmask contains an unsupported field.")
            }
            require(seen.add(canonical.lowercase())) {
                "$label finalmask contains conflicting field aliases."
            }
            val incomingValue = incoming.opt(key)
            val existingKey = existing.keys().asSequence()
                .firstOrNull { it.equals(canonical, ignoreCase = true) }
            val existingValue = existingKey?.let(existing::opt)
                ?.takeUnless { it === JSONObject.NULL }
            when (canonical) {
                "tcp", "udp" -> {
                    require(incomingValue is JSONArray) {
                        "$label finalmask $canonical masks must be an array."
                    }
                    if (existingValue == null) {
                        existing.put(canonical, incomingValue)
                    } else {
                        require(existingValue is JSONArray) {
                            "$label finalmask $canonical masks conflict with generated settings."
                        }
                        for (index in 0 until incomingValue.length()) {
                            existingValue.put(incomingValue.opt(index))
                        }
                    }
                }
                "quicParams" -> {
                    require(incomingValue is JSONObject) {
                        "$label finalmask quicParams must be an object."
                    }
                    if (existingValue == null) {
                        existing.put(canonical, incomingValue)
                    } else {
                        require(existingValue is JSONObject) {
                            "$label finalmask quicParams conflict with generated settings."
                        }
                        for (parameter in incomingValue.keys()) {
                            require(existingValue.keys().asSequence().none { it.equals(parameter, ignoreCase = true) }) {
                                "$label finalmask has conflicting QUIC parameter values."
                            }
                            existingValue.put(parameter, incomingValue.opt(parameter))
                        }
                    }
                }
            }
        }
    }

    /** The config every share-link converter returns: the proxy plus a direct outbound. */
    fun config(protocol: String, settings: JSONObject, stream: JSONObject?): String {
        val outbound = JSONObject().put("tag", "proxy").put("protocol", protocol).put("settings", settings)
        stream?.let { outbound.put("streamSettings", it) }
        return JSONObject().put("log", JSONObject().put("access", "none").put("loglevel", "warning"))
            .put("outbounds", JSONArray().put(outbound).put(JSONObject().put("protocol", "freedom").put("tag", "direct")))
            .put("routing", JSONObject().put("domainStrategy", "AsIs")
                .put("rules", JSONArray().put(JSONObject().put("type", "field").put("outboundTag", "proxy").put("network", "tcp,udp"))))
            .toString()
    }

    /** Only short tokens are echoed in errors, so a mis-split credential can never be shown. */
    fun safe(value: String): String =
        if (value.length <= 32 && value.all { it.isLetterOrDigit() || it == '-' || it == '_' }) value else "?"

    private fun list(value: String) = JSONArray(value.split(',').map { it.trim() })

    private fun json(value: String, label: String): JSONObject =
        try { JSONObject(value) } catch (failure: Exception) {
            throw IllegalArgumentException("$label is not a JSON object.")
        }
}
