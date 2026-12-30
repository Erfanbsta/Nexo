package com.nexo.nativeapp.migration

import com.nexo.nativeapp.nativeengine.NativeShareLink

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

        require(input.startsWith("vless://", ignoreCase = true)) {
            "Only VLESS links are supported by this Native import parser."
        }
        val link = NativeShareLink.parse(input, "VLESS")
        require(link.userInfo.isNotBlank()) { "Profile link must include an ID in its authority." }
        require(link.userInfo.length <= 256) { "Profile ID field is too large." }
        val userId = NativeShareLink.decode(link.userInfo)
        require(userId.isNotBlank()) { "Profile ID field is invalid." }

        val parameters = link.params
        val encryption = parameters["encryption"]?.takeIf { it.isNotBlank() } ?: "none"
        VlessEncryptionValidator.validate(encryption)
        val network = parameters["type"] ?: parameters["network"] ?: "tcp"
        val security = parameters["security"] ?: "none"
        val flow = parameters["flow"]?.takeIf { it.isNotBlank() }
        val serverName = parameters["sni"]?.takeIf { it.isNotBlank() }
        val fingerprint = parameters["fp"]?.takeIf { it.isNotBlank() }
        val alpn = parameters["alpn"]?.takeIf { it.isNotBlank() }
        val transportPath = parameters["path"]?.takeIf { it.isNotBlank() }
        val transportHost = parameters["host"]?.takeIf { it.isNotBlank() }
        val serviceName = parameters["servicename"]?.takeIf { it.isNotBlank() }

        listOfNotNull(network, security, flow, serverName, fingerprint, alpn, transportPath, transportHost, serviceName)
            .forEach { require(it.length <= MAX_PARAMETER_LENGTH) { "VLESS parameter is too long." } }
        require(network.length <= 32 && security.length <= 32) { "VLESS transport/security value is invalid." }

        val name = displayName?.trim()?.takeIf { it.isNotEmpty() }
            ?: link.fragment.takeIf { it.isNotBlank() }
            ?: "${link.host}:${link.port}"

        return ParsedProfileLink(
            displayName = name.take(MAX_NAME_LENGTH), payload = input, serverHost = link.host, serverPort = link.port,
            userId = userId, encryption = encryption, network = network, security = security,
            flow = flow, serverName = serverName, fingerprint = fingerprint, alpn = alpn,
            transportPath = transportPath, transportHost = transportHost, serviceName = serviceName,
        )
    }

    private const val MAX_LINK_LENGTH = 16 * 1024
    private const val MAX_NAME_LENGTH = 120
    private const val MAX_PARAMETER_LENGTH = 8192
}
