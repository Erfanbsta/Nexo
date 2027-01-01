package com.nexo.nativeapp.migration

import com.nexo.nativeapp.nativeengine.NativeWireGuardConfigConverter
import org.json.JSONArray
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

        val decoded = decodeIfBase64(content.trim().removePrefix("\uFEFF"))
        val text = decoded.trim().removePrefix("\uFEFF")
        val wireGuard = text.takeIf(NativeWireGuardConfigConverter::isQuickConfig)?.let(::listOf)
        val entries = wireGuard ?: jsonEntries(text) ?: decoded.lineSequence()
            .map { it.trim().removePrefix("\uFEFF").replace("&amp;", "&") }
            .filter { it.isNotEmpty() && !it.startsWith("#") }
            .toList()
        require(entries.isNotEmpty()) { "Subscription contains no profile links." }

        val parsed = mutableListOf<ParsedNativeProfilePayload>()
        val seenPayloads = mutableSetOf<String>()
        var skippedCount = (entries.size - MAX_PROFILE_COUNT).coerceAtLeast(0)
        var firstProblem: String? = null
        entries.take(MAX_PROFILE_COUNT).forEach { entry ->
            val candidate = try {
                require(SUPPORTED_SCHEMES.any { entry.startsWith("$it://", ignoreCase = true) } || entry.startsWith("{") ||
                    NativeWireGuardConfigConverter.isQuickConfig(entry)) {
                    "Unsupported link type."
                }
                NativeProfilePayloadParser.parse(entry)
            } catch (failure: Exception) {
                if (firstProblem == null && "://" in entry) firstProblem = failure.message
                null
            }
            if (candidate == null || !seenPayloads.add(candidate.payload)) {
                skippedCount++
            } else {
                parsed += candidate
            }
        }
        require(parsed.isNotEmpty()) {
            "Subscription contains no valid supported profile entries." + firstProblem?.let { " First problem: $it" }.orEmpty()
        }
        return ParsedSubscription(parsed, skippedCount)
    }

    /** A JSON config, or an array of them; null when the content is a list of lines. */
    private fun jsonEntries(content: String): List<String>? = when {
        content.startsWith("[") -> runCatching {
            val array = JSONArray(content)
            (0 until array.length()).map { index ->
                val item = array.get(index)
                if (item is String) item else item.toString()
            }
        }.getOrNull()
        // One config pretty-printed over many lines. One config per line is read line by line.
        content.startsWith("{") && content.lineSequence().first().trim().let { !it.endsWith("}") } -> listOf(content)
        else -> null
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
            // Match the plain-text path: a UTF-8 BOM may precede a Base64-wrapped
            // JSON document and must not make an otherwise valid payload look opaque.
            val normalized = decodedText.trimStart().removePrefix("\uFEFF").trimStart()
            normalized.startsWith("{") || normalized.startsWith("[") ||
                NativeWireGuardConfigConverter.isQuickConfig(normalized) ||
                SUPPORTED_SCHEMES.any { normalized.contains("$it://", ignoreCase = true) }
        } ?: value
    }

    // socks5 is accepted by NativeProfilePayloadParser and must not be dropped here.
    // Hysteria 1 is recognized for decoding/list splitting, then skipped by the profile parser.
    private val SUPPORTED_SCHEMES = setOf("vless", "vmess", "trojan", "ss", "socks", "socks5", "http", "https", "hysteria", "hysteria2", "hy2", "wireguard", "wg", "masque", "masterdns")
    private const val MAX_CONTENT_BYTES = NativeSubscriptionContentParser.MAX_CONTENT_BYTES
    private const val MAX_PROFILE_COUNT = 2000
    private const val BASE64_CHARS = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/=_-"
}
