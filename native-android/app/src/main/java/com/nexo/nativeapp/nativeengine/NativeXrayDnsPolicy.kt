package com.nexo.nativeapp.nativeengine

import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress
import java.net.URI
import java.util.Locale

/**
 * A validated, session-scoped DNS override. ProfileDefault deliberately carries
 * no server address so imported profile DNS configuration remains untouched.
 */
data class NativeXrayDnsPolicy private constructor(
    val serverAddress: String?,
    val bootstrapHost: String?,
    val bootstrapIp: String?,
) {
    companion object {
        val ProfileDefault = NativeXrayDnsPolicy(null, null, null)

        fun fromPreferences(
            mode: String?,
            customEndpoint: String?,
            customBootstrap: String?,
        ): NativeXrayDnsPolicy {
            return when (mode?.trim()?.takeIf(String::isNotEmpty) ?: "profile") {
                "profile" -> ProfileDefault
                "cloudflare" -> NativeXrayDnsPolicy(
                    serverAddress = "https://1.1.1.1/dns-query",
                    bootstrapHost = null,
                    bootstrapIp = null,
                )
                "google" -> NativeXrayDnsPolicy(
                    serverAddress = "https://8.8.8.8/dns-query",
                    bootstrapHost = null,
                    bootstrapIp = null,
                )
                "quad9" -> NativeXrayDnsPolicy(
                    serverAddress = "https://9.9.9.9/dns-query",
                    bootstrapHost = null,
                    bootstrapIp = null,
                )
                "custom" -> customPolicy(customEndpoint, customBootstrap)
                else -> throw IllegalArgumentException("Saved DNS mode is unsupported.")
            }
        }

        private fun customPolicy(endpoint: String?, bootstrap: String?): NativeXrayDnsPolicy {
            require(!endpoint.isNullOrBlank() && !bootstrap.isNullOrBlank()) {
                "Custom DNS requires an HTTPS endpoint and numeric bootstrap IP."
            }
            require(endpoint.length <= 512 && endpoint.none(Char::isISOControl)) {
                "Custom DNS endpoint is invalid."
            }
            val uri = runCatching { URI(endpoint.trim()) }.getOrNull()
            require(
                uri != null &&
                    uri.scheme.equals("https", ignoreCase = true) &&
                    !uri.host.isNullOrBlank() &&
                    (uri.port == -1 || uri.port in 1..65_535) &&
                    uri.userInfo == null &&
                    uri.rawQuery == null &&
                    uri.rawFragment == null,
            ) { "Custom DNS endpoint must be a valid HTTPS URL without credentials, query or fragment." }

            val host = uri!!.host.removePrefix("[").removeSuffix("]")
            val normalizedBootstrap = parseNumericAddress(bootstrap.trim())
            val hostAddress = parseNumericAddressOrNull(host)
            if (hostAddress != null) {
                require(hostAddress == normalizedBootstrap) {
                    "When the DoH endpoint uses an IP address, bootstrap must match that address."
                }
                return NativeXrayDnsPolicy(endpoint.trim(), null, null)
            }

            require(
                host.length <= 253 &&
                    host.split('.').all { label ->
                        label.isNotEmpty() && label.length <= 63 &&
                            label.first().isLetterOrDigit() &&
                            label.last().isLetterOrDigit() &&
                            label.all { it.isLetterOrDigit() || it == '-' }
                    },
            ) { "Custom DNS endpoint hostname is invalid." }
            return NativeXrayDnsPolicy(
                serverAddress = endpoint.trim(),
                bootstrapHost = host.lowercase(Locale.ROOT),
                bootstrapIp = normalizedBootstrap,
            )
        }

        private fun parseNumericAddress(value: String): String =
            parseNumericAddressOrNull(value)
                ?: throw IllegalArgumentException("Custom DNS bootstrap must be a numeric IPv4 or IPv6 address.")

        private fun parseNumericAddressOrNull(value: String): String? {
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
}
