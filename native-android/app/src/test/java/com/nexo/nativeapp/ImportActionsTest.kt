package com.nexo.nativeapp

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ImportActionsTest {
    private val first = "vless://123e4567-e89b-12d3-a456-426614174001@example.com:443#One"
    private val second = "trojan://secret@example.net:443#Two"

    @Test
    fun routesOneShareLinkToSingleProfileImporter() {
        assertTrue(isSingleProfileClipboardPayload(first))
    }

    @Test
    fun routesMultipleClipboardLinksToSubscriptionImporter() {
        assertFalse(isSingleProfileClipboardPayload("$first\n$second"))
    }

    @Test
    fun ignoresCommentsAndBlankLinesWhenDetectingOneProfile() {
        assertTrue(isSingleProfileClipboardPayload("# copied config\n\n$first\n"))
    }

    @Test
    fun keepsPrettyPrintedXrayJsonAsOneProfile() {
        assertTrue(isSingleProfileClipboardPayload("""{
            "outbounds": [{"protocol": "vless"}]
        }"""))
    }

    @Test
    fun routesJsonLinesAsSubscriptionInsteadOfImportingOnlyTheFirstObject() {
        val one = """{"remarks":"one","outbounds":[{"protocol":"vless"}]}"""
        val two = """{"remarks":"two","outbounds":[{"protocol":"trojan"}]}"""

        assertFalse(isSingleProfileClipboardPayload("$one\n$two"))
        assertTrue(isSingleProfileClipboardPayload(one))
    }

    @Test
    fun detectsSeveralLinksEvenWhenTheyShareOneLine() {
        assertFalse(isSingleProfileClipboardPayload("$first $second"))
    }
}
