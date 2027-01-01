package com.nexo.nativeapp.nativeengine

import org.json.JSONArray
import org.json.JSONObject
import java.net.URLDecoder

/** Converts a basic SOCKS5 share URI to an Xray outbound; advanced options fail closed. */
object NativeSocksConfigConverter {
    const val MAX_LINK_LENGTH = 16_384

    fun convert(link: String): String {
        val raw = link.trim()
        require(raw.length in 1..MAX_LINK_LENGTH) { "SOCKS link is empty or too large." }
        val parsed = NativeShareLink.parse(raw, "SOCKS")
        require(parsed.scheme == "socks" || parsed.scheme == "socks5") { "Only SOCKS5 share links are supported." }
        require(parsed.params.isEmpty()) {
            "SOCKS query options are unsupported."
        }

        val server = JSONObject().put("address", parsed.host).put("port", parsed.port)
        parsed.userInfo.takeIf { it.isNotBlank() }?.let { rawCredentials ->
            var credentials = URLDecoder.decode(rawCredentials.replace("+", "%2B"), Charsets.UTF_8.name())
            if (':' !in credentials) {
                val decoded = runCatching { java.util.Base64.getDecoder().decode(credentials) }
                    .recoverCatching { java.util.Base64.getUrlDecoder().decode(credentials) }
                    .getOrNull()
                if (decoded != null) {
                    credentials = try {
                        Charsets.UTF_8.newDecoder()
                            .onMalformedInput(java.nio.charset.CodingErrorAction.REPORT)
                            .onUnmappableCharacter(java.nio.charset.CodingErrorAction.REPORT)
                            .decode(java.nio.ByteBuffer.wrap(decoded))
                            .toString()
                    } catch (failure: Exception) {
                        throw IllegalArgumentException("SOCKS credentials are not valid UTF-8.", failure)
                    } finally {
                        decoded.fill(0)
                    }
                }
            }
            val username = credentials.substringBefore(':')
            val password = credentials.substringAfter(':', "")
            // Split only at the first separator: URI-escaped colons in passwords
            // are valid data and must not be mistaken for extra credential fields.
            require(username.isNotBlank() && username.length <= 255 && password.isNotBlank() && password.length <= 1024) {
                "SOCKS credentials are invalid or too large."
            }
            server.put("users", JSONArray().put(JSONObject().put("user", username).put("pass", password)))
        }
        val outbound = JSONObject().put("tag", "proxy").put("protocol", "socks")
            .put("settings", JSONObject().put("servers", JSONArray().put(server)))
        return JSONObject().put("log", JSONObject().put("access", "none").put("loglevel", "warning"))
            .put("outbounds", JSONArray().put(outbound).put(JSONObject().put("protocol", "freedom").put("tag", "direct")))
            .put("routing", JSONObject().put("domainStrategy", "AsIs")
                .put("rules", JSONArray().put(JSONObject().put("type", "field").put("outboundTag", "proxy").put("network", "tcp,udp"))))
            .toString()
    }
}
