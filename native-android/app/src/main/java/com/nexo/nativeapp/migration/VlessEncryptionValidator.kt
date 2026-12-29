package com.nexo.nativeapp.migration

/**
 * Validates the VLESS outbound encryption syntax accepted by the pinned Xray-core.
 * Key material is case-sensitive unpadded Base64URL and must be preserved verbatim.
 */
internal object VlessEncryptionValidator {
    fun validate(value: String) {
        if (value == "none") return
        val parts = value.split('.')
        require(parts.size >= 4 && parts[0] == "mlkem768x25519plus") {
            "Unsupported VLESS encryption format."
        }
        require(parts[1] in setOf("native", "xorpub", "random")) {
            "Unsupported VLESS encryption mode."
        }
        require(parts[2] in setOf("1rtt", "0rtt")) {
            "Unsupported VLESS encryption RTT mode."
        }

        // Xray permits short padding segments before the first key segment.
        val keyStart = (3 until parts.size).firstOrNull { parts[it].length >= 20 }
        require(keyStart != null) { "VLESS encryption is missing key material." }
        for (segment in parts.drop(keyStart)) {
            require(segment.matches(Regex("[A-Za-z0-9_-]+"))) {
                "VLESS encryption key material must use unpadded Base64URL."
            }
            val decoded = try {
                java.util.Base64.getUrlDecoder().decode(segment)
            } catch (failure: IllegalArgumentException) {
                throw IllegalArgumentException("VLESS encryption key material is malformed.", failure)
            }
            require(decoded.size == 32 || decoded.size == 1184) {
                "VLESS encryption key segments must decode to 32 or 1184 bytes."
            }
        }
    }
}
