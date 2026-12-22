package com.nexo.nativeapp.migration

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class NativeSubscriptionContentParserTest {
    private val link = "vless://123e4567-e89b-12d3-a456-426614174000@example.com:443#Example"

    @Test
    fun delegatesPlainSubscriptionParsing() {
        val parsed = NativeSubscriptionContentParser.parse("# comment\n$link")
        assertEquals(listOf(link), parsed.profiles.map { it.payload })
    }

    @Test
    fun enforcesByteLimitBeforeDelegating() {
        // Multi-byte UTF-8 ensures the guard measures bytes, not Kotlin String character count.
        val oversized = "é".repeat(NativeSubscriptionContentParser.MAX_CONTENT_BYTES / 2 + 1)
        assertThrows(IllegalArgumentException::class.java) {
            NativeSubscriptionContentParser.parse(oversized)
        }
    }

    @Test
    fun rejectsContentWithNoValidProfile() {
        assertThrows(IllegalArgumentException::class.java) {
            NativeSubscriptionContentParser.parse("# no profile links")
        }
    }
}
