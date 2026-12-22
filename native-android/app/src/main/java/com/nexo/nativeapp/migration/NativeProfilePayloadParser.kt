package com.nexo.nativeapp.migration

import org.json.JSONArray
import org.json.JSONObject

sealed interface ParsedNativeProfilePayload {
    val displayName: String
    val payload: String
    data class ShareLink(val parsed: ParsedProfileLink) : ParsedNativeProfilePayload {
        override val displayName: String get() = parsed.displayName
        override val payload: String get() = parsed.payload
    }
    data class XrayJson(override val displayName: String, override val payload: String) : ParsedNativeProfilePayload
}

/** Strict metadata validator for VLESS links and raw Xray JSON. Never launches a runtime. */
object NativeProfilePayloadParser {
    const val MAX_PAYLOAD_BYTES = 1024 * 1024
    private val supportedOutboundProtocols = setOf(
        "vless", "vmess", "trojan", "shadowsocks", "socks", "http", "wireguard",
        "hysteria", "hysteria2", "freedom", "blackhole", "dns", "loopback",
    )

    fun parse(raw: String, displayName: String? = null): ParsedNativeProfilePayload {
        val value = raw.trim()
        require(value.isNotEmpty()) { "Profile payload is empty." }
        require(value.toByteArray(Charsets.UTF_8).size <= MAX_PAYLOAD_BYTES) {
            "Profile payload exceeds 1 MB."
        }
        if (value.startsWith("vless://", ignoreCase = true)) {
            return ParsedNativeProfilePayload.ShareLink(ProfileLinkParser.parse(value, displayName))
        }

        val root = try { JSONObject(value) } catch (failure: Exception) {
            throw IllegalArgumentException("Native import accepts a VLESS link or raw Xray JSON config.", failure)
        }
        val outbounds = root.optJSONArray("outbounds")
            ?: throw IllegalArgumentException("Xray JSON must include an outbounds array.")
        require(outbounds.length() in 1..128) { "Xray config must contain 1–128 outbounds." }
        var hasProxyOutbound = false
        for (index in 0 until outbounds.length()) {
            val outbound = outbounds.optJSONObject(index)
                ?: throw IllegalArgumentException("Xray outbound at index $index is not an object.")
            val protocol = outbound.optString("protocol").lowercase()
            require(protocol in supportedOutboundProtocols) { "Unsupported Xray outbound protocol '$protocol'." }
            if (protocol !in setOf("freedom", "blackhole", "dns", "loopback")) hasProxyOutbound = true
        }
        require(hasProxyOutbound) { "Xray config must contain at least one proxy outbound." }
        root.optJSONObject("routing")?.optJSONArray("rules")?.let { rules ->
            require(rules.length() <= 1000) { "Xray routing config contains too many rules." }
        }
        val name = displayName?.trim()?.takeIf { it.isNotEmpty() }
            ?: root.optString("remarks").takeIf { it.isNotBlank() }
            ?: "Imported Xray profile"
        require(name.length <= 120) { "Profile name must be 1–120 characters." }
        return ParsedNativeProfilePayload.XrayJson(name, value)
    }
}
