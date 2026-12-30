package com.nexo.nativeapp.migration

import java.util.Base64
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

/** Link shapes that real subscriptions publish and that must keep importing. */
class NativeShareLinkCompatibilityTest {
    private val id = "123e4567-e89b-12d3-a456-426614174000"

    private fun encoded(text: String) = Base64.getEncoder().encodeToString(text.toByteArray())

    @Test
    fun importsLinksWithLooseButCommonFields() {
        listOf(
            "vless://$id@a.example.com:443?security=tls#My node | 1",
            "vless://$id@my_node.example.com:443?security=tls",
            "vless://$id@a.example.com:443?type=grpc&security=tls&serviceName=s&mode=gun",
            "vless://$id@a.example.com:443?type=tcp&security=tls&path=%2F&host=a.example.com&packetEncoding=xudp",
            "vmess://" + encoded("""{"add":"a.example.com","port":443,"id":"$id","net":"ws","tls":"tls","scy":""}"""),
            "vmess://" + encoded("""{"add":"a.example.com","port":"443","id":"$id","net":"tcp","type":"none","host":"a.example.com","path":"/"}"""),
            "vmess://" + encoded("""{"add":"a.example.com","port":"443","id":"$id","net":"grpc","type":"gun","path":"s","tls":"tls"}"""),
            "trojan://pw@a.example.com:443?type=ws&security=tls#US 01",
            "ss://" + encoded("aes-256-gcm:secret") + "@a.example.com:443?type=ws&security=tls&path=%2Fw",
            "socks://" + encoded("user:pass") + "@a.example.com:1080",
        ).forEach { NativeProfilePayloadParser.parse(it) }
    }

    @Test
    fun readsJsonArrayOfShareLinkStringsAsMultipleProfiles() {
        val content = """["vless://$id@one.example.com:443#one","trojan://secret@two.example.com:443#two"]"""

        val parsed = NativeSubscriptionParser.parse(content)

        assertEquals(2, parsed.profiles.size)
        assertEquals(listOf("one", "two"), parsed.profiles.map { it.displayName })
    }

    @Test
    fun neverSwitchesCertificateVerificationOff() {
        val config = com.nexo.nativeapp.nativeengine.NativeVlessConfigConverter.convert(
            "vless://$id@a.example.com:443?security=tls&allowInsecure=1",
        )
        assertFalse(config.contains("allowInsecure"))
    }

    @Test
    fun readsEveryEntryOfAJsonArraySubscription() {
        val node = """{"remarks":"%s","outbounds":[{"protocol":"vless","settings":{"address":"a.example.com","port":443}}]}"""
        val parsed = NativeSubscriptionParser.parse("[${node.format("one")},${node.format("two")}]")

        assertEquals(listOf("one", "two"), parsed.profiles.map { it.displayName })
    }
}
