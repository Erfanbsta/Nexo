package com.nexo.nativeapp.migration

import com.nexo.nativeapp.domain.ProfileReference
import com.nexo.nativeapp.nativeengine.NativeCustomOutboundConfigConverter
import com.nexo.nativeapp.nativeengine.NativeHttpConfigConverter
import com.nexo.nativeapp.nativeengine.NativeMasqueConfigConverter
import com.nexo.nativeapp.nativeengine.NativeMasterDnsLink
import com.nexo.nativeapp.nativeengine.NativeHysteria2ConfigConverter
import com.nexo.nativeapp.nativeengine.NativeShadowsocksConfigConverter
import com.nexo.nativeapp.nativeengine.NativeShareLink
import com.nexo.nativeapp.nativeengine.NativeSocksConfigConverter
import com.nexo.nativeapp.nativeengine.NativeTrojanConfigConverter
import com.nexo.nativeapp.nativeengine.NativeVmessConfigConverter
import com.nexo.nativeapp.nativeengine.NativeWireGuardConfigConverter
import org.json.JSONObject

sealed interface ParsedNativeProfilePayload {
    val displayName: String
    val payload: String
    data class ShareLink(val parsed: ParsedProfileLink) : ParsedNativeProfilePayload {
        override val displayName: String get() = parsed.displayName
        override val payload: String get() = parsed.payload
    }
    data class GenericShareLink(override val displayName: String, override val payload: String, val protocol: String) : ParsedNativeProfilePayload
    data class XrayJson(override val displayName: String, override val payload: String) : ParsedNativeProfilePayload
    data class CustomOutbound(override val displayName: String, override val payload: String) : ParsedNativeProfilePayload
}

/** Strict metadata validator for supported share links and raw Xray JSON. Never launches a runtime. */
object NativeProfilePayloadParser {
    const val MAX_PAYLOAD_BYTES = 1024 * 1024
    const val MAX_ENCRYPTED_PAYLOAD_CHARS = ProfileReference.MAX_ENCRYPTED_PAYLOAD_CHARS
    private val supportedOutboundProtocols = setOf(
        "vless", "vmess", "trojan", "shadowsocks", "socks", "http", "wireguard", "hysteria", "masque",
        "freedom", "blackhole", "dns", "loopback",
    )

    fun parse(raw: String, displayName: String? = null): ParsedNativeProfilePayload {
        val value = raw.trim()
        require(value.isNotEmpty()) { "Profile payload is empty." }
        require(value.toByteArray(Charsets.UTF_8).size <= MAX_PAYLOAD_BYTES) {
            "Profile payload exceeds 1 MB."
        }
        if (value.startsWith("vless://", ignoreCase = true)) {
            // Keep import acceptance identical to the active Xray converter. The
            // metadata parser alone intentionally does not guarantee runtime support.
            com.nexo.nativeapp.nativeengine.NativeVlessConfigConverter.convert(value)
            return ParsedNativeProfilePayload.ShareLink(ProfileLinkParser.parse(value, displayName))
        }
        if (NativeMasterDnsLink.isLink(value)) {
            val profile = NativeMasterDnsLink.decode(value)
            val name = displayName?.trim()?.takeIf { it.isNotEmpty() } ?: profile.name
            return ParsedNativeProfilePayload.GenericShareLink(name.take(MAX_NAME_LENGTH), value, "masterdns")
        }
        parseOtherShareLink(value, displayName)?.let { return it }
        // A wg-quick .conf file is stored as the Xray config it describes.
        if (NativeWireGuardConfigConverter.isQuickConfig(value)) {
            val name = displayName?.trim()?.takeIf { it.isNotEmpty() } ?: "WireGuard"
            return ParsedNativeProfilePayload.XrayJson(
                name.take(MAX_NAME_LENGTH), NativeWireGuardConfigConverter.convertQuickConfig(value),
            )
        }

        require(value.startsWith("{")) {
            "Native import accepts a supported share link or raw Xray JSON config."
        }
        val root = try { JSONObject(value) } catch (failure: Exception) {
            throw IllegalArgumentException("Native import accepts a supported share link or raw Xray JSON config.", failure)
        }
        if (root.has("protocol")) {
            val name = displayName?.trim()?.takeIf { it.isNotEmpty() }
                ?: NativeCustomOutboundConfigConverter.displayName(value)
            NativeCustomOutboundConfigConverter.convert(value)
            return ParsedNativeProfilePayload.CustomOutbound(name.take(MAX_NAME_LENGTH), value)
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
        return ParsedNativeProfilePayload.XrayJson(name.take(MAX_NAME_LENGTH), value)
    }

    private fun parseOtherShareLink(value: String, requestedName: String?): ParsedNativeProfilePayload.GenericShareLink? {
        val scheme = value.substringBefore("://", "").lowercase()
        // Import acceptance must match the converter that later builds the Xray outbound.
        // Metadata-only validation can otherwise save profiles that cannot be converted.
        when (scheme) {
            "vmess" -> NativeVmessConfigConverter.convert(value)
            "trojan" -> NativeTrojanConfigConverter.convert(value)
            "ss" -> NativeShadowsocksConfigConverter.convert(value)
            "socks", "socks5", "socks4", "socks4a" -> NativeSocksConfigConverter.convert(value)
            "http", "https" -> NativeHttpConfigConverter.convert(value)
            "hysteria2", "hy2" -> NativeHysteria2ConfigConverter.convert(value)
            "wireguard", "wg" -> NativeWireGuardConfigConverter.convert(value)
            "masque" -> NativeMasqueConfigConverter.convert(value)
            else -> return null
        }
        val vmessName = if (scheme == "vmess" && '@' !in value.substringBefore('#')) {
            NativeVmessConfigConverter.decodeProfile(value).optString("ps").takeIf { it.isNotBlank() }
        } else null
        val name = requestedName?.trim()?.takeIf { it.isNotEmpty() }
            ?: vmessName
            ?: value.substringAfter('#', "").takeIf { it.isNotBlank() }?.let(NativeShareLink::decode)
            ?: "$scheme profile"
        return ParsedNativeProfilePayload.GenericShareLink(name.take(MAX_NAME_LENGTH), value, scheme)
    }

    private const val MAX_NAME_LENGTH = 120
}
