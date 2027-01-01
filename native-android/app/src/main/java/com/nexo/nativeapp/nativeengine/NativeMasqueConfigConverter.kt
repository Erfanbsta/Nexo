package com.nexo.nativeapp.nativeengine

import org.json.JSONArray
import org.json.JSONObject

/** Converts v2rayNG-compatible MASQUE/WARP share links into the pinned Xray outbound schema. */
object NativeMasqueConfigConverter {
    fun convert(link: String): String {
        val parsed = NativeShareLink.parse(link, "MASQUE", defaultPort = 443)
        require(parsed.scheme == "masque") { "Only MASQUE share links are supported." }
        require(parsed.params.isNotEmpty()) { "MASQUE link is missing its query parameters." }
        val params = parsed.params
        val allowed = setOf(
            "type", "security", "alpn", "sni", "peer", "fp", "path", "host",
            "headers", "publickey", "address", "dns", "pcs", "vcn",
        )
        require(params.keys.all { it in allowed }) {
            "Unsupported MASQUE options cannot be represented safely."
        }
        require(params["type"].isNullOrBlank() || params["type"] == "masque") {
            "MASQUE link type is invalid."
        }
        require(params["security"].isNullOrBlank() || params["security"].equals("tls", true)) {
            "MASQUE requires TLS security."
        }
        val alpn = params["alpn"]?.trim()?.takeIf { it.isNotEmpty() } ?: "h3"
        require(alpn == "h2" || alpn == "h3") { "MASQUE ALPN must be h2 or h3." }
        val sni = params["sni"]?.takeIf { it.isNotBlank() }
        val peer = params["peer"]?.takeIf { it.isNotBlank() }
        require(sni == null || (sni.length <= 253 && sni.none(Char::isWhitespace))) {
            "MASQUE SNI is invalid."
        }
        require(peer == null || (peer.length <= 253 && peer.none(Char::isWhitespace))) {
            "MASQUE peer is invalid."
        }
        require(sni == null || peer == null || sni.equals(peer, true)) {
            "MASQUE sni and peer options conflict."
        }
        val fingerprint = params["fp"]?.takeIf { it.isNotBlank() }
        require(fingerprint == null || (alpn == "h2" && fingerprint.lowercase() in FINGERPRINTS)) {
            "Unsupported MASQUE TLS fingerprint."
        }
        val headers = parseHeaders(params["headers"])
        val privateKey = parsed.userInfo.takeIf { it.isNotBlank() }?.let(NativeShareLink::decode)
        val publicKey = params["publickey"]?.takeIf { it.isNotBlank() }
        val suppliedAddresses = params["address"]?.split(',')?.map { it.trim() }?.filter { it.isNotEmpty() }
        val hasWarpMaterial = privateKey != null || publicKey != null
        val addresses = if (hasWarpMaterial) suppliedAddresses?.takeIf { it.isNotEmpty() } ?: DEFAULT_WARP_ADDRESSES else null
        val masqueSettings = JSONObject()
        params["host"]?.takeIf { it.isNotBlank() }?.let {
            require(it.length <= 253 && it.none(Char::isWhitespace) && '/' !in it && ':' !in it) {
                "MASQUE host is invalid."
            }
            masqueSettings.put("host", it)
        }
        params["path"]?.takeIf { it.isNotBlank() }?.let {
            val normalized = PATH_VARIABLES.fold(it) { pathValue, variable -> pathValue.replace(variable, "*") }
            require(it.length <= 4096 && it.startsWith('/') && !normalized.contains('{') && !normalized.contains('}')) {
                "MASQUE path contains an unsupported template variable or is invalid."
            }
            masqueSettings.put("path", it)
        }
        if (headers.isNotEmpty()) masqueSettings.put("headers", headers)
        if (hasWarpMaterial) {
            val warpPrivateKey = requireNotNull(privateKey?.takeIf { it.isNotBlank() }) {
                "MASQUE WARP requires a private key."
            }
            val warpPublicKey = requireNotNull(publicKey?.takeIf { it.isNotBlank() }) {
                "MASQUE WARP requires a public key."
            }
            val warpAddresses = requireNotNull(addresses?.takeIf { it.isNotEmpty() }) {
                "MASQUE WARP requires an address."
            }
            require(warpPrivateKey.length <= 8192 && warpPublicKey.length <= 8192 && warpAddresses.size in 1..2) {
                "MASQUE WARP key or address data is too large."
            }
            require(warpAddresses.count { ':' in it } <= 1 && warpAddresses.count { ':' !in it } <= 1) {
                "MASQUE WARP accepts at most one IPv4 and one IPv6 address."
            }
            warpAddresses.forEach { address ->
                val prefix = address.substringAfterLast('/').toIntOrNull()
                val isV6 = ':' in address
                require(address.length <= 64 && address.matches(Regex("[0-9a-fA-F:.]+/[0-9]{1,3}")) &&
                    prefix != null && prefix in 0..(if (isV6) 128 else 32) &&
                    NativeIpLiteral.isValid(address.substringBeforeLast('/'))) {
                    "MASQUE WARP address must be a valid IP prefix."
                }
            }
            masqueSettings.put(
                "warp",
                JSONObject()
                    .put("privateKey", warpPrivateKey)
                    .put("publicKey", warpPublicKey)
                    .put("address", JSONArray(warpAddresses)),
            )
        }
        val stream = JSONObject()
            .put("method", "masque")
            .put("security", "tls")
            .put("masqueSettings", masqueSettings)
        val tls = JSONObject().put("alpn", JSONArray().put(alpn))
        (sni ?: peer)?.let { tls.put("serverName", it) }
        fingerprint?.let { tls.put("fingerprint", it) }
        params["pcs"]?.takeIf { it.isNotBlank() }?.let {
            val pin = it.replace(":", "")
            require(pin.matches(Regex("[0-9a-fA-F]{64}"))) { "MASQUE certificate pin must be a SHA-256 hash." }
            tls.put("pinnedPeerCertSha256", pin)
        }
        params["vcn"]?.takeIf { it.isNotBlank() }?.let {
            require(it.length <= 253 && it.none(Char::isWhitespace)) { "MASQUE certificate name is invalid." }
            tls.put("verifyPeerCertByName", it)
        }
        stream.put("tlsSettings", tls)

        val settings = JSONObject().put("address", parsed.host).put("port", parsed.port)
        val dnsServers = params["dns"]?.takeIf { it.isNotBlank() }?.split(',')?.map { it.trim() }
            ?: DEFAULT_REMOTE_DNS
        require(dnsServers.size in 1..8 && dnsServers.all { NativeIpLiteral.isValid(it) }) {
            "MASQUE DNS list is invalid."
        }
        settings.put("remoteDNS", JSONArray(dnsServers))
        return NativeStreamSettings.config("masque", settings, stream)
    }

    private fun parseHeaders(raw: String?): JSONObject {
        if (raw.isNullOrBlank()) return JSONObject()
        require(raw.length <= 8192) { "MASQUE headers are too large." }
        val input = try { JSONObject(raw) } catch (_: Exception) {
            throw IllegalArgumentException("MASQUE headers must be a JSON object.")
        }
        require(input.length() <= 32) { "MASQUE has too many custom headers." }
        val result = JSONObject()
        val seen = mutableSetOf<String>()
        for (key in input.keys()) {
            val value = input.opt(key)
            require(key.matches(Regex("[!#$%&'*+.^_`|~0-9A-Za-z-]{1,128}")) && value is String &&
                value.length <= 4096 && value.none { (it.code < 0x20 && it != '\t') || it.code == 0x7f }) {
                "MASQUE contains an invalid HTTP header."
            }
            val normalized = key.lowercase()
            require(normalized !in RESERVED_HEADERS && seen.add(normalized)) {
                "MASQUE header '$key' is reserved or duplicated."
            }
            result.put(key, value)
        }
        return result
    }

    private val PATH_VARIABLES = listOf("{target}", "{ipproto}", "{?target,ipproto}", "{?ipproto,target}", "{&target,ipproto}", "{&ipproto,target}")
    private val DEFAULT_WARP_ADDRESSES = listOf("172.16.0.2/32", "2606:4700:110:8a36::2/128")
    private val DEFAULT_REMOTE_DNS = listOf("1.1.1.1", "1.0.0.1", "2606:4700:4700::1111", "2606:4700:4700::1001")
    private val RESERVED_HEADERS = setOf("host", "capsule-protocol")
    private val FINGERPRINTS = setOf(
        "chrome", "firefox", "safari", "ios", "android", "edge", "360", "qq",
        "random", "randomized", "randomizednoalpn", "unsafe",
    )
}
