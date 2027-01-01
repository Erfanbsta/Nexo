package com.nexo.nativeapp.migration

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class ConfigDraftTest {
    private val id = "123e4567-e89b-12d3-a456-426614174000"

    @Test
    fun everyProtocolSurvivesEditingRoundTrip() {
        val server = ConfigDraft(name = "My node", address = "a.example.com", port = "443")
        listOf(
            server.copy(secret = id).with("type", "ws").with("security", "tls").with("path", "/w"),
            server.copy(protocol = ConfigProtocol.VMESS, secret = id).with("type", "grpc").with("servicename", "s"),
            server.copy(protocol = ConfigProtocol.TROJAN, secret = "p@ss").with("security", "tls"),
            server.copy(protocol = ConfigProtocol.SHADOWSOCKS, secret = "secret").with("method", "aes-256-gcm"),
            server.copy(protocol = ConfigProtocol.HYSTERIA2, secret = "auth").with("sni", "a.example.com"),
            server.copy(protocol = ConfigProtocol.WIREGUARD, secret = "AAECAwQFBgcICQoLDA0ODxAREhMUFRYXGBkaGxwdHh8=")
                .with("publickey", "AAECAwQFBgcICQoLDA0ODxAREhMUFRYXGBkaGxwdHh8=")
                .with("address", "10.0.0.2/32")
                .with("allowedips", "0.0.0.0/0,::/0")
                .with("reserved", "1,2,3"),
            server.copy(protocol = ConfigProtocol.SOCKS, user = "u", secret = "p"),
            server.copy(protocol = ConfigProtocol.HTTP, secure = true),
        ).forEach { draft ->
            val link = draft.toLink()
            NativeProfilePayloadParser.parse(link)
            val read = ConfigDraft.fromLink(link)!!
            assertEquals(draft.protocol, read.protocol)
            assertEquals(draft.address, read.address)
            assertEquals(draft.secret, read.secret)
            draft.params.forEach { (key, value) -> assertEquals(value, read.param(key)) }
        }
    }

    @Test
    fun preservesHysteria2AdvancedBandwidthAndPortHopSettingsAcrossEditorRoundTrip() {
        val draft = ConfigDraft(
            protocol = ConfigProtocol.HYSTERIA2,
            name = "Hysteria node",
            address = "hy.example",
            port = "443",
            secret = "auth",
        ).with("mport", "20000-30000")
            .with("hop-interval", "15")
            .with("upmbps", "50")
            .with("downmbps", "120")
        val restored = ConfigDraft.fromLink(draft.toLink())!!
        assertEquals(ConfigProtocol.HYSTERIA2, restored.protocol)
        listOf("mport", "hop-interval", "upmbps", "downmbps").forEach { key ->
            assertEquals(draft.param(key), restored.param(key))
        }
    }

    @Test
    fun keepsMultiplexSettingsWhenSwitchingBetweenVlessAndVmessButDropsThemForTrojan() {
        val draft = ConfigDraft(
            protocol = ConfigProtocol.VLESS,
            name = "Mux",
            address = "node.example",
            secret = id,
        ).with("nexo-mux-enabled", "true")
            .with("nexo-mux-max-inner-conns", "4")
            .with("nexo-mux-xudp-max-inner-conns", "8")
            .with("nexo-mux-max-reuse-times", "0")
            .with("nexo-mux-xudp-max-reuse-times", "0")
            .with("nexo-mux-udp443", "reject")

        val vmess = draft.switchTo(ConfigProtocol.VMESS)
        assertEquals("true", vmess.param("nexo-mux-enabled"))
        assertEquals("8", vmess.param("nexo-mux-xudp-max-inner-conns"))
        val backToVless = vmess.switchTo(ConfigProtocol.VLESS)
        assertEquals("4", backToVless.param("nexo-mux-max-inner-conns"))
        assertEquals("", backToVless.switchTo(ConfigProtocol.TROJAN).param("nexo-mux-enabled"))
    }

    @Test
    fun keepsNexoMultiplexExtensionAcrossVlessAndVmessShareLinkRoundTrips() {
        for (protocol in listOf(ConfigProtocol.VLESS, ConfigProtocol.VMESS)) {
            val draft = ConfigDraft(
                protocol = protocol,
                name = "Mux profile",
                address = "node.example",
                port = "443",
                secret = id,
            ).with("nexo-mux-enabled", "true")
                .with("nexo-mux-max-inner-conns", "4")
                .with("nexo-mux-xudp-max-inner-conns", "8")
                .with("nexo-mux-max-reuse-times", "0")
                .with("nexo-mux-xudp-max-reuse-times", "0")
                .with("nexo-mux-udp443", "allow")
            val restored = ConfigDraft.fromLink(draft.toLink())!!
            assertEquals(protocol, restored.protocol)
            listOf(
                "nexo-mux-enabled",
                "nexo-mux-max-inner-conns",
                "nexo-mux-xudp-max-inner-conns",
                "nexo-mux-max-reuse-times",
                "nexo-mux-xudp-max-reuse-times",
                "nexo-mux-udp443",
            ).forEach { key -> assertEquals(draft.param(key), restored.param(key)) }
        }
    }

    @Test
    fun keepsOptionsTheFormDoesNotShowAndLeavesRawJsonAlone() {
        val draft = ConfigDraft.fromLink("vless://$id@a.example.com:443?security=tls&ech=abc#x")
        assertNotNull(draft)
        assertEquals("abc", ConfigDraft.fromLink(draft!!.copy(port = "8443").toLink())!!.param("ech"))
        assertNull(ConfigDraft.fromLink("""{"outbounds":[]}"""))
    }
}
