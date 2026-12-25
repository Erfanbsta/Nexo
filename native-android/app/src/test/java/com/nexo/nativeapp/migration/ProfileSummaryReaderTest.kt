package com.nexo.nativeapp.migration

import com.nexo.nativeapp.domain.ProfileSummary
import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Base64

class ProfileSummaryReaderTest {
    private fun encode(value: String) = Base64.getEncoder().encodeToString(value.toByteArray())

    @Test fun readsUriAndEncodedEndpoints() {
        assertEquals(
            ProfileSummary("VLESS", "example.com", 443),
            ProfileSummaryReader.read("vless://id@example.com:443?security=tls#Name"),
        )
        assertEquals(
            ProfileSummary("VMess", "example.org", 8443),
            ProfileSummaryReader.read("vmess://" + encode("""{"add":"example.org","port":"8443","id":"x"}""")),
        )
        assertEquals(
            ProfileSummary("Shadowsocks", "1.2.3.4", 8388),
            ProfileSummaryReader.read("ss://" + encode("aes-256-gcm:pass@1.2.3.4:8388")),
        )
    }

    @Test fun readsFirstProxyOutboundFromJson() {
        val json = """{"outbounds":[{"protocol":"freedom"},
            {"protocol":"vless","settings":{"vnext":[{"address":"a.example","port":443}]}}]}"""
        assertEquals(ProfileSummary("Xray JSON", "a.example", 443), ProfileSummaryReader.read(json))
    }

    @Test fun malformedPayloadIsUnknown() {
        assertEquals(ProfileSummary("Unknown"), ProfileSummaryReader.read("vmess://%%%"))
    }
}
