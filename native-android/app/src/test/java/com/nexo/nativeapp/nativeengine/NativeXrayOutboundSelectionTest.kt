package com.nexo.nativeapp.nativeengine

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test

class NativeXrayOutboundSelectionTest {
    @Test
    fun skipsDnsAndLoopbackOutboundsWhenChoosingSessionProxy() {
        val assembled = NativeXrayConfigAssembler().assemble(
            """{
                "outbounds":[
                    {"tag":"dns-out","protocol":"dns"},
                    {"tag":"local-loop","protocol":"loopback"},
                    {"tag":"secure-proxy","protocol":"vless"},
                    {"tag":"direct","protocol":"freedom"}
                ]
            }"""
        )
        val rules = JSONObject(assembled.json).getJSONObject("routing").getJSONArray("rules")
        assertEquals("secure-proxy", rules.getJSONObject(rules.length() - 1).getString("outboundTag"))
    }

    @Test
    fun rejectsConfigWithoutProxyCapableOutboundInsteadOfSilentlyRoutingDirect() {
        val result = runCatching {
            NativeXrayConfigAssembler().assemble(
                """{
                    "outbounds":[
                        {"tag":"direct","protocol":"freedom"},
                        {"tag":"block","protocol":"blackhole"}
                    ]
                }"""
            )
        }
        assertEquals(true, result.isFailure)
    }

    @Test
    fun outboundProtocolMatchingIsCaseInsensitive() {
        val assembled = NativeXrayConfigAssembler().assemble(
            """{
                "outbounds":[
                    {"tag":"direct","protocol":"FREEDOM"},
                    {"tag":"proxy","protocol":"VLESS"}
                ]
            }"""
        )
        val rules = JSONObject(assembled.json).getJSONObject("routing").getJSONArray("rules")
        assertEquals("proxy", rules.getJSONObject(rules.length() - 1).getString("outboundTag"))
    }
    @Test
    fun rejectsOutboundWithoutProtocol() {
        val result = runCatching {
            NativeXrayConfigAssembler().assemble(
                """{"outbounds":[{"tag":"broken"}]}"""
            )
        }
        assertEquals(true, result.isFailure)
    }

    @Test
    fun rejectsDuplicateOutboundTagsBeforeBuildingSessionRoute() {
        val result = runCatching {
            NativeXrayConfigAssembler().assemble(
                """{"outbounds":[{"tag":"same","protocol":"vless"},{"tag":"same","protocol":"freedom"}]}"""
            )
        }
        assertEquals(true, result.isFailure)
    }
}
