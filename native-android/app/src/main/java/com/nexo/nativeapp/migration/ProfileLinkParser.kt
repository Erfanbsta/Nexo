package com.nexo.nativeapp.migration

import java.net.URI
import java.net.URLDecoder

/**
 * Validated VLESS link metadata for the Native profile pipeline.
 * The original URI remains the encrypted source payload; this parsed model is not an Xray config
 * and must not be used to start a tunnel until a reviewed runtime converter exists.
 */
data class ParsedProfileLink(
    val displayName: String,
    val payload: String,
    val serverHost: String,
    val serverPort: Int,
    val userId: String,
    val encryption: String,
    val network: String,
    val security: String,
    val flow: String?,
    val serverName: String?,
    val fingerprint: String?,
    val alpn: String?,
    val transportPath: String?,
    val transportHost: String?,
    val serviceName: String?,
)

object ProfileLinkParser {
    fun parse(raw: String, displayName: String? = null): ParsedProfileLink {
        val input = raw.trim()
        require(input.isNotEmpty()) { "Profile link is empty." }
        require(input.length <= MAX_LINK_LENGTH) { "Profile link is too large." }

        val uri = try { URI(input) } catch (error: Exception) {
            throw IllegalArgumentException("Profile link is not a valid URI.", error)
        }
        require(uri.scheme.equals("vless", ignoreCase = true)) {
            "Only VLESS links are supported by this Native import parser."
        }
        require(!uri.host.isNullOrBlank()) { "Profile link must include a server host." }
        require(uri.port in 1..65535) { "Profile link must include a valid server port." }
        require(!uri.rawUserInfo.isNullOrBlank()) { "Profile link must include an ID in its authority." }
        require(uri.rawUserInfo.length <= 256) { "Profile ID field is too large." }
        val userId = decode(uri.rawUserInfo)
        require(userId.isNotBlank() && userId.length <= 256) { "Profile ID field is invalid." }

        val parameters = parseQuery(uri.rawQuery)
        val encryption = parameters["encryption"] ?: "none"
        require(encryption.equals("none", ignoreCase = true)) {
            "VLESS encryption parameter is unsupported; expected none."
        }
        val network = parameters["type"] ?: parameters["network"] ?: "tcp"
        val security = parameters["security"] ?: "none"
        val flow = parameters["flow"]?.takeIf { it.isNotBlank() }
        val serverName = parameters["sni"]?.takeIf { it.isNotBlank() }
        val fingerprint = parameters["fp"]?.takeIf { it.isNotBlank() }
        val alpn = parameters["alpn"]?.takeIf { it.isNotBlank() }
        val transportPath = parameters["path"]?.takeIf { it.isNotBlank() }
        val transportHost = parameters["host"]?.takeIf { it.isNotBlank() }
        val serviceName = parameters["serviceName"]?.takeIf { it.isNotBlank() }

        listOfNotNull(network, security, flow, serverName, fingerprint, alpn, transportPath, transportHost, serviceName)
            .forEach { require(it.length <= MAX_PARAMETER_LENGTH) { "VLESS parameter is too long." } }
        require(network.length <= 32 && security.length <= 32) { "VLESS transport/security value is invalid." }

        val name = displayName?.trim()?.takeIf { it.isNotEmpty() }
            ?: uri.fragment?.let { decode(it) }?.takeIf { it.isNotBlank() }
            ?: "${uri.host}:${uri.port}"
        require(name.length <= MAX_NAME_LENGTH) { "Profile name is too long." }

        return ParsedProfileLink(
            displayName = name, payload = input, serverHost = uri.host, serverPort = uri.port,
            userId = userId, encryption = encryption, network = network, security = security,
            flow = flow, serverName = serverName, fingerprint = fingerprint, alpn = alpn,
            transportPath = transportPath, transportHost = transportHost, serviceName = serviceName,
        )
    }

    private fun parseQuery(rawQuery: String?): Map<String, String> {
        if (rawQuery.isNullOrBlank()) return emptyMap()
        val result = linkedMapOf<String, String>()
        rawQuery.split('&').filter { it.isNotBlank() }.forEach { pair ->
            val parts = pair.split('=', limit = 2)
            val key = decode(parts[0]).trim()
            val value = decode(parts.getOrElse(1) { "" })
            require(key.isNotBlank() && key.length <= 64) { "VLESS parameter name is invalid." }
            require(key !in result) { "VLESS link contains duplicate parameter '$key'." }
            require(value.length <= MAX_PARAMETER_LENGTH) { "VLESS parameter is too long." }
            result[key] = value
        }
        return result
    }

    private fun decode(value: String): String =
        runCatching { URLDecoder.decode(value.replace("+", "%2B"), Charsets.UTF_8.name()) }
            .getOrDefault(value)

    private const val MAX_LINK_LENGTH = 16 * 1024
    private const val MAX_NAME_LENGTH = 120
    private const val MAX_PARAMETER_LENGTH = 4096
}
