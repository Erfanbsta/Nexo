package com.nexo.nativeapp.nativeengine

import com.nexo.nativeapp.migration.ProfileLinkParser
import com.nexo.nativeapp.migration.VlessEncryptionValidator
import org.json.JSONArray
import org.json.JSONObject
import java.net.URI
import java.net.URLDecoder

/**
 * Converts supported VLESS share URIs into a minimal Xray client config.
 * Deliberately rejects unsupported transports/security rather than silently
 * creating a profile that would connect differently from the user's intent.
 */
object NativeVlessConfigConverter {
    const val MAX_LINK_LENGTH = 16_384

    fun convert(link: String): String {
        val raw = link.trim()
        require(raw.length in 1..MAX_LINK_LENGTH) { "VLESS link is empty or too large." }
        val parsed = ProfileLinkParser.parse(raw)
        val uri = NativeShareUri.parse(raw)
        require(uri.scheme.equals("vless", true)) { "Only VLESS share links are supported by this converter." }
        val host = uri.host?.takeIf { it.isNotBlank() } ?: error("VLESS link has no server host.")
        require(uri.port in 1..65535) { "VLESS link has an invalid server port." }
        val uuid = uri.rawUserInfo?.takeIf { it.isNotBlank() } ?: error("VLESS link has no UUID.")
        require(uuid.matches(Regex("(?i)[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}|[0-9a-f]{32}"))) { "VLESS UUID is malformed." }

        val query = parseQuery(uri.rawQuery.orEmpty())
        val typeNetwork = query["type"]?.lowercase()
        val networkAlias = query["network"]?.lowercase()
        require(typeNetwork.isNullOrBlank() || networkAlias.isNullOrBlank() ||
            typeNetwork == networkAlias) { "Conflicting VLESS network options." }
        val network = typeNetwork ?: networkAlias ?: "tcp"
        require(network in setOf("tcp", "raw", "kcp", "mkcp", "ws", "websocket", "grpc", "httpupgrade", "xhttp", "splithttp")) { "Unsupported VLESS transport '$network'." }
        val kcpNetwork = network == "kcp" || network == "mkcp"
        val kcpOptionKeys = setOf("mtu", "tti", "uplinkcapacity", "downlinkcapacity", "cwndmultiplier", "maxsendingwindow")
        require(kcpNetwork || kcpOptionKeys.none { !query[it].isNullOrBlank() }) {
            "VLESS mKCP options require the kcp transport."
        }
        val websocketNetwork = network == "ws" || network == "websocket"
        val xhttpNetwork = network == "xhttp" || network == "splithttp"
        val httpUpgradeNetwork = network == "httpupgrade"
        require(websocketNetwork || httpUpgradeNetwork || xhttpNetwork || (query["path"].isNullOrBlank() && query["host"].isNullOrBlank())) {
            "VLESS path/host options require a transport that supports them."
        }
        require(query["mode"].isNullOrBlank() || query["mode"] == "multi" || (xhttpNetwork && query["mode"]?.let { it in setOf("auto", "packet-up", "stream-up", "stream-one") } == true)) { "Unsupported VLESS transport mode." }
        require(network == "grpc" || xhttpNetwork || (query["servicename"].isNullOrBlank() && query["mode"].isNullOrBlank())) {
            "VLESS gRPC serviceName/mode options require the grpc transport."
        }
        require(securityOptionsAllowed(query)) { "VLESS TLS options require TLS or Reality security." }
        val kcpHeader = when (query["headertype"]?.lowercase()) {
            null, "", "none" -> ""
            "srtp", "utp", "dtls", "wireguard", "dns" -> query.getValue("headertype").lowercase()
            "wechat-video", "wechat" -> "wechat"
            else -> throw IllegalArgumentException("Unsupported VLESS mKCP header type.")
        }
        val kcpSeed = query["seed"]?.takeIf { it.isNotBlank() }
        require(kcpNetwork || (kcpHeader.isBlank() && kcpSeed == null)) {
            "VLESS mKCP header/seed options require the kcp transport."
        }
        require(query["flow"].isNullOrBlank() || query["flow"] in setOf("xtls-rprx-vision", "xtls-rprx-vision-udp443")) { "Unsupported VLESS flow." }
        val allowInsecure = query["allowinsecure"]?.trim()?.lowercase()
        require(allowInsecure.isNullOrEmpty() || allowInsecure in setOf("0", "false", "1", "true")) {
            "VLESS allowInsecure must be a boolean (true/false or 1/0)."
        }
        // Pinned Xray-core removed TLS allowInsecure. Accept legacy values for
        // import compatibility but retain normal certificate verification.
        val security = query["security"]?.lowercase() ?: "none"
        require(security in setOf("none", "tls", "reality")) { "Unsupported VLESS security '$security'." }
        require(security != "reality" || network in setOf("tcp", "raw", "grpc", "xhttp", "splithttp")) {
            "Pinned Xray REALITY transport support is limited to RAW, XHTTP and gRPC."
        }
        require(query["flow"].isNullOrBlank() || security in setOf("tls", "reality")) {
            "VLESS Vision flow requires TLS or Reality security."
        }
        require(query["flow"].isNullOrBlank() || network in setOf("tcp", "raw")) {
            "VLESS Vision flow is supported only with TCP transport."
        }
        // The value is deliberately case-sensitive: Xray's Base64URL key
        // material must be preserved byte-for-byte and must never be lowercased.
        val encryption = query["encryption"] ?: "none"
        VlessEncryptionValidator.validate(encryption)
        query["fp"]?.takeIf { it.isNotBlank() }?.let { fingerprint ->
            require(fingerprint.lowercase() in setOf("chrome", "firefox", "safari", "ios", "android", "edge", "qq", "random", "randomized")) {
                "Unsupported TLS fingerprint."
            }
        }
        query["alpn"]?.takeIf { it.isNotBlank() }?.let { alpn ->
            require(alpn.split(",").all { it.isNotBlank() && it.length <= 255 }) { "Malformed ALPN list." }
        }
        query["sid"]?.takeIf { it.isNotBlank() }?.let { shortId ->
            require(shortId.length <= 16 && shortId.matches(Regex("[0-9a-fA-F]*")) && shortId.length % 2 == 0) {
                "Reality short ID must be an even-length hexadecimal value of at most 16 characters."
            }
        }

        val stream = JSONObject().put("network", when {
            xhttpNetwork -> "xhttp"
            kcpNetwork -> "mkcp"
            network == "raw" -> "raw"
            else -> network
        }).put("security", security)
        if (kcpNetwork) {
            val kcp = JSONObject()
            putUnsignedKcpOption(query, kcp, "mtu", minimum = 21)
            putUnsignedKcpOption(query, kcp, "tti", minimum = 10, maximum = 1000)
            putUnsignedKcpOption(query, kcp, "uplinkCapacity")
            putUnsignedKcpOption(query, kcp, "downlinkCapacity")
            putUnsignedKcpOption(query, kcp, "cwndMultiplier", minimum = 1)
            putUnsignedKcpOption(query, kcp, "maxSendingWindow", minimum = 1)
            stream.put("kcpSettings", kcp)
            if (kcpHeader.isNotBlank() || kcpSeed != null) {
                stream.put("finalmask", JSONObject().put("udp", JSONArray().put(
                    JSONObject().put("type", "mkcp-legacy").put(
                        "settings",
                        JSONObject().put("header", kcpHeader).put("value", kcpSeed.orEmpty()),
                    ),
                )))
            }
        }
        if (websocketNetwork) {
            val ws = JSONObject()
            query["path"]?.takeIf { it.isNotBlank() }?.let { ws.put("path", it) }
            query["host"]?.takeIf { it.isNotBlank() }?.let { ws.put("headers", JSONObject().put("Host", it)) }
            stream.put("wsSettings", ws)
        }
        if (network == "grpc") {
            val serviceName = query["serviceName"] ?: query["serviceName".lowercase()]
            val grpc = JSONObject().put("serviceName", serviceName.orEmpty())
                .put("multiMode", query["mode"]?.equals("multi", true) == true)
            query["authority"]?.takeIf { it.isNotBlank() }?.let { grpc.put("authority", it) }
            stream.put("grpcSettings", grpc)
        }
        if (httpUpgradeNetwork) {
            val settings = JSONObject()
            query["path"]?.takeIf { it.isNotBlank() }?.let { settings.put("path", it) }
            query["host"]?.takeIf { it.isNotBlank() }?.let { settings.put("host", it) }
            stream.put("httpupgradeSettings", settings)
        }
        if (xhttpNetwork) {
            val settings = JSONObject()
            query["path"]?.takeIf { it.isNotBlank() }?.let { settings.put("path", it) }
            query["host"]?.takeIf { it.isNotBlank() }?.let { settings.put("host", it) }
            query["mode"]?.takeIf { it.isNotBlank() }?.let { settings.put("mode", it) }
            query["extra"]?.takeIf { it.isNotBlank() }?.let { encoded ->
                val extraJson = try { JSONObject(encoded) } catch (failure: Exception) {
                    throw IllegalArgumentException("VLESS XHTTP extra must be URL-encoded JSON.", failure)
                }
                settings.put("extra", extraJson)
            }
            stream.put("xhttpSettings", settings)
        }
        if (security == "tls") {
            val tls = JSONObject()
            query["sni"]?.takeIf { it.isNotBlank() }?.let { tls.put("serverName", it) }
            query["fp"]?.takeIf { it.isNotBlank() }?.let { tls.put("fingerprint", it) }
            query["alpn"]?.takeIf { it.isNotBlank() }?.let { tls.put("alpn", JSONArray(it.split(','))) }
            stream.put("tlsSettings", tls)
        }
        if (security == "reality") {
            val reality = JSONObject()
            query["sni"]?.takeIf { it.isNotBlank() }?.let { reality.put("serverName", it) }
            query["fp"]?.takeIf { it.isNotBlank() }?.let { reality.put("fingerprint", it) }
            query["pbk"]?.takeIf { it.isNotBlank() }?.let { reality.put("publicKey", it) }
            query["sid"]?.takeIf { it.isNotBlank() }?.let { reality.put("shortId", it) }
            query["spx"]?.takeIf { it.isNotBlank() }?.let { reality.put("spiderX", it) }
            require(reality.has("publicKey")) { "Reality VLESS link is missing the public key (pbk)." }
            require(reality.has("serverName")) { "Reality VLESS link is missing SNI (sni)." }
            require(reality.has("fingerprint")) { "Reality VLESS link is missing fingerprint (fp)." }
            stream.put("realitySettings", reality)
        }

        val user = JSONObject().put("id", uuid).put("encryption", encryption)
        query["flow"]?.takeIf { it.isNotBlank() }?.let { user.put("flow", it) }
        val outbound = JSONObject()
            .put("tag", "proxy")
            .put("protocol", "vless")
            .put("settings", JSONObject().put("vnext", JSONArray().put(
                JSONObject().put("address", host).put("port", uri.port).put("users", JSONArray().put(user))
            )))
            .put("streamSettings", stream)
        val config = JSONObject()
            .put("log", JSONObject().put("loglevel", "warning"))
            .put("outbounds", JSONArray().put(outbound).put(JSONObject().put("protocol", "freedom").put("tag", "direct")))
            .put("routing", JSONObject().put("domainStrategy", "AsIs")
                .put("rules", JSONArray().put(JSONObject().put("type", "field").put("outboundTag", "proxy").put("network", "tcp,udp"))))
        // ProfileLinkParser is the project's canonical parser; invoking it ensures
        // display-name/URI assumptions stay aligned with import validation.
        require(parsed.payload.isNotBlank())
        return config.toString()
    }

    private fun securityOptionsAllowed(query: Map<String, String>): Boolean {
        val security = query["security"]?.lowercase() ?: "none"
        val allowed = when (security) {
            "none" -> emptySet()
            "tls" -> setOf("sni", "fp", "alpn")
            "reality" -> setOf("sni", "fp", "pbk", "sid", "spx")
            else -> return true // The primary security-mode validation reports the unsupported value.
        }
        return setOf("sni", "fp", "alpn", "pbk", "sid", "spx")
            .filterNot { it in allowed }
            .all { query[it].isNullOrBlank() }
    }

    private val SUPPORTED_QUERY_KEYS = setOf(
        "type", "network", "headertype", "flow", "allowinsecure", "security",
        "path", "host", "servicename", "mode", "authority", "extra", "sni", "fp", "alpn",
        "pbk", "sid", "spx", "encryption", "mtu", "tti", "uplinkcapacity",
        "downlinkcapacity", "cwndmultiplier", "maxsendingwindow", "seed"
    )

    private fun putUnsignedKcpOption(
        query: Map<String, String>,
        target: JSONObject,
        key: String,
        minimum: Long = 0,
        maximum: Long = 4_294_967_295L,
    ) {
        query[key.lowercase()]?.takeIf { it.isNotBlank() }?.let { raw ->
            val value = raw.toLongOrNull()
                ?: throw IllegalArgumentException("VLESS mKCP $key must be an integer.")
            require(value in minimum..maximum) { "VLESS mKCP $key is outside the supported range." }
            target.put(key, value)
        }
    }

    private fun parseQuery(raw: String): Map<String, String> {
        if (raw.isBlank()) return emptyMap()
        val result = LinkedHashMap<String, String>()
        raw.split('&').forEach { item ->
            if (item.isBlank()) return@forEach
            val key = URLDecoder.decode(item.substringBefore("=" ).replace("+", "%2B"), "UTF-8")
                .lowercase()
            val value = URLDecoder.decode(item.substringAfter("=", "").replace("+", "%2B"), "UTF-8")
            require(key.length <= 128 && value.length <= 4096) { "VLESS query parameter is too large." }
            require(key in SUPPORTED_QUERY_KEYS) { "Unsupported VLESS query parameter '$key'." }
            require(key !in result) { "Duplicate VLESS query parameter." }
            result[key] = value
        }
        return result
    }
}
