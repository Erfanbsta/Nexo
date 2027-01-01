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
                  "strategy":{"type":"roundRobin"}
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
    fun validatesXrayV26UserLevelRoutingPortLists() {
        val valid = listOf(
            """{"outbounds":[{"tag":"proxy","protocol":"vless"}],"routing":{"rules":[{"userLevel":0,"outboundTag":"proxy"}]}}""",
            """{"outbounds":[{"tag":"proxy","protocol":"vless"}],"routing":{"rules":[{"userLevel":"1,3-5","outboundTag":"proxy"}]}}"""
        )
        valid.forEach { assertTrue(NativeXrayConfigCompatibilityValidator.isSupported(it)) }

        val invalid = listOf(
            """{"outbounds":[{"tag":"proxy","protocol":"vless"}],"routing":{"rules":[{"userLevel":65536,"outboundTag":"proxy"}]}}""",
            """{"outbounds":[{"tag":"proxy","protocol":"vless"}],"routing":{"rules":[{"userLevel":"5-3","outboundTag":"proxy"}]}}""",
            """{"outbounds":[{"tag":"proxy","protocol":"vless"}],"routing":{"rules":[{"userLevel":"1,,3","outboundTag":"proxy"}]}}""",
            """{"outbounds":[{"tag":"proxy","protocol":"vless"}],"routing":{"rules":[{"userLevel":"env:NEXO_LEVEL","outboundTag":"proxy"}]}}""",
            """{"outbounds":[{"tag":"proxy","protocol":"vless"}],"routing":{"rules":[{"userLevel":[],"outboundTag":"proxy"}]}}"""
        )
        invalid.forEach { assertFalse(NativeXrayConfigCompatibilityValidator.isSupported(it)) }
    }

    @Test
    fun rejectsMalformedDnsAndRoutingSectionTypes() {
        listOf(
            """{"dns":[]}""",
            """{"dns":"1.1.1.1"}""",
            """{"dns":null}""",
            """{"routing":[]}""",
            """{"routing":"direct"}""",
            """{"routing":null}""",
        ).forEach { config ->
            assertFalse(NativeXrayConfigCompatibilityValidator.isSupported(config))
        }
    }

    @Test
    fun validatesNameserverShorthandAndAdvancedObjectShapes() {
        val valid = listOf(
            """{"dns":{"servers":["1.1.1.1","https://dns.google/dns-query"]}}""",
            """{"dns":{"servers":[{"address":"https://dns.google/dns-query","port":443,"timeoutMs":18446744073709551615,"skipFallback":true,"domains":["domain:example.com"],"expectedIPs":"geoip:private","serveExpiredTTL":4294967295}]}}""",
        )
        valid.forEach { assertTrue(NativeXrayConfigCompatibilityValidator.isSupported(it)) }

        val invalid = listOf(
            """{"dns":{"servers":[7]}}""",
            """{"dns":{"servers":[null]}}""",
            """{"dns":{"servers":[{}]}}""",
            """{"dns":{"servers":[{"address":""}]}}""",
            """{"dns":{"servers":[{"address":"1.1.1.1","port":65536}]}}""",
            """{"dns":{"servers":[{"address":"1.1.1.1","timeoutMs":-1}]}}""",
            """{"dns":{"servers":[{"address":"1.1.1.1","timeoutMs":1.0}]}}""",
            """{"dns":{"servers":[{"address":"1.1.1.1","port":53.0}]}}""",
            """{"dns":{"servers":[{"address":"1.1.1.1","domains":["domain:ok",7]}]}}""",
            """{"dns":{"servers":[{"address":"1.1.1.1","skipFallback":"true"}]}}""",
            """{"dns":{"servers":[{"address":"1.1.1.1","queryStrategy":"UseIPv8"}]}}""",
        )
        invalid.forEach { assertFalse(NativeXrayConfigCompatibilityValidator.isSupported(it)) }
    }

    @Test
    fun validatesDnsHostMappingValueShapes() {
        assertTrue(NativeXrayConfigCompatibilityValidator.isSupported(
            """{"dns":{"hosts":{"one.example":"192.0.2.1","two.example":["192.0.2.2","2001:db8::2"]}}}"""
        ))
        assertFalse(NativeXrayConfigCompatibilityValidator.isSupported(
            """{"dns":{"hosts":{"broken.example":[1,2]}}}"""
        ))
        assertFalse(NativeXrayConfigCompatibilityValidator.isSupported(
            """{"dns":{"hosts":{"broken.example":{}}}}"""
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
