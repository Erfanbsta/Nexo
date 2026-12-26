package com.nexo.nativeapp.nativeengine

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NativeLibXrayApiTest {
    @Test
    fun sendsVersionedPingBatchRequestAndMapsPerOutboundFailures() {
        var captured: JSONObject? = null
        val api = NativeLibXrayApi { raw ->
            captured = JSONObject(raw)
            """{"success":true,"data":{"results":[{"success":true,"delay":87},{"success":false,"delay":-1,"error":"timeout"}]}}"""
        }

        val result = api.pingBatch(
            listOf(
                NativeXrayPingTarget("""{"outbounds":[{"tag":"edge-a","protocol":"vless"}]}""", "edge-a"),
                NativeXrayPingTarget("""{"outbounds":[{"tag":"edge-b","protocol":"trojan"}]}""", "edge-b"),
            ),
        )

        assertEquals(listOf(87L, -1L), result)
        val request = requireNotNull(captured)
        assertEquals(3, request.getInt("apiVersion"))
        assertEquals("pingBatch", request.getString("method"))
        val payload = request.getJSONObject("payload")
        assertEquals(8, payload.getInt("timeout"))
        assertTrue(!payload.optBoolean("warm"))
        assertEquals(2, payload.getJSONArray("configs").length())
        assertEquals("edge-b", payload.getJSONArray("configs").getJSONObject(1).getString("outboundTag"))
    }

    @Test
    fun validatesConfigsThroughTheOfficialTestXrayMethod() {
        var captured: JSONObject? = null
        val api = NativeLibXrayApi { raw ->
            captured = JSONObject(raw)
            """{"success":true,"data":{}}"""
        }
        val json = """{"outbounds":[{"tag":"proxy","protocol":"vless"}]}"""

        api.testXray(json)

        val request = requireNotNull(captured)
        assertEquals(3, request.getInt("apiVersion"))
        assertEquals("testXray", request.getString("method"))
        assertEquals(json, request.getJSONObject("payload").getString("xrayJson"))
    }

    @Test
    fun rejectsBatchesLargerThanTheUpstreamFiveConfigLimit() {
        val api = NativeLibXrayApi { error("Invoker must not be called for an invalid batch.") }
        val targets = (1..6).map {
            NativeXrayPingTarget("""{"outbounds":[{"tag":"p$it","protocol":"vless"}]}""", "p$it")
        }
        assertTrue(runCatching { api.pingBatch(targets) }.isFailure)
    }
}
