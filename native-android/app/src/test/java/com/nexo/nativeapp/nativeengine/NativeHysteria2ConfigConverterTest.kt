package com.nexo.nativeapp.nativeengine

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class NativeHysteria2ConfigConverterTest {
    @Test
    fun convertsBasicHy2UriIntoXrayHysteriaV2Outbound() {
        val config = JSONObject(NativeHysteria2ConfigConverter.convert(
            "hy2://secret%2Bpass@example.com:443?sni=front.example#Fast%20Node"
        ))
        val outbound = config.getJSONArray("outbounds").getJSONObject(0)
        assertEquals("hysteria", outbound.getString("protocol"))
        val server = outbound.getJSONObject("settings")
        assertEquals(2, server.getInt("version"))
        assertEquals("example.com", server.getString("address"))
        assertEquals(443, server.getInt("port"))
        val stream = outbound.getJSONObject("streamSettings")
        assertEquals("hysteria", stream.getString("network"))
        assertEquals("tls", stream.getString("security"))
        assertEquals("secret+pass", stream.getJSONObject("hysteriaSettings").getString("auth"))
        assertEquals("front.example", stream.getJSONObject("tlsSettings").getString("serverName"))
        assertEquals("h3", stream.getJSONObject("tlsSettings").getJSONArray("alpn").getString(0))
    }

    @Test
    fun defaultsMissingPortTo443AndUsesHostAsSni() {
        val config = JSONObject(NativeHysteria2ConfigConverter.convert("hy2://secret@example.com"))
        val outbound = config.getJSONArray("outbounds").getJSONObject(0)
        assertEquals(443, outbound.getJSONObject("settings").getInt("port"))
        assertEquals("example.com", outbound.getJSONObject("streamSettings")
            .getJSONObject("tlsSettings").getString("serverName"))
    }

    @Test
    fun mapsSalamanderObfuscationAndExplicitInsecureFlag() {
        val config = JSONObject(NativeHysteria2ConfigConverter.convert(
            "hysteria2://secret@example.com:8443?sni=front.example&obfs=salamander&obfs-password=cloak&insecure=1&alpn=h3"
        ))
        val stream = config.getJSONArray("outbounds").getJSONObject(0).getJSONObject("streamSettings")
        assertEquals(true, stream.getJSONObject("tlsSettings").getBoolean("allowInsecure"))
        val mask = stream.getJSONObject("finalmask").getJSONArray("udp").getJSONObject(0)
        assertEquals("salamander", mask.getString("type"))
        assertEquals("cloak", mask.getJSONObject("settings").getString("password"))
    }

    @Test
    fun rejectsUnsupportedOptionsInsteadOfSilentlyDroppingThem() {
        assertRejected("hy2://secret@example.com:443?obfs=gecko&obfs-password=cloak")
        assertRejected("hy2://secret@example.com:443?upmbps=100&downmbps=200")
        assertRejected("hy2://secret@example.com:443?mport=20000-30000")
        assertRejected("hy2://secret@example.com:443?pinSHA256=abcdef")
        assertRejected("hy2://secret@example.com:443?obfs-password=cloak")
        assertRejected("hy2://secret@example.com:443?obfs=salamander")
        assertRejected("hy2://secret@example.com:443?insecure=maybe")
    }

    @Test
    fun rejectsMissingCredentialsInvalidPortsAndDuplicateOptions() {
        assertRejected("hy2://example.com:443")
        assertRejected("hy2://secret@example.com:0")
        assertRejected("hy2://secret@example.com:443?sni=a&sni=b")
    }

    private fun assertRejected(link: String) {
        assertThrows(IllegalArgumentException::class.java) {
            NativeHysteria2ConfigConverter.convert(link)
        }
    }
}
