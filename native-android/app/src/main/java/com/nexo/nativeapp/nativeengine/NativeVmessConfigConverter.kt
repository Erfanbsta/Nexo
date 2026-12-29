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
        require(alterId != null && alterId in 0..65535) { "VMess alterId is invalid." }
        val cipher = profile.optString("scy", "auto").lowercase()
        require(cipher in setOf("auto", "aes-128-gcm", "chacha20-poly1305", "none")) {
            "Unsupported VMess security '$cipher'."
        }
        val network = profile.optString("net", "tcp").lowercase()
        require(network in setOf("tcp", "raw", "kcp", "ws", "grpc", "httpupgrade", "xhttp", "splithttp")) { "Unsupported VMess transport '$network'." }
        val xhttpNetwork = network == "xhttp" || network == "splithttp"
        val httpUpgradeNetwork = network == "httpupgrade"
        val transportHost = profile.optString("host")
        val transportPath = profile.optString("path")
        val grpcMode = profile.optString("mode")
        require(network in setOf("ws", "httpupgrade") || xhttpNetwork || transportHost.isBlank()) { "VMess transport host requires ws, HTTPUpgrade or XHTTP." }
        require(network in setOf("ws", "httpupgrade") || xhttpNetwork || transportPath.isBlank() || network == "grpc") { "VMess transport path requires ws, HTTPUpgrade, XHTTP or grpc." }
        require(network == "grpc" || xhttpNetwork || grpcMode.isBlank()) { "VMess mode requires grpc or XHTTP." }
        require(!xhttpNetwork || grpcMode.isBlank() || grpcMode in setOf("auto", "packet-up", "stream-up")) { "Unsupported VMess XHTTP mode." }
        require(network != "grpc" || grpcMode.isBlank() || grpcMode.equals("multi", true)) { "Unsupported VMess gRPC mode." }
        val headerType = profile.optString("type", "none").lowercase()
        require(network != "tcp" || headerType in setOf("", "none")) { "Unsupported VMess TCP header obfuscation." }
        val kcpHeader = when (headerType) {
            "", "none" -> ""
            "srtp", "utp", "dtls", "wireguard", "dns" -> headerType
            "wechat-video", "wechat" -> "wechat"
            else -> throw IllegalArgumentException("Unsupported VMess mKCP header type '$headerType'.")
        }
        val kcpSeed = profile.optString("seed").takeIf { it.isNotBlank() }
        require(kcpSeed == null || kcpSeed.length <= 256) { "VMess mKCP seed is too long." }
        val kcpFields = listOf("mtu", "tti", "uplinkCapacity", "downlinkCapacity", "congestion", "readBufferSize", "writeBufferSize")
        require(network == "kcp" || (headerType == "none" && kcpSeed == null && kcpFields.none { profile.has(it) })) {
            "VMess mKCP settings require the kcp transport."
        }
        val tlsMode = profile.optString("tls", "").lowercase()
        require(tlsMode in setOf("", "tls", "true", "1", "none", "false", "0")) { "Unsupported VMess security mode." }
        val tlsEnabled = tlsMode in setOf("tls", "true", "1")
        require(profile.optString("allowInsecure", "false").lowercase() !in setOf("true", "1")) { "Insecure TLS bypass is unsupported." }
        val stream = JSONObject().put("network", if (xhttpNetwork) "xhttp" else network).put("security", if (tlsEnabled) "tls" else "none")
        if (network == "kcp") { stream.remove("network"); stream.put("method", "mkcp") }
        transportHost.takeIf { it.isNotBlank() }?.let { require(it.length <= 253 && it.none(Char::isWhitespace)) { "VMess transport host is invalid." } }
        transportPath.takeIf { it.isNotBlank() }?.let { require(it.length <= 2048) { "VMess transport path is too long." } }
        if (network == "kcp") {
            val numericKcpFields = listOf("mtu", "tti", "uplinkCapacity", "downlinkCapacity")
            require(numericKcpFields.all { field -> profile.optString(field).isBlank() || profile.optString(field).toIntOrNull() != null }) {
                "VMess mKCP numeric options must be valid integers."
            }
            val kcp = JSONObject()
            profile.optString("mtu").takeIf { it.isNotBlank() }?.toIntOrNull()?.let {
                require(it in 576..1460) { "VMess mKCP MTU must be between 576 and 1460." }
                kcp.put("mtu", it)
            }
            profile.optString("tti").takeIf { it.isNotBlank() }?.toIntOrNull()?.let {
                require(it in 10..100) { "VMess mKCP TTI must be between 10 and 100 ms." }
                kcp.put("tti", it)
            }
            profile.optString("uplinkCapacity").takeIf { it.isNotBlank() }?.toIntOrNull()?.let {
                require(it in 0..1000) { "VMess mKCP uplink capacity is invalid." }
                kcp.put("uplinkCapacity", it)
            }
            profile.optString("downlinkCapacity").takeIf { it.isNotBlank() }?.toIntOrNull()?.let {
                require(it in 0..1000) { "VMess mKCP downlink capacity is invalid." }
                kcp.put("downlinkCapacity", it)
            }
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
        if (network == "ws") {
            val ws = JSONObject()
            profile.optString("path").takeIf { it.isNotBlank() }?.let { ws.put("path", it) }
            profile.optString("host").takeIf { it.isNotBlank() }?.let { ws.put("headers", JSONObject().put("Host", it)) }
            stream.put("wsSettings", ws)
        }
        if (network == "grpc") {
            val grpc = JSONObject().put("serviceName", transportPath)
                .put("multiMode", grpcMode.equals("multi", true))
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
        val user = JSONObject().put("id", id).put("alterId", alterId).put("security", cipher)
        val outbound = JSONObject().put("tag", "proxy").put("protocol", "vmess")
            .put("settings", JSONObject().put("vnext", JSONArray().put(
                JSONObject().put("address", host).put("port", port).put("users", JSONArray().put(user))
            )))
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
}
