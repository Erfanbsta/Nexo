package com.nexo.nativeapp.nativeengine

import java.io.IOException

/**
 * Strict DNS wire checks before a future physical-Network resolver sees broker bytes.
 * This validates a single uncompressed question and response correlation only; it
 * deliberately does not resolve names or authorize returning answers.
 */
internal object NativeDnsWire {
    fun validateQuery(message: ByteArray) {
        validateMessageSize(message)
        val flags = u16(message, 2)
        if ((flags and 0x8000) != 0 || (flags and 0x7800) != 0) {
            throw IOException("DNS broker accepts standard queries only.")
        }
        if ((flags and 0x0100) == 0 || (flags and 0x0040) != 0) {
            throw IOException("DNS query recursion/reserved flags are invalid.")
        }
        if (u16(message, 4) != 1 || u16(message, 6) != 0 || u16(message, 8) != 0) {
            throw IOException("DNS query must contain exactly one question and no answers.")
        }
        questionEnd(message)
    }

    /** Reject mismatched, truncated, malformed or unrelated DNS responses. */
    fun validateResponse(query: ByteArray, response: ByteArray) {
        validateQuery(query)
        validateMessageSize(response)
        val flags = u16(response, 2)
        if ((flags and 0x8000) == 0 || (flags and 0x7800) != (u16(query, 2) and 0x7800)) {
            throw IOException("DNS resolver response bit/opcode does not match query.")
        }
        if ((flags and 0x0200) != 0) throw IOException("Truncated DNS response is not accepted.")
        if (u16(response, 0) != u16(query, 0)) throw IOException("DNS response transaction ID mismatch.")
        if (u16(response, 4) != 1) throw IOException("DNS response must echo exactly one question.")
        val queryEnd = questionEnd(query)
        val responseEnd = questionEnd(response)
        if (queryEnd - 12 != responseEnd - 12 ||
            !query.copyOfRange(12, queryEnd).contentEquals(response.copyOfRange(12, responseEnd))) {
            throw IOException("DNS response question does not match the original query.")
        }
        if (responseEnd != response.size && response.size < responseEnd + 1) {
            throw IOException("DNS response section is malformed.")
        }
    }

    private fun validateMessageSize(message: ByteArray) {
        if (message.size !in NativeProtectedSocketProtocol.MIN_DNS_MESSAGE_BYTES..
            NativeProtectedSocketProtocol.MAX_DNS_MESSAGE_BYTES
        ) throw IOException("DNS message size is invalid.")
    }

    private fun questionEnd(message: ByteArray): Int {
        var cursor = 12
        var expandedNameBytes = 1
        while (true) {
            if (cursor >= message.size) throw IOException("DNS question name is truncated.")
            val labelLength = message[cursor++].toInt() and 0xff
            if (labelLength == 0) break
            if ((labelLength and 0xc0) != 0 || labelLength > 63) {
                throw IOException("DNS question name compression or label length is invalid.")
            }
            if (cursor + labelLength > message.size) {
                throw IOException("DNS question label is truncated.")
            }
            expandedNameBytes += labelLength + 1
            if (expandedNameBytes > 255) throw IOException("DNS question name is too long.")
            cursor += labelLength
        }
        if (cursor + 4 > message.size) throw IOException("DNS question type/class is truncated.")
        val questionType = u16(message, cursor)
        val questionClass = u16(message, cursor + 2)
        if (questionType == 0 || questionClass != 1) {
            throw IOException("DNS broker accepts nonzero IN-class questions only.")
        }
        return cursor + 4
    }

    private fun u16(bytes: ByteArray, offset: Int): Int =
        ((bytes[offset].toInt() and 0xff) shl 8) or (bytes[offset + 1].toInt() and 0xff)
}
