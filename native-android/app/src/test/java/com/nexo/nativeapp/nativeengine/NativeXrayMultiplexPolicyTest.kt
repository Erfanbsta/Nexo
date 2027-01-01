package com.nexo.nativeapp.nativeengine

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NativeXrayMultiplexPolicyTest {
    @Test
    fun acceptsADisabledLegacyMuxBlock() {
        NativeXrayMultiplexPolicy.validate(
            JSONObject("""{"outbounds":[{"protocol":"vmess","mux":{"enabled":false,"concurrency":-1}}]}"""),
        )
    }

    @Test
    fun preservesVlessAndVmessMultiplexSettingsThroughSessionAssembly() {
        for (protocol in listOf("vless", "vmess")) {
            val multiplex = """{"maxInnerConns":4,"xudpMaxInnerConns":8,"maxReuseTimes":16,"xudpMaxReuseTimes":32,"xudpProxyUDP443":"allow"}"""
            val assembled = assemble(protocol, multiplex)
            val settings = assembled.getJSONArray("outbounds").getJSONObject(0).getJSONObject("settings")
            assertEquals(JSONObject(multiplex).toString(), settings.getJSONObject("multiplex").toString())
        }
    }

    @Test
    fun acceptsDisabledMultiplexAndPinnedUdp443Policies() {
        for (policy in listOf("reject", "allow", "skip")) {
            assemble("vless", """{"maxInnerConns":0,"xudpMaxInnerConns":0,"xudpProxyUDP443":"$policy"}""")
        }
        assemble("vmess", """{"maxInnerConns":0,"xudpMaxInnerConns":0}""")
    }

    @Test
    fun acceptsMaximumValuesFromPinnedXrayFieldTypes() {
        assemble(
            "vmess",
            """{"maxInnerConns":32767,"xudpMaxInnerConns":32767,"maxReuseTimes":2147483647,"xudpMaxReuseTimes":2147483647}""",
        )
    }

    @Test
    fun rejectsLegacyIgnoredMuxFieldInsteadOfSilentlyDisablingIt() {
        for (protocol in listOf("vless", "vmess")) {
            assertRejected("""{"outbounds":[{"protocol":"$protocol","mux":{"enabled":true,"concurrency":8}}]}""")
        }
    }

    @Test
    fun rejectsMalformedMultiplexObjectsAndValues() {
        val invalid = listOf(
            "[]" ,
            """{"maxInnerConns":-1}""",
            """{"xudpMaxInnerConns":1.5}""",
            """{"maxReuseTimes":"8"}""",
            """{"maxInnerConns":32768}""",
            """{"xudpMaxInnerConns":-1}""",
            """{"maxReuseTimes":-1}""",
            """{"maxReuseTimes":2147483648}""",
            """{"xudpMaxReuseTimes":4294967296}""",
            """{"xudpProxyUDP443":"drop"}""",
            """{"maxInnerConns":1,"MAXINNERCONNS":2}""",
            """{"unknownOption":true}""",
            """{"maxInnerConns":null}""",
            """{"xudpProxyUDP443":null}""",
        )
        invalid.forEach { multiplex ->
            assertTrue("Expected invalid multiplex value to fail: $multiplex", runCatching {
                assemble("vless", multiplex)
            }.isFailure)
        }
    }

    @Test
    fun doesNotApplyVlessVmessMultiplexPolicyToOtherOutboundTypes() {
        val config = JSONObject()
            .put("outbounds", JSONArray().put(
                JSONObject().put("protocol", "freedom").put("mux", JSONObject().put("enabled", true)),
            ))
        NativeXrayMultiplexPolicy.validate(config)
    }

    private fun assemble(protocol: String, multiplex: String): JSONObject {
        val config = JSONObject()
            .put("outbounds", JSONArray().put(
                JSONObject()
                    .put("tag", "proxy")
                    .put("protocol", protocol)
                    .put("settings", JSONObject().put("multiplex", JSONObject(multiplex))),
            ))
        val session = NativeXrayConfigAssembler().assemble(config.toString())
        return JSONObject(session.json)
    }

    private fun assertRejected(config: String) {
        assertTrue(runCatching { NativeXrayConfigAssembler().assemble(config) }.isFailure)
    }
}
