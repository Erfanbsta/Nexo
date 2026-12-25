package com.nexo.nativeapp.domain

import java.util.Locale

/** Non-secret facts about a profile that are safe to hold in UI state. */
data class ProfileSummary(
    val protocol: String,
    val host: String? = null,
    val port: Int? = null,
)

private const val REGIONAL_A = 0x1F1E6

private fun flagFor(code: String): String =
    code.uppercase(Locale.US).map { String(Character.toChars(REGIONAL_A + (it - 'A'))) }.joinToString("")

/**
 * Flag for a profile, taken only from what its name states: a flag emoji, or a leading
 * upper-case ISO country code followed by a separator. Never guessed from the server address.
 */
internal fun countryFlagFromName(name: String): String? {
    val points = name.codePoints().toArray()
    for (index in 0 until points.size - 1) {
        if (points[index] in REGIONAL_A..(REGIONAL_A + 25) && points[index + 1] in REGIONAL_A..(REGIONAL_A + 25)) {
            return String(points, index, 2)
        }
    }
    val code = Regex("^([A-Z]{2})[-_ |]").find(name.trim())?.groupValues?.get(1) ?: return null
    return if (code in Locale.getISOCountries()) flagFor(code) else null
}
