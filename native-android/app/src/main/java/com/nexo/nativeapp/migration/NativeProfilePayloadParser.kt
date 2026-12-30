package com.nexo.nativeapp.migration

import com.nexo.nativeapp.domain.ProfileReference
import com.nexo.nativeapp.nativeengine.NativeShareUri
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
}

/** Strict metadata validator for supported share links and raw Xray JSON. Never launches a runtime. */
object NativeProfilePayloadParser {
    const val MAX_PAYLOAD_BYTES = 1024 * 1024
    const val MAX_ENCRYPTED_PAYLOAD_CHARS = ProfileReference.MAX_ENCRYPTED_PAYLOAD_CHARS
    private const val MAX_VMESS_LINK_CHARS = 16_376 // 16 KiB converter limit minus the vmess:// scheme
    private const val MAX_VMESS_DECODED_BYTES = 12 * 1024
    private val supportedOutboundProtocols = setOf(
        "vless", "vmess", "trojan", "shadowsocks", "socks", "http", "wireguard",
        "freedom", "blackhole", "dns", "loopback", "hysteria", "masque",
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
        parseOtherShareLink(value, displayName)?.let { return it }

        require(value.startsWith("{")) {
            "Native import accepts a supported share link or raw Xray JSON config."
        }
        val root = try { JSONObject(value) } catch (failure: Exception) {
            throw IllegalArgumentException("Native import accepts a supported share link or raw Xray JSON config.", failure)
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

    private fun parseOtherShareLink(value: String, requestedName: String?): ParsedNativeProfilePayload.GenericShareLink? {
        val scheme = value.substringBefore("://", "").lowercase()
        if (scheme !in setOf("vmess", "trojan", "ss", "socks", "socks5", "socks4", "socks4a", "http", "https", "hysteria2", "hy2")) return null
        require(value.length <= MAX_PAYLOAD_BYTES) { "Share link is too large." }
        val decodedVmess = if (scheme == "vmess") {
            val encoded = value.substringAfter("://").substringBefore('#').trim()
            require(encoded.isNotEmpty() && encoded.length <= MAX_VMESS_LINK_CHARS) {
                "VMess link has an invalid or oversized encoded payload."
            }
            require(encoded.all { it in 'A'..'Z' || it in 'a'..'z' || it in '0'..'9' || it in "+/=_-" }) {
                "VMess link contains invalid Base64 characters."
            }
            val bytes = try {
                com.nexo.nativeapp.nativeengine.NativeStrictBase64Decoder.decode(encoded)
            } catch (failure: Exception) {
                throw IllegalArgumentException("VMess link contains invalid or non-canonical Base64.", failure)
            }
            val json = try {
                require(bytes.size in 1..MAX_VMESS_DECODED_BYTES) { "VMess decoded payload is empty or too large." }
                // Base64 decoding alone does not guarantee valid UTF-8. Replacement decoding
                // can silently mutate a server address or credential before JSON validation.
                val decodedText = try {
                    Charsets.UTF_8.newDecoder()
                        .onMalformedInput(java.nio.charset.CodingErrorAction.REPORT)
                        .onUnmappableCharacter(java.nio.charset.CodingErrorAction.REPORT)
                        .decode(java.nio.ByteBuffer.wrap(bytes))
                        .toString()
                } catch (failure: Exception) {
                    throw IllegalArgumentException("VMess link payload is not valid UTF-8.", failure)
                }
                try {
                    JSONObject(decodedText)
                } catch (failure: Exception) {
                    throw IllegalArgumentException("VMess link payload is not valid JSON.", failure)
                }
            } finally {
                bytes.fill(0)
            }
            json.also {
                require(it.optString("add").isNotBlank()) { "VMess link is missing its server address." }
                require(it.optInt("port") in 1..65535) { "VMess link has an invalid port." }
                require(it.optString("id").isNotBlank()) { "VMess link is missing its user ID." }
            }
        } else null
        if (scheme == "ss") {
            validateShadowsocks(value)
        } else if (scheme != "vmess") {
            val uri = try { NativeShareUri.parse(value) } catch (failure: Exception) {
                throw IllegalArgumentException("Share link is not a valid URI.", failure)
            }
            require(!uri.host.isNullOrBlank() && (uri.port in 1..65535 || (scheme in setOf("hysteria2", "hy2") && uri.port == -1))) { "Share link must include a host and valid port." }
            if (scheme == "trojan" || scheme == "hysteria2" || scheme == "hy2") {
                require(!uri.rawUserInfo.isNullOrBlank()) { "Share link must include its password/credential." }
            }
        }
        // Import acceptance must match the converter that later builds the Xray outbound.
        // Metadata-only validation can otherwise save profiles that cannot be converted.
        when (scheme) {
            "vmess" -> com.nexo.nativeapp.nativeengine.NativeVmessConfigConverter.convert(value)
            "trojan" -> com.nexo.nativeapp.nativeengine.NativeTrojanConfigConverter.convert(value)
            "ss" -> com.nexo.nativeapp.nativeengine.NativeShadowsocksConfigConverter.convert(value)
            "socks", "socks5", "socks4", "socks4a" -> com.nexo.nativeapp.nativeengine.NativeSocksConfigConverter.convert(value)
            "http", "https" -> com.nexo.nativeapp.nativeengine.NativeHttpConfigConverter.convert(value)
            "hysteria2", "hy2" -> com.nexo.nativeapp.nativeengine.NativeHysteria2ConfigConverter.convert(value)
        }

        val fragment = value.substringAfter('#', "").takeIf { it.isNotBlank() }
        val name = requestedName?.trim()?.takeIf { it.isNotEmpty() }
            ?: decodedVmess?.optString("ps")?.takeIf { it.isNotBlank() }
            ?: fragment?.let { runCatching { java.net.URLDecoder.decode(it, "UTF-8") }.getOrDefault(it) }
            ?: "$scheme profile"
        require(name.length <= 120) { "Profile name must be 1–120 characters." }
        return ParsedNativeProfilePayload.GenericShareLink(name, value, scheme)
    }

    private fun decodeBase64Utf8(encoded: String): String {
        val bytes = try {
            com.nexo.nativeapp.nativeengine.NativeStrictBase64Decoder.decode(encoded)
        } catch (failure: Exception) {
            throw IllegalArgumentException("Shadowsocks credentials have invalid Base64.", failure)
        }
        return try {
            Charsets.UTF_8.newDecoder()
                .onMalformedInput(java.nio.charset.CodingErrorAction.REPORT)
                .onUnmappableCharacter(java.nio.charset.CodingErrorAction.REPORT)
                .decode(java.nio.ByteBuffer.wrap(bytes))
                .toString()
        } catch (failure: Exception) {
            throw IllegalArgumentException("Shadowsocks credentials are not valid UTF-8.", failure)
        } finally {
            bytes.fill(0)
        }
    }

    private fun validateShadowsocks(value: String) {
        val authority = value.substringAfter("://").substringBefore('#').substringBefore('?')
        val uri = runCatching { java.net.URI(value) }.getOrNull()
        if (uri?.host != null && uri.port in 1..65535 && !uri.rawUserInfo.isNullOrBlank()) {
            val credential = try {
                val normalized = uri.rawUserInfo.replace('-', '+').replace('_', '/')
                decodeBase64Utf8(normalized)
            } catch (failure: Exception) {
                throw IllegalArgumentException("Shadowsocks link has invalid Base64 or UTF-8 credentials.", failure)
            }
            require(credential.contains(':')) { "Shadowsocks link has an invalid method/password credential." }
            return
        }
        val normalized = authority.replace('-', '+').replace('_', '/')
        require(normalized.isNotEmpty() && normalized.all { it in 'A'..'Z' || it in 'a'..'z' || it in '0'..'9' || it in "+/=" }) {
            "Legacy Shadowsocks link contains invalid Base64 characters."
        }
        val paddingIndex = normalized.indexOf('=')
        val data = if (paddingIndex >= 0) normalized.substring(0, paddingIndex) else normalized
        val padding = if (paddingIndex >= 0) normalized.substring(paddingIndex) else ""
        val expectedPadding = when (data.length % 4) { 0 -> 0; 2 -> 2; 3 -> 1; else -> -1 }
        require(data.length % 4 != 1 && padding.length <= 2 && padding.all { it == '=' } &&
            (padding.isEmpty() || (normalized.length % 4 == 0 && padding.length == expectedPadding))) {
            "Legacy Shadowsocks link has invalid Base64 padding."
        }
        val decoded = try {
            decodeBase64Utf8(normalized)
        } catch (failure: Exception) {
            throw IllegalArgumentException("Shadowsocks link is not valid Base64 or UTF-8.", failure)
        }
        require(Regex("^[^:]+:.+@[^@]+:[0-9]{1,5}$").matches(decoded)) {
            "Legacy Shadowsocks link must encode method:password@host:port."
        }
        val port = decoded.substringAfterLast(':').toIntOrNull()
        require(port in 1..65535) { "Shadowsocks link has an invalid port." }
    }
}
