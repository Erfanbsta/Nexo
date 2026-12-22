package com.nexo.nativeapp.migration

import android.content.Intent

/**
 * Extracts a profile share payload from Android share/deep-link intents.
 * It accepts only bounded text that begins with a VLESS URI; importing and encrypting
 * still happens through NativeProfileImporter after explicit user confirmation.
 */
object NativeProfileShareIntentParser {
    const val MAX_SHARED_TEXT_LENGTH = 16 * 1024

    fun extract(intent: Intent?): String? {
        if (intent == null) return null
        val text = if (intent.action == Intent.ACTION_SEND && intent.type == "text/plain") {
            intent.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString()
        } else null
        return parse(intent.action, intent.type, text, intent.dataString)
    }

    internal fun parse(action: String?, mimeType: String?, sharedText: String?, dataString: String?): String? {
        val candidate = when (action) {
            Intent.ACTION_SEND -> if (mimeType == "text/plain") sharedText else null
            Intent.ACTION_VIEW -> dataString
            else -> null
        }?.trim()?.takeIf { it.isNotEmpty() } ?: return null

        require(candidate.length <= MAX_SHARED_TEXT_LENGTH) {
            "Shared profile link is too large."
        }
        require(candidate.startsWith("vless://", ignoreCase = true)) {
            "Only VLESS share links can be imported from Android share intents."
        }
        return candidate
    }
}
