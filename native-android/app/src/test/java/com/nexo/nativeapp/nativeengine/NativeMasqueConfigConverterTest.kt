package com.nexo.nativeapp.nativeengine

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Test

class NativeMasqueConfigConverterTest {
    @Test
    fun convertsStandardMasqueLinkToPinnedOutboundShape() {
        val config = JSONObject(NativeMasqueConfigConverter.convert(
            "masque://masque.example:443?type=masque&security=tls&alpn=h3&sni=masque.example&path=%2Fconnect&address=172.16.0.2%2F32#warp-edge",
        ))
        val outbound = config.getJSONArray("outbounds").getJSONObject(0)
        assertEquals("masque", outbound.getString("protocol"))
        assertEquals("masque.example", outbound.getJSONObject("settings").getString("address"))
        val stream = outbound.getJSONObject("streamSettings")
        assertEquals("masque", stream.getString("method"))
        assertEquals("tls", stream.getString("security"))
        assertEquals("h3", stream.getJSONObject("tlsSettings").getJSONArray("alpn").getString(0))
        assertEquals("/connect", stream.getJSONObject("masqueSettings").getString("path"))
        assertFalse(stream.getJSONObject("masqueSettings").has("warp"))
        assertEquals("masque.example", stream.getJSONObject("tlsSettings").getString("serverName"))
    }

    @Test
    fun mapsFingerprintOnlyForHttp2Alpn() {
        val config = JSONObject(NativeMasqueConfigConverter.convert(
            "masque://host.example:443?type=masque&alpn=h2&fp=chrome",
        ))
        val tls = config.getJSONArray("outbounds").getJSONObject(0)
            .getJSONObject("streamSettings").getJSONObject("tlsSettings")
        assertEquals("chrome", tls.getString("fingerprint"))
        assertThrows(IllegalArgumentException::class.java) {
            NativeMasqueConfigConverter.convert(
                "masque://host.example:443?type=masque&alpn=h3&fp=chrome",
            )
        }
        assertThrows(IllegalArgumentException::class.java) {
            NativeMasqueConfigConverter.convert(
                "masque://host.example:443?type=masque&alpn=h2&ech=unsupported-by-upstream-masque-client",
            )
        }
    }

    @Test
    fun preservesOnlyPinnedXrayMasquePathTemplateVariables() {
        val config = JSONObject(NativeMasqueConfigConverter.convert(
            "masque://host.example:443?type=masque&alpn=h3&path=%2Fconnect%2F%7Btarget%7D%2F%7Bipproto%7D",
        ))
        val path = config.getJSONArray("outbounds").getJSONObject(0)
            .getJSONObject("streamSettings").getJSONObject("masqueSettings").getString("path")
        assertEquals("/connect/{target}/{ipproto}", path)
        assertThrows(IllegalArgumentException::class.java) {
            NativeMasqueConfigConverter.convert(
                "masque://host.example:443?type=masque&alpn=h3&path=%2Fconnect%2F%7Bunknown%7D",
            )
        }
    }

    @Test
    fun convertsWarpKeysAddressesAndAuthorizationHeader() {
        val headers = "%7B%22Authorization%22%3A%22Basic%20dXNlcjpwYXNz%22%7D"
        val link = "masque://private-key@masque.example:443?type=masque&alpn=h2&headers=$headers" +
            "&publickey=public-key&address=172.16.0.2%2F32%2C2606%3A4700%3A110%3A8d5a%3A%3A1%2F128#warp"
        val config = JSONObject(NativeMasqueConfigConverter.convert(link))
        val stream = config.getJSONArray("outbounds").getJSONObject(0).getJSONObject("streamSettings")
        val settings = stream.getJSONObject("masqueSettings")
        assertEquals("public-key", settings.getJSONObject("warp").getString("publicKey"))
        assertEquals(2, settings.getJSONObject("warp").getJSONArray("address").length())
        assertEquals("Basic dXNlcjpwYXNz", settings.getJSONObject("headers").getString("Authorization"))
        assertEquals("h2", stream.getJSONObject("tlsSettings").getJSONArray("alpn").getString(0))
    }

    @Test
    fun appliesDocumentedWarpAndRemoteDnsDefaultsWhenLinkOmitsThem() {
        val config = JSONObject(NativeMasqueConfigConverter.convert(
            "masque://private-key@masque.example:443?type=masque&alpn=h3&publickey=public-key",
        ))
        val settings = config.getJSONArray("outbounds").getJSONObject(0).getJSONObject("settings")
        val stream = config.getJSONArray("outbounds").getJSONObject(0).getJSONObject("streamSettings")
        assertEquals("172.16.0.2/32", stream.getJSONObject("masqueSettings")
            .getJSONObject("warp").getJSONArray("address").getString(0))
        assertEquals("1.1.1.1", settings.getJSONArray("remoteDNS").getString(0))
    }

    @Test
    fun neverEmitsCertificateVerificationBypass() {
        val config = JSONObject(NativeMasqueConfigConverter.convert(
            "masque://masque.example:443?type=masque&alpn=h3",
        ))
        val tls = config.getJSONArray("outbounds").getJSONObject(0)
            .getJSONObject("streamSettings").getJSONObject("tlsSettings")
        assertFalse(tls.has("allowInsecure"))
    }

    @Test
    fun rejectsUnsupportedSecurityAlpnUnknownOptionsAndIncompleteWarp() {
        val invalid = listOf(
            "masque://host.example:443?type=masque&security=none&alpn=h3",
            "masque://host.example:443?type=masque&alpn=h2%2Ch3",
            "masque://host.example:443?type=masque&alpn=h3&xdrive=true",
            "masque://host.example:443?type=masque&alpn=h3&publickey=only-one-warp-field",
            "masque://host.example:443?type=masque&alpn=h3&dns=resolver.example",
            "masque://private-key@host.example:443?type=masque&alpn=h3&publickey=public-key&address=999.1.1.1%2F32",
        )
        invalid.forEach { link ->
            assertThrows(IllegalArgumentException::class.java) {
                NativeMasqueConfigConverter.convert(link)
            }
        }
    }

    @Test
    fun rejectsReservedAndMalformedHeaders() {
        val reserved = "%7B%22Host%22%3A%22attacker.example%22%7D"
        assertThrows(IllegalArgumentException::class.java) {
            NativeMasqueConfigConverter.convert("masque://host.example:443?type=masque&alpn=h3&headers=$reserved")
        }
        assertThrows(IllegalArgumentException::class.java) {
            NativeMasqueConfigConverter.convert("masque://host.example:443?type=masque&alpn=h3&headers=not-json")
        }
    }
}
