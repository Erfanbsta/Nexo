package com.nexo.nativeapp.nativeengine

import org.json.JSONArray
import org.json.JSONObject

/** Converts WireGuard share links and wg-quick `.conf` text into an Xray WireGuard outbound. */
object NativeWireGuardConfigConverter {
    private val DEFAULT_ALLOWED = listOf("0.0.0.0/0", "::/0")

    /** `wireguard://privateKey@host:port?publickey=…&address=…#name`, as v2rayNG writes it. */
    fun convert(link: String): String {
        val parsed = NativeShareLink.parse(link, "WireGuard")
        require(parsed.scheme == "wireguard" || parsed.scheme == "wg") { "Only WireGuard share links are supported." }
        val params = parsed.params
        val allowed = setOf("privatekey", "secretkey", "address", "ip", "mtu", "reserved", "publickey", "public_key", "presharedkey", "pre_shared_key", "psk", "keepalive", "persistentkeepalive", "allowedips", "dns")
        require(params.keys.all { it in allowed }) { "Unsupported WireGuard link options cannot be represented safely." }
        require(params.values.all { it.isNotBlank() }) { "WireGuard link options must not be blank." }
        fun value(vararg keys: String): String? {
            val values = keys.mapNotNull { params[it]?.takeIf(String::isNotBlank) }.distinct()
            require(values.size <= 1) { "Conflicting WireGuard option aliases." }
            return values.singleOrNull()
        }
        val host = if (':' in parsed.host) "[${parsed.host}]" else parsed.host
        return build(
            secretKey = NativeShareLink.decode(parsed.userInfo).ifBlank { value("privatekey", "secretkey").orEmpty() },
            addresses = list(value("address", "ip")),
            mtu = value("mtu"),
            reserved = value("reserved"),
            remoteDns = value("dns")?.split(",")?.map { it.trim() }.orEmpty(),
            peers = listOf(
                Peer(
                    endpoint = "$host:${parsed.port}",
                    publicKey = value("publickey", "public_key").orEmpty(),
                    preSharedKey = value("presharedkey", "pre_shared_key", "psk"),
                    keepAlive = value("keepalive", "persistentkeepalive"),
                    allowedIps = list(value("allowedips")),
                ),
            ),
        )
    }

    fun isQuickConfig(text: String): Boolean = text.lineSequence()
        .map { it.trim() }
        .firstOrNull { it.isNotEmpty() && !it.startsWith("#") && !it.startsWith(";") }
        .equals("[Interface]", ignoreCase = true)

    fun convertQuickConfig(text: String): String {
        val interfaceKeys = HashMap<String, String>()
        val peers = mutableListOf<HashMap<String, String>>()
        var section: MutableMap<String, String>? = null
        text.lineSequence().forEach { raw ->
            val line = raw.substringBefore('#').trim()
            when {
                line.isEmpty() || line.startsWith(";") -> Unit
                line.equals("[Interface]", ignoreCase = true) -> section = interfaceKeys
                line.equals("[Peer]", ignoreCase = true) -> section = HashMap<String, String>().also(peers::add)
                else -> {
                    val target = requireNotNull(section) { "WireGuard config has a line outside a section." }
                    require('=' in line) { "WireGuard config has a line without '='." }
                    val key = line.substringBefore('=').trim().lowercase()
                    val value = line.substringAfter('=').trim()
                    require(value.isNotBlank()) { "WireGuard option must not be blank: $key." }
                    val repeatable = key in setOf("address", "dns", "allowedips")
                    require(target[key] == null || repeatable) { "WireGuard option is duplicated: $key." }
                    target[key] = target[key]?.let { "$it,$value" } ?: value
                }
            }
        }
        require(peers.isNotEmpty()) { "WireGuard config has no [Peer] section." }
        val allowedInterfaceKeys = setOf("privatekey", "address", "dns", "mtu")
        val allowedPeerKeys = setOf("publickey", "presharedkey", "allowedips", "endpoint", "persistentkeepalive")
        require(interfaceKeys.keys.all { it in allowedInterfaceKeys }) {
            "wg-quick Interface contains options Nexo cannot safely represent."
        }
        require(peers.all { peer -> peer.keys.all { it in allowedPeerKeys } }) {
            "wg-quick Peer contains options Nexo cannot safely represent."
        }
        return build(
            secretKey = interfaceKeys["privatekey"].orEmpty(),
            addresses = list(interfaceKeys["address"]),
            mtu = interfaceKeys["mtu"],
            reserved = interfaceKeys["reserved"],
            remoteDns = interfaceKeys["dns"]?.split(",")?.map { it.trim() }.orEmpty(),
            peers = peers.map {
                Peer(
                    endpoint = it["endpoint"].orEmpty(),
                    publicKey = it["publickey"].orEmpty(),
                    preSharedKey = it["presharedkey"],
                    keepAlive = it["persistentkeepalive"],
                    allowedIps = list(it["allowedips"]),
                )
            },
        )
    }

    private data class Peer(
        val endpoint: String,
        val publicKey: String,
        val preSharedKey: String?,
        val keepAlive: String?,
        val allowedIps: List<String>,
    )

    private fun list(text: String?): List<String> =
        text.orEmpty().split(',').map { it.trim() }.filter { it.isNotEmpty() }

    private fun key(value: String, name: String): String {
        val decoded = runCatching { java.util.Base64.getDecoder().decode(value.trim()) }.getOrNull()
        val size = decoded?.size
        decoded?.fill(0)
        require(size == 32) { "WireGuard $name must be a 32-byte Base64 key." }
        return value.trim()
    }

    private fun build(
        secretKey: String,
        addresses: List<String>,
        mtu: String?,
        reserved: String?,
        remoteDns: List<String>,
        peers: List<Peer>,
    ): String {
        require(peers.size <= 32) { "WireGuard config has too many peers." }
        val settings = JSONObject()
            .put("secretKey", key(secretKey, "private key"))
            // The app has no kernel TUN permission; Xray's userspace stack is used.
            .put("noKernelTun", true)
        if (addresses.isNotEmpty()) settings.put("address", JSONArray(addresses))
        mtu?.takeIf { it.isNotBlank() }?.let {
            val number = it.toIntOrNull()
            require(number != null && number in 576..65535) { "WireGuard MTU is invalid." }
            settings.put("mtu", number)
        }
        if (remoteDns.isNotEmpty()) {
            require(remoteDns.size <= 8 && remoteDns.all { it.isNotBlank() && it.length <= 253 && it.none(Char::isWhitespace) }) {
                "WireGuard DNS list is invalid."
            }
            settings.put("remoteDNS", JSONArray(remoteDns))
        }
        reserved?.takeIf { it.isNotBlank() }?.let {
            val bytes = list(it).map(String::toIntOrNull)
            require(bytes.size == 3 && bytes.all { byte -> byte != null && byte in 0..255 }) {
                "WireGuard reserved must be three numbers from 0 to 255."
            }
            settings.put("reserved", JSONArray(bytes))
        }
        settings.put("peers", JSONArray().apply {
            peers.forEach { peer ->
                val port = peer.endpoint.substringAfterLast(':', "").toIntOrNull()
                require(peer.endpoint.substringBeforeLast(':').isNotBlank() && port != null && port in 1..65535) {
                    "WireGuard peer needs an Endpoint as host:port."
                }
                val entry = JSONObject().put("endpoint", peer.endpoint)
                    .put("publicKey", key(peer.publicKey, "public key"))
                    .put("allowedIPs", JSONArray(peer.allowedIps.ifEmpty { DEFAULT_ALLOWED }))
                peer.preSharedKey?.takeIf { it.isNotBlank() }?.let { entry.put("preSharedKey", key(it, "pre-shared key")) }
                peer.keepAlive?.takeIf { it.isNotBlank() }?.let {
                    val seconds = it.toIntOrNull()
                    require(seconds != null && seconds in 0..65535) { "WireGuard keep-alive is invalid." }
                    entry.put("keepAlive", seconds)
                }
                put(entry)
            }
        })
        return NativeStreamSettings.config("wireguard", settings, null)
    }
}
