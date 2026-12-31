package com.nexo.nativeapp.nativeengine

import java.io.IOException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NativeDnsWireTest {
    @Test
    fun enforcesSharedDnsMessageSizeBounds() {
        assertInvalid(ByteArray(NativeDnsWire.MIN_MESSAGE_BYTES - 1))
        assertInvalid(ByteArray(NativeDnsWire.MAX_MESSAGE_BYTES + 1))
        assertTrue(runCatching { NativeDnsWire.validateQuery(query()) }.isSuccess)
    }

    @Test
    fun acceptsStandardSingleQuestionInClassQuery() {
        assertTrue(runCatching { NativeDnsWire.validateQuery(query()) }.isSuccess)
    }

    @Test
    fun acceptsCorrelatedDnsResponseAndRejectsMismatches() {
        val query = query()
        val response = query.copyOf().also { it[2] = 0x81.toByte(); it[6] = 0; it[7] = 1 }
        assertTrue(runCatching { NativeDnsWire.validateResponse(query, response) }.isSuccess)

        val wrongId = response.copyOf().also { it[0] = 0x56 }
        val wrongQuestion = response.copyOf().also { it[13] = 'a'.code.toByte() }
        val truncated = response.copyOf().also { it[2] = 0x83.toByte() }

        assertTrue(runCatching { NativeDnsWire.validateResponse(query, wrongId) }.isFailure)
        assertTrue(runCatching { NativeDnsWire.validateResponse(query, wrongQuestion) }.isFailure)
        assertTrue(runCatching { NativeDnsWire.validateResponse(query, truncated) }.isFailure)
    }

    @Test
    fun extractsAbsoluteAsciiHostnamesForAAndAaaaQueries() {
        val a = NativeDnsWire.parseQuestion(query())
        assertEquals("www.example.com.", a.hostname)
        assertEquals(1, a.type)

        val aaaaQuery = query().also {
            it[it.size - 4] = 0
            it[it.size - 3] = 28
        }
        val aaaa = NativeDnsWire.parseQuestion(aaaaQuery)
        assertEquals("www.example.com.", aaaa.hostname)
        assertEquals(28, aaaa.type)
    }

    @Test
    fun leavesUnsupportedRecordTypesUnresolvedAndRejectsUnsafeHostLabels() {
        val unsupported = query().also {
            it[it.size - 4] = 0
            it[it.size - 3] = 65
        }
        val parsed = NativeDnsWire.parseQuestion(unsupported)
        assertEquals("", parsed.hostname)
        assertEquals(65, parsed.type)

        val underscore = query().also { it[13] = '_'.code.toByte() }
        val leadingHyphen = query().also { it[13] = '-'.code.toByte() }
        assertTrue(runCatching { NativeDnsWire.parseQuestion(underscore) }.exceptionOrNull() is IOException)
        assertTrue(runCatching { NativeDnsWire.parseQuestion(leadingHyphen) }.exceptionOrNull() is IOException)
    }

    @Test
    fun rejectsResponseOpcodeAndMultipleQuestions() {
        val response = query().also { it[2] = 0x81.toByte() }
        val multiple = query().also { it[5] = 2 }

        assertInvalid(response)
        assertInvalid(multiple)
    }

    @Test
    fun serverFailureResponsePreservesQuestionAndTransactionId() {
        val query = query()
        val response = NativeDnsWire.serverFailureResponse(query)

        NativeDnsWire.validateResponse(query, response)
        assertEquals(0x81, response[2].toInt() and 0xff)
        assertEquals(0x82, response[3].toInt() and 0xff)
        assertEquals(0, response[6].toInt() and 0xff)
        assertEquals(0, response[7].toInt() and 0xff)
        assertTrue(query.copyOfRange(12, query.size).contentEquals(response.copyOfRange(12, response.size)))
    }

    @Test
    fun serverFailureResponseRejectsMalformedQueries() {
        assertTrue(runCatching {
            NativeDnsWire.serverFailureResponse(byteArrayOf(0, 1, 1, 0))
        }.exceptionOrNull() is IOException)
    }

    @Test
    fun acceptsOneValidEdnsOptRecordButRejectsMalformedAdditionalData() {
        val ednsQuery = query().also { it[11] = 1 } + byteArrayOf(
            0, 0, 41, 4, 0xd0.toByte(), // root owner, OPT, UDP payload 1232
            0, 0, 0x80.toByte(), 0, // EDNS version 0, DO flag
            0, 0, // no options
        )
        val missingOptRecord = query().also { it[11] = 1 }
        val malformedOptLength = query().also { it[11] = 1 } + byteArrayOf(
            0, 0, 41, 4, 0xd0.toByte(),
            0, 0, 0, 0,
            0, 4, // claims four option bytes that are absent
        )
        val trailingData = query() + byteArrayOf(0, 0, 0, 0)

        assertTrue(runCatching { NativeDnsWire.validateQuery(ednsQuery) }.isSuccess)
        assertInvalid(missingOptRecord)
        assertInvalid(malformedOptLength)
        assertInvalid(trailingData)
    }

    @Test
    fun rejectsCompressedAndTruncatedQuestionNames() {
        val compressed = query().also { it[12] = 0xc0.toByte(); it[13] = 12 }
        val truncated = query().copyOf(14)

        assertInvalid(compressed)
        assertInvalid(truncated)
    }

    @Test
    fun rejectsInvalidLabelAndNonInternetQuestionClass() {
        val invalidLabel = query().also { it[12] = 64 }
        val nonInternet = query().also { it[query().size - 1] = 3 }

        assertInvalid(invalidLabel)
        assertInvalid(nonInternet)
    }

    private fun assertInvalid(message: ByteArray) {
        val failure = runCatching { NativeDnsWire.validateQuery(message) }.exceptionOrNull()
        assertTrue(failure is IOException)
    }

    private fun query(): ByteArray = byteArrayOf(
        0x12, 0x34, 0x01, 0x00, // ID, RD query flags
        0, 1, 0, 0, 0, 0, 0, 0, // QD=1, AN/NS/AR=0
        3, 'w'.code.toByte(), 'w'.code.toByte(), 'w'.code.toByte(),
        7, 'e'.code.toByte(), 'x'.code.toByte(), 'a'.code.toByte(), 'm'.code.toByte(),
        'p'.code.toByte(), 'l'.code.toByte(), 'e'.code.toByte(),
        3, 'c'.code.toByte(), 'o'.code.toByte(), 'm'.code.toByte(), 0,
        0, 1, 0, 1, // A, IN
    )
}
