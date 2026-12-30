package com.nexo.nativeapp.nativeengine

import org.json.JSONArray
import org.json.JSONObject

/** Converts Trojan share URIs. Trojan is only accepted over TLS or Reality. */
object NativeTrojanConfigConverter {
    const val MAX_LINK_LENGTH = NativeShareLink.MAX_LINK_LENGTH

    fun convert(link: String): String {
        val parsed = NativeShareLink.parse(link, "Trojan")
        require(parsed.scheme == "trojan") { "Only Trojan share links are supported." }
        val password = NativeShareLink.decode(parsed.userInfo)
        require(password.isNotBlank()) { "Trojan link has no password." }
        require(password.length <= 1024) { "Trojan password is too large." }
        require(NativeStreamSettings.security(parsed.params, "tls") != "none") {
            "Trojan profiles require TLS; security mode is unsupported."
        }
        val stream = NativeStreamSettings.build(parsed.params, parsed.host, "Trojan", defaultSecurity = "tls")
        val settings = JSONObject().put("servers", JSONArray().put(
            JSONObject().put("address", parsed.host).put("port", parsed.port).put("password", password)
        ))
        return NativeStreamSettings.config("trojan", settings, stream)
    }
}
