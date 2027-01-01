package com.nexo.nativeapp.nativeengine

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.URLEncoder

class NativeVlessConfigConverterTest {
    @Test
    fun convertsTlsWebSocketVlessIntoXrayOutbound() {
        val config = JSONObject(NativeVlessConfigConverter.convert(
            "vless://123e4567-e89b-12d3-a456-426614174000@example.com:443?encryption=none&type=ws&security=tls&sni=cdn.example.com&path=%2Fedge%2Bv2&host=cdn.example.com#Demo"
        ))
        val outbound = config.getJSONArray("outbounds").getJSONObject(0)
        assertEquals("vless", outbound.getString("protocol"))
        val user = outbound.getJSONObject("settings").getJSONArray("vnext")
            .getJSONObject(0).getJSONArray("users").getJSONObject(0)
        assertEquals("123e4567-e89b-12d3-a456-426614174000", user.getString("id"))
        val stream = outbound.getJSONObject("streamSettings")
        assertEquals("ws", stream.getString("network"))
        assertEquals("tls", stream.getString("security"))
        assertEquals("/edge+v2", stream.getJSONObject("wsSettings").getString("path"))
        assertEquals("cdn.example.com", stream.getJSONObject("tlsSettings").getString("serverName"))
        assertTrue(config.getJSONArray("outbounds").length() == 2)
    }

    @Test
    fun convertsRealityTcpShareLinkShapeWithEmptyHeaderTypeAndEncodedSpiderPath() {
        val link = "vless://123e4567-e89b-12d3-a456-426614174000@node.example:443?security=reality&encryption=none&pbk=sample-public-key&headerType=&fp=chrome&spx=%2Fsample-path&type=tcp&sni=front.example&sid=abcd#Reality"
        val config = JSONObject(NativeVlessConfigConverter.convert(link))
        val outbound = config.getJSONArray("outbounds").getJSONObject(0)
        val user = outbound.getJSONObject("settings").getJSONArray("vnext")
            .getJSONObject(0).getJSONArray("users").getJSONObject(0)
        assertEquals("none", user.getString("encryption"))
        val stream = outbound.getJSONObject("streamSettings")
        assertEquals("tcp", stream.getString("network"))
        val reality = stream.getJSONObject("realitySettings")
        assertEquals("sample-public-key", reality.getString("publicKey"))
        assertEquals("front.example", reality.getString("serverName"))
        assertEquals("chrome", reality.getString("fingerprint"))
        assertEquals("abcd", reality.getString("shortId"))
        assertEquals("/sample-path", reality.getString("spiderX"))
        assertTrue(!stream.has("tcpSettings"))
    }

    @Test
    fun convertsRealityGrpcAndRequiresPublicKey() {
        val link = "vless://123e4567-e89b-12d3-a456-426614174000@node.example:443?type=grpc&serviceName=proxy&security=reality&sni=front.example&fp=chrome&pbk=public-key&sid=abcd"
        val config = JSONObject(NativeVlessConfigConverter.convert(link))
        val stream = config.getJSONArray("outbounds").getJSONObject(0).getJSONObject("streamSettings")
        assertEquals("grpc", stream.getString("network"))
        assertEquals("proxy", stream.getJSONObject("grpcSettings").getString("serviceName"))
        assertEquals("public-key", stream.getJSONObject("realitySettings").getString("publicKey"))
    }

    @Test
    fun preservesGrpcAuthorityForVlessShareLinks() {
        val config = JSONObject(NativeVlessConfigConverter.convert(
            "vless://123e4567-e89b-12d3-a456-426614174000@node.example:443?type=grpc&serviceName=grpc-edge&authority=front.example"
        ))
        val grpc = config.getJSONArray("outbounds").getJSONObject(0)
            .getJSONObject("streamSettings").getJSONObject("grpcSettings")
        assertEquals("front.example", grpc.getString("authority"))
    }

    @Test
    fun rejectsUnsupportedTransport() {
        val base = "vless://123e4567-e89b-12d3-a456-426614174000@example.com:443?"
        assertRejected(base + "type=quic&security=none")
        assertRejected(base + "type=h2&security=none")
        assertRejected(base + "type=h3&security=none")
        assertRejected(base + "type=http&security=none")
    }

    @Test
    fun acceptsLegacyAllowInsecureFlagWithoutDisablingPinnedTlsVerification() {
        val config = JSONObject(NativeVlessConfigConverter.convert(
            "vless://123e4567-e89b-12d3-a456-426614174000@node.example:443?type=tcp&security=tls&allowInsecure=1"
        ))
        val tls = config.getJSONArray("outbounds").getJSONObject(0)
            .getJSONObject("streamSettings").getJSONObject("tlsSettings")
        assertFalse(tls.has("allowInsecure"))
    }

    @Test
    fun rejectsNonVlessAndMalformedUuid() {
        try {
            NativeVlessConfigConverter.convert("trojan://password@example.com:443")
            throw AssertionError("Non-VLESS URI must be rejected")
        } catch (_: IllegalArgumentException) { }
        try {
            NativeVlessConfigConverter.convert("vless://not-a-uuid@example.com:443?type=tcp")
            throw AssertionError("Malformed UUID must be rejected")
        } catch (_: IllegalArgumentException) { }
    }
    @Test
    fun rejectsDuplicateParametersAndIncompleteRealityOptions() {
        val base = "vless://123e4567-e89b-12d3-a456-426614174000@example.com:443?"
        assertRejected(base + "type=ws&type=tcp")
        assertRejected(base + "type=tcp&security=reality&pbk=key")
    }

    @Test
    fun ignoresFieldsTheTransportDoesNotUse() {
        val base = "vless://123e4567-e89b-12d3-a456-426614174000@example.com:443?"
        // Real share links carry leftover fields; they are ignored like other clients do.
        listOf(
            "type=tcp&security=none&path=%2Fedge",
            "type=ws&security=tls&serviceName=grpc-edge",
            "type=tcp&security=none&sni=front.example",
            "type=tcp&security=tls&pbk=unused",
            "type=grpc&security=tls&mode=gun",
        ).forEach { NativeVlessConfigConverter.convert(base + it) }
        assertRejected(base + "type=tcp&network=ws&security=tls")
    }

    @Test
    fun rejectsVisionFlowWithoutTcpAndTls() {
        val base = "vless://123e4567-e89b-12d3-a456-426614174000@example.com:443?"
        assertRejected(base + "type=tcp&security=none&flow=xtls-rprx-vision")
        assertRejected(base + "type=ws&security=tls&flow=xtls-rprx-vision")
    }

    @Test
    fun acceptsRawAliasForVlessVisionFlow() {
        val link = "vless://123e4567-e89b-12d3-a456-426614174000@node.example:443?type=raw&security=tls&flow=xtls-rprx-vision"
        val user = JSONObject(NativeVlessConfigConverter.convert(link))
            .getJSONArray("outbounds").getJSONObject(0)
            .getJSONObject("settings").getJSONArray("vnext").getJSONObject(0)
            .getJSONArray("users").getJSONObject(0)
        assertEquals("xtls-rprx-vision", user.getString("flow"))
    }

    @Test
    fun supportsPinnedXrayVisionUdp443Flow() {
        val raw = NativeVlessConfigConverter.convert(
            "vless://123e4567-e89b-12d3-a456-426614174000@node.example:443?type=tcp&security=tls&sni=front.example&flow=xtls-rprx-vision-udp443"
        )
        val session = NativeXrayConfigAssembler().assemble(raw)
        val outbounds = JSONObject(session.json).getJSONArray("outbounds")
        val proxy = (0 until outbounds.length()).map { outbounds.getJSONObject(it) }
            .single { it.optString("tag") == "proxy" }
        assertEquals("xtls-rprx-vision-udp443", proxy.getJSONObject("settings").getString("flow"))
    }

    @Test
    fun rejectsVisionFlowOnNonTcpTransports() {
        val base = "vless://123e4567-e89b-12d3-a456-426614174000@example.com:443?"
        assertRejected(base + "type=ws&security=tls&flow=xtls-rprx-vision")
        assertRejected(base + "type=grpc&security=reality&sni=front.example&fp=chrome&pbk=key&flow=xtls-rprx-vision")
    }

    @Test
    fun rejectsUnsupportedVlessEncryptionModes() {
        val base = "vless://123e4567-e89b-12d3-a456-426614174000@example.com:443?type=tcp&security=none&"
        assertRejected(base + "encryption=aes-128-gcm")
        assertRejected(base + "encryption=unknown")
    }

    @Test
    fun preservesCaseSensitiveMlkemEncryptionAndSupportsAllPinnedOutboundModes() {
        val key = "AAECAwQFBgcICQoLDA0ODxAREhMUFRYXGBkaGxwdHh8"
        for (mode in listOf("native", "xorpub", "random")) {
            for (rtt in listOf("1rtt", "0rtt")) {
                val encryption = "mlkem768x25519plus.$mode.$rtt.$key"
                val config = JSONObject(NativeVlessConfigConverter.convert(
                    "vless://123e4567-e89b-12d3-a456-426614174000@node.example:443?type=tcp&security=none&encryption=$encryption"
                ))
                val user = config.getJSONArray("outbounds").getJSONObject(0)
                    .getJSONObject("settings").getJSONArray("vnext").getJSONObject(0)
                    .getJSONArray("users").getJSONObject(0)
                assertEquals(encryption, user.getString("encryption"))
            }
        }
    }

    @Test
    fun rejectsMalformedMlkemEncryptionGrammarAndKeyMaterial() {
        val base = "vless://123e4567-e89b-12d3-a456-426614174000@node.example:443?type=tcp&security=none&encryption="
        val key = "AAECAwQFBgcICQoLDA0ODxAREhMUFRYXGBkaGxwdHh8"
        assertRejected(base + "mlkem768x25519plus.unknown.1rtt.$key")
        assertRejected(base + "mlkem768x25519plus.native.2rtt.$key")
        assertRejected(base + "mlkem768x25519plus.native.1rtt.not_base64!")
        assertRejected(base + "mlkem768x25519plus.native.1rtt.AA")
        assertRejected(base + "NONE")
    }

    @Test
    fun ignoresUnknownOptions() {
        val base = "vless://123e4567-e89b-12d3-a456-426614174000@example.com:443?"
        NativeVlessConfigConverter.convert(base + "type=tcp&security=none&packetEncoding=xudp")
    }

    @Test
    fun rejectsMalformedFingerprintAlpnAndRealityShortId() {
        val base = "vless://123e4567-e89b-12d3-a456-426614174000@example.com:443?"
        assertRejected(base + "type=tcp&security=tls&fp=unknown-client")
        assertRejected(base + "type=tcp&security=tls&alpn=h2,,http%2F1.1")
        assertRejected(base + "type=tcp&security=reality&pbk=key&sni=host&fp=chrome&sid=xyz")
        assertRejected(base + "type=tcp&security=reality&pbk=key&sni=host&fp=chrome&sid=1234567890abcdef12")
        assertRejected(base + "type=tcp&security=reality&pbk=key&sni=host&fp=chrome&sid=abc")
    }

    @Test
    fun acceptsPinnedXrayWebsocketAlias() {
        val stream = JSONObject(NativeVlessConfigConverter.convert(
            "vless://123e4567-e89b-12d3-a456-426614174000@node.example:443?type=websocket&path=%2Fedge&host=cdn.example"
        )).getJSONArray("outbounds").getJSONObject(0).getJSONObject("streamSettings")
        assertEquals("ws", stream.getString("network"))
        assertEquals("/edge", stream.getJSONObject("wsSettings").getString("path"))
        assertEquals("cdn.example", stream.getJSONObject("wsSettings").getJSONObject("headers").getString("Host"))
    }

    @Test
    fun acceptsCaseInsensitiveKnownQueryKeys() {
        val link = "vless://123e4567-e89b-12d3-a456-426614174000@example.com:443?TYPE=ws&SECURITY=tls&SNI=cdn.example.com"
        val stream = JSONObject(NativeVlessConfigConverter.convert(link))
            .getJSONArray("outbounds").getJSONObject(0).getJSONObject("streamSettings")
        assertEquals("ws", stream.getString("network"))
        assertEquals("cdn.example.com", stream.getJSONObject("tlsSettings").getString("serverName"))
    }

    @Test
    fun acceptsEquivalentCaseVariantNetworkAliasesAndRejectsRealConflicts() {
        val stream = JSONObject(NativeVlessConfigConverter.convert(
            "vless://123e4567-e89b-12d3-a456-426614174000@node.example:443?type=TCP&network=tcp"
        )).getJSONArray("outbounds").getJSONObject(0).getJSONObject("streamSettings")
        assertEquals("tcp", stream.getString("network"))
        assertRejected("vless://123e4567-e89b-12d3-a456-426614174000@node.example:443?type=ws&network=tcp")
    }

    @Test
    fun acceptsEquivalentTransportAliasesWhenBothTypeAndNetworkArePresent() {
        val base = "vless://123e4567-e89b-12d3-a456-426614174000@node.example:443?"
        val websocket = JSONObject(NativeVlessConfigConverter.convert(base + "type=websocket&network=ws"))
            .getJSONArray("outbounds").getJSONObject(0).getJSONObject("streamSettings")
        assertEquals("ws", websocket.getString("network"))

        val mkcp = JSONObject(NativeVlessConfigConverter.convert(base + "type=mkcp&network=kcp"))
            .getJSONArray("outbounds").getJSONObject(0).getJSONObject("streamSettings")
        assertEquals("mkcp", mkcp.getString("network"))

        assertRejected(base + "type=websocket&network=grpc")
    }

    @Test
    fun convertsHttpUpgradeAndXhttpShareLinks() {
        val httpUpgrade = JSONObject(NativeVlessConfigConverter.convert(
            "vless://123e4567-e89b-12d3-a456-426614174000@node.example:443?type=httpupgrade&security=tls&path=%2Fupgrade&host=cdn.example"
        )).getJSONArray("outbounds").getJSONObject(0).getJSONObject("streamSettings")
        assertEquals("httpupgrade", httpUpgrade.getString("network"))
        assertEquals("/upgrade", httpUpgrade.getJSONObject("httpupgradeSettings").getString("path"))
        assertEquals("cdn.example", httpUpgrade.getJSONObject("httpupgradeSettings").getString("host"))

        val xhttp = JSONObject(NativeVlessConfigConverter.convert(
            "vless://123e4567-e89b-12d3-a456-426614174000@node.example:443?type=splithttp&security=reality&sni=front.example&fp=chrome&pbk=public-key&sid=abcd&path=%2Fxh&host=cdn.example&mode=auto&extra=%7B%22xPaddingBytes%22%3A%22100-200%22%7D"
        )).getJSONArray("outbounds").getJSONObject(0).getJSONObject("streamSettings")
        assertEquals("xhttp", xhttp.getString("network"))
        val settings = xhttp.getJSONObject("xhttpSettings")
        assertEquals("/xh", settings.getString("path"))
        assertEquals("auto", settings.getString("mode"))
        assertEquals("100-200", settings.getJSONObject("extra").getString("xPaddingBytes"))
    }

    @Test
    fun rejectsMalformedXhttpExtraJson() {
        assertRejected("vless://123e4567-e89b-12d3-a456-426614174000@node.example:443?type=xhttp&extra=%7Bbad%7D")
    }

    @Test
    fun convertsLegacyMkcpHeaderAndSeedThroughPinnedFinalMaskSchema() {
        val config = JSONObject(NativeVlessConfigConverter.convert(
            "vless://123e4567-e89b-12d3-a456-426614174000@node.example:443?type=kcp&headerType=wechat-video&seed=secret-seed"
        ))
        val stream = config.getJSONArray("outbounds").getJSONObject(0).getJSONObject("streamSettings")
        val mask = stream.getJSONObject("finalmask").getJSONArray("udp").getJSONObject(0)
        assertEquals("mkcp-legacy", mask.getString("type"))
        assertEquals("wechat", mask.getJSONObject("settings").getString("header"))
        assertEquals("secret-seed", mask.getJSONObject("settings").getString("value"))
    }

    @Test
    fun mergesCustomFinalMaskWithGeneratedMkcpLegacyMaskWithoutFieldLoss() {
        val customMask = """{"tcp":[{"type":"fragment","settings":{"packets":"tlshello","length":"100-200","delay":"10-20"}}],"udp":[{"type":"noise","settings":{"reset":"1"}}]}"""
        val encodedMask = URLEncoder.encode(customMask, "UTF-8")
        val config = JSONObject(NativeVlessConfigConverter.convert(
            "vless://123e4567-e89b-12d3-a456-426614174000@node.example:443?type=kcp&headerType=wechat-video&seed=secret-seed&fm=$encodedMask"
        ))
        val stream = config.getJSONArray("outbounds").getJSONObject(0).getJSONObject("streamSettings")
        val finalMask = stream.getJSONObject("finalmask")
        assertEquals("fragment", finalMask.getJSONArray("tcp").getJSONObject(0).getString("type"))
        val udp = finalMask.getJSONArray("udp")
        assertEquals(2, udp.length())
        assertEquals("mkcp-legacy", udp.getJSONObject(0).getString("type"))
        assertEquals("wechat", udp.getJSONObject(0).getJSONObject("settings").getString("header"))
        assertEquals("secret-seed", udp.getJSONObject(0).getJSONObject("settings").getString("value"))
        assertEquals("noise", udp.getJSONObject(1).getString("type"))
    }

    @Test
    fun rejectsMalformedFinalMaskInsteadOfReplacingGeneratedMkcpSettings() {
        val invalidMask = URLEncoder.encode("""{"udp":{}}""", "UTF-8")
        assertRejected(
            "vless://123e4567-e89b-12d3-a456-426614174000@node.example:443?type=kcp&headerType=wechat-video&seed=secret-seed&fm=$invalidMask"
        )
    }

    @Test
    fun rejectsUnknownMkcpHeader() {
        val base = "vless://123e4567-e89b-12d3-a456-426614174000@node.example:443?"
        assertRejected(base + "type=kcp&headerType=unknown")
    }

    @Test
    fun rejectsRealityOnTransportsNotSupportedByPinnedXray() {
        val base = "vless://123e4567-e89b-12d3-a456-426614174000@node.example:443?"
        val reality = "security=reality&sni=front.example&fp=chrome&pbk=public-key"
        assertRejected(base + "type=ws&" + reality)
        assertRejected(base + "type=httpupgrade&" + reality)
        assertRejected(base + "type=kcp&" + reality)
    }

    @Test
    fun convertsVlessMkcpAndPreservesPinnedXraySettings() {
        val config = JSONObject(NativeVlessConfigConverter.convert(
            "vless://123e4567-e89b-12d3-a456-426614174000@node.example:443?type=kcp&security=none&mtu=1350&tti=50&uplinkCapacity=12&downlinkCapacity=100&cwndMultiplier=2&maxSendingWindow=64"
        ))
        val stream = config.getJSONArray("outbounds").getJSONObject(0).getJSONObject("streamSettings")
        assertEquals("mkcp", stream.getString("network"))
        val kcp = stream.getJSONObject("kcpSettings")
        assertEquals(1350, kcp.getInt("mtu"))
        assertEquals(50, kcp.getInt("tti"))
        assertEquals(12, kcp.getInt("uplinkCapacity"))
        assertEquals(100, kcp.getInt("downlinkCapacity"))
        assertEquals(2, kcp.getInt("cwndMultiplier"))
        assertEquals(64, kcp.getInt("maxSendingWindow"))
    }

    @Test
    fun acceptsMkcpAliasAndRejectsInvalidOrMisplacedKcpOptions() {
        val base = "vless://123e4567-e89b-12d3-a456-426614174000@node.example:443?"
        val stream = JSONObject(NativeVlessConfigConverter.convert(base + "type=mkcp&mtu=1350"))
            .getJSONArray("outbounds").getJSONObject(0).getJSONObject("streamSettings")
        assertEquals("mkcp", stream.getString("network"))
        assertEquals(1350, stream.getJSONObject("kcpSettings").getInt("mtu"))

        assertRejected(base + "type=kcp&mtu=20")
        assertRejected(base + "type=kcp&tti=1001")
        assertRejected(base + "type=kcp&cwndMultiplier=0")
        assertRejected(base + "type=kcp&maxSendingWindow=0")
        assertRejected(base + "type=kcp&mtu=not-a-number")
            }

    @Test
    fun preservesMlkemEncryptionThroughNativeSessionAssembly() {
        val encryption = "mlkem768x25519plus.random.1rtt.AAECAwQFBgcICQoLDA0ODxAREhMUFRYXGBkaGxwdHh8"
        val raw = NativeVlessConfigConverter.convert(
            "vless://123e4567-e89b-12d3-a456-426614174000@node.example:443?encryption=$encryption"
        )
        val session = NativeXrayConfigAssembler().assemble(raw)
        val outbounds = JSONObject(session.json).getJSONArray("outbounds")
        val proxy = (0 until outbounds.length()).map { outbounds.getJSONObject(it) }
            .single { it.optString("tag") == "proxy" }
        assertEquals(encryption, proxy.getJSONObject("settings").getString("encryption"))
        assertFalse(proxy.getJSONObject("settings").has("vnext"))
    }

    @Test
    fun preservesMkcpTransportAndFinalMaskThroughNativeSessionAssembly() {
        val raw = NativeVlessConfigConverter.convert(
            "vless://123e4567-e89b-12d3-a456-426614174000@node.example:443?type=kcp&mtu=1350&tti=50&headerType=wechat-video&seed=secret-seed"
        )
        val session = NativeXrayConfigAssembler().assemble(raw)
        val outbounds = JSONObject(session.json).getJSONArray("outbounds")
        val proxy = (0 until outbounds.length()).map { outbounds.getJSONObject(it) }
            .single { it.optString("tag") == "proxy" }
        val stream = proxy.getJSONObject("streamSettings")
        assertEquals("mkcp", stream.getString("network"))
        assertEquals(1350, stream.getJSONObject("kcpSettings").getInt("mtu"))
        val mask = stream.getJSONObject("finalmask").getJSONArray("udp").getJSONObject(0)
        assertEquals("mkcp-legacy", mask.getString("type"))
        assertEquals("wechat", mask.getJSONObject("settings").getString("header"))
        assertEquals("secret-seed", mask.getJSONObject("settings").getString("value"))
    }

    private fun assertRejected(link: String) {
        try {
            NativeVlessConfigConverter.convert(link)
            throw AssertionError("Unsafe or unsupported config must be rejected")
        } catch (_: IllegalArgumentException) { }
    }

}
