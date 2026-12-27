package com.nexo.nativeapp.nativeengine

import org.json.JSONArray
import org.json.JSONObject

/**
 * Migrates Xray's retired single-server outbound JSON shapes to the flat
 * settings schema used by the pinned libXray core.
 *
 * The new Xray schema intentionally models one endpoint per outbound. We reject
 * legacy arrays with multiple endpoints/users rather than silently dropping
 * failover or authentication data.
 */
internal object NativeXrayOutboundSettingsMigrator {
    fun migrate(outbounds: JSONArray): Int {
        var migrated = 0
        for (index in 0 until outbounds.length()) {
            val outbound = outbounds.optJSONObject(index) ?: continue
            val protocol = outbound.optString("protocol").lowercase()
            val settings = outbound.optJSONObject("settings") ?: continue
            val legacyKey = when (protocol) {
                "vless", "vmess" -> "vnext"
                "trojan", "shadowsocks", "socks", "http" -> "servers"
                else -> null
            } ?: continue
            if (!settings.has(legacyKey)) continue

            val servers = settings.optJSONArray(legacyKey)
                ?: throw IllegalArgumentException("Xray $protocol outbound settings.$legacyKey must be an array.")
            require(servers.length() == 1) {
                "Xray $protocol outbound has multiple legacy endpoints; the flat Xray schema supports exactly one endpoint."
            }
            val server = servers.optJSONObject(0)
                ?: throw IllegalArgumentException("Xray $protocol outbound legacy endpoint is invalid.")

            mergeFields(server, settings, excluded = setOf("users"))
            if (server.has("users")) {
                val users = server.optJSONArray("users")
                    ?: throw IllegalArgumentException("Xray $protocol outbound legacy users must be an array.")
                require(users.length() <= 1) {
                    "Xray $protocol outbound has multiple legacy users; the flat Xray schema supports at most one user."
                }
                if (users.length() == 1) {
                    val user = users.optJSONObject(0)
                        ?: throw IllegalArgumentException("Xray $protocol outbound legacy user is invalid.")
                    mergeFields(user, settings)
                }
            }

            settings.remove(legacyKey)
            migrated++
        }
        return migrated
    }

    private fun mergeFields(
        source: JSONObject,
        destination: JSONObject,
        excluded: Set<String> = emptySet(),
    ) {
        for (key in source.keys().asSequence().toList()) {
            if (key in excluded) continue
            require(!destination.has(key)) {
                "Conflicting Xray outbound setting '$key' while migrating legacy server settings."
            }
            destination.put(key, source.get(key))
        }
    }
}
