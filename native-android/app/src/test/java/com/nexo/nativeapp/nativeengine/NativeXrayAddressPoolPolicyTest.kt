package com.nexo.nativeapp.nativeengine

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertTrue
import org.junit.Test

class NativeXrayAddressPoolPolicyTest {
    @Test
    fun acceptsFakeDnsPoolsOutsideNativeReservedRanges() {
        assembleWithFakeDns("""{"ipPool":"198.18.0.0/15","poolSize":65536}""")
    }

    @Test
    fun rejectsIpv4AndIpv6PoolsThatOverlapNativeReservedRanges() {
        val reservedPools = listOf(
            """{"ipPool":"10.0.85.0/24","poolSize":16}""",
            """{"ipPool":"10.0.85.128/25","poolSize":16}""",
            """{"ipPool":"26.26.26.0/30","poolSize":2}""",
            """{"ipPool":"fd26:26:26::/126","poolSize":2}""",
            """{"ipPool":"fd00:198:18::/64","poolSize":1024}""",
            """{"ipPool":"::ffff:10.0.85.0/120","poolSize":16}""",
            """{"ipPool":"::ffff:26.26.26.0/126","poolSize":2}""",
        )
        reservedPools.forEach { pool ->
            assertTrue("Expected reserved FakeDNS pool to be rejected: $pool", runCatching {
                assembleWithFakeDns(pool)
            }.isFailure)
        }
    }

    @Test
    fun rejectsMalformedFakeDnsPoolsAndAmbiguousFieldAliases() {
        val invalidPools = listOf(
            """{"ipPool":"198.18.0.0/15","poolSize":0}""",
            """{"ipPool":"198.18.0.0/15","poolSize":131072}""",
            """{"ipPool":"dns.example.com/24","poolSize":16}""",
            """{"ipPool":"198.18.0.0/33","poolSize":16}""",
            """{"ipPool":"198.18.0.0/15","poolSize":16,"POOLSIZE":32}""",
            """{"ipPool":"198.18.0.0/15","poolSize":16.5}""",
            """{"ipPool":"198.18.0.0/15","poolSize":2147483648}""",
        )
        invalidPools.forEach { pool ->
            assertTrue("Expected malformed FakeDNS pool to be rejected: $pool", runCatching {
                assembleWithFakeDns(pool)
            }.isFailure)
        }
        assertTrue(runCatching {
            assembleWithFakeDnsArray("""[null]""")
        }.isFailure)
    }

    @Test
    fun rejectsOverlappingFakeDnsPoolsButAcceptsDisjointPools() {
        assertTrue(runCatching {
            assembleWithFakeDnsArray(
                """[{"ipPool":"198.18.0.0/16","poolSize":1024},{"ipPool":"198.18.1.0/24","poolSize":16}]""",
            )
        }.isFailure)

        assembleWithFakeDnsArray(
            """[{"ipPool":"198.18.0.0/16","poolSize":1024},{"ipPool":"198.19.0.0/16","poolSize":1024}]""",
        )
    }

    private fun assembleWithFakeDns(pool: String) {
        val config = JSONObject()
            .put("fakedns", JSONObject(pool))
            .put("outbounds", JSONArray().put(JSONObject().put("tag", "proxy").put("protocol", "vless")))
        NativeXrayConfigAssembler(portAllocator = { 24_331 }).assemble(config.toString())
    }

    private fun assembleWithFakeDnsArray(pools: String) {
        val config = JSONObject()
            .put("fakedns", JSONArray(pools))
            .put("outbounds", JSONArray().put(JSONObject().put("tag", "proxy").put("protocol", "vless")))
        NativeXrayConfigAssembler(portAllocator = { 24_332 }).assemble(config.toString())
    }
}
