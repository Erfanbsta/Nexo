package com.nexo.nativeapp.migration

import java.util.Base64

/**
 * Parses subscription response content only; it deliberately does not fetch remote URLs.
 * Accepts plain newline-delimited VLESS links or a Base64-wrapped text subscription.
 * Every non-comment entry must be a supported VLESS URI before import can proceed.
 */
data class ParsedSubscription(val profiles: List<ParsedProfileLink>)

object NativeSubscriptionParser {
    fun parse(content: String): ParsedSubscription {
        require(content.isNotBlank()) { "Subscription content is empty." }
        require(content.length <= MAX_CONTENT_LENGTH) { "Subscription content is too large." }

        val decoded = decodeIfBase64(content.trim())
        val entries = decoded.lineSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() && !it.startsWith("#") }
            .toList()
        require(entries.isNotEmpty()) { "Subscription contains no profile links." }
        require(entries.size <= MAX_PROFILE_COUNT) { "Subscription contains too many profiles." }

        val parsed = entries.map { ProfileLinkParser.parse(it) }
        require(parsed.distinctBy { it.payload }.size == parsed.size) {
            "Subscription contains duplicate profile links."
        }
        return ParsedSubscription(parsed)
    }

    private fun decodeIfBase64(value: String): String {
        if (value.startsWith("vless://", ignoreCase = true) ||
            value.contains("\\nvless://", ignoreCase = true)
        ) return value

        val compact = value.filterNot { it.isWhitespace() }
        if (compact.isEmpty() || compact.any { it !in BASE64_CHARS }) return value

        val decoded = runCatching {
            val bytes = runCatching { Base64.getDecoder().decode(compact) }
                .getOrElse { Base64.getUrlDecoder().decode(compact) }
            String(bytes, Charsets.UTF_8)
        }.getOrNull() ?: return value

        return decoded.takeIf { it.contains("vless://", ignoreCase = true) } ?: value
    }

    private const val MAX_CONTENT_LENGTH = 1024 * 1024
    private const val MAX_PROFILE_COUNT = 500
    private const val BASE64_CHARS = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/=_-"
}
