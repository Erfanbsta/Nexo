package com.nexo.nativeapp.migration

import android.content.Intent
import android.net.Uri
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test

class NativeProfileShareIntentParserTest {
    @Test
    fun extractsVlessTextFromShareIntent() {
        val link = "vless://id@example.com:443?security=tls#Shared"
        val intent = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, link)
        assertEquals(link, NativeProfileShareIntentParser.extract(intent))
    }

    @Test
    fun extractsVlessDeepLinkFromViewIntent() {
        val link = "vless://id@example.com:443?security=tls"
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(link))
        assertEquals(link, NativeProfileShareIntentParser.extract(intent))
    }

    @Test
    fun ignoresUnsupportedActionsAndMimeTypes() {
        assertNull(NativeProfileShareIntentParser.extract(Intent(Intent.ACTION_MAIN)))
        assertNull(NativeProfileShareIntentParser.extract(Intent(Intent.ACTION_SEND).setType("image/png")))
    }

    @Test
    fun rejectsNonVlessAndOversizedPayloads() {
        val unsupported = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, "https://example.com")
        assertThrows(IllegalArgumentException::class.java) { NativeProfileShareIntentParser.extract(unsupported) }
        val oversized = Intent(Intent.ACTION_SEND).setType("text/plain")
            .putExtra(Intent.EXTRA_TEXT, "vless://" + "x".repeat(NativeProfileShareIntentParser.MAX_SHARED_TEXT_LENGTH))
        assertThrows(IllegalArgumentException::class.java) { NativeProfileShareIntentParser.extract(oversized) }
    }
}
