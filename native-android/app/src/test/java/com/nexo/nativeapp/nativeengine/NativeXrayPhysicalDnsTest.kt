package com.nexo.nativeapp.nativeengine

import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NativeXrayPhysicalDnsTest {
    @Test
    fun allowsOnlyPinnedEndpointNamesWhenPolicyIsRestricted() {
        val query = dnsQuery("proxy.example.com", type = 1)

        assertTrue(NativeXrayPhysicalDns.isQueryAllowed(query, setOf("proxy.example.com")))
        assertTrue(NativeXrayPhysicalDns.isQueryAllowed(query, setOf("PROXY.EXAMPLE.COM.")))
        assertFalse(NativeXrayPhysicalDns.isQueryAllowed(query, setOf("other.example.com")))
        assertFalse(NativeXrayPhysicalDns.isQueryAllowed(query, emptySet()))
        assertTrue(NativeXrayPhysicalDns.isQueryAllowed(query, null))
    }

    @Test
    fun rejectsOutOfBoundsDnsPacketsEvenWhenPhysicalDnsPolicyIsUnrestricted() {
        assertFalse(NativeXrayPhysicalDns.isQueryAllowed(ByteArray(11), null))
        assertFalse(NativeXrayPhysicalDns.isQueryAllowed(ByteArray(4_097), null))
    }

    @Test
    fun rejectsMultipleQuestionsAndUnexpectedDnsRecords() {
        val multipleQuestions = dnsQuery("proxy.example.com", type = 1).also {
            it[5] = 2
        }
        val additionalRecord = dnsQuery("proxy.example.com", type = 1).also {
            it[11] = 1
        }

        assertFalse(NativeXrayPhysicalDns.isQueryAllowed(multipleQuestions, setOf("proxy.example.com")))
        assertFalse(NativeXrayPhysicalDns.isQueryAllowed(additionalRecord, setOf("proxy.example.com")))
    }

    @Test
    fun addressQueryBuildsIpv4AnswerOnAndroid23To28Fallback() {
        val query = dnsQuery("proxy.example.com", type = 1)
        val response = NativeXrayPhysicalDns.addressQuery(query) {
            listOf(byteArrayOf(192.toByte(), 0, 2, 10), byteArrayOf(1, 2, 3))
        }

        assertEquals(0x8180, u16(response, 2))
        assertEquals(1, u16(response, 4))
        assertEquals(1, u16(response, 6))
        assertEquals(4, u16(response, response.size - 6))
        assertEquals(listOf(192, 0, 2, 10), response.takeLast(4).map { it.toInt() and 255 })
    }

    @Test
    fun addressQueryReturnsNotImplementedForUnsupportedRecordType() {
        val query = dnsQuery("proxy.example.com", type = 15)
        val response = NativeXrayPhysicalDns.addressQuery(query) {
            throw AssertionError("Unsupported record types must not invoke system lookup")
        }

        assertEquals(0x8184, u16(response, 2))
        assertEquals(0, u16(response, 6))
    }

    @Test
    fun addressQueryRejectsMalformedQuestion() {
        val malformed = dnsQuery("proxy.example.com", type = 1).copyOf().apply {
            this[12] = 0x40
        }
        assertTrue(runCatching {
            NativeXrayPhysicalDns.addressQuery(malformed) { emptyList() }
        }.isFailure)
    }

    private fun dnsQuery(host: String, type: Int): ByteArray {
        val output = ByteArrayOutputStream()
        DataOutputStream(output).use { data ->
            data.writeShort(0x1234)
            data.writeShort(0x0100)
            data.writeShort(1)
            data.writeShort(0)
            data.writeShort(0)
            data.writeShort(0)
            host.split('.').forEach { label ->
                val bytes = label.toByteArray(Charsets.US_ASCII)
                data.writeByte(bytes.size)
                data.write(bytes)
            }
            data.writeByte(0)
            data.writeShort(type)
            data.writeShort(1)
        }
        return output.toByteArray()
    }

    private fun u16(bytes: ByteArray, offset: Int): Int =
        ((bytes[offset].toInt() and 255) shl 8) or (bytes[offset + 1].toInt() and 255)
}
