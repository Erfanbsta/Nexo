package com.nexo.nativeapp.nativeengine

import org.json.JSONArray
import org.json.JSONObject
import java.net.URI
import java.net.URLDecoder

/** Converts a basic HTTP proxy share URI to an Xray HTTP outbound. */
object NativeHttpConfigConverter {
    const val MAX_LINK_LENGTH = 16_384

    fun convert(link: String): String {
        val raw = link.trim()
        require(raw.length in 1..MAX_LINK_LENGTH) { "HTTP proxy link is empty or too large." }
        val uri = try { URI(raw) } catch (failure: Exception) {
            throw IllegalArgumentException("HTTP proxy URI is malformed.", failure)
        }
        require(uri.scheme.equals("http", true)) { "Only HTTP proxy share links are supported." }
        val host = uri.host?.takeIf { it.isNotBlank() }
            ?: throw IllegalArgumentException("HTTP proxy link has no server host.")
        require(uri.port in 1..65535) { "HTTP proxy link has an invalid server port." }
        require(uri.rawQuery.isNullOrBlank() && uri.rawFragment.isNullOrBlank()) {
            "HTTP proxy query and fragment options are unsupported."
        }

        val server = JSONObject().put("address", host).put("port", uri.port)
        uri.rawUserInfo?.takeIf { it.isNotBlank() }?.let { rawInfo ->
            val separator = rawInfo.indexOf(':')
            require(separator > 0 && separator < rawInfo.lastIndex) {
                "HTTP proxy credentials must contain a username and password."
            }
            val username = decode(rawInfo.substring(0, separator))
            val password = decode(rawInfo.substring(separator + 1))
            require(username.isNotBlank() && username.length <= 255 && password.isNotBlank() && password.length <= 1024) {
                "HTTP proxy credentials are invalid or too large."
            }
            server.put("users", JSONArray().put(JSONObject().put("user", username).put("pass", password)))
        }
        val outbound = JSONObject().put("tag", "proxy").put("protocol", "http")
            .put("settings", JSONObject().put("servers", JSONArray().put(server)))
        return JSONObject().put("log", JSONObject().put("loglevel", "warning"))
            .put("outbounds", JSONArray().put(outbound).put(JSONObject().put("protocol", "freedom").put("tag", "direct")))
            .put("routing", JSONObject().put("domainStrategy", "AsIs")
                .put("rules", JSONArray().put(JSONObject().put("type", "field").put("outboundTag", "proxy").put("network", "tcp,udp"))))
            .toString()
    }

    private fun decode(value: String): String =
        URLDecoder.decode(value.replace("+", "%2B"), Charsets.UTF_8.name())
}