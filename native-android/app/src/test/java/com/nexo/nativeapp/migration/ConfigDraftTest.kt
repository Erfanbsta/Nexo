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
    fun keepsOptionsTheFormDoesNotShowAndLeavesRawJsonAlone() {
        val draft = ConfigDraft.fromLink("vless://$id@a.example.com:443?security=tls&ech=abc#x")
        assertNotNull(draft)
        assertEquals("abc", ConfigDraft.fromLink(draft!!.copy(port = "8443").toLink())!!.param("ech"))
        assertNull(ConfigDraft.fromLink("""{"outbounds":[]}"""))
    }
}
