package com.nexo.nativeapp.nativeengine

import org.json.JSONArray
import org.json.JSONObject
import java.net.URI
import java.net.URLDecoder

/** Converts a basic SOCKS5 share URI to an Xray outbound; advanced options fail closed. */
object NativeSocksConfigConverter {
    const val MAX_LINK_LENGTH = 16_384

    fun convert(link: String): String {
        val raw = link.trim()
        require(raw.length in 1..MAX_LINK_LENGTH) { "SOCKS link is empty or too large." }
        val uri = try { URI(raw) } catch (failure: Exception) { throw IllegalArgumentException("SOCKS URI is malformed.", failure) }
        require(uri.scheme.equals("socks", true) || uri.scheme.equals("socks5", true)) {
            "Only SOCKS5 share links are supported."
        }
        val host = uri.host?.takeIf { it.isNotBlank() } ?: error("SOCKS link has no server host.")
        require(uri.port in 1..65535) { "SOCKS link has an invalid server port." }
        // A URI fragment is the conventional profile display name (for example, #Office).
        // It is metadata, not a SOCKS transport option, so ignore it when building Xray config.
        require(uri.rawQuery.isNullOrBlank()) {
            "SOCKS query options are unsupported."
        }
        val server = JSONObject().put("address", host).put("port", uri.port)
        uri.rawUserInfo?.takeIf { it.isNotBlank() }?.let { rawCredentials ->
            val credentials = URLDecoder.decode(rawCredentials.replace("+", "%2B"), Charsets.UTF_8.name())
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
        return JSONObject().put("log", JSONObject().put("loglevel", "warning"))
            .put("outbounds", JSONArray().put(outbound).put(JSONObject().put("protocol", "freedom").put("tag", "direct")))
            .put("routing", JSONObject().put("domainStrategy", "AsIs")
                .put("rules", JSONArray().put(JSONObject().put("type", "field").put("outboundTag", "proxy").put("network", "tcp,udp"))))
            .toString()
    }
}
