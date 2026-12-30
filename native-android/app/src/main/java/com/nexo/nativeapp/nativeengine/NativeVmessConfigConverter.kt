package com.nexo.nativeapp.nativeengine

import org.json.JSONArray
import org.json.JSONObject
import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction

/** Converts common VMess base64 JSON share links to Xray JSON with strict bounds. */
object NativeVmessConfigConverter {
    const val MAX_LINK_LENGTH = 16_384
    private const val MAX_DECODED_JSON_BYTES = 12 * 1024

    fun convert(link: String): String {
        val raw = link.trim()
        require(raw.length in 1..MAX_LINK_LENGTH) { "VMess link is empty or too large." }
        require(raw.startsWith("vmess://", true)) { "Only VMess share links are supported." }
        val encoded = raw.substringAfter("://").substringBefore('#').trim()
        require(encoded.isNotBlank()) { "VMess link has no encoded profile." }
        val bytes = NativeStrictBase64Decoder.decode(encoded)
        try {
            require(bytes.size in 1..MAX_DECODED_JSON_BYTES) { "VMess decoded profile is empty or too large." }
        val decodedJson = try {
            Charsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
                .decode(ByteBuffer.wrap(bytes))
                .toString()
        } catch (failure: Exception) {
            throw IllegalArgumentException("VMess profile is not valid UTF-8.", failure)
        }
        val profile = try { JSONObject(decodedJson) } catch (failure: Exception) {
            throw IllegalArgumentException("VMess profile JSON is invalid.", failure)
        }
        val host = profile.optString("add").trim()
        require(host.none { it.isWhitespace() || it == '/' || it == '@' }) { "VMess profile host contains invalid characters." }
        require(host.isNotBlank() && host.length <= 253) { "VMess profile has an invalid server host." }
        val port = profile.optString("port").toIntOrNull()
        require(port != null && port in 1..65535) { "VMess profile has an invalid server port." }
        val id = profile.optString("id").trim()
        require(id.length <= 36) { "VMess profile UUID is too long." }
        require(id.matches(Regex("(?i)[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}|[0-9a-f]{32}"))) {
            "VMess profile has a malformed UUID."
        }
        val alterId = profile.optString("aid", "0").toIntOrNull()
        require(alterId == 0) { "Non-zero VMess alterId is not supported by the pinned Xray runtime." }
        val cipherInput = profile.optString("scy", "auto").trim().lowercase().ifBlank { "auto" }
        val cipher = when (cipherInput) {
            "auto", "aes-128-gcm", "chacha20-poly1305" -> cipherInput
            // Pinned Xray's VMessAccount.Build maps unrecognized legacy values to AUTO.
            // Mirror its explicit legacy defaults instead of passing "none"/"zero" through.
            "none", "zero" -> "auto"
            else -> throw IllegalArgumentException("Unsupported VMess security '$cipherInput'.")
        }
        val network = profile.optString("net", "tcp").lowercase()
        require(network in setOf("tcp", "raw", "kcp", "mkcp", "ws", "websocket", "grpc", "httpupgrade", "xhttp", "splithttp")) { "Unsupported VMess transport '$network'." }
        val kcpNetwork = network == "kcp" || network == "mkcp"
        val websocketNetwork = network == "ws" || network == "websocket"
        val xhttpNetwork = network == "xhttp" || network == "splithttp"
        val httpUpgradeNetwork = network == "httpupgrade"
        val transportHost = profile.optString("host")
        val transportPath = profile.optString("path")
        val grpcMode = profile.optString("mode").trim().lowercase()
        require(websocketNetwork || httpUpgradeNetwork || xhttpNetwork || transportHost.isBlank()) { "VMess transport host requires ws, HTTPUpgrade or XHTTP." }
        require(websocketNetwork || httpUpgradeNetwork || xhttpNetwork || transportPath.isBlank() || network == "grpc") { "VMess transport path requires ws, HTTPUpgrade, XHTTP or grpc." }
        require(network == "grpc" || xhttpNetwork || grpcMode.isBlank()) { "VMess mode requires grpc or XHTTP." }
        require(!xhttpNetwork || grpcMode.isBlank() || grpcMode in setOf("auto", "packet-up", "stream-up")) { "Unsupported VMess XHTTP mode." }
        require(network != "grpc" || grpcMode.isBlank() || grpcMode in setOf("multi", "gun")) { "Unsupported VMess gRPC mode." }
        val headerType = profile.optString("type", "none").lowercase()
        require(network != "tcp" || headerType in setOf("", "none")) { "Unsupported VMess TCP header obfuscation." }
        val kcpHeader = when (headerType) {
            "", "none" -> ""
            "srtp", "utp", "dtls", "wireguard", "dns" -> headerType
            "wechat-video", "wechat" -> "wechat"
            else -> throw IllegalArgumentException("Unsupported VMess mKCP header type '$headerType'.")
        }
        val kcpSeed = profile.optString("seed").takeIf { it.isNotBlank() }
        val kcpFields = listOf("mtu", "tti", "uplinkCapacity", "downlinkCapacity", "cwndMultiplier", "maxSendingWindow", "congestion", "readBufferSize", "writeBufferSize")
        require(kcpNetwork || (headerType == "none" && kcpSeed == null && kcpFields.none { profile.has(it) })) {
            "VMess mKCP settings require the kcp transport."
        }
        val tlsMode = profile.optString("tls", "").lowercase()
        require(tlsMode in setOf("", "tls", "true", "1", "none", "false", "0")) { "Unsupported VMess security mode." }
        val tlsEnabled = tlsMode in setOf("tls", "true", "1")
        val allowInsecure = profile.optString("allowInsecure", "false").trim().lowercase()
        require(allowInsecure in setOf("false", "0", "true", "1")) {
            "VMess allowInsecure must be a boolean (true/false or 1/0)."
        }
        // The pinned Xray-core removed TLS allowInsecure and rejects the old JSON field.
        // Treat legacy true/1 as an import hint only; generated TLS keeps normal certificate
        // verification enabled rather than weakening trust or emitting an invalid Xray config.
        val stream = JSONObject().put("network", when {
            xhttpNetwork -> "xhttp"
            kcpNetwork -> "mkcp"
            else -> network
        }).put("security", if (tlsEnabled) "tls" else "none")
        if (kcpNetwork) { stream.remove("network"); stream.put("method", "mkcp") }
        transportHost.takeIf { it.isNotBlank() }?.let { require(it.length <= 253 && it.none(Char::isWhitespace)) { "VMess transport host is invalid." } }
        transportPath.takeIf { it.isNotBlank() }?.let { require(it.length <= 2048) { "VMess transport path is too long." } }
        if (kcpNetwork) {
            val kcp = JSONObject()
            putUnsignedKcpOption(profile, kcp, "mtu", minimum = 21)
            putUnsignedKcpOption(profile, kcp, "tti", minimum = 10, maximum = 1000)
            putUnsignedKcpOption(profile, kcp, "uplinkCapacity")
            putUnsignedKcpOption(profile, kcp, "downlinkCapacity")
            putUnsignedKcpOption(profile, kcp, "cwndMultiplier", minimum = 1)
            putUnsignedKcpOption(profile, kcp, "maxSendingWindow", minimum = 1)
            require(profile.optString("congestion").isBlank() && profile.optString("readBufferSize").isBlank() && profile.optString("writeBufferSize").isBlank()) {
                "Legacy VMess congestion/read/write buffer options have no equivalent in the pinned Xray mKCP schema."
            }
            stream.put("kcpSettings", kcp)
            if (kcpHeader.isNotBlank() || kcpSeed != null) {
                stream.put("finalmask", JSONObject().put("udp", JSONArray().put(
                    JSONObject().put("type", "mkcp-legacy").put("settings",
                        JSONObject().put("header", kcpHeader).put("value", kcpSeed.orEmpty()))
                )))
            }
        }
        if (websocketNetwork) {
            val ws = JSONObject()
            profile.optString("path").takeIf { it.isNotBlank() }?.let { ws.put("path", it) }
            profile.optString("host").takeIf { it.isNotBlank() }?.let { ws.put("headers", JSONObject().put("Host", it)) }
            stream.put("wsSettings", ws)
        }
        if (network == "grpc") {
            val grpc = JSONObject().put("serviceName", transportPath)
                .put("multiMode", grpcMode == "multi")
            profile.optString("authority").takeIf { it.isNotBlank() }?.let { grpc.put("authority", it) }
            stream.put("grpcSettings", grpc)
        }
        if (httpUpgradeNetwork) {
            val settings = JSONObject()
            transportPath.takeIf { it.isNotBlank() }?.let { settings.put("path", it) }
            transportHost.takeIf { it.isNotBlank() }?.let { settings.put("host", it) }
            stream.put("httpupgradeSettings", settings)
        }
        if (xhttpNetwork) {
            val settings = JSONObject()
            transportPath.takeIf { it.isNotBlank() }?.let { settings.put("path", it) }
            transportHost.takeIf { it.isNotBlank() }?.let { settings.put("host", it) }
            grpcMode.takeIf { it.isNotBlank() }?.let { settings.put("mode", it) }
            profile.optString("extra").takeIf { it.isNotBlank() }?.let { extra ->
                val extraJson = try { JSONObject(extra) } catch (failure: Exception) {
                    throw IllegalArgumentException("VMess XHTTP extra must be JSON.", failure)
                }
                settings.put("extra", extraJson)
            }
            stream.put("xhttpSettings", settings)
        }
        if (tlsEnabled) {
            profile.optString("fp").takeIf { it.isNotBlank() }?.let { fingerprint ->
                require(fingerprint.lowercase() in setOf("chrome", "firefox", "safari", "ios", "android", "edge", "qq", "random", "randomized")) {
                    "Unsupported TLS fingerprint."
                }
            }
            profile.optString("alpn").takeIf { it.isNotBlank() }?.let { alpn ->
                require(alpn.split(",").all { it.isNotBlank() && it.length <= 255 }) { "Malformed ALPN list." }
            }
            val tls = JSONObject()
            profile.optString("sni").takeIf { it.isNotBlank() }?.let { tls.put("serverName", it) }
            profile.optString("fp").takeIf { it.isNotBlank() }?.let { tls.put("fingerprint", it) }
            profile.optString("alpn").takeIf { it.isNotBlank() }?.let { tls.put("alpn", JSONArray(it.split(','))) }
            stream.put("tlsSettings", tls)
        }
        // The pinned Xray-core removed the legacy settings.vnext/users shape.
        // Emit its current flat VMessOutboundConfig fields directly.
        val settings = JSONObject()
            .put("address", host)
            .put("port", port)
            .put("id", id)
            .put("security", cipher)
        val outbound = JSONObject().put("tag", "proxy").put("protocol", "vmess")
            .put("settings", settings)
            .put("streamSettings", stream)
        return JSONObject().put("log", JSONObject().put("loglevel", "warning"))
            .put("outbounds", JSONArray().put(outbound).put(JSONObject().put("protocol", "freedom").put("tag", "direct")))
            .put("routing", JSONObject().put("domainStrategy", "AsIs")
                .put("rules", JSONArray().put(JSONObject().put("type", "field").put("outboundTag", "proxy").put("network", "tcp,udp"))))
            .toString()
        } finally {
            // The decoded VMess JSON contains server credentials; clear the temporary bytes
            // even when any validation or conversion step rejects the profile.
            bytes.fill(0)
        }
    }

    private fun putUnsignedKcpOption(
        profile: JSONObject,
        target: JSONObject,
        key: String,
        minimum: Long = 0,
        maximum: Long = 4_294_967_295L,
    ) {
        val raw = profile.optString(key).takeIf { it.isNotBlank() } ?: return
        val value = raw.toLongOrNull()
            ?: throw IllegalArgumentException("VMess mKCP $key must be an integer.")
        require(value in minimum..maximum) { "VMess mKCP $key is outside the supported range." }
        target.put(key, value)
    }
}
