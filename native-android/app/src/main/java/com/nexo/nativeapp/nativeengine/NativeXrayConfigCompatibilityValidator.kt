package com.nexo.nativeapp.nativeengine

import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

/**
 * Rejects pinned-runtime managed transports that Nexo has not integrated into its
 * session lifecycle. Malformed JSON is left to Xray's own parser to classify.
 */
internal object NativeXrayConfigCompatibilityValidator {
    fun isSupported(configJson: String): Boolean {
        val config = runCatching { JSONObject(configJson) }.getOrNull() ?: return true
        return runCatching {
            NativeXrayAddressPoolPolicy.validate(config)
            NativeXrayMultiplexPolicy.validate(config)
            NativeXrayFinalMaskPolicy.validate(config)
            NativeXrayDnsRoutingPolicy.validate(config)
            val geodata = field(config, "geodata") as? JSONObject
            val geodataCron = geodata?.let { field(it, "cron") }
            if (geodataCron is String && geodataCron.isNotEmpty()) return@runCatching false

            for (collection in listOf("inbounds", "outbounds")) {
                val entries = field(config, collection) as? JSONArray ?: continue
                for (index in 0 until entries.length()) {
                    val entry = entries.opt(index) as? JSONObject ?: continue
                    if (collection == "outbounds" &&
                        string(field(entry, "protocol"))?.lowercase(Locale.ROOT) in
                        setOf("loopback", "freedom", "blackhole", "dns", "wireguard")
                    ) {
                        continue
                    }
                    if (collection == "outbounds" &&
                        string(field(entry, "protocol"))?.lowercase(Locale.ROOT) == "vmess"
                    ) {
                        val settings = field(entry, "settings") as? JSONObject
                        val alterId = settings?.let { field(it, "alterId") }
                        if (alterId != null && !isSupportedVmessAlterId(alterId)) return@runCatching false
                    }
                    val stream = field(entry, "streamSettings") as? JSONObject ?: continue
                    NativeXrayTransportSecurityPolicy.validate(stream)
                    NativeXraySocketPolicy.validate(stream)
                    val method = field(stream, "method")
                    val network = method ?: field(stream, "network") ?: "tcp"
                    if (network is String && network.equals(UNSUPPORTED_MANAGED_TRANSPORT, ignoreCase = true)) {
                        return@runCatching false
                    }
                }
            }
            true
        }.getOrDefault(false)
    }

    private fun field(value: JSONObject, name: String): Any? {
        val matches = value.keys().asSequence().filter { normalize(it) == normalize(name) }.toList()
        require(matches.size <= 1) { "Conflicting Xray config field aliases." }
        return matches.singleOrNull()?.let(value::opt)?.takeUnless { it === JSONObject.NULL }
    }

    private fun string(value: Any?): String? = value as? String

    private fun isSupportedVmessAlterId(value: Any): Boolean = when (value) {
        is Byte, is Short, is Int, is Long -> (value as Number).toLong() == 0L
        is Number -> value.toDouble() == 0.0
        else -> false
    }

    private fun normalize(value: String): String =
        value.replace('ſ', 's').replace('K', 'k').lowercase(Locale.ROOT)

    private const val UNSUPPORTED_MANAGED_TRANSPORT = "xdrive"
}
