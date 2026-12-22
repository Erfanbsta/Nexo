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
    fun rejectsUnsupportedCipherAndPlugin() {
        assertRejected("ss://" + java.util.Base64.getUrlEncoder().withoutPadding().encodeToString("rc4-md5:secret".toByteArray()) + "@server.example:8388")
        val encoded = java.util.Base64.getUrlEncoder().withoutPadding().encodeToString("aes-128-gcm:secret".toByteArray())
        assertRejected("ss://$encoded@server.example:8388/?plugin=unsupported")
    }

    private fun assertRejected(link: String) {
        try {
            NativeShadowsocksConfigConverter.convert(link)
            throw AssertionError("Unsupported Shadowsocks profile must be rejected")
        } catch (_: IllegalArgumentException) { }
    }
}
