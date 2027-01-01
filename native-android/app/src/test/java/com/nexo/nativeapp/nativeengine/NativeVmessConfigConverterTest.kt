package com.nexo.nativeapp.nativeengine

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import java.util.Base64

class NativeVmessConfigConverterTest {
    @Test
    fun convertsTlsWebSocketVmessShareLink() {
        val profile = """{"add":"node.example","port":"443","id":"123e4567-e89b-12d3-a456-426614174000","aid":"0","scy":"auto","net":"ws","type":"none","host":"cdn.example","path":"/edge","tls":"tls","sni":"cdn.example","fp":"chrome"}"""
        val link = "vmess://" + Base64.getUrlEncoder().withoutPadding().encodeToString(profile.toByteArray()) + "#Edge%20Node"
        val config = JSONObject(NativeVmessConfigConverter.convert(link))
        val outbound = config.getJSONArray("outbounds").getJSONObject(0)
        assertEquals("vmess", outbound.getString("protocol"))
        val settings = outbound.getJSONObject("settings")
        assertEquals("node.example", settings.getString("address"))
        assertEquals(443, settings.getInt("port"))
        assertEquals("123e4567-e89b-12d3-a456-426614174000", settings.getString("id"))
        assertEquals("auto", settings.getString("security"))
        assertFalse(settings.has("vnext"))
        assertFalse(settings.has("alterId"))
        val stream = outbound.getJSONObject("streamSettings")
        assertEquals("ws", stream.getString("network"))
        assertEquals("/edge", stream.getJSONObject("wsSettings").getString("path"))
        assertEquals("cdn.example", stream.getJSONObject("tlsSettings").getString("serverName"))
    }

    @Test
    fun mapsLegacyNoneAndZeroSecurityNamesToPinnedXrayAuto() {
        listOf("none", "zero").forEach { legacyCipher ->
            val profile = """{"add":"node.example","port":"443","id":"123e4567-e89b-12d3-a456-426614174000","scy":"$legacyCipher"}"""
            val settings = JSONObject(NativeVmessConfigConverter.convert("vmess://" + encoded(profile)))
                .getJSONArray("outbounds").getJSONObject(0).getJSONObject("settings")
            assertEquals("auto", settings.getString("security"))
        }
    }

    @Test
    fun doesNotCreateMultiplexSettingsWhenVmessLinkHasNoNexoExtension() {
        val profile = """{"add":"node.example","port":"443","id":"123e4567-e89b-12d3-a456-426614174000","net":"tcp"}"""
        val settings = JSONObject(NativeVmessConfigConverter.convert("vmess://" + encoded(profile)))
            .getJSONArray("outbounds").getJSONObject(0).getJSONObject("settings")
        assertFalse(settings.has("multiplex"))
    }

    @Test
    fun treatsMissingAndExplicitNullOptionalJsonFieldsAsDefaults() {
        val profile = """{"add":"node.example","port":"443","id":"123e4567-e89b-12d3-a456-426614174000","net":null,"type":null,"tls":null,"aid":null,"scy":null}"""
        val config = JSONObject(NativeVmessConfigConverter.convert("vmess://" + encoded(profile)))
        val outbound = config.getJSONArray("outbounds").getJSONObject(0)
        assertEquals("auto", outbound.getJSONObject("settings").getString("security"))
        assertEquals("tcp", outbound.getJSONObject("streamSettings").getString("network"))
    }

    @Test
    fun rejectsMalformedBase64AndOversizedEncodedProfiles() {
        assertRejected("vmess://%%%")
        assertRejected("vmess://" + "A".repeat(NativeVmessConfigConverter.MAX_LINK_LENGTH))
        assertRejected("vmess://" + encoded("x".repeat(12 * 1024 + 1)))
    }

    @Test
    fun rejectsUnsupportedNetworkMalformedUuidAndMalformedInsecureFlag() {
        assertRejected("vmess://" + encoded("""{"add":"host","port":"443","id":"bad","net":"quic"}"""))
        assertRejected("vmess://" + encoded("""{"add":"host","port":"443","id":"123e4567-e89b-12d3-a456-426614174000","tls":"reality"}"""))
        assertRejected("vmess://" + encoded("""{"add":"host","port":"443","id":"123e4567-e89b-12d3-a456-426614174000","aid":"1"}"""))
    }

    @Test
    fun acceptsLegacyAllowInsecureFlagsWithoutEmittingRemovedXrayField() {
        listOf("true", "1", " true ").forEach { flag ->
            val profile = """{"add":"node.example","port":"443","id":"123e4567-e89b-12d3-a456-426614174000","tls":"tls","allowInsecure":"$flag"}"""
            val stream = JSONObject(NativeVmessConfigConverter.convert("vmess://" + encoded(profile)))
                .getJSONArray("outbounds").getJSONObject(0).getJSONObject("streamSettings")
            assertFalse(stream.getJSONObject("tlsSettings").has("allowInsecure"))
        }
    }

    @Test
    fun acceptsStandardBase64AndRejectsInvalidPortsAndOversizedFields() {
        val valid = """{"add":"node.example","port":"443","id":"123e4567-e89b-12d3-a456-426614174000","net":"tcp"}"""
        assertEquals("vmess", JSONObject(NativeVmessConfigConverter.convert("vmess://" + Base64.getEncoder().encodeToString(valid.toByteArray())))
            .getJSONArray("outbounds").getJSONObject(0).getString("protocol"))
        assertRejected("vmess://" + encoded(valid.replace("\"port\":\"443\"", "\"port\":\"70000\"")))
        assertRejected("vmess://" + encoded(valid.replace("\"add\":\"node.example\"", "\"add\":\"${"x".repeat(254)}\"")))
    }

    @Test
    fun ignoresFieldsTheTransportDoesNotUse() {
        val base = """{"add":"node.example","port":"443","id":"123e4567-e89b-12d3-a456-426614174000"}"""
        listOf(""","net":"tcp","host":"cdn.example"}""", ""","net":"ws","mode":"multi"}""", ""","net":"grpc","type":"gun"}""")
            .forEach { NativeVmessConfigConverter.convert("vmess://" + encoded(base.dropLast(1) + it)) }
    }

    @Test
    fun preservesGrpcAuthorityFromVmessJsonProfile() {
        val profile = """{"add":"node.example","port":"443","id":"123e4567-e89b-12d3-a456-426614174000","net":"grpc","path":"grpc-edge","authority":"front.example","mode":"gun"}"""
        val grpc = JSONObject(NativeVmessConfigConverter.convert("vmess://" + encoded(profile)))
            .getJSONArray("outbounds").getJSONObject(0).getJSONObject("streamSettings").getJSONObject("grpcSettings")
        assertEquals("front.example", grpc.getString("authority"))
        assertFalse(grpc.getBoolean("multiMode"))
    }

    @Test
    fun rejectsUnsupportedTcpHeaderType() {
        val profile = """{"add":"node.example","port":"443","id":"123e4567-e89b-12d3-a456-426614174000","net":"tcp","type":"srtp"}"""
        assertRejected("vmess://" + encoded(profile))
    }

    @Test
    fun rejectsMalformedTlsFingerprintAndAlpn() {
        val base = """{"add":"node.example","port":"443","id":"123e4567-e89b-12d3-a456-426614174000","tls":"tls","net":"tcp"}"""
        assertRejected("vmess://" + encoded(base.replace("\"tls\":\"tls\"", "\"tls\":\"tls\",\"fp\":\"unknown\"")))
        assertRejected("vmess://" + encoded(base.replace("\"tls\":\"tls\"", "\"tls\":\"tls\",\"alpn\":\"h2,,http/1.1\"")))
    }

    @Test
    fun convertsHttpUpgradeAndXhttpVmessProfiles() {
        val httpUpgrade = """{"add":"node.example","port":"443","id":"123e4567-e89b-12d3-a456-426614174000","net":"httpupgrade","host":"cdn.example","path":"/upgrade"}"""
        val upgradeStream = JSONObject(NativeVmessConfigConverter.convert("vmess://" + encoded(httpUpgrade)))
            .getJSONArray("outbounds").getJSONObject(0).getJSONObject("streamSettings")
        assertEquals("httpupgrade", upgradeStream.getString("network"))
        assertEquals("/upgrade", upgradeStream.getJSONObject("httpupgradeSettings").getString("path"))
        assertEquals("cdn.example", upgradeStream.getJSONObject("httpupgradeSettings").getString("host"))

        val xhttp = """{"add":"node.example","port":"443","id":"123e4567-e89b-12d3-a456-426614174000","net":"splithttp","host":"cdn.example","path":"/xh","mode":"auto","tls":"tls"}"""
        val xhttpStream = JSONObject(NativeVmessConfigConverter.convert("vmess://" + encoded(xhttp)))
            .getJSONArray("outbounds").getJSONObject(0).getJSONObject("streamSettings")
        assertEquals("xhttp", xhttpStream.getString("network"))
        assertEquals("auto", xhttpStream.getJSONObject("xhttpSettings").getString("mode"))
    }

    @Test
    fun convertsLegacyVmessKcpHeaderAndSeedThroughXrayFinalMask() {
        val profile = """{"add":"node.example","port":"443","id":"123e4567-e89b-12d3-a456-426614174000","net":"kcp","type":"wechat-video","seed":"secret-seed","mtu":"1350","tti":"50","uplinkCapacity":"5","downlinkCapacity":"20"}"""
        val stream = JSONObject(NativeVmessConfigConverter.convert("vmess://" + encoded(profile)))
            .getJSONArray("outbounds").getJSONObject(0).getJSONObject("streamSettings")
        assertEquals("mkcp", stream.getString("network"))
        
        val kcp = stream.getJSONObject("kcpSettings")
        assertEquals(1350, kcp.getInt("mtu"))
        assertEquals(50, kcp.getInt("tti"))
        assertEquals(5, kcp.getInt("uplinkCapacity"))
        assertEquals(20, kcp.getInt("downlinkCapacity"))
        val mask = stream.getJSONObject("finalmask").getJSONArray("udp").getJSONObject(0)
        assertEquals("mkcp-legacy", mask.getString("type"))
        assertEquals("wechat", mask.getJSONObject("settings").getString("header"))
        assertEquals("secret-seed", mask.getJSONObject("settings").getString("value"))
    }

    @Test
    fun mergesCustomFinalMaskWithGeneratedMkcpLegacyMask() {
        val customMask = """{"tcp":[{"type":"fragment","settings":{"packets":"tlshello","length":"100-200","delay":"10-20"}}],"udp":[{"type":"noise","settings":{"reset":"1"}}]}"""
        val profile = JSONObject()
            .put("add", "node.example")
            .put("port", "443")
            .put("id", "123e4567-e89b-12d3-a456-426614174000")
            .put("net", "mkcp")
            .put("type", "wechat-video")
            .put("seed", "session-seed")
            .put("fm", customMask)
            .toString()
        val stream = JSONObject(NativeVmessConfigConverter.convert("vmess://" + encoded(profile)))
            .getJSONArray("outbounds").getJSONObject(0).getJSONObject("streamSettings")
        val finalMask = stream.getJSONObject("finalmask")
        assertEquals("fragment", finalMask.getJSONArray("tcp").getJSONObject(0).getString("type"))
        val udp = finalMask.getJSONArray("udp")
        assertEquals(2, udp.length())
        assertEquals("mkcp-legacy", udp.getJSONObject(0).getString("type"))
        assertEquals("wechat", udp.getJSONObject(0).getJSONObject("settings").getString("header"))
        assertEquals("session-seed", udp.getJSONObject(0).getJSONObject("settings").getString("value"))
        assertEquals("noise", udp.getJSONObject(1).getString("type"))
    }

    @Test
    fun rejectsInvalidMtuTtiAndUnknownKcpHeader() {
        assertRejected("vmess://" + encoded("""{"add":"node.example","port":"443","id":"123e4567-e89b-12d3-a456-426614174000","net":"kcp","mtu":"20"}"""))
        assertRejected("vmess://" + encoded("""{"add":"node.example","port":"443","id":"123e4567-e89b-12d3-a456-426614174000","net":"kcp","tti":"6000"}"""))
        assertRejected("vmess://" + encoded("""{"add":"node.example","port":"443","id":"123e4567-e89b-12d3-a456-426614174000","net":"kcp","congestion":"true"}"""))
        assertRejected("vmess://" + encoded("""{"add":"node.example","port":"443","id":"123e4567-e89b-12d3-a456-426614174000","net":"kcp","mtu":"not-a-number"}"""))
        assertRejected("vmess://" + encoded("""{"add":"node.example","port":"443","id":"123e4567-e89b-12d3-a456-426614174000","net":"kcp","tti":"1001"}"""))
        assertRejected("vmess://" + encoded("""{"add":"node.example","port":"443","id":"123e4567-e89b-12d3-a456-426614174000","net":"kcp","cwndMultiplier":"0"}"""))
        assertRejected("vmess://" + encoded("""{"add":"node.example","port":"443","id":"123e4567-e89b-12d3-a456-426614174000","net":"kcp","maxSendingWindow":"0"}"""))
        assertRejected("vmess://" + encoded("""{"add":"node.example","port":"443","id":"123e4567-e89b-12d3-a456-426614174000","net":"kcp","uplinkCapacity":"4294967296"}"""))
        assertRejected("vmess://" + encoded("""{"add":"node.example","port":"443","id":"123e4567-e89b-12d3-a456-426614174000","net":"kcp","type":"unknown"}"""))
    }


    @Test
    fun acceptsPinnedXrayMkcpRangesAndAlias() {
        val profile = """{"add":"node.example","port":"443","id":"123e4567-e89b-12d3-a456-426614174000","net":"mkcp","mtu":"1500","tti":"500","uplinkCapacity":"1500","downlinkCapacity":"2000","cwndMultiplier":"2","maxSendingWindow":"1500"}"""
        val stream = JSONObject(NativeVmessConfigConverter.convert("vmess://" + encoded(profile)))
            .getJSONArray("outbounds").getJSONObject(0).getJSONObject("streamSettings")
        assertEquals("mkcp", stream.getString("network"))
        val kcp = stream.getJSONObject("kcpSettings")
        assertEquals(1500, kcp.getInt("mtu"))
        assertEquals(500, kcp.getInt("tti"))
        assertEquals(1500, kcp.getInt("uplinkCapacity"))
        assertEquals(2000, kcp.getInt("downlinkCapacity"))
        assertEquals(2, kcp.getInt("cwndMultiplier"))
        assertEquals(1500, kcp.getInt("maxSendingWindow"))
    }

    @Test
    fun acceptsPinnedXrayWebsocketAlias() {
        val profile = """{"add":"node.example","port":"443","id":"123e4567-e89b-12d3-a456-426614174000","net":"websocket","host":"cdn.example","path":"/edge"}"""
        val stream = JSONObject(NativeVmessConfigConverter.convert("vmess://" + encoded(profile)))
            .getJSONArray("outbounds").getJSONObject(0).getJSONObject("streamSettings")
        assertEquals("ws", stream.getString("network"))
        assertEquals("/edge", stream.getJSONObject("wsSettings").getString("path"))
    }

    @Test
    fun preservesMkcpOptionsThroughNativeSessionAssembly() {
        val profile = """{"add":"node.example","port":"443","id":"123e4567-e89b-12d3-a456-426614174000","net":"kcp","mtu":"1500","tti":"500","cwndMultiplier":"2","maxSendingWindow":"1500","type":"srtp","seed":"session-seed"}"""
        val raw = NativeVmessConfigConverter.convert("vmess://" + encoded(profile))
        val session = NativeXrayConfigAssembler().assemble(raw)
        val outbounds = JSONObject(session.json).getJSONArray("outbounds")
        val proxy = (0 until outbounds.length()).map { outbounds.getJSONObject(it) }
            .single { it.optString("tag") == "proxy" }
        val stream = proxy.getJSONObject("streamSettings")
        assertEquals("mkcp", stream.getString("network"))
        assertEquals(1500, stream.getJSONObject("kcpSettings").getInt("mtu"))
        val mask = stream.getJSONObject("finalmask").getJSONArray("udp").getJSONObject(0)
        assertEquals("srtp", mask.getJSONObject("settings").getString("header"))
        assertEquals("session-seed", mask.getJSONObject("settings").getString("value"))
    }


    @Test
    fun preservesVmessMkcpSettingsThroughNativeSessionAssembly() {
        val profile = """{"add":"node.example","port":"443","id":"123e4567-e89b-12d3-a456-426614174000","net":"mkcp","mtu":"1500","tti":"500","uplinkCapacity":"1500","downlinkCapacity":"2000","cwndMultiplier":"2","maxSendingWindow":"1500","type":"wechat-video","seed":"session-seed"}"""
        val raw = NativeVmessConfigConverter.convert("vmess://" + encoded(profile))
        val session = NativeXrayConfigAssembler().assemble(raw)
        val outbounds = JSONObject(session.json).getJSONArray("outbounds")
        val proxy = (0 until outbounds.length()).map { outbounds.getJSONObject(it) }
            .single { it.optString("tag") == "proxy" }
        val stream = proxy.getJSONObject("streamSettings")
        assertEquals("mkcp", stream.getString("network"))
        val kcp = stream.getJSONObject("kcpSettings")
        assertEquals(1500, kcp.getInt("mtu"))
        assertEquals(500, kcp.getInt("tti"))
        assertEquals(1500, kcp.getInt("uplinkCapacity"))
        assertEquals(2000, kcp.getInt("downlinkCapacity"))
        assertEquals(2, kcp.getInt("cwndMultiplier"))
        assertEquals(1500, kcp.getInt("maxSendingWindow"))
        val mask = stream.getJSONObject("finalmask").getJSONArray("udp").getJSONObject(0)
        assertEquals("wechat", mask.getJSONObject("settings").getString("header"))
        assertEquals("session-seed", mask.getJSONObject("settings").getString("value"))
    }

    private fun encoded(json: String): String = Base64.getUrlEncoder().withoutPadding().encodeToString(json.toByteArray())

    private fun assertRejected(link: String) {
        try {
            NativeVmessConfigConverter.convert(link)
            throw AssertionError("Invalid or unsupported VMess config must be rejected")
        } catch (_: IllegalArgumentException) { }
    }
}
