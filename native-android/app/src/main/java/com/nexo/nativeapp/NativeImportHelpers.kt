package com.nexo.nativeapp

import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction

internal fun decodeUtf8Strict(bytes: ByteArray, errorMessage: String): String = try {
    Charsets.UTF_8.newDecoder()
        .onMalformedInput(CodingErrorAction.REPORT)
        .onUnmappableCharacter(CodingErrorAction.REPORT)
        .decode(ByteBuffer.wrap(bytes))
        .toString()
} catch (failure: Exception) {
    throw IllegalArgumentException(errorMessage, failure)
}


/** Erases the temporary file-import buffer that may contain profile credentials. */
internal private class WipingByteArrayOutputStream : java.io.ByteArrayOutputStream() {
    fun wipe() {
        buf.fill(0)
        reset()
    }
}
