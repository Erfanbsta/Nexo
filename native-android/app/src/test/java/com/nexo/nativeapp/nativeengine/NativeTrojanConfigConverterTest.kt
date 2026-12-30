package com.nexo.nativeapp.nativeengine

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class NativeTrojanConfigConverterTest {
    @Test
    fun convertsTlsWebSocketTrojanWithEncodedPasswordAndPlusPath() {
        val config = JSONObject(NativeTrojanConfigConverter.convert(
            "trojan://secret%2Bpass@example.com:443?type=ws&security=tls&sni=front.example&path=%2Fedge%2Bv2&host=front.example"
        ))
        val outbound = config.getJSONArray("outbounds").getJSONObject(0)
        assertEquals("trojan", outbound.getString("protocol"))
        val server = outbound.getJSONObject("settings").getJSONArray("servers").getJSONObject(0)
        assertEquals("secret+pass", server.getString("password"))
        val stream = outbound.getJSONObject("streamSettings")
        assertEquals("ws", stream.getString("network"))
        assertEquals("/edge+v2", stream.getJSONObject("wsSettings").getString("path"))
        assertEquals("front.example", stream.getJSONObject("tlsSettings").getString("serverName"))
    }

    @Test
    fun convertsCloudflareStyleWsTlsTrojanIncludingFingerprintAndAlpn() {
        val config = JSONObject(NativeTrojanConfigConverter.convert(
            "trojan://test-password@104.21.31.197:8443?path=%2Ferfanbs&security=tls&alpn=http%2F1.1&insecure=0&host=sbzshop.ir&fp=chrome&type=ws&allowInsecure=0&sni=sbzshop.ir#Cloudflare"
        ))
        val outbound = config.getJSONArray("outbounds").getJSONObject(0)
        val server = outbound.getJSONObject("settings").getJSONArray("servers").getJSONObject(0)
        assertEquals(8443, server.getInt("port"))
        val stream = outbound.getJSONObject("streamSettings")
        assertEquals("/erfanbs", stream.getJSONObject("wsSettings").getString("path"))
        assertEquals("sbzshop.ir", stream.getJSONObject("wsSettings").getJSONObject("headers").getString("Host"))
        val tls = stream.getJSONObject("tlsSettings")
        assertEquals("sbzshop.ir", tls.getString("serverName"))
        assertEquals("chrome", tls.getString("fingerprint"))
        assertEquals("http/1.1", tls.getJSONArray("alpn").getString(0))
    }

    @Test
    fun mapsGrpcServiceNameFromCaseNormalizedOption() {
        val config = JSONObject(NativeTrojanConfigConverter.convert(
            "trojan://secret@example.com:443?type=grpc&serviceName=grpc-edge&mode=multi"
        ))
        val grpc = config.getJSONArray("outbounds").getJSONObject(0)
            .getJSONObject("streamSettings").getJSONObject("grpcSettings")
        assertEquals("grpc-edge", grpc.getString("serviceName"))
        assertEquals(true, grpc.getBoolean("multiMode"))
    }

    @Test
    fun preservesGrpcAuthorityForTrojanShareLinks() {
        val config = JSONObject(NativeTrojanConfigConverter.convert(
            "trojan://secret@example.com:443?type=grpc&serviceName=grpc-edge&authority=front.example"
        ))
        val grpc = config.getJSONArray("outbounds").getJSONObject(0)
            .getJSONObject("streamSettings").getJSONObject("grpcSettings")
        assertEquals("front.example", grpc.getString("authority"))
    }

    @Test
    fun mapsPeerParameterToTlsServerNameWhenSniIsAbsent() {
        val config = JSONObject(NativeTrojanConfigConverter.convert(
            "trojan://secret@example.com:443?peer=origin.example"
        ))
        val tls = config.getJSONArray("outbounds").getJSONObject(0)
            .getJSONObject("streamSettings").getJSONObject("tlsSettings")
        assertEquals("origin.example", tls.getString("serverName"))
    }

    @Test
    fun rejectsConflictingSniAndPeerParameters() {
        assertRejected("trojan://secret@example.com:443?sni=one.example&peer=two.example")
    }

    @Test
    fun rejectsTransportOptionsThatWouldOtherwiseBeIgnored() {
        assertRejected("trojan://secret@example.com:443?type=tcp&path=%2Fedge")
        assertRejected("trojan://secret@example.com:443?type=ws&serviceName=grpc-edge")
        assertRejected("trojan://secret@example.com:443?type=tcp&mode=multi")
        assertRejected("trojan://secret@example.com:443?type=grpc&mode=unexpected")
    }

    @Test
    fun acceptsLegacyInsecureFlagWithoutDisablingPinnedTlsVerification() {
        val config = JSONObject(NativeTrojanConfigConverter.convert(
            "trojan://secret@example.com:443?allowInsecure=1"
        ))
        val tls = config.getJSONArray("outbounds").getJSONObject(0)
            .getJSONObject("streamSettings").getJSONObject("tlsSettings")
        assertFalse(tls.has("allowInsecure"))
    }

    @Test
    fun rejectsUnsupportedTransportAndMalformedInsecureFlag() {
        assertRejected("trojan://secret@example.com:443?type=kcp")
        assertRejected("trojan://secret@example.com:443?allowInsecure=maybe")
        assertRejected("trojan://secret@example.com:443?security=none")
    }

    @Test
    fun rejectsDuplicateConflictingAndUnknownOptions() {
        assertRejected("trojan://secret@example.com:443?type=ws&type=grpc")
        assertRejected("trojan://secret@example.com:443?type=ws&network=grpc")
        assertRejected("trojan://secret@example.com:443?unknown=1")
    }

    @Test
    fun acceptsCaseInsensitiveKnownQueryKeys() {
        val config = JSONObject(NativeTrojanConfigConverter.convert(
            "trojan://secret@example.com:443?TYPE=ws&SECURITY=tls&SNI=front.example"
        ))
        val stream = config.getJSONArray("outbounds").getJSONObject(0).getJSONObject("streamSettings")
        assertEquals("ws", stream.getString("network"))
        assertEquals("front.example", stream.getJSONObject("tlsSettings").getString("serverName"))
    }

    @Test
    fun rejectsMalformedTlsFingerprintAndAlpn() {
        assertRejected("trojan://secret@example.com:443?security=tls&fp=unsupported")
        assertRejected("trojan://secret@example.com:443?security=tls&alpn=h2,,http%2F1.1")
    }

    @Test
    fun convertsHttpUpgradeAndXhttpTrojanLinks() {
        val upgrade = JSONObject(NativeTrojanConfigConverter.convert(
            "trojan://secret@example.com:443?type=httpupgrade&security=tls&path=%2Fupgrade&host=cdn.example"
        )).getJSONArray("outbounds").getJSONObject(0).getJSONObject("streamSettings")
        assertEquals("httpupgrade", upgrade.getString("network"))
        assertEquals("/upgrade", upgrade.getJSONObject("httpupgradeSettings").getString("path"))
        assertEquals("cdn.example", upgrade.getJSONObject("httpupgradeSettings").getString("host"))

        val xhttp = JSONObject(NativeTrojanConfigConverter.convert(
            "trojan://secret@example.com:443?type=splithttp&security=tls&sni=front.example&path=%2Fxh&mode=auto&extra=%7B%22xPaddingBytes%22%3A%22100-200%22%7D"
        )).getJSONArray("outbounds").getJSONObject(0).getJSONObject("streamSettings")
        assertEquals("xhttp", xhttp.getString("network"))
        assertEquals("auto", xhttp.getJSONObject("xhttpSettings").getString("mode"))
        assertEquals("100-200", xhttp.getJSONObject("xhttpSettings").getJSONObject("extra").getString("xPaddingBytes"))
    }


    @Test
    fun acceptsEquivalentCaseVariantNetworkAliasesAndWebsocketAlias() {
        val stream = JSONObject(NativeTrojanConfigConverter.convert(
            "trojan://secret@example.com:443?TYPE=TCP&network=tcp"
        )).getJSONArray("outbounds").getJSONObject(0).getJSONObject("streamSettings")
        assertEquals("tcp", stream.getString("network"))

        val websocket = JSONObject(NativeTrojanConfigConverter.convert(
            "trojan://secret@example.com:443?type=websocket&path=%2Fedge&host=cdn.example"
        )).getJSONArray("outbounds").getJSONObject(0).getJSONObject("streamSettings")
        assertEquals("websocket", websocket.getString("network"))
        assertEquals("/edge", websocket.getJSONObject("wsSettings").getString("path"))
    }

    @Test
    fun rejectsMalformedInsecureFlagsAndAcceptsWhitespacePaddedTrue() {
        assertRejected("trojan://secret@example.com:443?allowInsecure=maybe")
        assertRejected("trojan://secret@example.com:443?insecure=maybe")
        assertRejected("trojan://secret@example.com:443?insecure=")

        val config = JSONObject(NativeTrojanConfigConverter.convert(
            "trojan://secret@example.com:443?allowInsecure=%20true%20"
        ))
        val tls = config.getJSONArray("outbounds").getJSONObject(0)
            .getJSONObject("streamSettings").getJSONObject("tlsSettings")
        assertFalse(tls.has("allowInsecure"))
    }

    private fun assertRejected(link: String) {
        try {
            NativeTrojanConfigConverter.convert(link)
            throw AssertionError("Unsupported or unsafe Trojan config must be rejected")
        } catch (_: IllegalArgumentException) { }
    }
}
