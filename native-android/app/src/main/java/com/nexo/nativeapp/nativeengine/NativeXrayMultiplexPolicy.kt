package com.nexo.nativeapp.nativeengine

import org.json.JSONArray
import org.json.JSONObject
import java.math.BigDecimal
import java.util.Locale

/**
 * Validates the pinned Xray VLESS/VMess multiplex schema before it reaches libXray.
 *
 * Xray silently ignores the legacy outbound-level "mux" field, so accepting it
 * would make a profile appear configured while leaving multiplex disabled.
 */
internal object NativeXrayMultiplexPolicy {
    private val protocols = setOf("vless", "vmess")
    private val innerConnectionFields = setOf("maxinnerconns", "xudpmaxinnerconns")
    private val reuseFields = setOf("maxreusetimes", "xudpmaxreusetimes")
    private val numericFields = innerConnectionFields + reuseFields
    private val udp443Policies = setOf("reject", "allow", "skip")
    private val allowedFields = numericFields + "xudpproxyudp443"

    /**
     * Reads Nexo's explicitly namespaced share-link extension. These are Nexo URI
     * fields, not Xray-native URI parameters; they are translated to the pinned
     * outbound settings schema only here.
     */
    fun fromShareParams(protocol: String, params: Map<String, String>): JSONObject? {
        val prefix = "nexo-mux-"
        val extension = params.filterKeys { it.startsWith(prefix) }
        if (extension.isEmpty()) return null
        val allowedExtensionFields = setOf(
            "nexo-mux-enabled",
            "nexo-mux-max-inner-conns",
            "nexo-mux-xudp-max-inner-conns",
            "nexo-mux-max-reuse-times",
            "nexo-mux-xudp-max-reuse-times",
            "nexo-mux-udp443",
        )
        require(extension.keys.all { it in allowedExtensionFields }) {
            "Unsupported Nexo Multiplex option."
        }
        require(protocol.lowercase(Locale.ROOT) in protocols) {
            "Nexo Multiplex/XUDP settings are available only for VLESS and VMess."
        }
        val enabled = extension["nexo-mux-enabled"]
        require(enabled == "true" || enabled == "false") {
            "Nexo Multiplex must be explicitly enabled or disabled."
        }
        val values = extension.filterKeys { it != "nexo-mux-enabled" }
        if (enabled == "false") {
            require(values.values.all { it.isEmpty() }) {
                "Disabled Nexo Multiplex cannot contain active settings."
            }
            return null
        }

        val multiplex = JSONObject()
        fun number(parameter: String, field: String, maximum: Long) {
            val raw = extension[parameter] ?: return
            require(raw.isNotBlank() && raw.length <= 10) {
                "Nexo Multiplex $field must be a non-negative integer."
            }
            val parsed = raw.toLongOrNull()
                ?: throw IllegalArgumentException("Nexo Multiplex $field must be a non-negative integer.")
            require(parsed in 0..maximum) {
                "Nexo Multiplex $field is outside the pinned Xray integer range."
            }
            multiplex.put(field, parsed)
        }
        number("nexo-mux-max-inner-conns", "maxInnerConns", Short.MAX_VALUE.toLong())
        number("nexo-mux-xudp-max-inner-conns", "xudpMaxInnerConns", Short.MAX_VALUE.toLong())
        number("nexo-mux-max-reuse-times", "maxReuseTimes", Int.MAX_VALUE.toLong())
        number("nexo-mux-xudp-max-reuse-times", "xudpMaxReuseTimes", Int.MAX_VALUE.toLong())
        val udp443 = extension["nexo-mux-udp443"].orEmpty().ifEmpty { "reject" }
        require(udp443 in udp443Policies) {
            "Nexo XUDP UDP/443 policy must be reject, allow or skip."
        }
        multiplex.put("xudpProxyUDP443", udp443)
        val hasPool = multiplex.optLong("maxInnerConns", 0L) > 0L ||
            multiplex.optLong("xudpMaxInnerConns", 0L) > 0L
        require(hasPool) {
            "Enable at least one Multiplex or XUDP connection pool."
        }
        validateSettings(protocol, multiplex)
        return multiplex
    }

    fun validateSettings(protocol: String, multiplex: JSONObject) {
        val config = JSONObject().put(
            "outbounds",
            JSONArray().put(
                JSONObject().put("protocol", protocol).put(
                    "settings",
                    JSONObject().put("multiplex", multiplex),
                ),
            ),
        )
        validate(config)
    }

    fun validate(config: JSONObject) {
        val outbounds = field(config, "outbounds") as? JSONArray ?: return
        for (index in 0 until outbounds.length()) {
            val outbound = outbounds.optJSONObject(index) ?: continue
            val protocol = (field(outbound, "protocol") as? String)?.lowercase(Locale.ROOT)
            if (protocol !in protocols) continue

            // Panels commonly export "mux": {"enabled": false}; ignoring that loses nothing.
            val legacyMux = field(outbound, "mux") as? JSONObject
            require(legacyMux == null || field(legacyMux, "enabled") != true) {
                "Legacy Xray outbound mux is ignored by the pinned runtime; use settings.multiplex."
            }

            val settings = field(outbound, "settings") as? JSONObject ?: continue
            if (!hasField(settings, "multiplex")) continue
            val multiplexValue = field(settings, "multiplex")
                ?: throw IllegalArgumentException("Xray $protocol settings.multiplex must be an object.")
            val multiplex = multiplexValue as? JSONObject
                ?: throw IllegalArgumentException("Xray $protocol settings.multiplex must be an object.")

            for (key in multiplex.keys()) {
                require(normalize(key) in allowedFields) {
                    "Unsupported Xray multiplex field."
                }
            }

            for (key in numericFields) {
                if (!hasField(multiplex, key)) continue
                val value = field(multiplex, key)
                val number = (value as? Number)?.toLongExactOrNull()
                    ?: throw IllegalArgumentException("Xray multiplex $key must be a non-negative integer.")
                val maximum = if (key in innerConnectionFields) Short.MAX_VALUE.toLong() else Int.MAX_VALUE.toLong()
                require(number in 0..maximum) {
                    "Xray multiplex $key is outside the pinned Xray integer range."
                }
            }

            val hasUdp443 = hasField(multiplex, "xudpproxyudp443")
            val udp443 = field(multiplex, "xudpproxyudp443")
            if (hasUdp443) {
                require(udp443 is String && udp443.lowercase(Locale.ROOT) in udp443Policies) {
                    "Xray multiplex xudpProxyUDP443 must be reject, allow or skip."
                }
            }
        }
    }

    private fun hasField(value: JSONObject, name: String): Boolean =
        value.keys().asSequence().any { normalize(it) == normalize(name) }

    private fun field(value: JSONObject, name: String): Any? {
        val matches = value.keys().asSequence().filter { normalize(it) == normalize(name) }.toList()
        require(matches.size <= 1) { "Conflicting Xray multiplex field aliases." }
        return matches.singleOrNull()?.let(value::opt)?.takeUnless { it === JSONObject.NULL }
    }

    private fun Number.toLongExactOrNull(): Long? =
        runCatching { BigDecimal(toString()).longValueExact() }.getOrNull()

    private fun normalize(value: String): String =
        value.replace('ſ', 's').replace('K', 'k').lowercase(Locale.ROOT)

}
