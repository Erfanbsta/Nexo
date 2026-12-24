package com.nexo.nativeapp.tunnel

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TunnelConfigTest {
    private val link = "vless://123e4567-e89b-12d3-a456-426614174000@example.com:443?security=tls&sni=example.com"
    private val socks = SocksEndpoint(12345, "user", "secret")

    @Test
    fun xrayListensOnlyOnAuthenticatedLoopback() {
        val config = JSONObject(TunnelConfig.xray(link, socks))
        val inbound = config.getJSONArray("inbounds").getJSONObject(0)

        assertEquals(1, config.getJSONArray("inbounds").length())
        assertEquals("127.0.0.1", inbound.getString("listen"))
        assertEquals("password", inbound.getJSONObject("settings").getString("auth"))
        assertEquals("proxy", config.getJSONArray("outbounds").getJSONObject(0).getString("tag"))
    }

    @Test
    fun hevUsesTheSameEndpoint() {
        val yaml = TunnelConfig.hev(socks)

        assertTrue(yaml.startsWith("tunnel:\n  mtu: 1500\n"))
        assertTrue(yaml.contains("\n  port: 12345\n"))
        assertTrue(yaml.contains("\n  password: 'secret'\n"))
    }
}
