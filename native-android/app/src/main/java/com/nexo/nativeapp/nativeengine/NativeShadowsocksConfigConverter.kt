package com.nexo.nativeapp.nativeengine

import org.json.JSONArray
import org.json.JSONObject

/** Shadowsocks share-link converter; plugins and ciphers Xray no longer has are rejected. */
object NativeShadowsocksConfigConverter {
    const val MAX_LINK_LENGTH = NativeShareLink.MAX_LINK_LENGTH
    private val SUPPORTED_CIPHERS = setOf(
        "aes-128-gcm", "aes-256-gcm", "chacha20-poly1305", "chacha20-ietf-poly1305",
        "xchacha20-poly1305", "xchacha20-ietf-poly1305", "2022-blake3-aes-128-gcm",
        "2022-blake3-aes-256-gcm", "2022-blake3-chacha20-poly1305", "none", "plain",
        "aead_aes_128_gcm", "aead_aes_256_gcm", "aead_chacha20_poly1305", "aead_xchacha20_poly1305",
    )

    fun convert(link: String): String {
        val raw = link.trim()
        require(raw.length in 1..MAX_LINK_LENGTH) { "Shadowsocks link is empty or too large." }
        require(raw.startsWith("ss://", true)) { "Only Shadowsocks share links are supported." }
        val parsed = parse(raw)
        val credentials = decodeCredentials(parsed.userInfo)
        val method = credentials.substringBefore(':').lowercase()
        val password = credentials.substringAfter(':', "")
        require(method in SUPPORTED_CIPHERS) { "Unsupported Shadowsocks cipher '${NativeStreamSettings.safe(method)}'." }
        require(password.isNotBlank() && password.length <= 1024) { "Shadowsocks password is missing or too large." }
        if (method.startsWith("2022-blake3-")) validateShadowsocks2022Key(method, password)
        require(parsed.params["plugin"].isNullOrBlank()) { "Shadowsocks plugin transports are not supported." }
        val settings = JSONObject().put("servers", JSONArray().put(
            JSONObject().put("address", parsed.host).put("port", parsed.port).put("method", method).put("password", password)
        ))
        // Some panels export Shadowsocks with a transport such as WebSocket + TLS.
        val plain = NativeStreamSettings.network(parsed.params, "Shadowsocks") == "tcp" &&
            NativeStreamSettings.security(parsed.params, "none") == "none" && parsed.params["headertype"] != "http" && parsed.params["fm"].isNullOrBlank()
        val stream = if (plain) null else NativeStreamSettings.build(parsed.params, parsed.host, "Shadowsocks")
        return NativeStreamSettings.config("shadowsocks", settings, stream)
    }

    /**
     * Accepts SIP002 (credentials@host:port) and the legacy form where
     * method:password@host:port is base64 as a whole.
     */
    internal fun parse(raw: String): NativeShareLink {
        val body = raw.substringAfter("://").substringBefore('#')
        if ('@' in body.substringBefore('?')) return NativeShareLink.parse(raw, "Shadowsocks")
        // Read from the original link: standard Base64 may contain '/'.
        val encoded = body.substringBefore('?').removeSuffix("/")
        require(encoded.isNotBlank()) { "Legacy Shadowsocks link has no encoded server payload." }
        val decoded = decodeCredentials(encoded)
        val at = decoded.lastIndexOf('@')
        require(at > 0) { "Legacy Shadowsocks link must encode method:password@host:port." }
        val name = raw.substringAfter('#', "")
        val server = NativeShareLink.parse("ss://x@${decoded.substring(at + 1)}#$name", "Shadowsocks")
        val query = NativeShareLink.parseQuery(body.substringAfter('?', ""), "Shadowsocks")
        return server.copy(userInfo = decoded.substring(0, at), params = query)
    }

    private fun decodeCredentials(raw: String): String {
        val decoded = NativeShareLink.decode(raw)
        if (':' in decoded) return decoded
        val bytes = runCatching { java.util.Base64.getUrlDecoder().decode(decoded) }
            .recoverCatching { java.util.Base64.getDecoder().decode(decoded) }
            .getOrElse { throw IllegalArgumentException("Shadowsocks credentials have invalid Base64.") }
        return try {
            Charsets.UTF_8.newDecoder()
                .onMalformedInput(java.nio.charset.CodingErrorAction.REPORT)
                .onUnmappableCharacter(java.nio.charset.CodingErrorAction.REPORT)
                .decode(java.nio.ByteBuffer.wrap(bytes))
                .toString()
        } catch (failure: Exception) {
            throw IllegalArgumentException("Shadowsocks credentials are not valid UTF-8.", failure)
        } finally {
            // Clear the temporary decoded method/password bytes on both success and failure.
            bytes.fill(0)
        }
    }

    private fun validateShadowsocks2022Key(method: String, password: String) {
        val expectedLength = when (method) {
            "2022-blake3-aes-128-gcm" -> 16
            "2022-blake3-aes-256-gcm", "2022-blake3-chacha20-poly1305" -> 32
            else -> throw IllegalArgumentException("Unsupported Shadowsocks 2022 method '$method'.")
        }
        val keys = password.split(':')
        require(keys.isNotEmpty() && keys.all { it.isNotEmpty() }) {
            "Shadowsocks 2022 key list is malformed."
        }
        require(method != "2022-blake3-chacha20-poly1305" || keys.size == 1) {
            "Shadowsocks 2022 ChaCha20-Poly1305 does not support multiple keys."
        }
        keys.forEach { key ->
            val decoded = try {
                val candidate = java.util.Base64.getDecoder().decode(key)
                if (java.util.Base64.getEncoder().encodeToString(candidate) == key) {
                    candidate
                } else {
                    candidate.fill(0)
                    key.toByteArray(Charsets.UTF_8)
                }
            } catch (_: IllegalArgumentException) {
                key.toByteArray(Charsets.UTF_8)
            }
            try {
                require(decoded.size == expectedLength) {
                    "Shadowsocks 2022 key must contain exactly $expectedLength bytes."
                }
            } finally {
                decoded.fill(0)
            }
        }
    }
}
