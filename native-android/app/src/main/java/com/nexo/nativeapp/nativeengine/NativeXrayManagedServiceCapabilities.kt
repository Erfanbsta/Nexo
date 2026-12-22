package com.nexo.nativeapp.nativeengine

import org.json.JSONObject
import org.json.JSONTokener
import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction

/** Strict parser for the pinned Xray Android runtime's native-services capability reply. */
internal object NativeXrayManagedServiceCapabilities {
    const val GEODATA = 1

    fun parse(output: ByteArray?): Int {
        if (output == null || output.size > MAX_OUTPUT_BYTES) return 0
        return try {
        val text = Charsets.UTF_8.newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
            .decode(ByteBuffer.wrap(output))
            .toString()
        val fields = FIELD_PATTERN.findAll(text).map { it.groupValues[1] }.toList()
        val parser = JSONTokener(text)
        val value = parser.nextValue() as? JSONObject
        if (
            value == null ||
            fields.size != REQUIRED_FIELDS.size ||
            fields.toSet() != REQUIRED_FIELDS ||
            parser.nextClean() != '\u0000' ||
            value.keys().asSequence().toSet() != REQUIRED_FIELDS ||
            value.opt("stage") != "capabilities" ||
            value.opt("code") !is Int ||
            value.opt("code") != 0 ||
            value.opt("managed_service_lifetimes") !is Int
        ) {
            0
        } else {
            value.getInt("managed_service_lifetimes").takeIf { it in 0..MAX_CAPABILITY_MASK } ?: 0
        }
        } catch (_: Exception) {
            0
        }
    }

    private const val MAX_OUTPUT_BYTES = 4_096
    private const val MAX_CAPABILITY_MASK = 7
    private val REQUIRED_FIELDS = setOf("stage", "code", "managed_service_lifetimes")
    private val FIELD_PATTERN = Regex("\"(stage|code|managed_service_lifetimes)\"\\s*:")
}
