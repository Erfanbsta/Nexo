package com.nexo.nativeapp.migration

import com.nexo.nativeapp.data.ProfileRepository
import com.nexo.nativeapp.domain.ProfileReference
import com.nexo.nativeapp.security.ProfilePayloadCipher
import kotlinx.coroutines.flow.first
import java.util.UUID

/**
 * Validates a VLESS share link, encrypts its full payload with the injected cipher, then persists
 * only the encrypted payload and display metadata. No connection/runtime side effects occur.
 */
class NativeProfileImporter(
    private val repository: ProfileRepository,
    private val cipher: ProfilePayloadCipher,
) {
    suspend fun importVlessLink(rawLink: String, displayName: String? = null): ProfileReference {
        val parsed = ProfileLinkParser.parse(rawLink, displayName)
        val existingProfiles = repository.observeProfiles().first()

        // Reject duplicate links before writing; decrypt only encrypted payload envelopes.
        val duplicate = existingProfiles.any { existing ->
            runCatching {
                cipher.decrypt(existing.secretKey).toString(Charsets.UTF_8) == parsed.payload
            }.getOrDefault(false)
        }
        require(!duplicate) { "This VLESS profile is already imported." }

        val encryptedPayload = cipher.encrypt(parsed.payload.toByteArray(Charsets.UTF_8))
        val profile = ProfileReference(
            id = UUID.randomUUID().toString(),
            displayName = parsed.displayName,
            secretKey = encryptedPayload,
            sortOrder = (existingProfiles.maxOfOrNull { it.sortOrder } ?: -1) + 1,
        )
        repository.save(profile)
        return profile
    }
}
