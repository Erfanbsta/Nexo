package com.nexo.nativeapp.nativeengine

import org.json.JSONObject
import java.net.URLDecoder

/** Converts basic HTTP/HTTPS proxy share URIs into Xray HTTP outbounds. */
object NativeHttpConfigConverter {
    const val MAX_LINK_LENGTH = 16_384

    fun convert(link: String): String {
        val raw = link.trim()
        require(raw.length in 1..MAX_LINK_LENGTH) { "HTTP proxy link is empty or too large." }
        val link = NativeShareLink.parse(raw, "HTTP proxy")
        require(link.scheme == "http" || link.scheme == "https") { "Only HTTP/HTTPS proxy share links are supported." }
        val https = link.scheme == "https"
        val host = link.host
        require(link.params.isEmpty()) { "HTTP proxy query options are unsupported." }

        val settings = JSONObject().put("address", host).put("port", link.port)
        link.userInfo.takeIf { it.isNotBlank() }?.let { rawInfo ->
            val separator = rawInfo.indexOf(':')
            require(separator > 0 && separator < rawInfo.lastIndex) {
                "HTTP proxy credentials must contain a username and password."
            }
            val username = decode(rawInfo.substring(0, separator))
            val password = decode(rawInfo.substring(separator + 1))
            require(username.isNotBlank() && username.length <= 255 && password.isNotBlank() && password.length <= 1024) {
                "HTTP proxy credentials are invalid or too large."
            }
            settings.put("user", username).put("pass", password)
        }
        val outbound = JSONObject().put("tag", "proxy").put("protocol", "http")
            .put("settings", settings)
        if (https) {
            // Xray HTTP outbound TLS is configured on streamSettings, not in server settings.
            outbound.put("streamSettings", JSONObject().put("security", "tls")
                .put("tlsSettings", JSONObject().put("serverName", host)))
        }
        return JSONObject().put("log", JSONObject().put("access", "none").put("loglevel", "warning"))
            .put("outbounds", org.json.JSONArray().put(outbound).put(JSONObject().put("protocol", "freedom").put("tag", "direct")))
            .put("routing", JSONObject().put("domainStrategy", "AsIs")
                .put("rules", org.json.JSONArray().put(JSONObject().put("type", "field").put("outboundTag", "proxy").put("network", "tcp"))))
            .toString()
    }

    private fun decode(value: String): String =
        URLDecoder.decode(value.replace("+", "%2B"), Charsets.UTF_8.name())
}
