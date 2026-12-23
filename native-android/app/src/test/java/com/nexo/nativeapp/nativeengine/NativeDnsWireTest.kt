package com.nexo.nativeapp.nativeengine

import java.io.IOException
import org.junit.Assert.assertTrue
import org.junit.Test

class NativeDnsWireTest {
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
    fun rejectsResponseOpcodeAndMultipleQuestions() {
        val response = query().also { it[2] = 0x81.toByte() }
        val multiple = query().also { it[5] = 2 }

        assertInvalid(response)
        assertInvalid(multiple)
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
