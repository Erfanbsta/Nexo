package com.nexo.nativeapp.nativeengine

import org.json.JSONArray
import org.json.JSONObject
import java.net.URI
import java.net.URLDecoder

/** Conservative Trojan URI converter; unsupported transports/security fail closed. */
object NativeTrojanConfigConverter {
    const val MAX_LINK_LENGTH = 16_384

    fun convert(link: String): String {
        val raw = link.trim()
        require(raw.length in 1..MAX_LINK_LENGTH) { "Trojan link is empty or too large." }
        val uri = try { NativeShareUri.parse(raw) } catch (failure: Exception) { throw IllegalArgumentException("Trojan URI is malformed.", failure) }
        require(uri.scheme.equals("trojan", true)) { "Only Trojan share links are supported." }
        val host = uri.host?.takeIf { it.isNotBlank() } ?: error("Trojan link has no server host.")
        require(uri.port in 1..65535) { "Trojan link has an invalid server port." }
        val password = uri.rawUserInfo?.takeIf { it.isNotBlank() }?.let(::decode)
            ?: error("Trojan link has no password.")
        require(password.length <= 1024) { "Trojan password is too large." }
        val query = parseQuery(uri.rawQuery.orEmpty())
        require(query.keys.all { it in setOf("type", "network", "security", "allowinsecure", "insecure", "path", "host", "servicename", "mode", "extra", "sni", "fp", "alpn", "authority", "remarks", "peer") }) { "Unknown Trojan query options are unsupported." }
        val typeNetwork = query["type"]?.lowercase()
        val networkAlias = query["network"]?.lowercase()
        require(typeNetwork.isNullOrBlank() || networkAlias.isNullOrBlank() || typeNetwork == networkAlias) {
            "Conflicting Trojan network options."
        }
        val network = typeNetwork ?: networkAlias ?: "tcp"
        require(network in setOf("tcp", "raw", "ws", "websocket", "grpc", "httpupgrade", "xhttp", "splithttp")) {
            "Unsupported Trojan transport '$network'."
        }
        val websocketNetwork = network == "ws" || network == "websocket"
        val xhttpNetwork = network == "xhttp" || network == "splithttp"
        val httpUpgradeNetwork = network == "httpupgrade"
        require(websocketNetwork || httpUpgradeNetwork || xhttpNetwork || (query["path"].isNullOrBlank() && query["host"].isNullOrBlank())) {
            "Trojan WebSocket path/host options require the ws transport."
        }
        require(query["mode"].isNullOrBlank() || query["mode"] == "multi" || (xhttpNetwork && query["mode"]?.let { it in setOf("auto", "packet-up", "stream-up", "stream-one") } == true)) { "Unsupported Trojan transport mode." }
        require(network == "grpc" || xhttpNetwork || (query["servicename"].isNullOrBlank() && query["mode"].isNullOrBlank())) {
            "Trojan gRPC serviceName/mode options require the grpc transport."
        }
        listOf("allowinsecure", "insecure").forEach { key ->
            val value = query[key]?.trim()?.lowercase() ?: return@forEach
            require(value in setOf("0", "false", "1", "true")) {
                "Trojan $key must be a boolean (true/false or 1/0)."
            }
            // Pinned Xray-core removed TLS allowInsecure. Legacy true/1 flags are
            // accepted for import compatibility but never disable certificate verification.
        }
        val sni = query["sni"]?.takeIf { it.isNotBlank() }
        val peer = query["peer"]?.takeIf { it.isNotBlank() }
        require(sni == null || peer == null || sni.equals(peer, ignoreCase = true)) {
            "Trojan sni and peer options conflict."
        }
        val tlsServerName = sni ?: peer
        val security = (query["security"] ?: "tls").lowercase()
        require(security == "tls") { "Trojan profiles require TLS; security mode is unsupported." }
        query["fp"]?.takeIf { it.isNotBlank() }?.let { fingerprint ->
            require(fingerprint.lowercase() in setOf("chrome", "firefox", "safari", "ios", "android", "edge", "qq", "random", "randomized")) {
                "Unsupported TLS fingerprint."
            }
        }
        query["alpn"]?.takeIf { it.isNotBlank() }?.let { alpn ->
            require(alpn.split(",").all { it.isNotBlank() && it.length <= 255 }) { "Malformed ALPN list." }
        }
        val stream = JSONObject().put("network", if (xhttpNetwork) "xhttp" else network).put("security", security)
        if (websocketNetwork) {
            val ws = JSONObject()
            query["path"]?.takeIf { it.isNotBlank() }?.let { ws.put("path", it) }
            query["host"]?.takeIf { it.isNotBlank() }?.let { ws.put("headers", JSONObject().put("Host", it)) }
            stream.put("wsSettings", ws)
        }
        if (network == "grpc") {
            val grpc = JSONObject().put("serviceName", query["servicename"].orEmpty())
                .put("multiMode", query["mode"]?.equals("multi", true) == true)
            query["authority"]?.takeIf { it.isNotBlank() }?.let { grpc.put("authority", it) }
            stream.put("grpcSettings", grpc)
        }
        if (httpUpgradeNetwork) {
            val settings = JSONObject()
            query["path"]?.takeIf { it.isNotBlank() }?.let { settings.put("path", it) }
            query["host"]?.takeIf { it.isNotBlank() }?.let { settings.put("host", it) }
            stream.put("httpupgradeSettings", settings)
        }
        if (xhttpNetwork) {
            val settings = JSONObject()
            query["path"]?.takeIf { it.isNotBlank() }?.let { settings.put("path", it) }
            query["host"]?.takeIf { it.isNotBlank() }?.let { settings.put("host", it) }
            query["mode"]?.takeIf { it.isNotBlank() }?.let { settings.put("mode", it) }
            query["extra"]?.takeIf { it.isNotBlank() }?.let { encoded ->
                val extraJson = try { JSONObject(encoded) } catch (failure: Exception) {
                    throw IllegalArgumentException("Trojan XHTTP extra must be URL-encoded JSON.", failure)
                }
                settings.put("extra", extraJson)
            }
            stream.put("xhttpSettings", settings)
        }
        if (security == "tls") {
            val tls = JSONObject()
            tlsServerName?.let { tls.put("serverName", it) }
            query["fp"]?.takeIf { it.isNotBlank() }?.let { tls.put("fingerprint", it) }
            query["alpn"]?.takeIf { it.isNotBlank() }?.let { tls.put("alpn", JSONArray(it.split(','))) }
            stream.put("tlsSettings", tls)
        }
        val outbound = JSONObject().put("tag", "proxy").put("protocol", "trojan")
            .put("settings", JSONObject().put("servers", JSONArray().put(
                JSONObject().put("address", host).put("port", uri.port).put("password", password)
            )))
            .put("streamSettings", stream)
        return JSONObject().put("log", JSONObject().put("loglevel", "warning"))
            .put("outbounds", JSONArray().put(outbound).put(JSONObject().put("protocol", "freedom").put("tag", "direct")))
            .put("routing", JSONObject().put("domainStrategy", "AsIs")
                .put("rules", JSONArray().put(JSONObject().put("type", "field").put("outboundTag", "proxy").put("network", "tcp,udp"))))
            .toString()
    }

    private fun parseQuery(raw: String): Map<String, String> {
        if (raw.isBlank()) return emptyMap()
        val result = linkedMapOf<String, String>()
        raw.split('&').filter { it.isNotBlank() }.forEach { pair ->
            val key = decode(pair.substringBefore("=")).lowercase()
            val value = decode(pair.substringAfter("=", ""))
            require(key.length <= 128 && value.length <= 4096) { "Trojan query parameter is too large." }
            require(key !in result) { "Duplicate Trojan query parameter." }
            result[key] = value
        }
        return result
    }

    private fun decode(value: String): String =
        URLDecoder.decode(value.replace("+", "%2B"), Charsets.UTF_8.name())
}
