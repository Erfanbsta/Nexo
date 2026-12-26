package com.nexo.nativeapp.nativeengine

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test

class NativeShadowsocksConfigConverterTest {
    @Test
    fun convertsSip002AeadShareLink() {
        val encoded = java.util.Base64.getUrlEncoder().withoutPadding()
            .encodeToString("aes-128-gcm:secret+pass".toByteArray())
        val config = JSONObject(NativeShadowsocksConfigConverter.convert("ss://$encoded@server.example:8388"))
        val outbound = config.getJSONArray("outbounds").getJSONObject(0)
        assertEquals("shadowsocks", outbound.getString("protocol"))
        val server = outbound.getJSONObject("settings").getJSONArray("servers").getJSONObject(0)
        assertEquals("aes-128-gcm", server.getString("method"))
        assertEquals("secret+pass", server.getString("password"))
        assertEquals(8388, server.getInt("port"))
    }

    @Test
    fun convertsLegacyWholePayloadBase64ShareLink() {
        val encoded = java.util.Base64.getUrlEncoder().withoutPadding()
            .encodeToString("aes-256-gcm:legacy-pass@legacy.example:8388".toByteArray())
        val config = JSONObject(NativeShadowsocksConfigConverter.convert("ss://$encoded"))
        val server = config.getJSONArray("outbounds").getJSONObject(0)
            .getJSONObject("settings").getJSONArray("servers").getJSONObject(0)
        assertEquals("legacy.example", server.getString("address"))
        assertEquals(8388, server.getInt("port"))
        assertEquals("aes-256-gcm", server.getString("method"))
        assertEquals("legacy-pass", server.getString("password"))
    }

    @Test
    fun rejectsUnsupportedCipherAndPlugin() {
        assertRejected("ss://" + java.util.Base64.getUrlEncoder().withoutPadding().encodeToString("rc4-md5:secret".toByteArray()) + "@server.example:8388")
        val encoded = java.util.Base64.getUrlEncoder().withoutPadding().encodeToString("aes-128-gcm:secret".toByteArray())
        assertRejected("ss://$encoded@server.example:8388/?plugin=unsupported")
    }

    @Test
    fun rejectsMalformedUtf8Credentials() {
        val invalidUtf8 = java.util.Base64.getUrlEncoder().withoutPadding()
            .encodeToString(byteArrayOf(0x61, 0x65, 0x73, 0x2d, 0x31, 0x32, 0x38, 0x2d, 0x67, 0x63, 0x6d, 0x3a, 0x63, 0x3a, 0x28, 0x80.toByte()))
        assertRejected("ss://$invalidUtf8@server.example:8388")
    }

    private fun assertRejected(link: String) {
        try {
            NativeShadowsocksConfigConverter.convert(link)
            throw AssertionError("Unsupported Shadowsocks profile must be rejected")
        } catch (_: IllegalArgumentException) { }
    }
}
