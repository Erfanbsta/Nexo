package com.nexo.nativeapp.migration

import com.nexo.nativeapp.domain.ProfileSummary
import org.json.JSONObject
import java.net.URI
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
        val label = when (scheme) {
            "vless" -> "VLESS"
            "vmess" -> "VMess"
            "trojan" -> "Trojan"
            "ss" -> "Shadowsocks"
            "socks", "socks5" -> "SOCKS"
            else -> return ProfileSummary("Unknown")
        }
        if (scheme == "vmess") {
            val json = JSONObject(decode(value.substringAfter("://").substringBefore('#')))
            return endpoint(label, json.optString("add"), json.optInt("port"))
        }
        val uri = runCatching { URI(value.substringBefore('#')) }.getOrNull()
        if (uri?.host != null && uri.port > 0) return endpoint(label, uri.host, uri.port)
        if (scheme == "ss") {
            val decoded = decode(value.substringAfter("://").substringBefore('#').substringBefore('?'))
            val address = decoded.substringAfterLast('@')
            return endpoint(label, address.substringBeforeLast(':'), address.substringAfterLast(':').toIntOrNull() ?: 0)
        }
        return ProfileSummary(label)
    }

    private fun readJson(value: String): ProfileSummary {
        val outbounds = JSONObject(value).getJSONArray("outbounds")
        for (index in 0 until outbounds.length()) {
            val outbound = outbounds.getJSONObject(index)
            val protocol = outbound.optString("protocol").lowercase()
            if (protocol in setOf("freedom", "blackhole", "dns", "loopback")) continue
            val settings = outbound.optJSONObject("settings")
            val server = (settings?.optJSONArray("vnext") ?: settings?.optJSONArray("servers"))?.optJSONObject(0)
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
        return String(Base64.getDecoder().decode(normalized), Charsets.UTF_8)
    }
}
