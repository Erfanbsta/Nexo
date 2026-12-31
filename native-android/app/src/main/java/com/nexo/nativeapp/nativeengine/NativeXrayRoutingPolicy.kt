package com.nexo.nativeapp.nativeengine

import java.net.IDN
import java.net.Inet6Address
import java.net.InetAddress
import java.util.Locale

data class NativeXrayRoutingRule internal constructor(
    val field: String,
    val value: String,
    val action: Action,
) {
    enum class Action { PROXY, DIRECT, BLOCK }

    init {
        require(field == "domain" || field == "ip")
        require(value.isNotBlank() && value.none(Char::isISOControl) && value.none(Char::isWhitespace))
    }
}

/**
 * Parses the persisted one-rule-per-line syntax into a small, typed policy.
 *
 * Syntax: domain:example.com => direct
 *         ip:192.0.2.10 => proxy
 *         cidr:10.0.0.0/8 => block
 *         geoip:private => block
 *         geosite:category-ads => block
 *
 * User rules are scoped to Nexo's generated native TUN ingress and take precedence
 * over imported profile rules. They never rewrite or reorder imported rules.
 */
internal object NativeXrayRoutingPolicy {
    const val MAX_RULES = 256
    const val MAX_RULE_BYTES = 1_024

    fun parse(source: String?): List<NativeXrayRoutingRule> {
        if (source.isNullOrBlank()) return emptyList()
        require(source.toByteArray(Charsets.UTF_8).size <= 64 * 1024) {
            "Custom routing rules exceed the 64 KiB limit."
        }
        val result = mutableListOf<NativeXrayRoutingRule>()
        val seen = mutableSetOf<String>()
        source.lineSequence().forEachIndexed { index, rawLine ->
            val line = rawLine.trim()
            if (line.isEmpty() || line.startsWith("#")) return@forEachIndexed
            require(line.length <= MAX_RULE_BYTES) {
                "Custom routing rule at line ${index + 1} is too long."
            }
            val separator = line.indexOf("=>")
            require(separator > 0 && separator == line.lastIndexOf("=>")) {
                "Custom routing rule at line ${index + 1} must use 'matcher => action'."
            }
            val matcher = line.substring(0, separator).trim()
            val actionText = line.substring(separator + 2).trim().lowercase(Locale.ROOT)
            val action = when (actionText) {
                "proxy" -> NativeXrayRoutingRule.Action.PROXY
                "direct" -> NativeXrayRoutingRule.Action.DIRECT
                "block" -> NativeXrayRoutingRule.Action.BLOCK
                else -> throw IllegalArgumentException("Custom routing action at line ${index + 1} is unsupported.")
            }
            val colon = matcher.indexOf(':')
            require(colon > 0) {
                "Custom routing matcher at line ${index + 1} must include a supported type prefix."
            }
            val type = matcher.substring(0, colon).lowercase(Locale.ROOT)
            val rawValue = matcher.substring(colon + 1).trim()
            require(rawValue.isNotEmpty() && rawValue.none(Char::isISOControl) && rawValue.none(Char::isWhitespace)) {
                "Custom routing matcher at line ${index + 1} is invalid."
            }
            val (field, value) = when (type) {
                "domain" -> "domain" to "domain:${normalizeDomain(rawValue)}"
                "full" -> "domain" to "full:${normalizeDomain(rawValue)}"
                "ip" -> "ip" to "${normalizeIp(rawValue)}/${if (':' in rawValue) 128 else 32}"
                "cidr" -> "ip" to normalizeCidr(rawValue)
                "geoip" -> "ip" to "geoip:${normalizeGeoListName(rawValue)}"
                "geosite" -> "domain" to "geosite:${normalizeGeoListName(rawValue)}"
                else -> throw IllegalArgumentException("Custom routing matcher type at line ${index + 1} is unsupported.")
            }
            val identity = "$field:$value".lowercase(Locale.ROOT)
            require(seen.add(identity)) {
                "Custom routing rule at line ${index + 1} duplicates an earlier matcher."
            }
            result += NativeXrayRoutingRule(field, value, action)
            require(result.size <= MAX_RULES) { "Too many custom routing rules." }
        }
        return result
    }

    private fun normalizeDomain(value: String): String {
        val trimmed = value.removeSuffix(".")
        val ascii = runCatching { IDN.toASCII(trimmed, IDN.USE_STD3_ASCII_RULES) }.getOrNull()
        require(!ascii.isNullOrBlank() && ascii.length <= 253 &&
            ascii.split('.').all { it.isNotEmpty() && it.length <= 63 }) {
            "Custom routing domain is invalid."
        }
        return ascii.lowercase(Locale.ROOT)
    }

    private fun normalizeGeoListName(value: String): String {
        require(value.length in 1..64 && value.matches(Regex("[A-Za-z0-9_-][A-Za-z0-9_!-]*"))) {
            "Custom GeoIP/GeoSite list name is invalid."
        }
        return value.lowercase(Locale.ROOT)
    }

    private fun normalizeIp(value: String): String =
        parseNumericAddress(value) ?: throw IllegalArgumentException("Custom routing IP must be numeric.")

    private fun normalizeCidr(value: String): String {
        val parts = value.split('/')
        require(parts.size == 2 && parts[1].matches(Regex("[0-9]{1,3}"))) {
            "Custom routing CIDR is invalid."
        }
        val address = parseNumericAddress(parts[0])
            ?: throw IllegalArgumentException("Custom routing CIDR address must be numeric.")
        val prefix = parts[1].toIntOrNull()
        val maxPrefix = if (':' in parts[0]) 128 else 32
        require(prefix != null && prefix in 0..maxPrefix) { "Custom routing CIDR prefix is invalid." }
        return "$address/$prefix"
    }

    private fun parseNumericAddress(value: String): String? {
        if (value.isBlank() || value.length > 64 || '%' in value) return null
        return when {
            value.matches(Regex("(?:[0-9]{1,3}\\.){3}[0-9]{1,3}")) -> {
                val parts = value.split('.')
                val octets = parts.map { it.toIntOrNull() }
                if (octets.any { it == null || it !in 0..255 } ||
                    parts.indices.any { parts[it] != octets[it].toString() }
                ) return null
                InetAddress.getByAddress(octets.map { it!!.toByte() }.toByteArray()).hostAddress
            }
            ':' in value && value.matches(Regex("[0-9A-Fa-f:.]+")) -> {
                val address = runCatching { InetAddress.getByName(value) }.getOrNull()
                if (address !is Inet6Address || address.address.size != 16) return null
                address.hostAddress.lowercase(Locale.ROOT)
            }
            else -> null
        }
    }
}
