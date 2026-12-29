package com.nexo.nativeapp.migration

import java.util.Base64
import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction

/**
 * Parses subscription response content only; it deliberately does not fetch remote URLs.
 * Accepts plain newline-delimited supported share links or a Base64-wrapped text subscription.
 * Invalid, unsupported and duplicate entries are skipped; at least one valid entry is required.
 */
data class ParsedSubscription(
    val profiles: List<ParsedNativeProfilePayload>,
    val skippedCount: Int = 0,
)

object NativeSubscriptionParser {
    fun parse(content: String): ParsedSubscription {
        require(content.isNotBlank()) { "Subscription content is empty." }
        require(content.toByteArray(Charsets.UTF_8).size <= MAX_CONTENT_BYTES) {
            "Subscription content is too large."
        }

        val normalized = content.trim().removePrefix("\uFEFF")
        if (normalized.startsWith("{")) {
            val jsonProfile = NativeProfilePayloadParser.parse(normalized)
            require(jsonProfile is ParsedNativeProfilePayload.XrayJson) {
                "Subscription JSON must be a raw Xray config."
            }
            return ParsedSubscription(listOf(jsonProfile))
        }

        val decoded = decodeIfBase64(normalized)
        val decodedNormalized = decoded.trim().removePrefix("\uFEFF")
        if (decodedNormalized.startsWith("{")) {
            val jsonProfile = NativeProfilePayloadParser.parse(decodedNormalized)
            require(jsonProfile is ParsedNativeProfilePayload.XrayJson) {
                "Subscription JSON must be a raw Xray config."
            }
            return ParsedSubscription(listOf(jsonProfile))
        }
        val entries = decodedNormalized.lineSequence()
            .map { it.trim().removePrefix("\uFEFF") }
            .filter { it.isNotEmpty() && !it.startsWith("#") }
            .toList()
        require(entries.isNotEmpty()) { "Subscription contains no profile links." }
        require(entries.size <= MAX_PROFILE_COUNT) { "Subscription contains too many profiles." }

        val parsed = mutableListOf<ParsedNativeProfilePayload>()
        val seenPayloads = mutableSetOf<String>()
        var skippedCount = 0
        entries.forEach { entry ->
            val candidate = try {
                require(SUPPORTED_SCHEMES.any { entry.startsWith("$it://", ignoreCase = true) } || entry.startsWith("{"))
                NativeProfilePayloadParser.parse(entry)
            } catch (_: Exception) {
                null
            }
            if (candidate == null || !seenPayloads.add(candidate.payload)) {
                skippedCount++
            } else {
                parsed += candidate
            }
        }
        require(parsed.isNotEmpty()) { "Subscription contains no valid supported profile entries." }
        return ParsedSubscription(parsed, skippedCount)
    }

    private fun decodeIfBase64(value: String): String {
        if (SUPPORTED_SCHEMES.any { scheme ->
                value.startsWith("$scheme://", ignoreCase = true) ||
                    value.contains("\n$scheme://", ignoreCase = true)
            }
        ) return value

        val compact = value.filterNot { it.isWhitespace() }
        if (compact.isEmpty() || compact.any { it !in BASE64_CHARS }) return value

        val bytes = runCatching { Base64.getDecoder().decode(compact) }
            .getOrElse { runCatching { Base64.getUrlDecoder().decode(compact) }.getOrNull() }
            ?: return value
        val decoded = try {
            Charsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
                .decode(ByteBuffer.wrap(bytes))
                .toString()
        } catch (failure: Exception) {
            throw IllegalArgumentException("Base64 subscription content is not valid UTF-8.", failure)
        } finally {
            // Subscription payloads contain credentials. Do not leave the temporary decoded
            // byte array resident after producing the validated UTF-8 string.
            bytes.fill(0)
        }

        return decoded.takeIf { decodedText ->
            decodedText.trimStart().startsWith("{") ||
                SUPPORTED_SCHEMES.any { decodedText.contains("$it://", ignoreCase = true) }
        } ?: value
    }

    // socks5 is accepted by NativeProfilePayloadParser and must not be dropped here.
    // Legacy hysteria:// links remain unsupported by the current converter; standard
    // hysteria2:// and hy2:// links are routed through the Xray Hysteria v2 converter.
    private val SUPPORTED_SCHEMES = setOf("vless", "vmess", "trojan", "ss", "socks", "socks5", "http", "https", "hysteria", "hysteria2", "hy2")
    private const val MAX_CONTENT_BYTES = 1024 * 1024
    private const val MAX_PROFILE_COUNT = 500
    private const val BASE64_CHARS = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/=_-"
}
