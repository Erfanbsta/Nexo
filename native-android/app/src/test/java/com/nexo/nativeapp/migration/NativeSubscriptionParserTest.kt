package com.nexo.nativeapp.migration

import java.util.Base64
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class NativeSubscriptionParserTest {
    private val first = "vless://123e4567-e89b-12d3-a456-426614174001@example.com:443#One"
    private val second = "vless://123e4567-e89b-12d3-a456-426614174002@example.net:8443#Two"

    @Test
    fun parsesPlainListAndSkipsComments() {
        val parsed = NativeSubscriptionParser.parse("# Example subscription\n$first\n\n$second")
        assertEquals(listOf(first, second), parsed.profiles.map { it.payload })
    }

    @Test
    fun parsesBase64WrappedSubscription() {
        val encoded = Base64.getEncoder().encodeToString("$first\n$second".toByteArray())
        assertEquals(2, NativeSubscriptionParser.parse(encoded).profiles.size)
    }

    @Test
    fun acceptsValidatedMultiProtocolEntries() {
        val trojan = "trojan://secret@example.com:443#Trojan"
        val parsed = NativeSubscriptionParser.parse("$first\n$trojan")
        assertEquals(listOf(first, trojan), parsed.profiles.map { it.payload })
    }

    @Test
    fun decodesBase64WrappedMultiProtocolSubscription() {
        val trojan = "trojan://secret@example.com:443#Trojan"
        val encoded = Base64.getEncoder().encodeToString("$first\n$trojan".toByteArray())
        assertEquals(2, NativeSubscriptionParser.parse(encoded).profiles.size)
    }

    @Test
    fun parsesHttpProxySubscriptionEntries() {
        val http = "http://user:pass@proxy.example:8080#HTTP"
        val parsed = NativeSubscriptionParser.parse("$first\n$http")
        assertEquals(listOf(first, http), parsed.profiles.map { it.payload })
        assertEquals("HTTP", parsed.profiles.last().displayName)
    }

    @Test
    fun parsesHttpsProxySubscriptionEntries() {
        val https = "https://user:pass@proxy.example:443#HTTPS"
        val parsed = NativeSubscriptionParser.parse("$first\n$https")
        assertEquals(listOf(first, https), parsed.profiles.map { it.payload })
    }

    @Test
    fun parsesPrettyPrintedRawXrayJsonAsOneSubscriptionProfile() {
        val json = """
            {
              "remarks": "JSON node",
              "outbounds": [
                {
                  "protocol": "vless",
                  "settings": {
                    "vnext": []
                  }
                }
              ]
            }
        """.trimIndent()
        val parsed = NativeSubscriptionParser.parse(json)
        assertEquals(1, parsed.profiles.size)
        assertEquals(json, parsed.profiles.single().payload)
        assertEquals("JSON node", parsed.profiles.single().displayName)
        assertTrue(parsed.profiles.single() is ParsedNativeProfilePayload.XrayJson)
    }

    @Test
    fun parsesBase64WrappedRawXrayJsonSubscription() {
        val json = """{"remarks":"Encoded JSON","outbounds":[{"protocol":"vless"}]}"""
        val encoded = Base64.getUrlEncoder().withoutPadding().encodeToString(json.toByteArray())
        val parsed = NativeSubscriptionParser.parse(encoded)
        assertEquals(1, parsed.profiles.size)
        assertEquals(json, parsed.profiles.single().payload)
        assertEquals("Encoded JSON", parsed.profiles.single().displayName)
    }

    @Test
    fun parsesBase64WrappedRawXrayJsonWithUtf8Bom() {
        val json = "\uFEFF" + """{"remarks":"BOM JSON","outbounds":[{"protocol":"vless"}]}"""
        val encoded = Base64.getUrlEncoder().withoutPadding().encodeToString(json.toByteArray())

        val parsed = NativeSubscriptionParser.parse(encoded)

        assertEquals(1, parsed.profiles.size)
        assertEquals(json.removePrefix("\uFEFF"), parsed.profiles.single().payload)
        assertEquals("BOM JSON", parsed.profiles.single().displayName)
    }

    @Test
    fun rejectsBase64SubscriptionWithMalformedUtf8() {
        val encoded = Base64.getEncoder().encodeToString(byteArrayOf(0xC3.toByte(), 0x28))
        val failure = assertThrows(IllegalArgumentException::class.java) {
            NativeSubscriptionParser.parse(encoded)
        }
        assertEquals("Base64 subscription content is not valid UTF-8.", failure.message)
    }

    @Test
    fun skipsDuplicateLinksAndKeepsOneValidEntry() {
        val parsed = NativeSubscriptionParser.parse("$first\n$first")
        assertEquals(1, parsed.profiles.size)
        assertEquals(1, parsed.skippedCount)
    }

    @Test
    fun parsesHysteria2AndKeepsOtherSupportedProfiles() {
        val trojan = "trojan://secret@example.org:443#Trojan"
        val hysteria = "hysteria2://secret@example.net:443/?sni=example.net#Hysteria"
        val parsed = NativeSubscriptionParser.parse("$hysteria\n$first\n$trojan")
        assertEquals(listOf(hysteria, first, trojan), parsed.profiles.map { it.payload })
        assertEquals(0, parsed.skippedCount)
    }

    @Test
    fun skipsHysteriaFromBase64SubscriptionAndKeepsOtherProfiles() {
        val trojan = "trojan://secret@example.org:443#Trojan"
        val hysteria = "hysteria://secret@example.net:443/?sni=example.net#Hysteria"
        val encoded = Base64.getUrlEncoder().withoutPadding()
            .encodeToString("$hysteria\r\n$first\r\n$trojan".toByteArray())
        val parsed = NativeSubscriptionParser.parse(encoded)
        assertEquals(listOf(first, trojan), parsed.profiles.map { it.payload })
        assertEquals(1, parsed.skippedCount)
    }

    @Test
    fun acceptsSocks5EntriesThatTheProfileParserSupports() {
        val socks5 = "socks5://user:pass@proxy.example:1080#SOCKS5"
        val parsed = NativeSubscriptionParser.parse("$first\n$socks5")
        assertEquals(listOf(first, socks5), parsed.profiles.map { it.payload })
    }

    @Test
    fun parsesMasqueLinksInPlainSubscriptions() {
        val masque = "masque://masque.example:443?type=masque&security=tls&alpn=h3&sni=masque.example&path=%2Fconnect#MASQUE"
        val parsed = NativeSubscriptionParser.parse("$first\n$masque")

        assertEquals(listOf(first, masque), parsed.profiles.map { it.payload })
        assertEquals("MASQUE", parsed.profiles.last().displayName)
        assertEquals(0, parsed.skippedCount)
    }

    @Test
    fun parsesMasqueLinksInBase64Subscriptions() {
        val masque = "masque://masque.example:443?type=masque&security=tls&alpn=h3&sni=masque.example&path=%2Fconnect#MASQUE"
        val encoded = Base64.getUrlEncoder().withoutPadding()
            .encodeToString("$first\n$masque".toByteArray())

        val parsed = NativeSubscriptionParser.parse(encoded)

        assertEquals(listOf(first, masque), parsed.profiles.map { it.payload })
        assertEquals(0, parsed.skippedCount)
    }

    @Test
    fun skipsUnsupportedEntriesAndKeepsValidProfiles() {
        val parsed = NativeSubscriptionParser.parse("$first\nunsupported-protocol://entry")
        assertEquals(listOf(first), parsed.profiles.map { it.payload })
        assertEquals(1, parsed.skippedCount)
    }

    @Test
    fun skipsMalformedEntriesAndReportsTheirCount() {
        val parsed = NativeSubscriptionParser.parse("$first\nnot-a-profile\n$second")
        assertEquals(listOf(first, second), parsed.profiles.map { it.payload })
        assertEquals(1, parsed.skippedCount)
    }
    @Test
    fun rejectsContentWhoseUtf8BytesExceedLimitEvenWhenCharacterCountDoesNot() {
        val multibyteContent = "😀".repeat(300_000)
        assertTrue(multibyteContent.length < 1024 * 1024)
        assertThrows(IllegalArgumentException::class.java) {
            NativeSubscriptionParser.parse(multibyteContent)
        }
    }

    @Test
    fun rejectsEmptyAndOversizedContent() {
        assertThrows(IllegalArgumentException::class.java) { NativeSubscriptionParser.parse("  ") }
        assertThrows(IllegalArgumentException::class.java) {
            NativeSubscriptionParser.parse("x".repeat(1024 * 1024 + 1))
        }
    }

    @Test
    fun acceptsXrayJsonOutboundsForHysteriaAndMasque() {
        listOf("hysteria", "masque", "wireguard").forEach { protocol ->
            val json = """{"remarks":"$protocol config","outbounds":[{"protocol":"$protocol","settings":{}}]}"""
            val parsed = NativeProfilePayloadParser.parse(json)
            assertTrue(parsed is ParsedNativeProfilePayload.XrayJson)
            assertEquals(protocol, org.json.JSONObject(json)
                .getJSONArray("outbounds").getJSONObject(0).getString("protocol"))
        }
    }

    @Test
    fun rejectsNonXrayProtocolNamesInRawJson() {
        val json = """{"outbounds":[{"protocol":"hysteria2","settings":{}}]}"""
        val failure = assertThrows(IllegalArgumentException::class.java) {
            NativeProfilePayloadParser.parse(json)
        }
        assertTrue(failure.message!!.contains("Unsupported Xray outbound protocol"))
    }
}
