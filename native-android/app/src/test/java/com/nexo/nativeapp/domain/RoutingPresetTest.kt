package com.nexo.nativeapp.domain

import com.nexo.nativeapp.nativeengine.NativeXrayRoutingPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RoutingPresetTest {
    @Test fun togglingKeepsUserRulesAndStaysParsable() {
        val user = "# mine\ndomain:example.com => proxy"
        var rules = user
        RoutingPreset.entries.forEach { rules = it.apply(rules, true) }
        RoutingPreset.entries.forEach { assertTrue(it.isEnabled(rules)) }
        assertEquals("geosite:category-ads-all => block", rules.lineSequence().first())
        assertEquals(6, NativeXrayRoutingPolicy.parse(rules).size)
        RoutingPreset.entries.forEach { rules = it.apply(rules, false) }
        assertEquals(user, rules)
    }

    @Test fun iranPresetMatchesIranDomainsAndIpRangesLikeV2rayNg() {
        assertEquals(
            listOf(
                "domain:ir => direct",
                "geosite:category-ir => direct",
                "geoip:ir => direct",
            ),
            RoutingPreset.IRAN.rules,
        )
        val rules = RoutingPreset.IRAN.apply(null, true)
        assertTrue(RoutingPreset.IRAN.isEnabled(rules))
        assertEquals(3, NativeXrayRoutingPolicy.parse(rules).size)
    }

    @Test fun enablingReplacesConflictingActionWithoutDuplicates() {
        val rules = RoutingPreset.LOCAL_NETWORK.apply("geoip:private => block", true)
        assertEquals("geoip:private => direct", rules)
        assertFalse(RoutingPreset.LOCAL_NETWORK.isEnabled("geoip:private => block"))
        NativeXrayRoutingPolicy.parse(rules)
    }

    @Test fun summaryCountsOnlyRules() {
        assertEquals("Off", RoutingPreset.summary(null))
        assertEquals("1 rule", RoutingPreset.summary("# note\n\ngeoip:private => direct"))
    }
}
