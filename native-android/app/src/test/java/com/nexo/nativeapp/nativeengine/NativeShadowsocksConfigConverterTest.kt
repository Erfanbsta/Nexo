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


    @Test
    fun supportsXchacha20Poly1305AndPinnedShadowsocks2022Methods() {
        val xchacha = java.util.Base64.getUrlEncoder().withoutPadding()
            .encodeToString("xchacha20-poly1305:legacy-secret".toByteArray())
        val xchachaServer = JSONObject(NativeShadowsocksConfigConverter.convert(
            "ss://$xchacha@server.example:8388"
        )).getJSONArray("outbounds").getJSONObject(0)
            .getJSONObject("settings").getJSONArray("servers").getJSONObject(0)
        assertEquals("xchacha20-poly1305", xchachaServer.getString("method"))

        val aes128Key = java.util.Base64.getEncoder().encodeToString(ByteArray(16) { it.toByte() })
        val aes128 = java.util.Base64.getUrlEncoder().withoutPadding()
            .encodeToString("2022-blake3-aes-128-gcm:$aes128Key".toByteArray())
        val aes128Server = JSONObject(NativeShadowsocksConfigConverter.convert(
            "ss://$aes128@server.example:8388"
        )).getJSONArray("outbounds").getJSONObject(0)
            .getJSONObject("settings").getJSONArray("servers").getJSONObject(0)
        assertEquals("2022-blake3-aes-128-gcm", aes128Server.getString("method"))
        assertEquals(aes128Key, aes128Server.getString("password"))

        val aes256Key = java.util.Base64.getEncoder().encodeToString(ByteArray(32) { (it + 2).toByte() })
        val aes256 = java.util.Base64.getUrlEncoder().withoutPadding()
            .encodeToString("2022-blake3-aes-256-gcm:$aes256Key".toByteArray())
        val aes256Server = JSONObject(NativeShadowsocksConfigConverter.convert(
            "ss://$aes256@server.example:8388"
        )).getJSONArray("outbounds").getJSONObject(0)
            .getJSONObject("settings").getJSONArray("servers").getJSONObject(0)
        assertEquals("2022-blake3-aes-256-gcm", aes256Server.getString("method"))

        val chachaKey = java.util.Base64.getEncoder().encodeToString(ByteArray(32) { (it + 1).toByte() })
        val chacha = java.util.Base64.getUrlEncoder().withoutPadding()
            .encodeToString("2022-blake3-chacha20-poly1305:$chachaKey".toByteArray())
        val chachaServer = JSONObject(NativeShadowsocksConfigConverter.convert(
            "ss://$chacha@server.example:8388"
        )).getJSONArray("outbounds").getJSONObject(0)
            .getJSONObject("settings").getJSONArray("servers").getJSONObject(0)
        assertEquals("2022-blake3-chacha20-poly1305", chachaServer.getString("method"))
    }

    @Test
    fun validatesShadowsocks2022KeyLengthsAndMultiKeyRules() {
        val unpaddedKey = java.util.Base64.getEncoder().withoutPadding().encodeToString(ByteArray(16) { 4 })
        val unpadded = java.util.Base64.getUrlEncoder().withoutPadding()
            .encodeToString("2022-blake3-aes-128-gcm:$unpaddedKey".toByteArray())
        assertRejected("ss://$unpadded@server.example:8388")

        val shortKey = java.util.Base64.getEncoder().encodeToString(ByteArray(8))
        val aes128Bad = java.util.Base64.getUrlEncoder().withoutPadding()
            .encodeToString("2022-blake3-aes-128-gcm:$shortKey".toByteArray())
        assertRejected("ss://$aes128Bad@server.example:8388")

        val keyA = java.util.Base64.getEncoder().encodeToString(ByteArray(16) { 1 })
        val keyB = java.util.Base64.getEncoder().encodeToString(ByteArray(16) { 2 })
        val aesMulti = java.util.Base64.getUrlEncoder().withoutPadding()
            .encodeToString("2022-blake3-aes-128-gcm:$keyA:$keyB".toByteArray())
        val multiServer = JSONObject(NativeShadowsocksConfigConverter.convert(
            "ss://$aesMulti@server.example:8388"
        )).getJSONArray("outbounds").getJSONObject(0)
            .getJSONObject("settings").getJSONArray("servers").getJSONObject(0)
        assertEquals("$keyA:$keyB", multiServer.getString("password"))

        val chachaKey = java.util.Base64.getEncoder().encodeToString(ByteArray(32) { 3 })
        val chachaMulti = java.util.Base64.getUrlEncoder().withoutPadding()
            .encodeToString("2022-blake3-chacha20-poly1305:$chachaKey:$chachaKey".toByteArray())
        assertRejected("ss://$chachaMulti@server.example:8388")
    }

    private fun assertRejected(link: String) {
        try {
            NativeShadowsocksConfigConverter.convert(link)
            throw AssertionError("Unsupported Shadowsocks profile must be rejected")
        } catch (_: IllegalArgumentException) { }
    }
}
