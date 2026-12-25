package com.nexo.nativeapp.migration

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

class NativeLegacyProfilePayloadCodecTest {
    @Test
    fun recognizesFlutterServerModelAndPreservesItsMetadata() {
        val raw = fixture(uri = "vless://123e4567-e89b-12d3-a456-426614174000@example.test:443")
        val decoded = NativeLegacyProfilePayloadCodec.decodeOrNull(raw)
        assertNotNull(decoded)
        assertEquals("profile-1", decoded?.id)
        assertEquals("Primary", decoded?.displayName)
        assertEquals("Work", decoded?.groupName)
        assertEquals("vless://123e4567-e89b-12d3-a456-426614174000@example.test:443", decoded?.uri)
    }

    @Test
    fun replacingUriKeepsSubscriptionAndUserMetadata() {
        val raw = fixture(uri = "vless://123e4567-e89b-12d3-a456-426614174000@example.test:443")
        val updated = JSONObject(
            NativeLegacyProfilePayloadCodec.replaceUri(
                raw,
                "trojan://password@example.test:443",
            ),
        )
        assertEquals("trojan://password@example.test:443", updated.getString("uri"))
        assertEquals("TROJAN", updated.getString("protocol"))
        assertEquals("https://subscription.example.test/token", updated.getString("subscriptionUrl"))
        assertEquals("Nexo/4.1.1", updated.getString("subscriptionUserAgent"))
        assertEquals("Provider label", updated.getString("providerName"))
        assertEquals(true, updated.getBoolean("isFavorite"))
        assertEquals("Work", updated.getString("groupName"))
    }

    @Test
    fun groupOnlyUpdatePreservesNullCustomNameOverride() {
        val raw = JSONObject(fixture(uri = "vless://123e4567-e89b-12d3-a456-426614174000@example.test:443"))
            .put("customName", JSONObject.NULL)
            .toString()
        val updated = JSONObject(NativeLegacyProfilePayloadCodec.replaceMetadata(raw, "Primary", "Personal"))
        assertEquals("Primary", updated.getString("name"))
        assertEquals("Personal", updated.getString("groupName"))
        assertEquals(true, updated.isNull("customName"))
    }

    @Test
    fun doesNotMisidentifyRawXrayConfigAsLegacyProfile() {
        assertEquals(
            null,
            NativeLegacyProfilePayloadCodec.decodeOrNull(
                """{"outbounds":[{"protocol":"vless"}]}""",
            ),
        )
    }

    private fun fixture(uri: String) = JSONObject().apply {
        put("id", "profile-1")
        put("name", "Primary")
        put("providerName", "Provider label")
        put("customName", "Primary")
        put("uri", uri)
        put("protocol", uri.substringBefore("://").uppercase())
        put("createdAt", "2026-12-24T00:00:00.000Z")
        put("subscriptionUrl", "https://subscription.example.test/token")
        put("subscriptionUserAgent", "Nexo/4.1.1")
        put("groupName", "Work")
        put("rawInput", "original link")
        put("isFavorite", true)
        put("allowInsecureHttp", false)
        put("allowInsecureCertificate", true)
    }.toString()
}
