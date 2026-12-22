package com.nexo.nativeapp.nativeengine

import org.junit.Test

class NativeVmessConfigConverterStrictEncodingTest {
    @Test
    fun rejectsWhitespaceAndMalformedPadding() {
        assertRejected("vmess://YWJj\\n")
        assertRejected("vmess://YQ===")
        assertRejected("vmess://YQ=")
        assertRejected("vmess://YWJj==")
    }

    @Test
    fun rejectsInvalidBase64TrailingBits() {
        // A two-character Base64 tail must have four zero padding bits.
        assertRejected("vmess://YR")
        // A three-character tail must have two zero padding bits.
        assertRejected("vmess://YWJ")
    }

    @Test
    fun rejectsMalformedUtf8BeforeJsonParsing() {
        val invalidUtf8 = byteArrayOf(0xC3.toByte(), 0x28)
        assertRejected("vmess://" + java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(invalidUtf8))
    }

    @Test
    fun rejectsNonJsonDecodedPayload() {
        assertRejected("vmess://" + java.util.Base64.getUrlEncoder().withoutPadding()
            .encodeToString("not-json".toByteArray()))
    }

    private fun assertRejected(link: String) {
        try {
            NativeVmessConfigConverter.convert(link)
            throw AssertionError("Malformed VMess encoding must be rejected")
        } catch (_: IllegalArgumentException) {
            // Expected fail-closed validation.
        }
    }
}
