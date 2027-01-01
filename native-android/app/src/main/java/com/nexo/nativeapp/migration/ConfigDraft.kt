package com.nexo.nativeapp.migration

import com.nexo.nativeapp.nativeengine.NativeShadowsocksConfigConverter
import com.nexo.nativeapp.nativeengine.NativeShareLink
import com.nexo.nativeapp.nativeengine.NativeVmessConfigConverter
import java.net.URLEncoder
import java.util.Base64
import org.json.JSONObject

enum class ConfigProtocol(val label: String, val scheme: String) {
    VLESS("VLESS", "vless"),
    VMESS("VMess", "vmess"),
    TROJAN("Trojan", "trojan"),
    SHADOWSOCKS("Shadowsocks", "ss"),
    HYSTERIA2("Hysteria2", "hysteria2"),
    WIREGUARD("WireGuard", "wireguard"),
    SOCKS("SOCKS", "socks"),
    HTTP("HTTP", "http"),
}

/**
 * The fields of the config form. [params] uses share-link query names (lower case); options the
 * form does not show are kept there, so editing one field never drops another.
 */
data class ConfigDraft(
    val protocol: ConfigProtocol = ConfigProtocol.VLESS,
    val name: String = "",
    val address: String = "",
    val port: String = "443",
    /** UUID, password or WireGuard private key. */
    val secret: String = "",
    /** SOCKS/HTTP user name. */
    val user: String = "",
    val params: Map<String, String> = emptyMap(),
    /** HTTP proxy over TLS. */
    val secure: Boolean = false,
) {
    fun param(key: String): String = params[key].orEmpty()

    fun with(key: String, value: String): ConfigDraft =
        copy(params = if (value.isEmpty()) params - key else params + (key to value))

    /** Switching protocol keeps the server and drops options that would not apply. */
    fun switchTo(target: ConfigProtocol): ConfigDraft = if (target == protocol) this else {
        val keep = setOf("type", "host", "path", "security", "sni", "alpn", "fp", "pbk", "sid", "spx", "pqv", "fm") +
            if (target == ConfigProtocol.VLESS || target == ConfigProtocol.VMESS) {
                setOf(
                    "nexo-mux-enabled",
                    "nexo-mux-max-inner-conns",
                    "nexo-mux-xudp-max-inner-conns",
                    "nexo-mux-max-reuse-times",
                    "nexo-mux-xudp-max-reuse-times",
                    "nexo-mux-udp443",
                )
            } else {
                emptySet()
            }
        val streamed = target == ConfigProtocol.VLESS || target == ConfigProtocol.VMESS || target == ConfigProtocol.TROJAN
        var next = copy(protocol = target, user = "", secure = false, params = if (streamed) params.filterKeys { it in keep } else emptyMap())
        if (target == ConfigProtocol.TROJAN && next.param("security").isEmpty()) next = next.with("security", "tls")
        if (target == ConfigProtocol.SHADOWSOCKS) next = next.with("method", DEFAULT_METHOD)
        next
    }

    /** The share link that is stored; the protocol converters validate it on save. */
    fun toLink(): String {
        val host = address.trim()
        require(host.isNotEmpty() && host.none { it.isWhitespace() || it in "/?#@" }) { "Enter a valid server address." }
        val portNumber = port.trim().toIntOrNull()
        require(portNumber != null && portNumber in 1..65535) { "Port must be a number from 1 to 65535." }
        val authority = if (':' in host && !host.startsWith("[")) "[$host]:$portNumber" else "$host:$portNumber"
        val fragment = name.trim().takeIf { it.isNotEmpty() }?.let { "#" + encode(it) }.orEmpty()

        fun uri(scheme: String, userInfo: String, query: Map<String, String>): String {
            val text = query.filterValues { it.isNotEmpty() }.entries.joinToString("&") { (k, v) -> "$k=${encode(v)}" }
            val account = if (userInfo.isEmpty()) "" else "$userInfo@"
            return "$scheme://$account$authority" + (if (text.isEmpty()) "" else "?$text") + fragment
        }

        return when (protocol) {
            ConfigProtocol.VMESS -> vmessLink(host, portNumber)
            ConfigProtocol.SHADOWSOCKS -> {
                require(secret.isNotEmpty()) { "Password cannot be empty." }
                val method = param("method").ifEmpty { DEFAULT_METHOD }
                val credential = Base64.getUrlEncoder().withoutPadding()
                    .encodeToString("$method:$secret".toByteArray(Charsets.UTF_8))
                uri("ss", credential, params - "method")
            }
            ConfigProtocol.SOCKS, ConfigProtocol.HTTP -> {
                val account = if (user.isEmpty() && secret.isEmpty()) "" else "${encode(user)}:${encode(secret)}"
                uri(if (secure) "https" else protocol.scheme, account, params)
            }
            else -> {
                require(secret.isNotEmpty()) {
                    when (protocol) {
                        ConfigProtocol.VLESS -> "User ID cannot be empty."
                        ConfigProtocol.WIREGUARD -> "Private key cannot be empty."
                        else -> "Password cannot be empty."
                    }
                }
                uri(protocol.scheme, encode(secret.trim()), params)
            }
        }
    }

    private fun vmessLink(host: String, portNumber: Int): String {
        require(secret.isNotBlank()) { "User ID cannot be empty." }
        val json = JSONObject().put("v", "2").put("ps", name.trim()).put("add", host)
            .put("port", portNumber.toString()).put("id", secret.trim()).put("aid", "0")
        val network = param("type").ifEmpty { "tcp" }
        params.forEach { (key, value) ->
            when (key) {
                "type" -> Unit
                "security" -> json.put("tls", if (value == "none") "" else value)
                "encryption" -> json.put("scy", value)
                "headertype" -> json.put("type", value)
                "servicename" -> json.put("path", value)
                "mode" -> if (network == "grpc") json.put("type", value) else json.put("mode", value)
                else -> json.put(key, value)
            }
        }
        json.put("net", network)
        val encoded = Base64.getEncoder().encodeToString(json.toString().toByteArray(Charsets.UTF_8))
        return "vmess://$encoded"
    }

    companion object {
        const val DEFAULT_METHOD = "aes-256-gcm"

        /** Null when the payload is not a share link the form can represent (raw JSON). */
        fun fromLink(link: String): ConfigDraft? = runCatching {
            val raw = link.trim()
            val scheme = raw.substringBefore("://", "").lowercase()
            when (scheme) {
                "vmess" -> if ('@' in raw.substringBefore('#').substringBefore('?')) fromUri(raw, ConfigProtocol.VMESS) else fromVmess(raw)
                "ss" -> fromShadowsocks(raw)
                "vless" -> fromUri(raw, ConfigProtocol.VLESS)
                "trojan" -> fromUri(raw, ConfigProtocol.TROJAN).let { if (it.param("security").isEmpty()) it.with("security", "tls") else it }
                "hysteria2", "hy2" -> fromUri(raw, ConfigProtocol.HYSTERIA2)
                "wireguard", "wg" -> fromUri(raw, ConfigProtocol.WIREGUARD)
                "socks", "socks5" -> fromProxy(raw, ConfigProtocol.SOCKS)
                "http", "https" -> fromProxy(raw, ConfigProtocol.HTTP)
                else -> null
            }
        }.getOrNull()

        private fun draft(parsed: NativeShareLink, protocol: ConfigProtocol) = ConfigDraft(
            protocol = protocol,
            name = parsed.fragment,
            address = parsed.host,
            port = parsed.port.toString(),
            params = normalize(parsed.params),
        )

        /** One spelling per option, so the form edits the value the converter reads. */
        private fun normalize(params: Map<String, String>): Map<String, String> {
            val result = LinkedHashMap(params)
            result.remove("network")?.let { if (result["type"].isNullOrEmpty()) result["type"] = it }
            result["type"]?.lowercase()?.let {
                result["type"] = when (it) { "raw" -> "tcp"; "websocket" -> "ws"; "splithttp" -> "xhttp"; "mkcp" -> "kcp"; "gun" -> "grpc"; else -> it }
            }
            result["security"]?.let { result["security"] = it.lowercase() }
            return result
        }

        private fun fromUri(raw: String, protocol: ConfigProtocol): ConfigDraft {
            val parsed = NativeShareLink.parse(raw, protocol.label, if (protocol == ConfigProtocol.HYSTERIA2) 443 else null)
            val draft = draft(parsed, protocol).copy(secret = NativeShareLink.decode(parsed.userInfo))
            // Port hopping written in the authority would be lost when the link is rebuilt.
            return parsed.portList?.let { draft.with("mport", draft.param("mport").ifEmpty { it }) } ?: draft
        }

        private fun fromProxy(raw: String, protocol: ConfigProtocol): ConfigDraft {
            val parsed = NativeShareLink.parse(raw, protocol.label)
            var user = ""
            var password = ""
            if (parsed.userInfo.isNotEmpty()) {
                val plain = if (':' in parsed.userInfo) parsed.userInfo else String(
                    Base64.getDecoder().decode(NativeShareLink.decode(parsed.userInfo)), Charsets.UTF_8,
                )
                user = NativeShareLink.decode(plain.substringBefore(':'))
                password = NativeShareLink.decode(plain.substringAfter(':', ""))
            }
            return draft(parsed, protocol).copy(user = user, secret = password, secure = parsed.scheme == "https")
        }

        private fun fromShadowsocks(raw: String): ConfigDraft {
            val parsed = NativeShadowsocksConfigConverter.parse(raw)
            val plain = NativeShareLink.decode(parsed.userInfo).let {
                if (':' in it) it else String(
                    runCatching { Base64.getUrlDecoder().decode(it) }.getOrElse { _ -> Base64.getDecoder().decode(it) },
                    Charsets.UTF_8,
                )
            }
            require(':' in plain)
            return draft(parsed, ConfigProtocol.SHADOWSOCKS)
                .let { it.copy(secret = plain.substringAfter(':'), params = it.params + ("method" to plain.substringBefore(':').lowercase())) }
        }

        private fun fromVmess(raw: String): ConfigDraft {
            val json = NativeVmessConfigConverter.decodeProfile(raw)
            // A non-zero alterId cannot run, and rebuilding the link would silently change it.
            require(json.optString("aid").let { it.isBlank() || it == "0" })
            val network = normalize(mapOf("type" to json.optString("net").ifBlank { "tcp" })).getValue("type")
            val params = LinkedHashMap<String, String>()
            params["type"] = network
            json.keys().asSequence().map { it as String }.forEach { key ->
                val value = json.optString(key)
                if (value.isEmpty()) return@forEach
                when (key) {
                    "v", "ps", "add", "port", "id", "aid", "net" -> Unit
                    "tls" -> params["security"] = when (value.lowercase()) { "true", "1", "tls" -> "tls"; "reality" -> "reality"; else -> "none" }
                    "scy" -> params["encryption"] = value
                    "type" -> if (network == "grpc") params["mode"] = value else if (value != "none") params["headertype"] = value
                    "path" -> params[if (network == "grpc") "servicename" else "path"] = value
                    else -> params[key.lowercase()] = value
                }
            }
            return ConfigDraft(
                protocol = ConfigProtocol.VMESS,
                name = json.optString("ps").ifBlank { NativeShareLink.decode(raw.substringAfter('#', "")) },
                address = json.optString("add"),
                port = json.optString("port"),
                secret = json.optString("id"),
                params = params,
            )
        }

        private fun encode(value: String): String = URLEncoder.encode(value, "UTF-8").replace("+", "%20")
    }
}
