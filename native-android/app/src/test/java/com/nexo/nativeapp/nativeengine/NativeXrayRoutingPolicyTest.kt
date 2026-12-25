package com.nexo.nativeapp.nativeengine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NativeXrayRoutingPolicyTest {
    @Test
    fun parsesDomainIpCidrGeoIpAndGeoSiteActionsInOrder() {
        val rules = NativeXrayRoutingPolicy.parse(
            """
            # User rules are evaluated top to bottom
            domain:example.com => direct
            ip:192.0.2.10 => proxy
            cidr:2001:db8::/32 => block
            geoip:private => block
            geosite:category-ads => block
            """.trimIndent(),
        )

        assertEquals(5, rules.size)
        assertEquals("domain", rules[0].field)
        assertEquals("domain:example.com", rules[0].value)
        assertEquals(NativeXrayRoutingRule.Action.DIRECT, rules[0].action)
        assertEquals("ip", rules[1].field)
        assertEquals("192.0.2.10/32", rules[1].value)
        assertEquals(NativeXrayRoutingRule.Action.PROXY, rules[1].action)
        assertEquals("ip", rules[2].field)
        assertTrue(rules[2].value.startsWith("2001:db8:") && rules[2].value.endsWith("/32"))
        assertEquals(NativeXrayRoutingRule.Action.BLOCK, rules[2].action)
        assertEquals("geoip:private", rules[3].value)
        assertEquals("geosite:category-ads", rules[4].value)
    }

    @Test
    fun acceptsEmptyAndCommentOnlyPolicies() {
        assertTrue(NativeXrayRoutingPolicy.parse(null).isEmpty())
        assertTrue(NativeXrayRoutingPolicy.parse("  \n# no rules\n").isEmpty())
    }

    @Test
    fun rejectsUnknownActionsAndMalformedRuleSyntax() {
        listOf(
            "domain:example.com => bypass",
            "domain:example.com",
            "domain:example.com => direct => proxy",
            "example.com => direct",
            "domain: => direct",
        ).forEach { source ->
            assertTrue("Expected rejection for: $source", runCatching {
                NativeXrayRoutingPolicy.parse(source)
            }.isFailure)
        }
    }

    @Test
    fun rejectsInvalidDomainIpCidrAndGeoListNames() {
        listOf(
            "domain:bad..example => direct",
            "domain:example.com/path => direct",
            "ip:server.example => direct",
            "ip:192.0.2.999 => direct",
            "cidr:192.0.2.0/33 => direct",
            "cidr:2001:db8::/129 => direct",
            "geoip:bad value => direct",
            "geosite:bad/value => block",
        ).forEach { source ->
            assertTrue("Expected rejection for: $source", runCatching {
                NativeXrayRoutingPolicy.parse(source)
            }.isFailure)
        }
    }

    @Test
    fun rejectsDuplicateMatchersAndOversizedPolicies() {
        assertTrue(runCatching {
            NativeXrayRoutingPolicy.parse(
                "domain:example.com => direct\ndomain:example.com => block",
            )
        }.isFailure)
        val tooManyRules = (0..NativeXrayRoutingPolicy.MAX_RULES)
            .joinToString("\\n") { "domain:host$it.example => direct" }
        assertTrue(runCatching {
            NativeXrayRoutingPolicy.parse(tooManyRules)
        }.isFailure)
        assertTrue(runCatching {
            NativeXrayRoutingPolicy.parse("x".repeat(64 * 1024 + 1))
        }.isFailure)
    }
}
