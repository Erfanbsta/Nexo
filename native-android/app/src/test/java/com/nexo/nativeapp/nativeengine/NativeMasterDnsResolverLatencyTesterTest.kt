package com.nexo.nativeapp.nativeengine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NativeMasterDnsResolverLatencyTesterTest {
    @Test
    fun buildsDnsAQueryForOneQuestion() {
        val query = NativeMasterDnsResolverLatencyTester.buildDnsQuery(0x1234, "ping.example.com")
        assertEquals(0x12, query[0].toInt() and 0xff)
        assertEquals(0x34, query[1].toInt() and 0xff)
        assertEquals(0x01, query[2].toInt() and 0xff) // recursion desired
        assertEquals(0x01, query[5].toInt() and 0xff) // one question
        assertEquals(1, query[query.size - 4].toInt() and 0xff) // QTYPE A
        assertEquals(1, query[query.size - 2].toInt() and 0xff) // QCLASS IN
    }

    @Test
    fun acceptsOnlyMatchingDnsResponses() {
        val query = NativeMasterDnsResolverLatencyTester.buildDnsQuery(0x1234, "ping.example.com")
        val response = query.copyOf().apply {
            this[2] = 0x81.toByte() // response + recursion available
            this[3] = 0x80.toByte()
        }
        assertTrue(NativeMasterDnsResolverLatencyTester.isDnsResponse(response, response.size, 0x1234))
        assertFalse(NativeMasterDnsResolverLatencyTester.isDnsResponse(response, response.size, 0x4321))
        assertFalse(NativeMasterDnsResolverLatencyTester.isDnsResponse(query, query.size, 0x1234))
        assertFalse(NativeMasterDnsResolverLatencyTester.isDnsResponse(ByteArray(8), 8, 0x1234))
    }
}
