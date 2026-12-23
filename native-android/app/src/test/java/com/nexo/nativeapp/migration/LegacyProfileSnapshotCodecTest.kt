package com.nexo.nativeapp.migration

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import com.nexo.nativeapp.data.LegacyProfileMigrationPreflight
import org.junit.Test

class LegacyProfileSnapshotCodecTest {
    @Test fun decodesFlutterExporterSchemaAndNullableGroupAndSelection() {
        val json = """{"schemaVersion":1,"selectedProfileId":"p1","profiles":[{"id":"p1","displayName":"Node One","groupName":null,"payloadJson":"{\"protocol\":\"vless\"}"}]}"""
        val decoded = LegacyProfileSnapshotCodec.decode(json)
        assertEquals(1, decoded.schemaVersion)
        assertEquals("p1", decoded.selectedProfileId)
        assertEquals(1, decoded.profiles.size)
        assertEquals("Node One", decoded.profiles.single().displayName)
        assertNull(decoded.profiles.single().groupName)
    }

    @Test fun decodesSchemaV2ApplicationAndEngineSettings() {
        val json = """{"schemaVersion":2,"selectedProfileId":null,"profiles":[],"settings":{"dnsMode":"cloudflare","routingRules":"domain:example.com => direct","blockedApplications":["com.example.chat"],"subscriptionUserAgent":"Nexo/4.1.1","customDnsEndpoint":"https://dns.example/dns-query","customDnsBootstrap":"1.1.1.1","engineOptions":{"reconnect":{"enabled":true}},"theme":"dark","hapticsEnabled":false,"reduceMotion":true,"textScale":1.1}}"""
        val decoded = LegacyProfileSnapshotCodec.decode(json)
        assertEquals(2, decoded.schemaVersion)
        val settings = requireNotNull(decoded.settings)
        assertEquals("cloudflare", settings.dnsMode)
        assertEquals("domain:example.com => direct", settings.routingRules)
        assertEquals(listOf("com.example.chat"), settings.blockedApplications)
        assertEquals("Nexo/4.1.1", settings.subscriptionUserAgent)
        assertEquals("https://dns.example/dns-query", settings.customDnsEndpoint)
        assertEquals("1.1.1.1", settings.customDnsBootstrap)
        assertEquals("""{"reconnect":{"enabled":true}}""", settings.engineOptionsJson)
        assertEquals("dark", settings.theme)
        assertEquals(false, settings.hapticsEnabled)
        assertEquals(true, settings.reduceMotion)
        assertEquals(1.1f, settings.textScale!!, 0.0001f)
    }

    @Test fun schemaV1RemainsReadableWithoutSettings() {
        val json = """{"schemaVersion":1,"selectedProfileId":null,"profiles":[]}"""
        val decoded = LegacyProfileSnapshotCodec.decode(json)
        assertEquals(1, decoded.schemaVersion)
        assertNull(decoded.settings)
    }

    @Test fun sharedFlutterExportFixtureDecodesAndPassesNativePreflight() {
        val stream = requireNotNull(javaClass.classLoader?.getResourceAsStream("legacy_migration_schema_v2.json"))
        val bytes = stream.use { it.readBytes() }
        try {
            val decoded = LegacyProfileSnapshotCodec.decode(bytes)
            val plan = LegacyProfileMigrationPreflight.prepare(decoded)
            assertEquals("fixture-profile-1", plan.selectedProfileId)
            assertEquals("fixture-profile-1", plan.profiles.single().id)
            assertEquals("cloudflare", plan.settings?.dnsMode)
            assertEquals(listOf("com.example.chat"), plan.settings?.blockedApplications)
            assertEquals("dark", plan.settings?.theme)
        } finally {
            bytes.fill(0)
        }
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsOversizedSnapshotBeforeJsonParsing() {
        LegacyProfileSnapshotCodec.decode(" ".repeat(LegacyProfileSnapshotCodec.MAX_SNAPSHOT_BYTES + 1))
    }

    @Test(expected = org.json.JSONException::class)
    fun rejectsMalformedJson() {
        LegacyProfileSnapshotCodec.decode("{not-json")
    }

    @Test(expected = java.nio.charset.CharacterCodingException::class)
    fun rejectsMalformedUtf8InsteadOfReplacingInvalidBytes() {
        LegacyProfileSnapshotCodec.decode(byteArrayOf(0x7b, 0x22, 0x78, 0x22, 0x3a, 0xc3.toByte(), 0x28, 0x7d))
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsEmptySnapshotBytes() {
        LegacyProfileSnapshotCodec.decode(byteArrayOf())
    }
}
