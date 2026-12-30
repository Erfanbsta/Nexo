package com.nexo.nativeapp.nativeengine

import org.json.JSONArray
import org.json.JSONObject
import java.net.URI
import java.net.URLDecoder

/** Converts standard Hysteria 2 / hy2 share URIs into Xray's Hysteria v2 outbound config. */
object NativeHysteria2ConfigConverter {
    const val MAX_LINK_LENGTH = 16_384

    fun convert(link: String): String {
        val raw = link.trim()
        require(raw.length in 1..MAX_LINK_LENGTH) { "Hysteria2 link is empty or too large." }
        val uri = try { NativeShareUri.parse(raw) } catch (failure: Exception) {
            throw IllegalArgumentException("Hysteria2 URI is malformed.", failure)
        }
        require(uri.scheme.equals("hysteria2", true) || uri.scheme.equals("hy2", true)) {
            "Only Hysteria2 share links are supported."
        }
        val host = uri.host?.takeIf { it.isNotBlank() }
        require(host != null) { "Hysteria2 link has no server host." }
        val port = if (uri.port == -1) 443 else uri.port
        require(port in 1..65535) { "Hysteria2 link has an invalid server port." }
        val auth = uri.rawUserInfo?.takeIf { it.isNotBlank() }?.let(::decode)
        require(auth != null) { "Hysteria2 link has no authentication password." }
        require(auth.length <= 1024) { "Hysteria2 authentication is too large." }

        val query = parseQuery(uri.rawQuery.orEmpty())
        val allowed = setOf("sni", "obfs", "obfs-password", "alpn", "insecure", "mport", "hop-interval", "mporthopint", "upmbps", "downmbps", "up", "down")
        require(query.keys.all { it in allowed }) {
            "Unsupported Hysteria2 options cannot be represented safely in this Xray conversion."
        }
        require(query["obfs"] == null || query["obfs"]?.isNotBlank() == true) { "Hysteria2 obfs type must not be blank." }
        val obfs = query["obfs"]?.lowercase()
        require(obfs.isNullOrBlank() || obfs == "salamander") {
            "Unsupported Hysteria2 obfuscation type '$obfs'."
        }
        val obfsPassword = query["obfs-password"]
        require(obfs == "salamander" || obfsPassword.isNullOrBlank()) {
            "Hysteria2 obfs-password requires Salamander obfuscation."
        }
        require(obfs != "salamander" || !obfsPassword.isNullOrBlank()) {
            "Hysteria2 Salamander obfuscation requires obfs-password."
        }
        val insecureRaw = query["insecure"]
        require(insecureRaw == null || insecureRaw.isNotBlank()) { "Hysteria2 insecure must not be blank." }
        val insecure = insecureRaw?.trim()?.lowercase()
        require(insecure == null || insecure in setOf("0", "1", "false", "true")) {
            "Hysteria2 insecure must be a boolean."
        }
        require(query["hop-interval"].isNullOrBlank() || query["mporthopint"].isNullOrBlank()) {
            "Specify only one Hysteria2 hop interval option."
        }
        require(query["upmbps"].isNullOrBlank() || query["up"].isNullOrBlank()) {
            "Specify only one Hysteria2 upload bandwidth option."
        }
        require(query["downmbps"].isNullOrBlank() || query["down"].isNullOrBlank()) {
            "Specify only one Hysteria2 download bandwidth option."
        }
        val hopPorts = query["mport"]?.also { require(it.isNotBlank()) { "Hysteria2 mport must not be blank." } }
        hopPorts?.let { validatePortRanges(it) }
        val hopInterval = parseOptionalInt(query, "hop-interval", "mporthopint", "hop interval")
        require(hopInterval == null || hopInterval in 5..3600) { "Hysteria2 hop interval must be 5..3600 seconds." }
        require(hopInterval == null || hopPorts != null) { "Hysteria2 hop interval requires mport." }
        val upMbps = parseOptionalInt(query, "upmbps", "up", "upload bandwidth")
        val downMbps = parseOptionalInt(query, "downmbps", "down", "download bandwidth")
        require(upMbps == null || upMbps in 0..100_000) { "Hysteria2 upload bandwidth is invalid." }
        require(downMbps == null || downMbps in 0..100_000) { "Hysteria2 download bandwidth is invalid." }
        val sni = query["sni"]?.takeIf { it.isNotBlank() } ?: host
        val alpn = query["alpn"]?.split(',')?.map { it.trim() }?.filter { it.isNotEmpty() }
        require(alpn == null || (alpn.isNotEmpty() && alpn.all { it.length <= 255 })) {
            "Hysteria2 ALPN list is malformed."
        }

        val settings = JSONObject().put("version", 2).put("address", host).put("port", port)
        val hysteriaSettings = JSONObject().put("version", 2).put("auth", auth)
        // Xray names the Hysteria transport selector 'method', not 'network'.
        val stream = JSONObject().put("method", "hysteria").put("security", "tls")
            .put("hysteriaSettings", hysteriaSettings)
        val tls = JSONObject().put("serverName", sni)
            .put("alpn", JSONArray(alpn ?: listOf("h3")))
        // Pinned Xray-core removed TLS allowInsecure and rejects that JSON field.
        // Accept the legacy URI flag for import compatibility, but keep certificate
        // verification enabled; never emit a field that makes Xray fail at startup.
        stream.put("tlsSettings", tls)
        val finalmask = JSONObject()
        if (obfs == "salamander") {
            finalmask.put("udp", JSONArray().put(JSONObject().put("type", "salamander")
                .put("settings", JSONObject().put("password", obfsPassword))))
        }
        if (hopPorts != null || (upMbps != null && upMbps > 0) || (downMbps != null && downMbps > 0)) {
            val quicParams = JSONObject()
            if (hopPorts != null) quicParams.put("udpHop", JSONObject().put("ports", hopPorts).put("interval", hopInterval ?: 30))
            if ((upMbps != null && upMbps > 0) || (downMbps != null && downMbps > 0)) {
                quicParams.put("congestion", "force-brutal")
                if (upMbps != null && upMbps > 0) quicParams.put("brutalUp", "$upMbps mbps")
                if (downMbps != null && downMbps > 0) quicParams.put("brutalDown", "$downMbps mbps")
            }
            finalmask.put("quicParams", quicParams)
        }
        if (finalmask.length() > 0) stream.put("finalmask", finalmask)
        val outbound = JSONObject().put("tag", "proxy").put("protocol", "hysteria")
            .put("settings", settings).put("streamSettings", stream)
        return JSONObject().put("log", JSONObject().put("loglevel", "warning"))
            .put("outbounds", JSONArray().put(outbound).put(JSONObject().put("protocol", "freedom").put("tag", "direct")))
            .put("routing", JSONObject().put("domainStrategy", "AsIs")
                .put("rules", JSONArray().put(JSONObject().put("type", "field").put("outboundTag", "proxy").put("network", "tcp,udp"))))
            .toString()
    }

    private fun parseOptionalInt(
        query: Map<String, String>,
        primary: String,
        alias: String,
        label: String,
    ): Int? {
        val raw = query[primary] ?: query[alias] ?: return null
        require(raw.isNotBlank()) { "Hysteria2 $label must not be blank." }
        return raw.toIntOrNull()
            ?: throw IllegalArgumentException("Hysteria2 $label must be an integer.")
    }

    private fun validatePortRanges(value: String) {
        require(value.length <= 256) { "Hysteria2 port hopping range is too long." }
        value.split(",").forEach { item ->
            val parts = item.trim().split("-")
            require(parts.size in 1..2 && parts.all { part -> part.toIntOrNull()?.let { it in 1..65535 } == true }) { "Hysteria2 port hopping range is malformed." }
            if (parts.size == 2) require(parts[0].toInt() <= parts[1].toInt()) { "Hysteria2 port range start exceeds end." }
        }
    }

    private fun parseQuery(raw: String): Map<String, String> {
        if (raw.isBlank()) return emptyMap()
        val result = linkedMapOf<String, String>()
        raw.split('&').filter { it.isNotBlank() }.forEach { pair ->
            val key = decode(pair.substringBefore("=")).lowercase()
            val value = decode(pair.substringAfter("=", ""))
            require(key !in result) { "Duplicate Hysteria2 query parameter '$key'." }
            require(key.length <= 128 && value.length <= 4096) { "Hysteria2 query parameter is too large." }
            result[key] = value
        }
        return result
    }

    private fun decode(value: String): String =
        URLDecoder.decode(value.replace("+", "%2B"), Charsets.UTF_8.name())
}
