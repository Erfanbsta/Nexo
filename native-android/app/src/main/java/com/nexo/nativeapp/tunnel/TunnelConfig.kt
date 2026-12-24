package com.nexo.nativeapp.tunnel

import com.nexo.nativeapp.nativeengine.NativeVlessConfigConverter
import org.json.JSONArray
import org.json.JSONObject
import java.security.SecureRandom

/** Loopback SOCKS endpoint shared by Xray and hev. Credentials live for one session. */
data class SocksEndpoint(val port: Int, val user: String, val password: String)

object TunnelConfig {
    const val MTU = 1500
    const val IPV4 = "10.10.14.1"
    const val IPV6 = "fc00::10:10:14:1"
    const val DNS = "1.1.1.1"

    fun randomEndpoint(port: Int, random: SecureRandom = SecureRandom()): SocksEndpoint {
        fun token() = ByteArray(16).also(random::nextBytes).joinToString("") { "%02x".format(it) }
        return SocksEndpoint(port, token(), token())
    }

    /** Proof-of-concept scope: a single VLESS link. */
    fun xray(link: String, socks: SocksEndpoint): String {
        val config = JSONObject(NativeVlessConfigConverter.convert(link))
        val inbound = JSONObject()
            .put("tag", "tun-socks")
            .put("listen", "127.0.0.1")
            .put("port", socks.port)
            .put("protocol", "socks")
            .put(
                "settings",
                JSONObject()
                    .put("auth", "password")
                    .put("accounts", JSONArray().put(JSONObject().put("user", socks.user).put("pass", socks.password)))
                    .put("udp", true),
            )
            .put(
                "sniffing",
                JSONObject().put("enabled", true).put("destOverride", JSONArray().put("http").put("tls").put("quic")),
            )
        return config.put("inbounds", JSONArray().put(inbound)).toString()
    }

    fun hev(socks: SocksEndpoint): String = """
        tunnel:
          mtu: $MTU
          ipv4: $IPV4
          ipv6: '$IPV6'
        socks5:
          address: 127.0.0.1
          port: ${socks.port}
          udp: 'udp'
          username: '${socks.user}'
          password: '${socks.password}'
        misc:
          log-level: warn
    """.trimIndent() + "\n"
}
