package com.nexo.nativeapp.migration

import com.nexo.nativeapp.nativeengine.NativeStrictBase64Decoder
import java.net.URLDecoder
import java.net.URLEncoder
import java.util.Base64
import org.json.JSONObject

/**
 * The parts of a share link that the edit screen shows as separate fields.
 * A null [secret] or [sni] means the link type has no such field.
 */
data class ShareLinkValues(
    val address: String,
    val port: String,
    val secret: String? = null,
    val sni: String? = null,
)

/**
 * Reads and rewrites single fields of a share link. Everything that was not edited
 * (transport, path, unknown parameters, the name fragment) is kept exactly as it was.
 */
object ShareLinkFields {
    fun secretLabel(link: String): String = when (scheme(link)) {
        "vless", "vmess" -> "User ID"
        else -> "Password"
    }

    /** Null when the payload cannot be edited field by field (raw JSON, legacy forms). */
    fun read(link: String): ShareLinkValues? = runCatching {
        if (scheme(link) == "vmess" && '@' !in link.substringBefore('#')) return@runCatching readVmess(link)
        val parts = split(link) ?: return@runCatching null
        when (scheme(link)) {
            "vless", "trojan", "hysteria2", "hy2" -> ShareLinkValues(
                parts.host, parts.port, decode(parts.userInfo), query(parts.query, "sni"),
            )
            "ss" -> ssCredential(parts.userInfo)?.let { (_, password) ->
                ShareLinkValues(parts.host, parts.port, password)
            }
            "socks", "socks5", "http" -> ShareLinkValues(parts.host, parts.port)
            else -> null
        }
    }.getOrNull()

    /** Returns [link] with only the fields that differ from [read] replaced. */
    fun write(link: String, edited: ShareLinkValues): String {
        val current = requireNotNull(read(link)) { "This config can only be edited as raw text." }
        if (edited == current) return link
        val address = edited.address.trim()
        val port = edited.port.trim()
        require(address.isNotEmpty() && address.none(Char::isWhitespace) && address.none { it in "/?#@" }) {
            "Enter a valid server address."
        }
        require(port.toIntOrNull() in 1..65535) { "Port must be a number from 1 to 65535." }
        require(edited.secret == null || edited.secret.isNotEmpty()) { "${secretLabel(link)} cannot be empty." }
        if (scheme(link) == "vmess" && '@' !in link.substringBefore('#')) return writeVmess(link, current, edited.copy(address = address, port = port))

        val parts = requireNotNull(split(link))
        val host = if (address == current.address) parts.rawHost
        else if (':' in address && !address.startsWith("[")) "[$address]" else address
        val userInfo = when {
            edited.secret == current.secret -> parts.userInfo
            scheme(link) == "ss" -> ssUserInfo(parts.userInfo, edited.secret!!)
            else -> encode(edited.secret!!)
        }
        val newQuery = if (edited.sni == current.sni) parts.query
        else replaceQuery(parts.query, "sni", edited.sni.orEmpty().trim())
        return buildString {
            append(parts.prefix)
            if (userInfo.isNotEmpty()) append(userInfo).append('@')
            append(host).append(':').append(port).append(parts.path)
            if (newQuery != null) append('?').append(newQuery)
            append(parts.fragment)
        }
    }

    private class Parts(
        val prefix: String,
        val userInfo: String,
        val rawHost: String,
        val port: String,
        val path: String,
        val query: String?,
        val fragment: String,
    ) {
        val host: String get() = rawHost.removePrefix("[").removeSuffix("]")
    }

    private fun scheme(link: String) = link.trim().substringBefore("://", "").lowercase()

    private fun split(link: String): Parts? {
        val value = link.trim()
        val start = value.indexOf("://")
        if (start <= 0) return null
        val prefix = value.substring(0, start + 3)
        var rest = value.substring(start + 3)
        val hash = rest.indexOf('#')
        val fragment = if (hash >= 0) rest.substring(hash) else ""
        if (hash >= 0) rest = rest.substring(0, hash)
        val mark = rest.indexOf('?')
        val query = if (mark >= 0) rest.substring(mark + 1) else null
        if (mark >= 0) rest = rest.substring(0, mark)
        val at = rest.lastIndexOf('@')
        val userInfo = if (at >= 0) rest.substring(0, at) else ""
        val tail = rest.substring(at + 1)
        val slash = tail.indexOf('/')
        val path = if (slash >= 0) tail.substring(slash) else ""
        val hostPort = if (slash >= 0) tail.substring(0, slash) else tail
        val colon = hostPort.lastIndexOf(':')
        if (colon <= 0) return null
        return Parts(prefix, userInfo, hostPort.substring(0, colon), hostPort.substring(colon + 1), path, query, fragment)
    }

    private fun query(raw: String?, key: String): String =
        raw.orEmpty().split('&').firstOrNull { decode(it.substringBefore('=')).equals(key, ignoreCase = true) }
            ?.let { decode(it.substringAfter('=', "")) }.orEmpty()

    private fun replaceQuery(raw: String?, key: String, value: String): String? {
        val items = raw.orEmpty().split('&').filter(String::isNotEmpty).toMutableList()
        val index = items.indexOfFirst { decode(it.substringBefore('=')).equals(key, ignoreCase = true) }
        when {
            value.isEmpty() -> if (index >= 0) items.removeAt(index)
            index >= 0 -> items[index] = items[index].substringBefore('=') + "=" + encode(value)
            else -> items.add("$key=${encode(value)}")
        }
        return items.takeIf { it.isNotEmpty() }?.joinToString("&")
    }

    private fun decode(value: String): String =
        URLDecoder.decode(value.replace("+", "%2B"), "UTF-8")

    private fun encode(value: String): String =
        URLEncoder.encode(value, "UTF-8").replace("+", "%20")

    private fun base64Text(value: String): String {
        val bytes = NativeStrictBase64Decoder.decode(value)
        return try {
            Charsets.UTF_8.newDecoder()
                .onMalformedInput(java.nio.charset.CodingErrorAction.REPORT)
                .onUnmappableCharacter(java.nio.charset.CodingErrorAction.REPORT)
                .decode(java.nio.ByteBuffer.wrap(bytes))
                .toString()
        } catch (failure: Exception) {
            throw IllegalArgumentException("Encoded profile is not valid UTF-8.", failure)
        } finally {
            bytes.fill(0)
        }
    }

    private fun ssCredential(userInfo: String): Pair<String, String>? {
        if (userInfo.isEmpty()) return null
        val text = if (':' in userInfo) decode(userInfo) else base64Text(decode(userInfo))
        if (':' !in text) return null
        return text.substringBefore(':') to text.substringAfter(':')
    }

    private fun ssUserInfo(previous: String, password: String): String {
        val method = requireNotNull(ssCredential(previous)).first
        if (':' in previous) return "${encode(method)}:${encode(password)}"
        return Base64.getUrlEncoder().withoutPadding()
            .encodeToString("$method:$password".toByteArray(Charsets.UTF_8))
    }

    private fun vmessJson(link: String): JSONObject =
        JSONObject(base64Text(link.trim().substringAfter("://").substringBefore('#').trim()))

    private fun readVmess(link: String): ShareLinkValues {
        val json = vmessJson(link)
        return ShareLinkValues(
            json.optString("add"), json.optString("port"), json.optString("id"), json.optString("sni"),
        )
    }

    private fun writeVmess(link: String, current: ShareLinkValues, edited: ShareLinkValues): String {
        val json = vmessJson(link)
        if (edited.address != current.address) json.put("add", edited.address)
        if (edited.port != current.port) {
            if (json.opt("port") is Number) json.put("port", edited.port.toInt()) else json.put("port", edited.port)
        }
        if (edited.secret != current.secret) json.put("id", edited.secret)
        if (edited.sni != current.sni) json.put("sni", edited.sni.orEmpty().trim())
        val encoded = Base64.getEncoder().encodeToString(json.toString().toByteArray(Charsets.UTF_8))
        val fragment = link.indexOf('#').let { if (it >= 0) link.substring(it).trim() else "" }
        return link.trim().substringBefore("://") + "://" + encoded + fragment
    }
}
