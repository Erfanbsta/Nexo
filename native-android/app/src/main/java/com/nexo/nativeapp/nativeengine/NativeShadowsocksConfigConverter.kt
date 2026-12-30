package com.nexo.nativeapp.nativeengine

import org.json.JSONArray
import org.json.JSONObject
import java.net.URI
import java.net.URLDecoder

/** Conservative Shadowsocks share-link converter; plugin transports and unsupported ciphers fail closed. */
object NativeShadowsocksConfigConverter {
    const val MAX_LINK_LENGTH = 16_384
    private val SUPPORTED_CIPHERS = setOf(
        "aes-128-gcm", "aead_aes_128_gcm",
        "aes-256-gcm", "aead_aes_256_gcm",
        "chacha20-poly1305", "aead_chacha20_poly1305", "chacha20-ietf-poly1305",
        "xchacha20-poly1305", "aead_xchacha20_poly1305", "xchacha20-ietf-poly1305",
        "2022-blake3-aes-128-gcm", "2022-blake3-aes-256-gcm", "2022-blake3-chacha20-poly1305",
    )

    fun convert(link: String): String {
        val raw = link.trim()
        require(raw.length in 1..MAX_LINK_LENGTH) { "Shadowsocks link is empty or too large." }
        require(raw.startsWith("ss://", true)) { "Only Shadowsocks share links are supported." }
        val uri = try { NativeShareUri.parse(raw) } catch (failure: Exception) { throw IllegalArgumentException("Shadowsocks URI is malformed.", failure) }
        val parsed = parseServer(uri)
        val host = parsed.first
        val port = parsed.second
        val credentials = parsed.third
        val method = credentials.substringBefore(':').lowercase()
        val password = credentials.substringAfter(':', "")
        require(method in SUPPORTED_CIPHERS) { "Unsupported Shadowsocks cipher '$method'." }
        require(password.isNotBlank() && password.length <= 1024) { "Shadowsocks password is missing or too large." }
        if (method.startsWith("2022-blake3-")) validateShadowsocks2022Key(method, password)
        val query = parseQuery(uri.rawQuery.orEmpty())
        require(query.keys.all { it in setOf("plugin", "remarks", "group") }) { "Unknown Shadowsocks query options are unsupported." }
        require(query["plugin"].isNullOrBlank()) { "Shadowsocks plugin transports are not supported by Native conversion." }
        val outbound = JSONObject().put("tag", "proxy").put("protocol", "shadowsocks")
            .put("settings", JSONObject().put("servers", JSONArray().put(
                JSONObject().put("address", host).put("port", port).put("method", method).put("password", password)
            )))
        return JSONObject().put("log", JSONObject().put("loglevel", "warning"))
            .put("outbounds", JSONArray().put(outbound).put(JSONObject().put("protocol", "freedom").put("tag", "direct")))
            .put("routing", JSONObject().put("domainStrategy", "AsIs")
                .put("rules", JSONArray().put(JSONObject().put("type", "field").put("outboundTag", "proxy").put("network", "tcp,udp"))))
            .toString()
    }

    /**
     * Accept both SIP002 (base64(method:password)@host:port) and the legacy
     * whole-authority form (base64(method:password@host:port)).
     */
    private fun parseServer(uri: URI): Triple<String, Int, String> {
        if (!uri.host.isNullOrBlank() && uri.port in 1..65535) {
            val userInfo = uri.rawUserInfo?.takeIf { it.isNotBlank() }
                ?: error("Shadowsocks link has no credentials.")
            return Triple(uri.host, uri.port, decodeCredentials(userInfo))
        }
        // Read from the original link, not URI.path: standard Base64 may
        // contain '/' and must not be truncated as if it were a path separator.
        val encoded = uri.toString().substringAfter("://")
            .substringBefore('#').substringBefore('?').removePrefix("//")
        require(encoded.isNotBlank() && encoded.length <= MAX_LINK_LENGTH) {
            "Legacy Shadowsocks link has no encoded server payload."
        }
        val decoded = decodeCredentials(encoded)
        val legacy = try { URI("ss://$decoded") } catch (failure: Exception) {
            throw IllegalArgumentException("Legacy Shadowsocks payload is malformed.", failure)
        }
        val host = legacy.host?.takeIf { it.isNotBlank() }
            ?: error("Legacy Shadowsocks payload has no server host.")
        require(legacy.port in 1..65535) { "Legacy Shadowsocks payload has an invalid server port." }
        val userInfo = legacy.rawUserInfo?.takeIf { it.isNotBlank() }
            ?: error("Legacy Shadowsocks payload has no credentials.")
        return Triple(host, legacy.port, decodeCredentials(userInfo))
    }

    private fun decodeCredentials(raw: String): String {
        val decoded = URLDecoder.decode(raw.replace("+", "%2B"), Charsets.UTF_8.name())
        val bytes = try {
            java.util.Base64.getUrlDecoder().decode(decoded)
        } catch (_: IllegalArgumentException) {
            try { java.util.Base64.getDecoder().decode(decoded) } catch (_: IllegalArgumentException) { null }
        }
        return bytes?.let { byteArray ->
            try {
                Charsets.UTF_8.newDecoder()
                    .onMalformedInput(java.nio.charset.CodingErrorAction.REPORT)
                    .onUnmappableCharacter(java.nio.charset.CodingErrorAction.REPORT)
                    .decode(java.nio.ByteBuffer.wrap(byteArray))
                    .toString()
            } catch (failure: Exception) {
                throw IllegalArgumentException("Shadowsocks credentials are not valid UTF-8.", failure)
            } finally {
                // Clear the temporary decoded method/password bytes on both success and failure.
                byteArray.fill(0)
            }
        } ?: decoded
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

    private fun parseQuery(raw: String): Map<String, String> {
        if (raw.isBlank()) return emptyMap()
        val result = linkedMapOf<String, String>()
        raw.split('&').filter { it.isNotBlank() }.forEach { pair ->
            val key = URLDecoder.decode(pair.substringBefore("=").replace("+", "%2B"), Charsets.UTF_8.name())
            val value = URLDecoder.decode(pair.substringAfter("=", "").replace("+", "%2B"), Charsets.UTF_8.name())
            require(key !in result) { "Duplicate Shadowsocks query parameter." }
            require(key.length <= 128 && value.length <= 4096) { "Shadowsocks query parameter is too large." }
            result[key] = value
        }
        return result
    }
}
