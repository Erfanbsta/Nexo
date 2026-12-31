package com.nexo.nativeapp.nativeengine

import org.json.JSONObject
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NativeXrayDnsRoutingPolicyTest {
    @Test
    fun acceptsPinnedDnsQueryStrategiesAndRejectsUnknownValues() {
        listOf("UseIP", "UseIP4", "UseIP6", "UseSys", "use-ip-v4", "use-system").forEach { strategy ->
            assertTrue(NativeXrayConfigCompatibilityValidator.isSupported(
                """{"dns":{"queryStrategy":"$strategy"}}"""
            ))
        }
        assertFalse(NativeXrayConfigCompatibilityValidator.isSupported(
            """{"dns":{"queryStrategy":"UseIPv8"}}"""
        ))
    }

    @Test
    fun validatesDnsBooleanAndUnsignedTtlFields() {
        assertTrue(NativeXrayConfigCompatibilityValidator.isSupported(
            """{"dns":{"disableCache":true,"serveStale":false,"serveExpiredTTL":4294967295}}"""
        ))
        assertFalse(NativeXrayConfigCompatibilityValidator.isSupported(
            """{"dns":{"enableParallelQuery":"yes"}}"""
        ))
        assertFalse(NativeXrayConfigCompatibilityValidator.isSupported(
            """{"dns":{"serveExpiredTTL":4294967296}}"""
        ))
    }

    @Test
    fun rejectsDnsScriptCombinationsForbiddenByPinnedBuilder() {
        assertFalse(NativeXrayConfigCompatibilityValidator.isSupported(
            """{"dns":{"script":"return true","disableFallback":true}}"""
        ))
        assertFalse(NativeXrayConfigCompatibilityValidator.isSupported(
            """{"dns":{"script":"return true","servers":[{"address":"1.1.1.1","domains":["domain:example.com"]}]}}"""
        ))
        assertTrue(NativeXrayConfigCompatibilityValidator.isSupported(
            """{"dns":{"script":"return true","servers":[{"address":"1.1.1.1"}]}}"""
        ))
    }

    @Test
    fun acceptsPinnedRoutingDomainStrategies() {
        listOf("AsIs", "IPIfNonMatch", "IPOnDemand").forEach { strategy ->
            assertTrue(NativeXrayConfigCompatibilityValidator.isSupported(
                """{"routing":{"domainStrategy":"$strategy"}}"""
            ))
        }
        assertFalse(NativeXrayConfigCompatibilityValidator.isSupported(
            """{"routing":{"domainStrategy":"IPAlways"}}"""
        ))
    }

    @Test
    fun validatesBalancerSelectorsStrategiesAndRoutingReferences() {
        val valid = """
            {
              "outbounds":[
                {"tag":"proxy-a","protocol":"vless"},
                {"tag":"proxy-b","protocol":"vless"}
              ],
              "routing":{
                "balancers":[{
                  "tag":"auto",
                  "selector":["proxy-"],
                  "strategy":{"type":"leastPing"},
                  "fallbackTag":"proxy-a"
                }],
                "rules":[{"type":"field","domain":["domain:example.com"],"balancerTag":"auto"}]
              }
            }
        """.trimIndent()
        assertTrue(NativeXrayConfigCompatibilityValidator.isSupported(valid))

        val unknownBalancer = valid.replace("\"auto\"}]", "\"missing\"}]")
        assertFalse(NativeXrayConfigCompatibilityValidator.isSupported(unknownBalancer))
        assertFalse(NativeXrayConfigCompatibilityValidator.isSupported(
            """{"outbounds":[{"tag":"p","protocol":"vless"}],"routing":{"balancers":[{"tag":"b","selector":[]}]}}"""
        ))
        assertFalse(NativeXrayConfigCompatibilityValidator.isSupported(
            """{"outbounds":[{"tag":"p","protocol":"vless"}],"routing":{"balancers":[{"tag":"b","selector":["p"],"strategy":{"type":"fastest"}}]}}"""
        ))
        assertFalse(NativeXrayConfigCompatibilityValidator.isSupported(
            """{"outbounds":[{"tag":"p","protocol":"vless"}],"routing":{"balancers":[{"tag":"b","selector":["p"],"strategy":{"type":"leastPing"}}]}}"""
        ))
        assertFalse(NativeXrayConfigCompatibilityValidator.isSupported(
            """{"outbounds":[{"tag":"p","protocol":"vless"}],"routing":{"balancers":[{"tag":"b","selector":["p"],"fallbackTag":"p"}]}}"""
        ))
    }

    @Test
    fun rejectsRoutingScriptBecauseNativeTunRequiresSessionRules() {
        assertFalse(NativeXrayConfigCompatibilityValidator.isSupported(
            """{"outbounds":[{"tag":"proxy","protocol":"vless"}],"routing":{"script":"return true"}}"""
        ))
        assertFalse(NativeXrayConfigCompatibilityValidator.isSupported(
            """{"routing":{"script":"return true","rules":[{}]}}"""
        ))
    }

    @Test
    fun rejectsRoutingRulesWithMissingOrAmbiguousTargets() {
        assertFalse(NativeXrayConfigCompatibilityValidator.isSupported(
            """{"outbounds":[{"tag":"proxy","protocol":"vless"}],"routing":{"rules":[{"type":"field"}]}}"""
        ))
        assertFalse(NativeXrayConfigCompatibilityValidator.isSupported(
            """{"outbounds":[{"tag":"proxy","protocol":"vless"}],"routing":{"rules":[{"outboundTag":"missing"}]}}"""
        ))
    }

    @Test
    fun directPolicyRejectsMalformedDnsAndRoutingContainers() {
        assertFalse(runCatching {
            NativeXrayDnsRoutingPolicy.validate(JSONObject("""{"dns":{"hosts":[]}}"""))
        }.isSuccess)
        assertFalse(runCatching {
            NativeXrayDnsRoutingPolicy.validate(JSONObject("""{"routing":{"balancers":{}}}"""))
        }.isSuccess)
    }
}
