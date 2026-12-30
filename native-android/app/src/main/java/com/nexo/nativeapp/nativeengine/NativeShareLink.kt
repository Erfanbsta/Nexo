package com.nexo.nativeapp.nativeengine

import java.net.URLDecoder

/**
 * A share link split into its parts. Deliberately not java.net.URI: real subscriptions put
 * spaces, pipes and braces in names and parameters, and underscores in host names.
 */
internal data class NativeShareLink(
    val scheme: String,
    /** Still percent-encoded; empty when the link has no credentials. */
    val userInfo: String,
    val host: String,
    /** The first port when the link lists several (Hysteria2 port hopping). */
    val port: Int,
    /** Lower-cased keys, decoded values. */
    val params: Map<String, String>,
    /** Decoded name after '#'. */
    val fragment: String,
    /** The port list exactly as written, when it names more than one port; otherwise null. */
    val portList: String? = null,
) {
    companion object {
        const val MAX_LINK_LENGTH = 16_384

        fun parse(link: String, label: String, defaultPort: Int? = null): NativeShareLink {
            val raw = link.trim()
            require(raw.length in 1..MAX_LINK_LENGTH) { "$label link is empty or too large." }
            val start = raw.indexOf("://")
            require(start > 0) { "$label link is not a valid URI." }
            var rest = raw.substring(start + 3)
            val hash = rest.indexOf('#')
            val fragment = if (hash >= 0) decode(rest.substring(hash + 1)) else ""
            if (hash >= 0) rest = rest.substring(0, hash)
            val mark = rest.indexOf('?')
            val query = if (mark >= 0) rest.substring(mark + 1) else ""
            if (mark >= 0) rest = rest.substring(0, mark)
            val at = rest.lastIndexOf('@')
            val userInfo = if (at >= 0) rest.substring(0, at) else ""
            val authority = rest.substring(at + 1).substringBefore('/')

            val host: String
            val portText: String
            if (authority.startsWith("[")) {
                val end = authority.indexOf(']')
                require(end > 1) { "$label link has an invalid server host." }
                host = authority.substring(1, end)
                portText = authority.substring(end + 1).removePrefix(":")
            } else {
                val colon = authority.lastIndexOf(':')
                host = if (colon >= 0) authority.substring(0, colon) else authority
                portText = if (colon >= 0) authority.substring(colon + 1) else ""
                require(':' !in host) { "$label link must put an IPv6 address in brackets." }
            }
            require(host.isNotBlank() && host.length <= 253 && host.none { it.isWhitespace() || it in "\"<>\\^`{|}%" }) {
                "$label link has an invalid server host."
            }
            val port = if (portText.isEmpty()) defaultPort
            else portText.substringBefore(',').substringBefore('-').toIntOrNull()
            require(port != null && port in 1..65535) { "$label link has an invalid server port." }
            return NativeShareLink(raw.substring(0, start).lowercase(), userInfo, host, port, parseQuery(query, label), fragment,
                portText.takeIf { ',' in it || '-' in it })
        }

        fun parseQuery(raw: String, label: String): Map<String, String> {
            val result = LinkedHashMap<String, String>()
            raw.split('&').filter { it.isNotBlank() }.forEach { item ->
                val key = decode(item.substringBefore('=')).trim().lowercase()
                val value = decode(item.substringAfter('=', ""))
                require(key.length <= 128 && value.length <= 8192) { "$label query parameter is too large." }
                val previous = result[key]
                require(previous.isNullOrBlank() || value.isBlank() || previous == value) {
                    "$label link has conflicting duplicate parameters."
                }
                if (previous.isNullOrBlank()) result[key] = value
            }
            return result
        }

        /** Percent-decoding only: '+' stays '+', and a stray '%' is kept rather than rejected. */
        fun decode(value: String): String = runCatching {
            URLDecoder.decode(value.replace("+", "%2B"), Charsets.UTF_8.name())
        }.getOrDefault(value)
    }
}
