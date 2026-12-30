package com.nexo.nativeapp.migration

/**
 * UI-facing bounded parser for user-selected subscription content.
 * Delegates actual validation and Base64/plain-text handling to NativeSubscriptionParser.
 */
object NativeSubscriptionContentParser {
    const val MAX_CONTENT_BYTES = 5 * 1024 * 1024

    fun parse(content: String): ParsedSubscription {
        require(content.toByteArray(Charsets.UTF_8).size <= MAX_CONTENT_BYTES) {
            "Subscription content is too large (maximum 5 MB)."
        }
        return NativeSubscriptionParser.parse(content)
    }
}
