package com.nexo.nativeapp.nativeengine

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.util.Base64

/**
 * Exercises the exact packaged libXray testXray API against converter-generated
 * golden profiles. These tests require an Android device/emulator and are not
 * substitutes for live traffic or physical-device acceptance.
 */
@RunWith(AndroidJUnit4::class)
class NativeXrayPinnedConfigGoldenTest {
    private val api by lazy { NativeLibXrayApi() }

    @Test
    fun packagedRuntimeMatchesThePinnedEngineVersion() {
        assertEquals(NativeLibXrayApi.EXPECTED_XRAY_VERSION, api.xrayVersion())
    }

    @Test
    fun acceptsVlessTcpTlsGoldenProfile() {
        assertPinnedConfigAccepted(
            NativeVlessConfigConverter.convert(
                "vless://123e4567-e89b-12d3-a456-426614174000@node.example:443?type=tcp&security=tls&sni=front.example&fp=chrome&alpn=h2"
            )
        )
    }

    @Test
    fun acceptsVlessLegacyInsecureFlagWithPinnedTlsVerification() {
        val config = JSONObject(NativeVlessConfigConverter.convert(
            "vless://123e4567-e89b-12d3-a456-426614174000@node.example:443?type=tcp&security=tls&allowInsecure=1"
        ))
        val tls = config.getJSONArray("outbounds").getJSONObject(0)
            .getJSONObject("streamSettings").getJSONObject("tlsSettings")
        assertFalse(tls.has("allowInsecure"))
        assertPinnedConfigAccepted(config.toString())
    }

    @Test
    fun acceptsVlessMkcpGoldenProfile() {
        assertPinnedConfigAccepted(
            NativeVlessConfigConverter.convert(
                "vless://123e4567-e89b-12d3-a456-426614174000@node.example:443?type=kcp&headerType=none&mtu=1350&tti=50&uplinkCapacity=5&downlinkCapacity=20"
            )
        )
    }

    @Test
    fun acceptsVlessMlKemEncryptionGoldenProfile() {
        val publicKey = Base64.getUrlEncoder().withoutPadding().encodeToString(ByteArray(32) { (it + 1).toByte() })
        val encryption = "mlkem768x25519plus.native.1rtt.$publicKey"
        assertPinnedConfigAccepted(
            NativeVlessConfigConverter.convert(
                "vless://123e4567-e89b-12d3-a456-426614174000@node.example:443?type=tcp&encryption=$encryption"
            )
        )
    }

    @Test
    fun acceptsVmessTcpGoldenProfile() {
        val profile = """{"v":"2","ps":"golden","add":"node.example","port":"443","id":"123e4567-e89b-12d3-a456-426614174000","aid":"0","scy":"auto","net":"tcp","type":"none","tls":""}"""
        val link = "vmess://" + Base64.getUrlEncoder().withoutPadding()
            .encodeToString(profile.toByteArray(Charsets.UTF_8))
        assertPinnedConfigAccepted(NativeVmessConfigConverter.convert(link))
    }

    @Test
    fun acceptsVmessGrpcGunAndLegacyInsecureFlagWithPinnedTlsVerification() {
        val profile = """{"v":"2","ps":"grpc-gun","add":"node.example","port":"443","id":"123e4567-e89b-12d3-a456-426614174000","aid":"0","scy":"auto","net":"grpc","path":"grpc-edge","mode":"gun","tls":"tls","allowInsecure":"1"}"""
        val config = JSONObject(NativeVmessConfigConverter.convert(
            "vmess://" + Base64.getUrlEncoder().withoutPadding().encodeToString(profile.toByteArray(Charsets.UTF_8))
        ))
        val stream = config.getJSONArray("outbounds").getJSONObject(0).getJSONObject("streamSettings")
        assertFalse(stream.getJSONObject("grpcSettings").getBoolean("multiMode"))
        assertFalse(stream.getJSONObject("tlsSettings").has("allowInsecure"))
        assertPinnedConfigAccepted(config.toString())
    }

    @Test
    fun acceptsVmessMkcpGoldenProfile() {
        val profile = """{"v":"2","ps":"golden-kcp","add":"node.example","port":"443","id":"123e4567-e89b-12d3-a456-426614174000","aid":"0","scy":"auto","net":"kcp","type":"none","mtu":"1350","tti":"50"}"""
        val link = "vmess://" + Base64.getUrlEncoder().withoutPadding()
            .encodeToString(profile.toByteArray(Charsets.UTF_8))
        assertPinnedConfigAccepted(NativeVmessConfigConverter.convert(link))
    }

    @Test
    fun packagedRuntimeAcceptsVlessMultiplexAndXudpPolicies() {
        for (udp443Policy in listOf("reject", "allow", "skip")) {
            val config = JSONObject(
                NativeVlessConfigConverter.convert(
                    "vless://123e4567-e89b-12d3-a456-426614174000@node.example:443?type=tcp&security=tls&sni=front.example"
                )
            )
            config.getJSONArray("outbounds").getJSONObject(0)
                .getJSONObject("settings")
                .put(
                    "multiplex",
                    JSONObject()
                        .put("maxInnerConns", 8)
                        .put("xudpMaxInnerConns", 16)
                        .put("maxReuseTimes", 32)
                        .put("xudpMaxReuseTimes", 64)
                        .put("xudpProxyUDP443", udp443Policy),
                )
            assertPinnedConfigAccepted(config.toString())
        }
    }

    @Test
    fun packagedRuntimeAcceptsVmessMultiplexAndXudpSettings() {
        val profile = """{"v":"2","ps":"golden-mux","add":"node.example","port":"443","id":"123e4567-e89b-12d3-a456-426614174000","aid":"0","scy":"auto","net":"tcp","type":"none","tls":""}"""
        val link = "vmess://" + Base64.getUrlEncoder().withoutPadding()
            .encodeToString(profile.toByteArray(Charsets.UTF_8))
        val config = JSONObject(NativeVmessConfigConverter.convert(link))
        config.getJSONArray("outbounds").getJSONObject(0)
            .getJSONObject("settings")
            .put(
                "multiplex",
                JSONObject()
                    .put("maxInnerConns", 4)
                    .put("xudpMaxInnerConns", 12)
                    .put("maxReuseTimes", 24)
                    .put("xudpMaxReuseTimes", 48)
                    .put("xudpProxyUDP443", "reject"),
            )
        assertPinnedConfigAccepted(config.toString())
    }

    @Test
    fun packagedRuntimeAcceptsMultiplexDisabledDefaults() {
        val config = JSONObject(
            NativeVlessConfigConverter.convert(
                "vless://123e4567-e89b-12d3-a456-426614174000@node.example:443?type=tcp&security=tls&sni=front.example"
            )
        )
        config.getJSONArray("outbounds").getJSONObject(0)
            .getJSONObject("settings")
            .put("multiplex", JSONObject().put("maxInnerConns", 0).put("xudpMaxInnerConns", 0))
        assertPinnedConfigAccepted(config.toString())
    }

    @Test
    fun acceptsTrojanTlsGoldenProfile() {
        assertPinnedConfigAccepted(
            NativeTrojanConfigConverter.convert(
                "trojan://test-password@node.example:443?security=tls&sni=front.example"
            )
        )
    }

    @Test
    fun acceptsTrojanLegacyInsecureFlagWithPinnedTlsVerification() {
        val config = JSONObject(NativeTrojanConfigConverter.convert(
            "trojan://test-password@node.example:443?allowInsecure=1"
        ))
        val tls = config.getJSONArray("outbounds").getJSONObject(0)
            .getJSONObject("streamSettings").getJSONObject("tlsSettings")
        assertFalse(tls.has("allowInsecure"))
        assertPinnedConfigAccepted(config.toString())
    }

    @Test
    fun acceptsShadowsocksAeadGoldenProfile() {
        val credentials = Base64.getUrlEncoder().withoutPadding()
            .encodeToString("aes-128-gcm:test-password".toByteArray(Charsets.UTF_8))
        assertPinnedConfigAccepted(
            NativeShadowsocksConfigConverter.convert("ss://$credentials@node.example:8388")
        )
    }

    @Test
    fun acceptsShadowsocksXChaChaGoldenProfile() {
        val credentials = Base64.getUrlEncoder().withoutPadding()
            .encodeToString("xchacha20-poly1305:test-password".toByteArray(Charsets.UTF_8))
        assertPinnedConfigAccepted(
            NativeShadowsocksConfigConverter.convert("ss://$credentials@node.example:8388")
        )
    }

    @Test
    fun acceptsShadowsocks2022Aes128GoldenProfile() {
        val psk = Base64.getEncoder().encodeToString(ByteArray(16) { (it + 1).toByte() })
        val credentials = Base64.getUrlEncoder().withoutPadding()
            .encodeToString("2022-blake3-aes-128-gcm:$psk".toByteArray(Charsets.UTF_8))
        assertPinnedConfigAccepted(
            NativeShadowsocksConfigConverter.convert("ss://$credentials@node.example:8388")
        )
    }

    @Test
    fun acceptsSocks5GoldenProfile() {
        assertPinnedConfigAccepted(
            NativeSocksConfigConverter.convert("socks5://user:password@node.example:1080")
        )
    }

    @Test
    fun acceptsHttpGoldenProfile() {
        assertPinnedConfigAccepted(
            NativeHttpConfigConverter.convert("http://user:password@node.example:8080")
        )
    }

    @Test
    fun acceptsHttpsGoldenProfile() {
        assertPinnedConfigAccepted(
            NativeHttpConfigConverter.convert("https://user:password@node.example:443")
        )
    }

    @Test
    fun acceptsHysteria2GoldenProfile() {
        assertPinnedConfigAccepted(
            NativeHysteria2ConfigConverter.convert(
                "hysteria2://test-password@node.example:443?sni=front.example"
            )
        )
    }

    @Test
    fun acceptsHysteria2LegacyInsecureFlagWithPinnedTlsVerification() {
        val config = JSONObject(NativeHysteria2ConfigConverter.convert(
            "hysteria2://test-password@node.example:443?sni=front.example&insecure=1"
        ))
        val tls = config.getJSONArray("outbounds").getJSONObject(0)
            .getJSONObject("streamSettings").getJSONObject("tlsSettings")
        assertFalse(tls.has("allowInsecure"))
        assertPinnedConfigAccepted(config.toString())
    }

    @Test
    fun acceptsHysteria2PortHoppingAndBandwidthGoldenProfile() {
        assertPinnedConfigAccepted(
            NativeHysteria2ConfigConverter.convert(
                "hysteria2://test-password@node.example:443?sni=front.example&mport=20000-20010&hop-interval=30&upmbps=100&downmbps=100"
            )
        )
    }

    @Test
    fun acceptsMasqueH3GoldenProfile() {
        assertPinnedConfigAccepted(
            NativeMasqueConfigConverter.convert(
                "masque://masque.example:443?type=masque&security=tls&alpn=h3&sni=masque.example"
            )
        )
    }

    @Test
    fun acceptsMasqueH2GoldenProfile() {
        assertPinnedConfigAccepted(
            NativeMasqueConfigConverter.convert(
                "masque://masque.example:443?type=masque&security=tls&alpn=h2&sni=masque.example&fp=chrome"
            )
        )
    }

    @Test
    fun acceptsMasqueWarpGoldenProfileWithSyntheticX25519Keys() {
        // Synthetic test-only PKCS#8 private and PKIX public keys; never real account credentials.
        val privateKey = Base64.getEncoder().encodeToString(ByteArray(32) { (it + 1).toByte() })
        val publicKey = Base64.getEncoder().encodeToString(ByteArray(32) { (it + 33).toByte() })
        fun encode(value: String) = value.replace("+", "%2B").replace("/", "%2F").replace("=", "%3D")
        val link = "masque://${encode(privateKey)}@masque.example:443?type=masque&alpn=h3" +
            "&publickey=${encode(publicKey)}&address=172.16.0.2%2F32&dns=1.1.1.1"
        assertPinnedConfigAccepted(NativeMasqueConfigConverter.convert(link))
    }

    @Test
    fun acceptsStandaloneCustomOutboundGoldenProfile() {
        val outbound = """{"tag":"custom-vless","protocol":"vless","settings":{"vnext":[{"address":"node.example","port":443,"users":[{"id":"123e4567-e89b-12d3-a456-426614174000","encryption":"none"}]}]},"streamSettings":{"network":"raw","security":"tls","tlsSettings":{"serverName":"front.example"}}}"""
        assertPinnedConfigAccepted(NativeCustomOutboundConfigConverter.convert(outbound))
    }

    @Test
    fun acceptsWireGuardRemoteDnsGoldenProfile() {
        val key = Base64.getEncoder().encodeToString(ByteArray(32) { (it + 1).toByte() })
        val link = "wireguard://$key@wg.example.com:51820?publickey=$key&address=10.0.0.2%2F32&dns=1.1.1.1,8.8.8.8"
        assertPinnedConfigAccepted(NativeWireGuardConfigConverter.convert(link))
    }

    private fun assertPinnedConfigAccepted(rawProfile: String) {
        val session = NativeXrayConfigAssembler().assemble(rawProfile)
        val testJson = session.xrayTestJson()
        assertTrue("Nexo compatibility policy rejected a golden profile.", NativeXrayConfigCompatibilityValidator.isSupported(testJson))
        api.testXray(testJson)
    }
}
