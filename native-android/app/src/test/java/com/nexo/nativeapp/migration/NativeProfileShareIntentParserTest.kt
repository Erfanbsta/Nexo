package com.nexo.nativeapp.migration

import android.content.Intent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test

class NativeProfileShareIntentParserTest {
    @Test
    fun extractsVlessTextFromShareIntent() {
        val link = "vless://id@example.com:443?security=tls#Shared"
        assertEquals(link, NativeProfileShareIntentParser.parse(Intent.ACTION_SEND, "text/plain", link, null))
    }

    @Test
    fun acceptsAllCurrentlySupportedNativeShareLinkSchemes() {
        listOf("vmess://encoded", "trojan://pw@host:443", "ss://encoded@host:443", "socks://host:1080", "socks5://host:1080", "http://proxy.example:8080", "hysteria2://pw@host:443", "hy2://pw@host:443", "wireguard://key@host:51820", "wg://key@host:51820", "masque://host:443?type=masque&alpn=h3")
            .forEach { link ->
                assertEquals(link, NativeProfileShareIntentParser.parse(Intent.ACTION_SEND, "text/plain", link, null))
            }
    }

    @Test
    fun extractsVlessDeepLinkFromViewIntent() {
        val link = "vless://id@example.com:443?security=tls"
        assertEquals(link, NativeProfileShareIntentParser.parse(Intent.ACTION_VIEW, null, null, link))
    }

    @Test
    fun ignoresUnsupportedActionsAndMimeTypes() {
        assertNull(NativeProfileShareIntentParser.parse(Intent.ACTION_MAIN, null, null, null))
        assertNull(NativeProfileShareIntentParser.parse(Intent.ACTION_SEND, "image/png", "vless://id@host:443", null))
    }

    @Test
    fun rejectsUnsupportedSchemesAndOversizedPayloads() {
        assertThrows(IllegalArgumentException::class.java) {
            NativeProfileShareIntentParser.parse(Intent.ACTION_SEND, "text/plain", "https://example.com", null)
        }
        assertThrows(IllegalArgumentException::class.java) {
            NativeProfileShareIntentParser.parse(Intent.ACTION_SEND, "text/plain",
                "vless://" + "x".repeat(NativeProfileShareIntentParser.MAX_SHARED_TEXT_LENGTH), null)
        }
    }
}
