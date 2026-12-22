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
        return importValidatedPayload(parsed.payload, parsed.displayName)
    }

    suspend fun importPayload(rawPayload: String, displayName: String? = null): ProfileReference {
        val parsed = NativeProfilePayloadParser.parse(rawPayload, displayName)
        return importValidatedPayload(parsed.payload, parsed.displayName)
    }

    private suspend fun importValidatedPayload(payload: String, name: String): ProfileReference {
        val existingProfiles = repository.observeProfiles().first()

        // Reject duplicate links before writing; decrypt only encrypted payload envelopes.
        val existingPayloads = existingProfiles.map { existing ->
            runCatching { cipher.decrypt(existing.secretKey).toString(Charsets.UTF_8) }
                .getOrElse {
                    error("An existing profile could not be decrypted safely; import was aborted.")
                }
        }
        val duplicate = payload in existingPayloads
        require(!duplicate) { "This VLESS profile is already imported." }

        val encryptedPayload = cipher.encrypt(payload.toByteArray(Charsets.UTF_8))
        val profile = ProfileReference(
            id = UUID.randomUUID().toString(),
            displayName = name,
            secretKey = encryptedPayload,
            sortOrder = (existingProfiles.maxOfOrNull { it.sortOrder } ?: -1) + 1,
        )
        repository.save(profile)
        return profile
    }
}
