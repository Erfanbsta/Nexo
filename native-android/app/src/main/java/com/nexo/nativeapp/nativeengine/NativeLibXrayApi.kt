package com.nexo.nativeapp.nativeengine

import org.json.JSONArray
import org.json.JSONObject

/**
 * Narrow, versioned boundary around the official XTLS/libXray Android binding.
 * The generated gomobile API is invoked reflectively so this app source remains
 * independent from generated Java symbol details; the pinned AAR is still a
 * required packaged runtime dependency.
 */
internal class NativeLibXrayApi(
    private val invokeRaw: (String) -> String = ::invokeOfficialLibXray,
) {
    fun pingBatch(targets: List<NativeXrayPingTarget>): List<Long> {
        require(targets.isNotEmpty() && targets.size <= MAX_BATCH_SIZE) {
            "libXray pingBatch accepts between one and five outbound configs."
        }
        val configs = JSONArray()
        targets.forEach { target ->
            require(target.xrayJson.isNotBlank() && target.outboundTag.isNotBlank())
            configs.put(
                JSONObject()
                    .put("xrayJson", target.xrayJson)
                    .put("outboundTag", target.outboundTag),
            )
        }
        val payload = JSONObject()
            .put("configs", configs)
            .put("timeout", TIMEOUT_SECONDS)
            .put("url", PROBE_URL)
            .put("warm", true)
        val request = JSONObject()
            .put("apiVersion", API_VERSION)
            .put("method", "pingBatch")
            .put("payload", payload)

        val response = JSONObject(invokeRaw(request.toString()))
        check(response.optBoolean("success")) {
            response.optString("error").ifBlank { "The official Xray latency probe failed." }
        }
        val results = response.optJSONObject("data")?.optJSONArray("results")
            ?: error("libXray returned no pingBatch results.")
        check(results.length() == targets.size) {
            "libXray returned an incomplete pingBatch result set."
        }
        return List(results.length()) { index ->
            val item = results.getJSONObject(index)
            if (item.optBoolean("success")) item.optLong("delay", UNREACHABLE)
            else UNREACHABLE
        }
    }

    private companion object {
        const val API_VERSION = 3
        const val MAX_BATCH_SIZE = 5
        const val TIMEOUT_SECONDS = 8
        const val PROBE_URL = "https://www.google.com/generate_204"
        const val UNREACHABLE = -1L
    }
}

internal data class NativeXrayPingTarget(
    val xrayJson: String,
    val outboundTag: String,
)

private fun invokeOfficialLibXray(requestJson: String): String {
    val binding = Class.forName("libXray.LibXray")
    val invoke = binding.getMethod("invoke", String::class.java)
    return invoke.invoke(null, requestJson) as? String
        ?: error("The official libXray binding returned an invalid response.")
}
