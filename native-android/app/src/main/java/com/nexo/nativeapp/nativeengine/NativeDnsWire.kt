package com.nexo.nativeapp.nativeengine

import java.io.IOException

/**
 * Strict DNS wire checks at the broker/resolver boundary.
 * This validates a single uncompressed question and response correlation only; it
 * deliberately does not resolve names or authorize returning answers by itself.
 */
internal object NativeDnsWire {
    internal const val MIN_MESSAGE_BYTES = 12
    internal const val MAX_MESSAGE_BYTES = 4 * 1024

    data class Question(val hostname: String, val type: Int, val end: Int)

    /**
     * Extracts the single validated question for Android's hostname resolver.
     * A/AAAA names are restricted to conventional ASCII host labels and made
     * absolute so Android search domains cannot rewrite the requested name.
     * Other IN record types remain valid protocol queries but are not resolved
     * through getAllByName().
     */
    fun parseQuestion(message: ByteArray): Question {
        validateQuery(message)
        var cursor = 12
        val labels = ArrayList<String>()
        while (true) {
            val length = message[cursor++].toInt() and 0xff
            if (length == 0) break
            labels += String(message, cursor, length, Charsets.US_ASCII)
            cursor += length
        }
        val type = u16(message, cursor)
        val hostname = if (type == TYPE_A || type == TYPE_AAAA) {
            if (labels.isEmpty() || labels.any { !HOST_LABEL.matches(it) }) {
                throw IOException("DNS hostname cannot be represented safely by Android's resolver.")
            }
            labels.joinToString(".", postfix = ".")
        } else {
            ""
        }
        return Question(hostname, type, cursor + 4)
    }

    fun validateQuery(message: ByteArray) {
        validateMessageSize(message)
        val flags = u16(message, 2)
        if ((flags and 0x8000) != 0 || (flags and 0x7800) != 0) {
            throw IOException("DNS broker accepts standard queries only.")
        }
        if ((flags and 0x0100) == 0 || (flags and 0x0040) != 0) {
            throw IOException("DNS query recursion/reserved flags are invalid.")
        }
        if (u16(message, 4) != 1 || u16(message, 6) != 0 ||
            u16(message, 8) != 0 || u16(message, 10) !in 0..1
        ) {
            throw IOException("DNS query must contain one question, no answers/authority and at most one EDNS record.")
        }
        val endOfQuestion = questionEnd(message)
        if (u16(message, 10) == 0) {
            if (endOfQuestion != message.size) {
                throw IOException("DNS query contains unsupported trailing resource data.")
            }
        } else {
            validateEdnsOptRecord(message, endOfQuestion)
        }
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
    }

    /**
     * Builds a correlated SERVFAIL response for a syntactically valid query.
     * The original question and transaction ID are retained; malformed requests
     * still fail validation and are never reflected back to the sender.
     */
    fun serverFailureResponse(query: ByteArray): ByteArray {
        validateQuery(query)
        val end = questionEnd(query)
        val output = java.io.ByteArrayOutputStream(end)
        java.io.DataOutputStream(output).use { out ->
            out.writeShort(u16(query, 0))
            out.writeShort(0x8182) // QR + RD + RA + SERVFAIL
            out.writeShort(1)
            out.writeShort(0)
            out.writeShort(0)
            out.writeShort(0)
            out.write(query, 12, end - 12)
        }
        return output.toByteArray().also { validateResponse(query, it) }
    }

    /**
     * Accept one well-formed EDNS0 OPT record. Android's resolver does not need
     * client EDNS options, so they are bounded and validated but never forwarded.
     * Other additional records and non-root/compressed OPT owners are rejected.
     */
    private fun validateEdnsOptRecord(message: ByteArray, start: Int) {
        var cursor = start
        if (cursor >= message.size || message[cursor++].toInt() != 0) {
            throw IOException("DNS additional section must contain a root-owned EDNS OPT record.")
        }
        if (cursor + 10 > message.size || u16(message, cursor) != TYPE_OPT) {
            throw IOException("DNS additional record is not a valid EDNS OPT record.")
        }
        val udpPayloadSize = u16(message, cursor + 2)
        val version = message[cursor + 5].toInt() and 0xff
        val flags = u16(message, cursor + 6)
        val dataLength = u16(message, cursor + 8)
        if (udpPayloadSize < MIN_EDNS_UDP_PAYLOAD || version != 0 || (flags and 0x7fff) != 0) {
            throw IOException("DNS EDNS version, flags or UDP payload size are unsupported.")
        }
        cursor += 10
        val end = cursor + dataLength
        if (end != message.size) throw IOException("DNS EDNS option length is invalid.")
        var optionCount = 0
        while (cursor < end) {
            if (cursor + 4 > end) throw IOException("DNS EDNS option header is truncated.")
            val optionLength = u16(message, cursor + 2)
            cursor += 4
            if (cursor + optionLength > end) throw IOException("DNS EDNS option data is truncated.")
            cursor += optionLength
            optionCount++
            if (optionCount > MAX_EDNS_OPTIONS) throw IOException("DNS query contains too many EDNS options.")
        }
    }

    private fun validateMessageSize(message: ByteArray) {
        if (message.size !in MIN_MESSAGE_BYTES..MAX_MESSAGE_BYTES) throw IOException("DNS message size is invalid.")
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

    private val HOST_LABEL = Regex("[A-Za-z0-9](?:[A-Za-z0-9-]{0,61}[A-Za-z0-9])?")
    private const val TYPE_A = 1
    private const val TYPE_AAAA = 28
    private const val TYPE_OPT = 41
    private const val MIN_EDNS_UDP_PAYLOAD = 512
    private const val MAX_EDNS_OPTIONS = 16

    private fun u16(bytes: ByteArray, offset: Int): Int =
        ((bytes[offset].toInt() and 0xff) shl 8) or (bytes[offset + 1].toInt() and 0xff)
}
