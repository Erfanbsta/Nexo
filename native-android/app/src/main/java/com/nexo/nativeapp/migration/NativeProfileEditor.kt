package com.nexo.nativeapp.migration

import com.nexo.nativeapp.data.ProfileRepository
import com.nexo.nativeapp.domain.ProfileReference
import com.nexo.nativeapp.security.ProfilePayloadCipher
import kotlinx.coroutines.flow.first

/** Edits a saved encrypted payload without changing its profile ID/order/group or selecting it. */
class NativeProfileEditor(
    private val repository: ProfileRepository,
    private val cipher: ProfilePayloadCipher,
) {
    suspend fun updatePayload(profileId: String, editedPayload: String): ProfileReference {
        require(profileId.isNotBlank()) { "Profile ID is required." }
        val existing = repository.findById(profileId) ?: error("Profile was not found.")
        val parsed = NativeProfilePayloadParser.parse(editedPayload, existing.displayName)
        val profiles = repository.observeProfiles().first()
        val duplicate = profiles.filterNot { it.id == profileId }.any { other ->
            val otherPayload = runCatching { cipher.decrypt(other.secretKey).toString(Charsets.UTF_8) }
                .getOrElse { error("An existing profile could not be decrypted safely; profile edit was aborted.") }
            otherPayload == parsed.payload
        }
        require(!duplicate) { "This profile payload is already saved in another profile." }
        val updated = existing.copy(secretKey = cipher.encrypt(parsed.payload.toByteArray(Charsets.UTF_8)))
        repository.save(updated)
        return updated
    }
}
