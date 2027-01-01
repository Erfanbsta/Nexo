package com.nexo.nativeapp.nativeengine

import org.json.JSONArray
import org.json.JSONObject

/**
 * Wraps one standalone Xray outbound as a Nexo profile without losing the original
 * outbound JSON in encrypted profile storage. The wrapper is created only at resolve time.
 */
object NativeCustomOutboundConfigConverter {
    private val SUPPORTED_PROTOCOLS = setOf(
        "vless", "vmess", "trojan", "shadowsocks", "socks", "http",
        "hysteria", "wireguard", "masque",
    )
    private val ALLOWED_FIELDS = setOf(
        "tag", "protocol", "settings", "streamSettings", "sendThrough",
        "targetStrategy",
    )

    fun displayName(raw: String): String {
        val outbound = parse(raw)
        return outbound.optString("tag").takeIf { it.isNotBlank() }
            ?: outbound.optString("protocol").ifBlank { "Custom outbound" }
    }

    fun convert(raw: String): String {
        val outbound = parse(raw)
        val protocol = outbound.getString("protocol").lowercase()
        require(protocol in SUPPORTED_PROTOCOLS) { "Unsupported custom outbound protocol '$protocol'." }
        outbound.put("protocol", protocol)
        outbound.put("tag", "proxy")
        val config = JSONObject()
            .put("log", JSONObject().put("access", "none").put("loglevel", "warning"))
            .put("outbounds", JSONArray()
                .put(outbound)
                .put(JSONObject().put("tag", "direct").put("protocol", "freedom")))
            .put("routing", JSONObject()
                .put("domainStrategy", "AsIs")
                .put("rules", JSONArray().put(
                    JSONObject().put("type", "field")
                        .put("outboundTag", "proxy")
                        .put("network", "tcp,udp"),
                )))
        require(NativeXrayConfigCompatibilityValidator.isSupported(config.toString())) {
            "Custom outbound uses an Xray feature that Nexo does not currently support."
        }
        return config.toString()
    }

    private fun parse(raw: String): JSONObject {
        require(raw.toByteArray(Charsets.UTF_8).size <= MAX_BYTES) {
            "Custom outbound JSON exceeds 1 MB."
        }
        val outbound = try { JSONObject(raw) } catch (_: Exception) {
            throw IllegalArgumentException("Custom outbound must be one JSON object.")
        }
        require(outbound.has("protocol") && outbound.opt("protocol") is String &&
            outbound.optString("protocol").isNotBlank() && outbound.optString("protocol").length <= 64) {
            "Custom outbound JSON must contain a protocol string."
        }
        require(outbound.optJSONObject("settings") != null) {
            "Custom outbound JSON must contain a settings object."
        }
        require(outbound.opt("streamSettings") == null || outbound.opt("streamSettings") is JSONObject) {
            "Custom outbound streamSettings must be an object."
        }
        require(outbound.opt("tag") == null || outbound.opt("tag") is String) {
            "Custom outbound tag must be a string."
        }
        require(outbound.opt("sendThrough") == null || outbound.opt("sendThrough") is String) {
            "Custom outbound sendThrough must be a string."
        }
        require(outbound.opt("targetStrategy") == null || outbound.opt("targetStrategy") is String) {
            "Custom outbound targetStrategy must be a string."
        }
        require(outbound.keys().asSequence().all { it in ALLOWED_FIELDS }) {
            "Custom outbound contains unsupported top-level fields."
        }
        return outbound
    }

    private const val MAX_BYTES = 1024 * 1024
}
