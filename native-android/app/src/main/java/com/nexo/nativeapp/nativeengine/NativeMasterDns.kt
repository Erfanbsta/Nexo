package com.nexo.nativeapp.nativeengine

import java.net.InetAddress
import java.net.ServerSocket
import java.security.MessageDigest
import java.util.Base64
import java.util.UUID
import org.json.JSONArray
import org.json.JSONObject

/**
 * One MasterDnsVPN server (DNS tunnel). It is not an Xray protocol: the official upstream client
 * runs beside Xray and offers a local SOCKS5 port that the Xray outbound points at.
 */
class NativeMasterDnsProfile(
    val name: String,
    val domains: List<String>,
    val encryptionKey: String,
    val encryptionMethod: Int,
    val resolvers: List<String>,
) {
    init {
        require(name.length <= 120) { "MasterDNS profile name is too long." }
        require(domains.size in 1..16) { "MasterDNS needs 1 to 16 tunnel domains." }
        require(domains.all(::isDomain)) { "MasterDNS tunnel domain is invalid." }
        require(encryptionMethod in 0..5) { "MasterDNS encryption method must be from 0 to 5." }
        require(
            (encryptionMethod == 0 && encryptionKey.length <= 256) ||
                (encryptionMethod != 0 && encryptionKey.length in 1..256),
        ) { "MasterDNS requires a key unless encryption method is None; keys are limited to 256 characters." }
        require(encryptionKey.none(Char::isISOControl)) { "MasterDNS encryption key contains invalid control characters." }
        require(resolvers.size in 1..MAX_RESOLVERS) { "MasterDNS needs 1 to $MAX_RESOLVERS DNS resolvers." }
        require(resolvers.all(::isResolver)) {
            "A MasterDNS resolver must be an IP, IP:port or a bounded CIDR range with an optional port."
        }
        val expandedResolvers = resolvers.sumOf(::expandedResolverCount)
        require(expandedResolvers <= MAX_EXPANDED_RESOLVERS) {
            "MasterDNS resolver ranges expand beyond the safe 1,024-address limit."
        }
        require(domains.size.toLong() * expandedResolvers <= MAX_MTU_PROBE_TARGETS) {
            "MasterDNS domain and resolver combinations exceed the safe MTU probe limit."
        }
    }

    /** Never prints the key or the server. */
    override fun toString(): String = "NativeMasterDnsProfile(domains=${domains.size}, resolvers=${resolvers.size})"

    private fun isDomain(value: String): Boolean = value.length <= 253 && '.' in value &&
        value.split('.').all { label ->
            label.length in 1..63 && label.all { it.isLetterOrDigit() && it.code < 128 || it == '-' || it == '_' }
        }

    private fun isResolver(value: String): Boolean {
        if (NativeIpLiteral.isValid(value)) return true

        // MasterDnsVPN accepts IP ranges in CIDR form, optionally followed by a port.
        val cidr = CIDR_RESOLVER.matchEntire(value)
        if (cidr != null) {
            val address = cidr.groupValues[1].removePrefix("[").removeSuffix("]")
            val prefix = cidr.groupValues[2].toIntOrNull() ?: return false
            val port = cidr.groupValues[3].takeIf(String::isNotEmpty)?.toIntOrNull()
            val maxPrefix = if (':' in address) 128 else 32
            return NativeIpLiteral.isValid(address) &&
                prefix in (maxPrefix - MAX_CIDR_HOST_BITS)..maxPrefix &&
                (port == null || port in 1..65535)
        }

        val port = value.substringAfterLast(':', "").toIntOrNull() ?: return false
        if (port !in 1..65535) return false
        val host = value.substringBeforeLast(':')
        return if (host.startsWith("[") && host.endsWith("]")) {
            ':' in host && NativeIpLiteral.isValid(host.drop(1).dropLast(1))
        } else {
            ':' !in host && NativeIpLiteral.isValid(host)
        }
    }

    private fun expandedResolverCount(value: String): Long {
        val cidr = CIDR_RESOLVER.matchEntire(value) ?: return 1L
        val address = cidr.groupValues[1].removePrefix("[").removeSuffix("]")
        val prefix = cidr.groupValues[2].toInt()
        val addressBits = if (':' in address) 128 else 32
        return 1L shl (addressBits - prefix)
    }

    companion object {
        const val MAX_RESOLVERS = 1024
        const val MAX_EXPANDED_RESOLVERS = 1024
        const val MAX_MTU_PROBE_TARGETS = 1024
        private const val MAX_CIDR_HOST_BITS = 10
        private val CIDR_RESOLVER = Regex("^(.+)/(\\d{1,3})(?::(\\d{1,5}))?$")
        val DEFAULT_RESOLVERS = listOf("8.8.8.8", "1.1.1.1")

        fun splitList(text: String): List<String> =
            text.lineSequence()
                .map { it.substringBefore('#') }
                .joinToString("\n")
                .split(',', ';', '\n', '\r', ' ', '\t')
                .map(String::trim)
                .filter(String::isNotEmpty)
                .distinct()
    }
}

/** The `masterdns://` share link used by the MasterDnsVPN Android clients. */
object NativeMasterDnsLink {
    const val PREFIX = "masterdns://"
    private const val SCHEMA = "masterdns.profile"
    private const val MAX_LINK_LENGTH = 64 * 1024

    fun isLink(value: String): Boolean = value.trim().startsWith(PREFIX, ignoreCase = true)

    fun decode(link: String): NativeMasterDnsProfile {
        val raw = link.trim()
        require(isLink(raw) && raw.length <= MAX_LINK_LENGTH) { "MasterDNS link is invalid or too large." }
        val payload = raw.substring(PREFIX.length).substringBefore('#').substringBefore('?').trim()
        val normalized = payload.replace('-', '+').replace('_', '/').trimEnd('=')
        val root = try {
            JSONObject(String(Base64.getDecoder().decode(normalized), Charsets.UTF_8))
        } catch (_: Exception) {
            // The cause could quote the decoded text, which contains the key.
            throw IllegalArgumentException("MasterDNS link is not valid Base64 JSON.")
        }
        require(root.optString("schema") == SCHEMA) { "Unsupported MasterDNS link schema." }
        val profile = root.optJSONObject("profile")
        val server = profile?.optJSONObject("server")
        require(profile != null && server != null) { "MasterDNS link has no server." }

        val domains = strings(server.opt("domains")).ifEmpty { strings(server.opt("domain")) }
            .map { it.trimEnd('.').lowercase() }.distinct()
        require(domains.isNotEmpty()) { "MasterDNS link has no tunnel domain." }
        val resolvers = strings(profile.opt("resolvers") ?: server.opt("resolvers"))
        return NativeMasterDnsProfile(
            name = profile.optString("name").trim().take(120).ifEmpty { domains.first().take(120) },
            domains = domains,
            encryptionKey = server.optString("encryption_key").trim(),
            encryptionMethod = server.optInt("encryption_method", 1),
            resolvers = resolvers.ifEmpty { NativeMasterDnsProfile.DEFAULT_RESOLVERS },
        )
    }

    fun encode(profile: NativeMasterDnsProfile): String {
        val server = JSONObject()
            .put("domain", profile.domains.first())
            .put("domains", JSONArray(profile.domains))
            .put("encryption_key", profile.encryptionKey)
            .put("encryption_method", profile.encryptionMethod)
        val root = JSONObject()
            .put("schema", SCHEMA)
            .put("version", 1)
            .put(
                "profile",
                JSONObject().put("name", profile.name).put("server", server)
                    .put("resolvers", JSONArray(profile.resolvers)),
            )
        return PREFIX + Base64.getUrlEncoder().withoutPadding()
            .encodeToString(root.toString().toByteArray(Charsets.UTF_8))
    }

    private fun strings(value: Any?): List<String> = when (value) {
        is JSONArray -> (0 until value.length()).flatMap { NativeMasterDnsProfile.splitList(value.optString(it)) }.distinct()
        is String -> NativeMasterDnsProfile.splitList(value)
        else -> emptyList()
    }
}

/**
 * The local side of one connection: a free loopback port with random SOCKS credentials, so no
 * other app on the phone can use the tunnel.
 */
class NativeMasterDnsSession(
    val profile: NativeMasterDnsProfile,
    val port: Int,
    val socksUser: String,
    val socksPassword: String,
) {
    override fun toString(): String = "NativeMasterDnsSession($profile)"

    /**
     * The tunnel carries TCP, and UDP only for DNS, so other UDP is dropped (apps then fall back
     * from QUIC to TCP) and the default resolver is queried over TCP.
     */
    fun xrayConfig(): String {
        val server = JSONObject().put("address", LOOPBACK).put("port", port)
            .put("users", JSONArray().put(JSONObject().put("user", socksUser).put("pass", socksPassword)))
        val proxy = JSONObject().put("tag", "proxy").put("protocol", "socks")
            .put("settings", JSONObject().put("servers", JSONArray().put(server)))
        return JSONObject()
            .put("log", JSONObject().put("access", "none").put("loglevel", "warning"))
            .put("dns", JSONObject().put("servers", JSONArray().put("tcp://1.1.1.1")))
            .put(
                "outbounds",
                JSONArray().put(proxy).put(JSONObject().put("protocol", "blackhole").put("tag", "block")),
            )
            .put(
                "routing",
                JSONObject().put("domainStrategy", "AsIs").put(
                    "rules",
                    JSONArray()
                        .put(JSONObject().put("type", "field").put("network", "udp").put("outboundTag", "block"))
                        .put(JSONObject().put("type", "field").put("network", "tcp").put("outboundTag", "proxy")),
                ),
            )
            .toString()
    }

    /** Client settings file; every other option keeps the upstream default for the key. */
    fun clientToml(protectSocketName: String): String = buildString {
        appendLine("DOMAINS = [${profile.domains.joinToString(", ") { toml(it) }}]")
        appendLine("DATA_ENCRYPTION_METHOD = ${profile.encryptionMethod}")
        appendLine("ENCRYPTION_KEY = ${toml(profile.encryptionKey)}")
        appendLine("PROTOCOL_TYPE = \"SOCKS5\"")
        appendLine("LISTEN_IP = \"$LOOPBACK\"")
        appendLine("LISTEN_PORT = $port")
        appendLine("SOCKS5_AUTH = true")
        appendLine("SOCKS5_USER = ${toml(socksUser)}")
        appendLine("SOCKS5_PASS = ${toml(socksPassword)}")
        appendLine("LOCAL_DNS_ENABLED = false")
        // A leading @ selects the Linux abstract socket namespace.
        appendLine("FD_CONTROL_UNIX_SOCKET = ${toml("@$protectSocketName")}")
        appendLine("RESOLVER_BALANCING_STRATEGY = 9")
        appendLine("PACKET_DUPLICATION_COUNT = 3")
        appendLine("SETUP_PACKET_DUPLICATION_COUNT = 4")
        appendLine("MIN_UPLOAD_MTU = 38")
        appendLine("MIN_DOWNLOAD_MTU = 100")
        appendLine("MAX_UPLOAD_MTU = 150")
        appendLine("MAX_DOWNLOAD_MTU = 4000")
        appendLine("MTU_TEST_RETRIES = 2")
        appendLine("MTU_TEST_TIMEOUT = 2.0")
        appendLine("MTU_TEST_PARALLELISM = 8")
        appendLine("RECHECK_INACTIVE_SERVERS_ENABLED = true")
        appendLine("AUTO_SAVE_RANKED_RESOLVERS = true")
        appendLine("MICRO_BURST_PARALLELISM = 8")
        appendLine("LOG_LEVEL = \"INFO\"")
    }

    fun resolversFile(): String = profile.resolvers.joinToString("\n", postfix = "\n")

    /** Stable per-profile cache name without exposing the domain or shared encryption key. */
    fun resolverCacheFileName(): String {
        val identity = buildString {
            append(profile.domains.joinToString(","))
            append('\u0000')
            append(profile.encryptionMethod)
            append('\u0000')
            append(profile.encryptionKey)
            append('\u0000')
            append(profile.resolvers.joinToString("\n"))
        }
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(identity.toByteArray(Charsets.UTF_8))
            .take(16)
            .joinToString("") { (it.toInt() and 0xff).toString(16).padStart(2, '0') }
        return "$digest.txt"
    }

    private fun toml(value: String): String =
        "\"" + value.replace("\\", "\\\\").replace("\"", "\\\"") + "\""

    companion object {
        private const val LOOPBACK = "127.0.0.1"

        fun create(profile: NativeMasterDnsProfile): NativeMasterDnsSession {
            val port = ServerSocket(0, 1, InetAddress.getByName(LOOPBACK)).use { it.localPort }
            return NativeMasterDnsSession(profile, port, token(), token())
        }

        private fun token(): String = UUID.randomUUID().toString().replace("-", "")
    }
}
