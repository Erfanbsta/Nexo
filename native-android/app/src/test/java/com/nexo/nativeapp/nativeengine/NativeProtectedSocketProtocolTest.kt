package com.nexo.nativeapp.nativeengine

import java.io.ByteArrayInputStream
import java.io.DataInputStream
import java.io.IOException
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NativeProtectedSocketProtocolTest {
    @Test
    fun decodesOnlyTheThreeSourceMatchedCommands() {
        assertEquals(
            NativeProtectedSocketProtocol.Command.HANDSHAKE,
            NativeProtectedSocketProtocol.decodeCommand('H'.code),
        )
        assertEquals(
            NativeProtectedSocketProtocol.Command.PROTECT,
            NativeProtectedSocketProtocol.decodeCommand('P'.code),
        )
        assertEquals(
            NativeProtectedSocketProtocol.Command.DNS,
            NativeProtectedSocketProtocol.decodeCommand('D'.code),
        )
        assertTrue(runCatching { NativeProtectedSocketProtocol.decodeCommand('S'.code) }.isFailure)
        assertTrue(runCatching { NativeProtectedSocketProtocol.decodeCommand(0) }.isFailure)
    }

    @Test
    fun acceptsDnsPayloadWithinUnsignedBigEndianBounds() {
        val payload = ByteArray(12) { it.toByte() }
        val framed = byteArrayOf(0, payload.size.toByte()) + payload

        assertArrayEquals(
            payload,
            NativeProtectedSocketProtocol.readDnsPayload(DataInputStream(ByteArrayInputStream(framed))),
        )
        assertArrayEquals(byteArrayOf(0, 12), NativeProtectedSocketProtocol.encodeDnsLength(12))
        assertArrayEquals(byteArrayOf(16, 0), NativeProtectedSocketProtocol.encodeDnsLength(4_096))
    }

    @Test
    fun rejectsTooShortAndTooLongDnsFramesBeforePayloadRead() {
        for (length in listOf(0, 11, 4_097, 65_535)) {
            val frame = byteArrayOf((length ushr 8).toByte(), length.toByte())
            assertTrue(
                "length $length must be rejected",
                runCatching {
                    NativeProtectedSocketProtocol.readDnsPayload(
                        DataInputStream(ByteArrayInputStream(frame)),
                    )
                }.exceptionOrNull() is IOException,
            )
        }
        assertTrue(runCatching { NativeProtectedSocketProtocol.encodeDnsLength(11) }.isFailure)
        assertTrue(runCatching { NativeProtectedSocketProtocol.encodeDnsLength(4_097) }.isFailure)
    }

    @Test
    fun rejectsTruncatedDnsPayloadAfterValidLengthHeader() {
        val frame = byteArrayOf(0, 20) + ByteArray(7) { it.toByte() }

        assertTrue(
            runCatching {
                NativeProtectedSocketProtocol.readDnsPayload(
                    DataInputStream(ByteArrayInputStream(frame)),
                )
            }.exceptionOrNull() is java.io.EOFException,
        )
    }

    @Test
    fun encodesOnlyValidatedCorrelatedDnsResponses() {
        val query = byteArrayOf(
            0x12, 0x34, 0x01, 0x00,
            0, 1, 0, 0, 0, 0, 0, 0,
            3, 'w'.code.toByte(), 'w'.code.toByte(), 'w'.code.toByte(),
            7, 'e'.code.toByte(), 'x'.code.toByte(), 'a'.code.toByte(), 'm'.code.toByte(),
            'p'.code.toByte(), 'l'.code.toByte(), 'e'.code.toByte(),
            3, 'c'.code.toByte(), 'o'.code.toByte(), 'm'.code.toByte(), 0,
            0, 1, 0, 1,
        )
        val response = query.copyOf().also {
            it[2] = 0x81.toByte()
            it[6] = 0
            it[7] = 1
        }
        val framed = NativeProtectedSocketProtocol.encodeDnsResponse(query, response)

        assertArrayEquals(
            byteArrayOf(0, response.size.toByte()) + response,
            framed,
        )
        val mismatched = response.copyOf().also { it[0] = 0x77 }
        assertTrue(
            runCatching {
                NativeProtectedSocketProtocol.encodeDnsResponse(query, mismatched)
            }.exceptionOrNull() is IOException,
        )
        assertTrue(
            runCatching {
                NativeProtectedSocketProtocol.encodeDnsResponse(query, ByteArray(4_097))
            }.isFailure,
        )
    }

    @Test
    fun readsBoundedDnsResponseAndRejectsInvalidOrTruncatedFrames() {
        val query = byteArrayOf(
            0x12, 0x34, 0x01, 0x00,
            0, 1, 0, 0, 0, 0, 0, 0,
            3, 'w'.code.toByte(), 'w'.code.toByte(), 'w'.code.toByte(),
            7, 'e'.code.toByte(), 'x'.code.toByte(), 'a'.code.toByte(), 'm'.code.toByte(),
            'p'.code.toByte(), 'l'.code.toByte(), 'e'.code.toByte(),
            3, 'c'.code.toByte(), 'o'.code.toByte(), 'm'.code.toByte(), 0,
            0, 1, 0, 1,
        )
        val response = query.copyOf().also {
            it[2] = 0x81.toByte()
            it[6] = 0
            it[7] = 1
        }
        val frame = byteArrayOf(0, response.size.toByte()) + response
        assertArrayEquals(
            response,
            NativeProtectedSocketProtocol.readDnsResponse(
                query, DataInputStream(ByteArrayInputStream(frame)),
            ),
        )
        assertTrue(
            runCatching {
                NativeProtectedSocketProtocol.readDnsResponse(
                    query, DataInputStream(ByteArrayInputStream(byteArrayOf(0, 20) + ByteArray(5))),
                )
            }.exceptionOrNull() is java.io.EOFException,
        )
        assertTrue(
            runCatching {
                NativeProtectedSocketProtocol.readDnsResponse(
                    query, DataInputStream(ByteArrayInputStream(byteArrayOf(16, 1))),
                )
            }.exceptionOrNull() is IOException,
        )
    }

    @Test
    fun enforcesExactAncillaryDescriptorCardinalityForEachCommand() {
        val handshake = NativeProtectedSocketProtocol.Command.HANDSHAKE
        val protect = NativeProtectedSocketProtocol.Command.PROTECT
        val dns = NativeProtectedSocketProtocol.Command.DNS

        assertTrue(NativeProtectedSocketProtocol.acceptsDescriptorCount(handshake, 1))
        assertFalse(NativeProtectedSocketProtocol.acceptsDescriptorCount(handshake, 0))
        assertFalse(NativeProtectedSocketProtocol.acceptsDescriptorCount(handshake, 2))
        assertTrue(NativeProtectedSocketProtocol.acceptsDescriptorCount(protect, 1))
        assertFalse(NativeProtectedSocketProtocol.acceptsDescriptorCount(protect, 0))
        assertFalse(NativeProtectedSocketProtocol.acceptsDescriptorCount(protect, 2))
        assertTrue(NativeProtectedSocketProtocol.acceptsDescriptorCount(dns, 0))
        assertFalse(NativeProtectedSocketProtocol.acceptsDescriptorCount(dns, 1))
        assertFalse(NativeProtectedSocketProtocol.acceptsDescriptorCount(dns, 2))
    }

    @Test
    fun onlyExplicitPositiveAckCountsAsProtected() {
        assertTrue(NativeProtectedSocketProtocol.isPositiveProtectionAck('1'.code))
        assertFalse(NativeProtectedSocketProtocol.isPositiveProtectionAck('0'.code))
        assertFalse(NativeProtectedSocketProtocol.isPositiveProtectionAck(-1))
        assertFalse(NativeProtectedSocketProtocol.isPositiveProtectionAck('Y'.code))
    }
}
