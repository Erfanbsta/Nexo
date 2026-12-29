package com.nexo.nativeapp.nativeengine

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.assertThrows
import org.junit.Test

class NativeHttpConfigConverterTest {
    @Test
    fun convertsAuthenticatedHttpProxyAndPreservesEncodedCredentialData() {
        val config = JSONObject(NativeHttpConfigConverter.convert("http://user%3Aname:p%40ss+word@proxy.example:8080"))
        val outbound = config.getJSONArray("outbounds").getJSONObject(0)
        val settings = outbound.getJSONObject("settings")
        assertEquals("http", outbound.getString("protocol"))
        assertEquals("proxy.example", settings.getString("address"))
        assertEquals(8080, settings.getInt("port"))
        assertEquals("user:name", settings.getString("user"))
        assertEquals("p@ss+word", settings.getString("pass"))
    }

    @Test
    fun ignoresShareLinkRemarkFragment() {
        val config = JSONObject(NativeHttpConfigConverter.convert("http://proxy.example:3128#Office"))
        assertEquals("http", config.getJSONArray("outbounds").getJSONObject(0).getString("protocol"))
    }

    @Test
    fun convertsUnauthenticatedHttpProxy() {
        val settings = JSONObject(NativeHttpConfigConverter.convert("http://proxy.example:3128"))
            .getJSONArray("outbounds").getJSONObject(0).getJSONObject("settings")
        assertEquals("proxy.example", settings.getString("address"))
        assertFalse(settings.has("user"))
        assertFalse(settings.has("pass"))
    }

    @Test
    fun convertsHttpsProxyWithXrayTlsStreamSettings() {
        val outbound = JSONObject(NativeHttpConfigConverter.convert("https://proxy.example:443"))
            .getJSONArray("outbounds").getJSONObject(0)
        val settings = outbound.getJSONObject("settings")
        assertEquals("proxy.example", settings.getString("address"))
        assertEquals(443, settings.getInt("port"))
        assertFalse(settings.has("tls"))
        assertEquals("tls", outbound.getJSONObject("streamSettings").getString("security"))
        assertEquals("proxy.example", outbound.getJSONObject("streamSettings")
            .getJSONObject("tlsSettings").getString("serverName"))
    }

    @Test
    fun rejectsMissingPortMalformedCredentialsAndUnsupportedOptions() {
        listOf(
            "http://proxy.example",
            "http://user@proxy.example:8080",
            "http://:pass@proxy.example:8080",
            "http://user:pass@proxy.example:8080?udp=true",
            "http://proxy.example:70000",
        ).forEach { link ->
            assertThrows(IllegalArgumentException::class.java) { NativeHttpConfigConverter.convert(link) }
        }
    }
}
