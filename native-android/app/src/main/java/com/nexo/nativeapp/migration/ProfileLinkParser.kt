package com.nexo.nativeapp.migration

import java.net.URI

/**
 * Conservative VLESS URI validator for the Native import pipeline.
 * It deliberately preserves the original URI as payload for encrypted storage; it does not
 * generate runtime configs, start Xray, or change the existing Flutter tunnel owner.
 */
data class ParsedProfileLink(
    val displayName: String,
    val payload: String,
    val serverHost: String,
    val serverPort: Int,
)

object ProfileLinkParser {
    fun parse(raw: String, displayName: String? = null): ParsedProfileLink {
        val input = raw.trim()
        require(input.isNotEmpty()) { "Profile link is empty." }
        require(input.length <= MAX_LINK_LENGTH) { "Profile link is too large." }

        val uri = try {
            URI(input)
        } catch (error: Exception) {
            throw IllegalArgumentException("Profile link is not a valid URI.", error)
        }
        require(uri.scheme.equals("vless", ignoreCase = true)) {
            "Only VLESS links are supported by this Native import parser."
        }
        require(!uri.host.isNullOrBlank()) { "Profile link must include a server host." }
        require(uri.port in 1..65535) { "Profile link must include a valid server port." }
        require(!uri.rawUserInfo.isNullOrBlank()) { "Profile link must include an ID in its authority." }
        require(uri.rawUserInfo.length <= 256) { "Profile ID field is too large." }

        val name = displayName?.trim()?.takeIf { it.isNotEmpty() }
            ?: uri.fragment?.let { decodeFragment(it) }?.takeIf { it.isNotBlank() }
            ?: "${uri.host}:${uri.port}"
        require(name.length <= MAX_NAME_LENGTH) { "Profile name is too long." }

        return ParsedProfileLink(
            displayName = name,
            payload = input,
            serverHost = uri.host,
            serverPort = uri.port,
        )
    }

    private fun decodeFragment(fragment: String): String =
        runCatching { java.net.URLDecoder.decode(fragment.replace("+", "%2B"), Charsets.UTF_8.name()) }
            .getOrDefault(fragment)

    private const val MAX_LINK_LENGTH = 16 * 1024
    private const val MAX_NAME_LENGTH = 120
}
