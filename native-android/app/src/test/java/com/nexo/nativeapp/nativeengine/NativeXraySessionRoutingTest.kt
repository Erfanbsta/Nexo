package com.nexo.nativeapp.nativeengine

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NativeXraySessionRoutingTest {
    @Test
    fun generatedSessionIngressRuleIsFirstEvenWhenUserHasCatchAllRules() {
        val assembled = NativeXrayConfigAssembler(portAllocator = { 24_399 }).assemble(
            """{
                "inbounds":[{"tag":"user-in","protocol":"socks","port":1080}],
                "outbounds":[
                    {"tag":"proxy","protocol":"vless"},
                    {"tag":"direct","protocol":"freedom"},
                    {"tag":"block","protocol":"blackhole"}
                ],
                "routing":{"rules":[
                    {"type":"field","outboundTag":"direct"},
                    {"type":"field","domain":["blocked.example"],"outboundTag":"block"}
                ]}
            }"""
        )
        val root = JSONObject(assembled.json)
        val rules = root.getJSONObject("routing").getJSONArray("rules")
        val generatedInboundTag = root.getJSONArray("inbounds").getJSONObject(1).getString("tag")

        assertEquals(generatedInboundTag, rules.getJSONObject(0).getJSONArray("inboundTag").getString(0))
        assertTrue(rules.getJSONObject(0).getString("outboundTag").startsWith("nexo-system-dns-"))
        assertEquals("direct", rules.getJSONObject(1).getString("outboundTag"))
        assertEquals("blocked.example", rules.getJSONObject(2).getJSONArray("domain").getString(0))
        assertEquals("block", rules.getJSONObject(2).getString("outboundTag"))
        val fallback = rules.getJSONObject(rules.length() - 1)
        assertEquals(generatedInboundTag, fallback.getJSONArray("inboundTag").getString(0))
        assertEquals("proxy", fallback.getString("outboundTag"))
    }

    @Test
    fun generatedIngressRuleIsInsertedWithoutReorderingExistingRules() {
        val assembled = NativeXrayConfigAssembler(portAllocator = { 24_400 }).assemble(
            """{
                "outbounds":[{"tag":"proxy","protocol":"vless"}],
                "routing":{"rules":[
                    {"type":"field","domain":["one.example"],"outboundTag":"direct"},
                    {"type":"field","domain":["two.example"],"outboundTag":"block"},
                    {"type":"field","ip":["1.1.1.1"],"outboundTag":"direct"}
                ]}
            }"""
        )
        val rules = JSONObject(assembled.json).getJSONObject("routing").getJSONArray("rules")

        assertEquals(5, rules.length())
        assertEquals("one.example", rules.getJSONObject(1).getJSONArray("domain").getString(0))
        assertEquals("two.example", rules.getJSONObject(2).getJSONArray("domain").getString(0))
        assertEquals("1.1.1.1", rules.getJSONObject(3).getJSONArray("ip").getString(0))
    }
    @Test
    fun generatedSessionIngressUsesProxyOutboundWhenDirectIsListedFirst() {
        val assembled = NativeXrayConfigAssembler(portAllocator = { 24_401 }).assemble(
            """{
                "outbounds":[
                    {"tag":"direct","protocol":"freedom"},
                    {"tag":"secure-proxy","protocol":"vless"},
                    {"tag":"block","protocol":"blackhole"}
                ],
                "routing":{"rules":[]}
            }"""
        )
        val rules = JSONObject(assembled.json).getJSONObject("routing").getJSONArray("rules")

        assertEquals("secure-proxy", rules.getJSONObject(rules.length() - 1).getString("outboundTag"))
    }

}
