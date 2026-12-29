package com.nexo.nativeapp.nativeengine

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test

class NativeSocksConfigConverterTest {
    @Test
    fun convertsAuthenticatedSocks5Uri() {
        val config = JSONObject(NativeSocksConfigConverter.convert("socks5://user:pass@proxy.example:1080"))
        val outbound = config.getJSONArray("outbounds").getJSONObject(0)
        assertEquals("socks", outbound.getString("protocol"))
        val server = outbound.getJSONObject("settings").getJSONArray("servers").getJSONObject(0)
        assertEquals("proxy.example", server.getString("address"))
        assertEquals(1080, server.getInt("port"))
        val user = server.getJSONArray("users").getJSONObject(0)
        assertEquals("user", user.getString("user"))
        assertEquals("pass", user.getString("pass"))
    }

    @Test
    fun acceptsShareLinkFragmentAsDisplayNameMetadata() {
        val config = JSONObject(NativeSocksConfigConverter.convert("socks5://user:pass@proxy.example:1080#Office"))
        val server = config.getJSONArray("outbounds").getJSONObject(0)
            .getJSONObject("settings").getJSONArray("servers").getJSONObject(0)
        assertEquals("proxy.example", server.getString("address"))
        assertEquals(1080, server.getInt("port"))
    }

    @Test
    fun rejectsSocks4AndSocks4aInsteadOfGeneratingUnsupportedOutbound() {
        assertRejected("socks4://alice@proxy.example:1080")
        assertRejected("socks4a://proxy.example:1080")
        assertRejected("socks4://alice:password@proxy.example:1080")
    }

    @Test
    fun rejectsMissingPortAndUnsupportedOptions() {
        assertRejected("socks5://proxy.example")
        assertRejected("socks5://proxy.example:1080?udp=1")
    }

    @Test
    fun preservesEncodedColonInsidePassword() {
        val config = JSONObject(NativeSocksConfigConverter.convert("socks5://user:pass%3Aextra@proxy.example:1080"))
        val server = config.getJSONArray("outbounds").getJSONObject(0)
            .getJSONObject("settings").getJSONArray("servers").getJSONObject(0)
        assertEquals("pass:extra", server.getJSONArray("users").getJSONObject(0).getString("pass"))
    }

    private fun assertRejected(link: String) {
        try {
            NativeSocksConfigConverter.convert(link)
            throw AssertionError("Invalid or unsupported SOCKS URI must be rejected")
        } catch (_: IllegalArgumentException) { }
    }
}
