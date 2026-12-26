package com.nexo.nativeapp.nativeengine

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Test

class NativeHttpConfigConverterTest {
    @Test
    fun convertsAuthenticatedHttpProxyAndPreservesEncodedCredentialData() {
        val config = JSONObject(NativeHttpConfigConverter.convert("http://user%3Aname:p%40ss+word@proxy.example:8080"))
        val server = config.getJSONArray("outbounds").getJSONObject(0)
            .getJSONObject("settings").getJSONArray("servers").getJSONObject(0)
        assertEquals("http", config.getJSONArray("outbounds").getJSONObject(0).getString("protocol"))
        assertEquals("proxy.example", server.getString("address"))
        assertEquals(8080, server.getInt("port"))
        val user = server.getJSONArray("users").getJSONObject(0)
        assertEquals("user:name", user.getString("user"))
        assertEquals("p@ss+word", user.getString("pass"))
    }

    @Test
    fun ignoresShareLinkRemarkFragment() {
        val config = JSONObject(NativeHttpConfigConverter.convert("http://proxy.example:3128#Office"))
        assertEquals("http", config.getJSONArray("outbounds").getJSONObject(0).getString("protocol"))
    }
    @Test
    fun convertsUnauthenticatedHttpProxy() {
        val server = JSONObject(NativeHttpConfigConverter.convert("http://proxy.example:3128"))
            .getJSONArray("outbounds").getJSONObject(0).getJSONObject("settings")
            .getJSONArray("servers").getJSONObject(0)
        assertEquals("proxy.example", server.getString("address"))
        assertFalse(server.has("users"))
    }

    @Test
    fun rejectsMissingPortMalformedCredentialsAndUnsupportedOptions() {
        listOf(
            "http://proxy.example",
            "http://user@proxy.example:8080",
            "http://:pass@proxy.example:8080",
            "http://user:pass@proxy.example:8080?udp=true",
            "https://proxy.example:443",
            "http://proxy.example:70000",
        ).forEach { link ->
            assertThrows(IllegalArgumentException::class.java) { NativeHttpConfigConverter.convert(link) }
        }
    }
}