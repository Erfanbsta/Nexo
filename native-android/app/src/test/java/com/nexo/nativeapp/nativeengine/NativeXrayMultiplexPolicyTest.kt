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
    fun convertsNexoProfileMultiplexSettingsIntoPinnedVlessAndVmessSchema() {
        val extension = "nexo-mux-enabled=true&nexo-mux-max-inner-conns=4&" +
            "nexo-mux-xudp-max-inner-conns=8&nexo-mux-max-reuse-times=16&" +
            "nexo-mux-xudp-max-reuse-times=32&nexo-mux-udp443=allow"
        val vless = JSONObject(NativeVlessConfigConverter.convert(
            "vless://123e4567-e89b-12d3-a456-426614174000@node.example:443?$extension",
        )).getJSONArray("outbounds").getJSONObject(0).getJSONObject("settings")
        val vmessProfile = """{"add":"node.example","port":"443","id":"123e4567-e89b-12d3-a456-426614174000","nexo-mux-enabled":"true","nexo-mux-max-inner-conns":"4","nexo-mux-xudp-max-inner-conns":"8","nexo-mux-max-reuse-times":"16","nexo-mux-xudp-max-reuse-times":"32","nexo-mux-udp443":"allow"}"""
        val vmess = JSONObject(NativeVmessConfigConverter.convert(
            "vmess://" + java.util.Base64.getUrlEncoder().withoutPadding()
                .encodeToString(vmessProfile.toByteArray()),
        )).getJSONArray("outbounds").getJSONObject(0).getJSONObject("settings")
        for (settings in listOf(vless, vmess)) {
            val mux = settings.getJSONObject("multiplex")
            assertEquals(4, mux.getInt("maxInnerConns"))
            assertEquals(8, mux.getInt("xudpMaxInnerConns"))
            assertEquals(16, mux.getInt("maxReuseTimes"))
            assertEquals(32, mux.getInt("xudpMaxReuseTimes"))
            assertEquals("allow", mux.getString("xudpProxyUDP443"))
        }
    }

    @Test
    fun rejectsMalformedOrUnsupportedNexoMultiplexExtensions() {
        val base = "vless://123e4567-e89b-12d3-a456-426614174000@node.example:443?"
        listOf(
            "nexo-mux-enabled=maybe&nexo-mux-max-inner-conns=4",
            "nexo-mux-enabled=true&nexo-mux-max-inner-conns=4&nexo-mux-unknown=true",
            "nexo-mux-enabled=true&nexo-mux-max-inner-conns=-1",
            "nexo-mux-enabled=true&nexo-mux-max-inner-conns=32768",
            "nexo-mux-enabled=true&nexo-mux-max-inner-conns=0&nexo-mux-xudp-max-inner-conns=0",
            "nexo-mux-enabled=false&nexo-mux-max-inner-conns=4",
            "nexo-mux-enabled=true&nexo-mux-udp443=drop&nexo-mux-max-inner-conns=4",
        ).forEach { suffix -> assertTrue(runCatching { NativeVlessConfigConverter.convert(base + suffix) }.isFailure) }
        assertTrue(runCatching {
            NativeXrayMultiplexPolicy.fromShareParams("trojan", mapOf(
                "nexo-mux-enabled" to "true",
                "nexo-mux-max-inner-conns" to "4",
            ))
        }.isFailure)
        val invalidVmess = """{"add":"node.example","port":"443","id":"123e4567-e89b-12d3-a456-426614174000","nexo-mux-enabled":"true","nexo-mux-max-inner-conns":"-1"}"""
        assertTrue(runCatching {
            NativeVmessConfigConverter.convert(
                "vmess://" + java.util.Base64.getUrlEncoder().withoutPadding()
                    .encodeToString(invalidVmess.toByteArray()),
            )
        }.isFailure)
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
