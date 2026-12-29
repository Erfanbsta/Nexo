package com.nexo.nativeapp.nativeengine

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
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
            ),
            24_501,
        )
    }

    @Test
    fun acceptsVmessTcpGoldenProfile() {
        val profile = """{"v":"2","ps":"golden","add":"node.example","port":"443","id":"123e4567-e89b-12d3-a456-426614174000","aid":"0","scy":"auto","net":"tcp","type":"none","tls":""}"""
        val link = "vmess://" + Base64.getUrlEncoder().withoutPadding()
            .encodeToString(profile.toByteArray(Charsets.UTF_8))
        assertPinnedConfigAccepted(NativeVmessConfigConverter.convert(link), 24_502)
    }

    @Test
    fun acceptsVmessMkcpGoldenProfile() {
        val profile = """{"v":"2","ps":"golden-kcp","add":"node.example","port":"443","id":"123e4567-e89b-12d3-a456-426614174000","aid":"0","scy":"auto","net":"kcp","type":"none","mtu":"1350","tti":"50"}"""
        val link = "vmess://" + Base64.getUrlEncoder().withoutPadding()
            .encodeToString(profile.toByteArray(Charsets.UTF_8))
        assertPinnedConfigAccepted(NativeVmessConfigConverter.convert(link), 24_503)
    }

    @Test
    fun acceptsTrojanTlsGoldenProfile() {
        assertPinnedConfigAccepted(
            NativeTrojanConfigConverter.convert(
                "trojan://test-password@node.example:443?security=tls&sni=front.example"
            ),
            24_504,
        )
    }

    @Test
    fun acceptsShadowsocksAeadGoldenProfile() {
        val credentials = Base64.getUrlEncoder().withoutPadding()
            .encodeToString("aes-128-gcm:test-password".toByteArray(Charsets.UTF_8))
        assertPinnedConfigAccepted(
            NativeShadowsocksConfigConverter.convert("ss://$credentials@node.example:8388"),
            24_505,
        )
    }

    @Test
    fun acceptsSocks5GoldenProfile() {
        assertPinnedConfigAccepted(
            NativeSocksConfigConverter.convert("socks5://user:password@node.example:1080"),
            24_506,
        )
    }

    @Test
    fun acceptsHttpGoldenProfile() {
        assertPinnedConfigAccepted(
            NativeHttpConfigConverter.convert("http://user:password@node.example:8080"),
            24_507,
        )
    }

    @Test
    fun acceptsHttpsGoldenProfile() {
        assertPinnedConfigAccepted(
            NativeHttpConfigConverter.convert("https://user:password@node.example:443"),
            24_508,
        )
    }

    @Test
    fun acceptsHysteria2GoldenProfile() {
        assertPinnedConfigAccepted(
            NativeHysteria2ConfigConverter.convert(
                "hysteria2://test-password@node.example:443?sni=front.example"
            ),
            24_509,
        )
    }

    @Test
    fun acceptsHysteria2PortHoppingAndBandwidthGoldenProfile() {
        assertPinnedConfigAccepted(
            NativeHysteria2ConfigConverter.convert(
                "hysteria2://test-password@node.example:443?sni=front.example&mport=20000-20010&hop-interval=30&upmbps=100&downmbps=100"
            ),
            24_510,
        )
    }

    private fun assertPinnedConfigAccepted(rawProfile: String, localPort: Int) {
        val session = NativeXrayConfigAssembler(portAllocator = { localPort }).assemble(rawProfile)
        val testJson = session.xrayTestJson()
        assertTrue("Nexo compatibility policy rejected a golden profile.", NativeXrayConfigCompatibilityValidator.isSupported(testJson))
        api.testXray(testJson)
    }
}
