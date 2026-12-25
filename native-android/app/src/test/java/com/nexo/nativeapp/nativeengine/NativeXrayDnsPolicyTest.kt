package com.nexo.nativeapp.nativeengine

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NativeXrayDnsPolicyTest {
    @Test
    fun profileDefaultPreservesImportedDnsServersAndHosts() {
        val original = """{"servers":["9.9.9.9"],"hosts":{"profile.example":"192.0.2.1"},"queryStrategy":"UseIP"}"""
        val config = assemble(dns = original, policy = NativeXrayDnsPolicy.ProfileDefault)
        val dns = config.getJSONObject("dns")

        assertEquals("9.9.9.9", dns.getJSONArray("servers").getString(0))
        assertEquals("192.0.2.1", dns.getJSONObject("hosts").getString("profile.example"))
        assertEquals("UseIP", dns.getString("queryStrategy"))
    }

    @Test
    fun providerModesReplaceOnlyDnsServersAndPreserveOtherProfileDnsFields() {
        val expected = mapOf(
            "cloudflare" to "https://1.1.1.1/dns-query",
            "google" to "https://8.8.8.8/dns-query",
            "quad9" to "https://9.9.9.9/dns-query",
        )
        expected.forEach { (mode, address) ->
            val policy = NativeXrayDnsPolicy.fromPreferences(mode, null, null)
            val config = assemble(
                dns = """{"servers":["192.0.2.53"],"queryStrategy":"UseIP","disableCache":true}""",
                policy = policy,
            )
            val dns = config.getJSONObject("dns")
            assertEquals(1, dns.getJSONArray("servers").length())
            assertEquals(address, dns.getJSONArray("servers").getString(0))
            assertEquals("UseIP", dns.getString("queryStrategy"))
            assertTrue(dns.getBoolean("disableCache"))
        }
    }

    @Test
    fun customDohKeepsHostnameForTlsAndPinsItToNumericBootstrap() {
        val policy = NativeXrayDnsPolicy.fromPreferences(
            mode = "custom",
            customEndpoint = "https://resolver.example/dns-query",
            customBootstrap = "1.1.1.1",
        )
        val config = assemble(
            dns = """{"hosts":{"existing.example":"192.0.2.5"},"servers":["9.9.9.9"]}""",
            policy = policy,
        )
        val dns = config.getJSONObject("dns")

        assertEquals("https://resolver.example/dns-query", dns.getJSONArray("servers").getString(0))
        assertEquals("1.1.1.1", dns.getJSONObject("hosts").getString("resolver.example"))
        assertEquals("192.0.2.5", dns.getJSONObject("hosts").getString("existing.example"))
    }

    @Test
    fun customDohRejectsConflictingExistingBootstrapMapping() {
        val policy = NativeXrayDnsPolicy.fromPreferences(
            "custom",
            "https://resolver.example/dns-query",
            "1.1.1.1",
        )
        assertTrue(runCatching {
            assemble(
                dns = """{"hosts":{"resolver.example":"8.8.8.8"}}""",
                policy = policy,
            )
        }.isFailure)
    }

    @Test
    fun customDohAcceptsNumericIpv6BootstrapWithoutHostnameLookup() {
        val policy = NativeXrayDnsPolicy.fromPreferences(
            "custom",
            "https://resolver.example/dns-query",
            "2001:4860:4860::8888",
        )
        val config = assemble(dns = "{}", policy = policy)
        assertTrue(
            config.getJSONObject("dns").getJSONObject("hosts")
                .getString("resolver.example").contains(":"),
        )
    }

    @Test
    fun customDohIpEndpointMustMatchItsBootstrapAddress() {
        val valid = NativeXrayDnsPolicy.fromPreferences(
            "custom",
            "https://1.1.1.1/dns-query",
            "1.1.1.1",
        )
        assertEquals("https://1.1.1.1/dns-query", valid.serverAddress)
        assertTrue(runCatching {
            NativeXrayDnsPolicy.fromPreferences(
                "custom",
                "https://1.1.1.1/dns-query",
                "8.8.8.8",
            )
        }.isFailure)
    }

    @Test
    fun customDohRejectsUnsafeUrlsAndNonNumericBootstrap() {
        val invalid = listOf(
            "http://resolver.example/dns-query" to "1.1.1.1",
            "https://user:pass@resolver.example/dns-query" to "1.1.1.1",
            "https://resolver.example/dns-query?token=secret" to "1.1.1.1",
            "https://resolver.example/dns-query#fragment" to "1.1.1.1",
            "https://resolver.example/dns-query" to "resolver.example",
            "https://resolver.example/dns-query" to "999.1.1.1",
            "https://resolver.example/dns-query" to "001.1.1.1",
        )
        invalid.forEach { (endpoint, bootstrap) ->
            assertTrue(runCatching {
                NativeXrayDnsPolicy.fromPreferences("custom", endpoint, bootstrap)
            }.isFailure)
        }
        assertTrue(runCatching {
            NativeXrayDnsPolicy.fromPreferences("unsupported", null, null)
        }.isFailure)
    }

    @Test
    fun malformedDnsSectionFailsClosedWhenUserOverridesResolver() {
        val policy = NativeXrayDnsPolicy.fromPreferences("google", null, null)
        assertTrue(runCatching {
            NativeXrayConfigAssembler(portAllocator = { 24_399 }).assemble(
                """{"dns":[],"outbounds":[{"tag":"proxy","protocol":"vless"}]}""",
                dnsPolicy = policy,
            )
        }.isFailure)
    }

    private fun assemble(dns: String, policy: NativeXrayDnsPolicy): JSONObject {
        val raw = JSONObject()
            .put("dns", JSONObject(dns))
            .put("outbounds", JSONArray().put(JSONObject().put("tag", "proxy").put("protocol", "vless")))
        return JSONObject(
            NativeXrayConfigAssembler(portAllocator = { 24_398 })
                .assemble(raw.toString(), dnsPolicy = policy).json,
        )
    }
}
