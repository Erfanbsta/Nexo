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
        val encoded = raw.substringAfter("://").trim()
        require(encoded.isNotBlank()) { "VMess link has no encoded profile." }
        val bytes = decodeBase64(encoded)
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
        require(network in setOf("tcp", "ws", "grpc")) { "Unsupported VMess transport '$network'." }
        val transportHost = profile.optString("host")
        val transportPath = profile.optString("path")
        val grpcMode = profile.optString("mode")
        require(network == "ws" || transportHost.isBlank()) { "VMess transport host requires ws." }
        require(network == "ws" || transportPath.isBlank() || network == "grpc") { "VMess transport path requires ws or grpc." }
        require(network == "grpc" || grpcMode.isBlank()) { "VMess mode requires grpc." }
        require(grpcMode.isBlank() || grpcMode.equals("multi", true)) { "Unsupported VMess gRPC mode." }
        val headerType = profile.optString("type", "none").lowercase()
        require(network != "tcp" || headerType in setOf("", "none")) { "Unsupported VMess TCP header obfuscation." }
        val tlsMode = profile.optString("tls", "").lowercase()
        require(tlsMode in setOf("", "tls", "true", "1", "none", "false", "0")) { "Unsupported VMess security mode." }
        val tlsEnabled = tlsMode in setOf("tls", "true", "1")
        require(profile.optString("allowInsecure", "false").lowercase() !in setOf("true", "1")) { "Insecure TLS bypass is unsupported." }
        val stream = JSONObject().put("network", network).put("security", if (tlsEnabled) "tls" else "none")
        transportHost.takeIf { it.isNotBlank() }?.let { require(it.length <= 253 && it.none(Char::isWhitespace)) { "VMess transport host is invalid." } }
        transportPath.takeIf { it.isNotBlank() }?.let { require(it.length <= 2048) { "VMess transport path is too long." } }
        if (network == "ws") {
            val ws = JSONObject()
            profile.optString("path").takeIf { it.isNotBlank() }?.let { ws.put("path", it) }
            profile.optString("host").takeIf { it.isNotBlank() }?.let { ws.put("headers", JSONObject().put("Host", it)) }
            stream.put("wsSettings", ws)
        }
        if (network == "grpc") {
            stream.put("grpcSettings", JSONObject().put("serviceName", transportPath)
                .put("multiMode", grpcMode.equals("multi", true)))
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
    }
    // Small bounded decoder avoids Android-only Base64 APIs in JVM unit tests
    // and remains compatible with minSdk 23. Both URL-safe and standard alphabets
    // are accepted; whitespace and malformed padding are rejected.
    private fun decodeBase64(input: String): ByteArray {
        val paddingIndex = input.indexOf('=')
        val data = if (paddingIndex >= 0) input.substring(0, paddingIndex) else input
        val padding = if (paddingIndex >= 0) input.substring(paddingIndex) else ""
        val expectedPadding = when (data.length % 4) { 0 -> 0; 2 -> 2; 3 -> 1; else -> -1 }
        require(padding.length <= 2 && padding.all { it == '=' } && data.length % 4 != 1 && (padding.isEmpty() || padding.length == expectedPadding)) {
            "VMess profile encoding is invalid."
        }
        val output = java.io.ByteArrayOutputStream((data.length * 3) / 4)
        var accumulator = 0
        var bits = 0
        data.forEach { char ->
            val value = when (char) {
                in 'A'..'Z' -> char.code - 'A'.code
                in 'a'..'z' -> char.code - 'a'.code + 26
                in '0'..'9' -> char.code - '0'.code + 52
                '-', '+' -> 62
                '_', '/' -> 63
                else -> throw IllegalArgumentException("VMess profile encoding contains an invalid character.")
            }
            accumulator = (accumulator shl 6) or value
            bits += 6
            if (bits >= 8) {
                bits -= 8
                output.write((accumulator shr bits) and 0xff)
                accumulator = accumulator and ((1 shl bits) - 1)
            }
        }
        require(bits < 6 && accumulator == 0) { "VMess profile encoding has invalid trailing bits." }
        return output.toByteArray()
    }
}
