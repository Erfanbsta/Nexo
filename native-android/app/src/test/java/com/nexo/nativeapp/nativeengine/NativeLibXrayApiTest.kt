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
    fun rejectsSuccessfulPingResultWithoutNumericDelay() {
        val api = NativeLibXrayApi {
            """{"success":true,"data":{"results":[{"success":true}]}}"""
        }

        val failure = runCatching {
            api.pingBatch(
                listOf(NativeXrayPingTarget("""{"outbounds":[{"tag":"p","protocol":"vless"}]}""", "p")),
            )
        }.exceptionOrNull()

        assertTrue(failure is IllegalStateException)
        assertTrue(failure?.message.orEmpty().contains("numeric delay"))
    }

    @Test
    fun rejectsMalformedSuccessFieldInsteadOfCoercingIt() {
        val api = NativeLibXrayApi {
            """{"success":true,"data":{"results":[{"success":"true","delay":0}]}}"""
        }

        val failure = runCatching {
            api.pingBatch(
                listOf(NativeXrayPingTarget("""{"outbounds":[{"tag":"p","protocol":"vless"}]}""", "p")),
            )
        }.exceptionOrNull()

        assertTrue(failure is IllegalStateException)
        assertTrue(failure?.message.orEmpty().contains("boolean success"))
    }

    @Test
    fun rejectsNegativeOrFractionalSuccessfulPingDelay() {
        listOf(-1, 12.5).forEach { invalidDelay ->
            val api = NativeLibXrayApi {
                """{"success":true,"data":{"results":[{"success":true,"delay":$invalidDelay}]}}"""
            }

            val failure = runCatching {
                api.pingBatch(
                    listOf(NativeXrayPingTarget("""{"outbounds":[{"tag":"p","protocol":"vless"}]}""", "p")),
                )
            }.exceptionOrNull()

            assertTrue(failure is IllegalStateException)
            assertTrue(failure?.message.orEmpty().contains("invalid successful pingBatch delay"))
        }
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

    @Test
    fun rejectsConfigOverTwoMiBUtf8BeforeCallingTheNativeBinding() {
        var invoked = false
        val api = NativeLibXrayApi {
            invoked = true
            """{"success":true,"data":{"version":"26.12.22"}}"""
        }

        val oversizedConfig = "é".repeat(NativeLibXrayApi.MAX_INVOKE_ENVELOPE_BYTES / 2 + 32)
        val failure = runCatching { api.testXray(oversizedConfig) }.exceptionOrNull()

        assertTrue(failure is IllegalArgumentException)
        assertTrue(failure?.message.orEmpty().contains("2 MiB"))
        assertTrue(!invoked)
    }

    @Test
    fun rejectsOversizedNativeResponseBeforeJsonParsing() {
        val api = NativeLibXrayApi {
            " ".repeat(NativeLibXrayApi.MAX_INVOKE_ENVELOPE_BYTES + 1)
        }

        val failure = runCatching { api.xrayVersion() }.exceptionOrNull()

        assertTrue(failure is IllegalStateException)
        assertTrue(failure?.message.orEmpty().contains("16 MiB"))
    }

    @Test
    fun rejectsSuccessfulEnvelopeWithoutDataObject() {
        val api = NativeLibXrayApi { """{"success":true,"data":null,"error":""}""" }

        val failure = runCatching { api.xrayVersion() }.exceptionOrNull()

        assertTrue(failure is IllegalStateException)
        assertTrue(failure?.message.orEmpty().contains("invalid success envelope"))
    }


    @Test
    fun rejectsBlankConfigBeforeCallingNativeBinding() {
        var invoked = false
        val api = NativeLibXrayApi {
            invoked = true
            """{"success":true,"data":{}}"""
        }
        val failure = runCatching { api.testXray("  ") }.exceptionOrNull()
        assertTrue(failure is IllegalArgumentException)
        assertTrue(failure?.message.orEmpty().contains("must not be blank"))
        assertTrue(!invoked)
    }

    @Test
    fun rejectsConfigOverTwoMiBBeforeCallingNativeBinding() {
        var invoked = false
        val api = NativeLibXrayApi {
            invoked = true
            """{"success":true,"data":{}}"""
        }
        val oversized = "é".repeat(NativeLibXrayApi.MAX_XRAY_CONFIG_BYTES / 2 + 1)
        val failure = runCatching { api.testXray(oversized) }.exceptionOrNull()
        assertTrue(failure is IllegalArgumentException)
        assertTrue(failure?.message.orEmpty().contains("2 MiB"))
        assertTrue(!invoked)
    }

    @Test
    fun rejectsBlankPingBatchConfigBeforeCallingNativeBinding() {
        var invoked = false
        val api = NativeLibXrayApi {
            invoked = true
            """{"success":true,"data":{"results":[{"success":true,"delay":1}]}}"""
        }

        val failure = runCatching {
            api.pingBatch(listOf(NativeXrayPingTarget(" ", "proxy")))
        }.exceptionOrNull()

        assertTrue(failure is IllegalArgumentException)
        assertTrue(failure?.message.orEmpty().contains("must not be blank"))
        assertTrue(!invoked)
    }

    @Test
    fun rejectsOversizedPingBatchConfigBeforeCallingNativeBinding() {
        var invoked = false
        val api = NativeLibXrayApi {
            invoked = true
            """{"success":true,"data":{"results":[{"success":true,"delay":1}]}}"""
        }
        val oversized = "é".repeat(NativeLibXrayApi.MAX_XRAY_CONFIG_BYTES / 2 + 1)

        val failure = runCatching {
            api.pingBatch(listOf(NativeXrayPingTarget(oversized, "proxy")))
        }.exceptionOrNull()

        assertTrue(failure is IllegalArgumentException)
        assertTrue(failure?.message.orEmpty().contains("2 MiB"))
        assertTrue(!invoked)
    }

}
