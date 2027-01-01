package com.nexo.nativeapp.migration

import com.nexo.nativeapp.domain.ProfileSummary
import com.nexo.nativeapp.nativeengine.NativeMasterDnsLink
import com.nexo.nativeapp.nativeengine.NativeShadowsocksConfigConverter
import com.nexo.nativeapp.nativeengine.NativeShareLink
import org.json.JSONObject
import java.util.Base64

/** Extracts protocol and endpoint from a payload. Credentials are never returned. */
object ProfileSummaryReader {
    fun read(payload: String): ProfileSummary {
        val value = payload.trim()
        return runCatching {
            if (value.startsWith("{")) readJson(value) else readLink(value)
        }.getOrDefault(ProfileSummary("Unknown"))
    }

    private fun readLink(value: String): ProfileSummary {
        val scheme = value.substringBefore("://").lowercase()
        if (scheme == "masterdns") {
            return runCatching { endpoint("MasterDNS", NativeMasterDnsLink.decode(value).domains.first(), 53) }
                .getOrDefault(ProfileSummary("MasterDNS"))
        }
        val label = when (scheme) {
            "vless" -> "VLESS"
            "vmess" -> "VMess"
            "trojan" -> "Trojan"
            "ss" -> "Shadowsocks"
            "socks", "socks5" -> "SOCKS"
            "hysteria2", "hy2" -> "Hysteria2"
            "wireguard", "wg" -> "WireGuard"
            "http", "https" -> "HTTP"
            else -> return ProfileSummary("Unknown")
        }
        if (scheme == "vmess" && '@' !in value.substringBefore('#')) {
            val json = JSONObject(decode(value.substringAfter("://").substringBefore('#')))
            return endpoint(label, json.optString("add"), json.optInt("port"))
        }
        return runCatching {
            val link = if (scheme == "ss") NativeShadowsocksConfigConverter.parse(value)
            else NativeShareLink.parse(value, label, defaultPort = if (label == "Hysteria2") 443 else null)
            endpoint(label, link.host, link.port)
        }.getOrDefault(ProfileSummary(label))
    }

    private fun readJson(value: String): ProfileSummary {
        val outbounds = JSONObject(value).getJSONArray("outbounds")
        for (index in 0 until outbounds.length()) {
            val outbound = outbounds.getJSONObject(index)
            val protocol = outbound.optString("protocol").lowercase()
            if (protocol in setOf("freedom", "blackhole", "dns", "loopback")) continue
            val settings = outbound.optJSONObject("settings")
            settings?.optJSONArray("peers")?.optJSONObject(0)?.optString("endpoint")?.takeIf { it.isNotBlank() }?.let {
                return endpoint("WireGuard", it.substringBeforeLast(':'), it.substringAfterLast(':').toIntOrNull() ?: 0)
            }
            val server = (settings?.optJSONArray("vnext") ?: settings?.optJSONArray("servers"))?.optJSONObject(0)
                ?: settings // Current Xray configs keep the address directly in settings.
            return endpoint("Xray JSON", server?.optString("address").orEmpty(), server?.optInt("port") ?: 0)
        }
        return ProfileSummary("Xray JSON")
    }

    private fun endpoint(label: String, host: String, port: Int): ProfileSummary {
        val cleanHost = host.removePrefix("[").removeSuffix("]")
        return if (cleanHost.isNotBlank() && port in 1..65535) ProfileSummary(label, cleanHost, port)
        else ProfileSummary(label)
    }

    private fun decode(encoded: String): String {
        val normalized = encoded.trim().replace('-', '+').replace('_', '/')
        val bytes = Base64.getDecoder().decode(normalized)
        return try {
            Charsets.UTF_8.newDecoder()
                .onMalformedInput(java.nio.charset.CodingErrorAction.REPORT)
                .onUnmappableCharacter(java.nio.charset.CodingErrorAction.REPORT)
                .decode(java.nio.ByteBuffer.wrap(bytes))
                .toString()
        } finally {
            bytes.fill(0)
        }
    }
}
