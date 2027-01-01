package com.nexo.nativeapp.nativeengine

import org.json.JSONObject
import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction

/** Converts VMess share links, both the base64 JSON form and the URI form. */
object NativeVmessConfigConverter {
    const val MAX_LINK_LENGTH = NativeShareLink.MAX_LINK_LENGTH
    private const val MAX_ENCODED_LENGTH = 16_376 // 16 KiB minus the vmess:// scheme
    private const val MAX_DECODED_JSON_BYTES = 12 * 1024
    private val UUID = Regex("(?i)[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}|[0-9a-f]{32}")
    private val CIPHERS = setOf("auto", "aes-128-gcm", "chacha20-poly1305", "none", "zero")

    fun convert(link: String): String {
        val raw = link.trim()
        require(raw.length in 1..MAX_LINK_LENGTH) { "VMess link has an invalid or oversized encoded payload." }
        require(raw.startsWith("vmess://", true)) { "Only VMess share links are supported." }
        if ('@' in raw.substringBefore('#')) return convertUri(raw)
        val profile = decodeProfile(raw)

        val host = profile.stringOrEmpty("add").trim().removePrefix("[").removeSuffix("]")
        require(host.isNotBlank() && host.length <= 253 && host.none { it.isWhitespace() || it == '/' || it == '@' }) {
            "VMess profile has an invalid server host."
        }
        val port = profile.stringOrEmpty("port").trim().toIntOrNull()
        require(port != null && port in 1..65535) { "VMess profile has an invalid server port." }

        // The JSON form reuses "type", "path" and "host" for different things per transport.
        val network = NativeStreamSettings.network(mapOf("type" to profile.stringOrEmpty("net")), "VMess")
        val type = profile.stringOrEmpty("type")
        val tlsMode = profile.stringOrEmpty("tls").lowercase()
        require(tlsMode in setOf("", "tls", "true", "1", "none", "false", "0", "reality")) { "Unsupported VMess security mode." }
        val params = LinkedHashMap<String, String>()
        params["type"] = network
        params["security"] = when (tlsMode) { "tls", "true", "1" -> "tls"; "reality" -> "reality"; else -> "none" }
        params["host"] = profile.stringOrEmpty("host")
        params["path"] = profile.stringOrEmpty("path")
        when (network) {
            "tcp", "kcp" -> params["headertype"] = type
            "grpc" -> {
                params["mode"] = type.ifBlank { profile.stringOrEmpty("mode") }
                params["authority"] = profile.stringOrEmpty("authority").ifBlank { profile.stringOrEmpty("host") }
                params["host"] = ""
            }
            "xhttp" -> params["mode"] = profile.stringOrEmpty("mode").ifBlank { if (type == "none") "" else type }
        }
        if (network == "kcp") {
            require(listOf("congestion", "readBufferSize", "writeBufferSize").all { profile.stringOrEmpty(it).isBlank() }) {
                "Legacy VMess mKCP congestion and buffer options are not supported by Xray."
            }
            params["seed"] = profile.stringOrEmpty("seed").ifBlank { params.getValue("path") }
            for (key in listOf("mtu", "tti", "uplinkCapacity", "downlinkCapacity", "cwndMultiplier", "maxSendingWindow")) {
                params[key.lowercase()] = profile.stringOrEmpty(key)
            }
        }
        for (key in listOf(
            "sni", "fp", "alpn", "pbk", "sid", "spx", "pcs", "vcn", "ech", "extra", "fm",
            "nexo-mux-enabled", "nexo-mux-max-inner-conns", "nexo-mux-xudp-max-inner-conns",
            "nexo-mux-max-reuse-times", "nexo-mux-xudp-max-reuse-times", "nexo-mux-udp443",
        )) {
            // Do not materialize absent Nexo extensions as empty entries: the
            // multiplex policy treats any present extension as an explicit request.
            profile.stringOrEmpty(key).takeIf { it.isNotEmpty() }?.let { params[key] = it }
        }
        return build(
            host, port, profile.stringOrEmpty("id").trim(), profile.stringOrEmpty("aid").ifBlank { "0" },
            profile.stringOrEmpty("scy"), params,
        )
    }

    private fun convertUri(raw: String): String {
        val parsed = NativeShareLink.parse(raw, "VMess")
        return build(
            parsed.host, parsed.port, NativeShareLink.decode(parsed.userInfo), "0",
            parsed.params["encryption"].orEmpty(), parsed.params,
        )
    }

    private fun build(
        host: String,
        port: Int,
        id: String,
        alterIdText: String,
        cipherText: String,
        params: Map<String, String>,
    ): String {
        require(id.matches(UUID)) { "VMess profile has a malformed UUID." }
        val alterId = alterIdText.ifBlank { "0" }.toIntOrNull()
        // The pinned Xray runtime only speaks VMess AEAD, so legacy alterId accounts cannot connect.
        require(alterId == 0) { "Non-zero VMess alterId is not supported by the Xray runtime." }
        val cipher = cipherText.lowercase().ifBlank { "auto" }
        require(cipher in CIPHERS) { "Unsupported VMess security '${NativeStreamSettings.safe(cipher)}'." }
        val stream = NativeStreamSettings.build(params, host, "VMess")
        val settings = JSONObject().put("address", host).put("port", port).put("id", id)
            // Xray treats the legacy "none"/"zero" names as automatic selection.
            .put("security", if (cipher == "none" || cipher == "zero") "auto" else cipher)
        NativeXrayMultiplexPolicy.fromShareParams("vmess", params)?.let { settings.put("multiplex", it) }
        return NativeStreamSettings.config("vmess", settings, stream)
    }

    /** The profile JSON of a base64 VMess link; the temporary decoded bytes are cleared. */
    internal fun decodeProfile(link: String): JSONObject {
        val encoded = link.trim().substringAfter("://").substringBefore('#').trim()
        require(encoded.isNotBlank() && encoded.length <= MAX_ENCODED_LENGTH) {
            "VMess link has an invalid or oversized encoded payload."
        }
        val bytes = NativeStrictBase64Decoder.decode(encoded)
        try {
            require(bytes.size in 1..MAX_DECODED_JSON_BYTES) { "VMess decoded profile is empty or too large." }
            val text = try {
                Charsets.UTF_8.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(bytes))
                    .toString()
            } catch (failure: Exception) {
                throw IllegalArgumentException("VMess profile is not valid UTF-8.", failure)
            }
            return try { JSONObject(text) } catch (failure: Exception) {
                throw IllegalArgumentException("VMess link payload is not valid JSON.")
            }
        } finally {
            bytes.fill(0)
        }
    }
}


/** JSONObject.optString can stringify JSONObject.NULL as the literal "null" on JVM. */
private fun JSONObject.stringOrEmpty(name: String): String =
    opt(name)?.takeUnless { it === JSONObject.NULL }?.toString().orEmpty()
