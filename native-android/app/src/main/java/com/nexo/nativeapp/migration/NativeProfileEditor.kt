package com.nexo.nativeapp.migration

import com.nexo.nativeapp.data.ProfileRepository
import com.nexo.nativeapp.domain.ProfileReference
import com.nexo.nativeapp.security.ProfilePayloadCipher
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.withLock
import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction

/** Edits a saved encrypted payload without changing its profile ID/order/group or selecting it. */
class NativeProfileEditor(
    private val repository: ProfileRepository,
    private val cipher: ProfilePayloadCipher,
) {
    suspend fun updatePayload(profileId: String, editedPayload: String): ProfileReference =
        NativeProfileMutationLock.mutex.withLock {
        require(profileId.isNotBlank()) { "Profile ID is required." }
        val existing = repository.findById(profileId) ?: error("Profile was not found.")
        val parsed = NativeProfilePayloadParser.parse(editedPayload, existing.displayName)
        val profiles = repository.observeProfiles().first()
        val duplicate = profiles.filterNot { it.id == profileId }.any { other ->
            if (other.secretKey.length > NativeProfilePayloadParser.MAX_ENCRYPTED_PAYLOAD_CHARS) {
                throw IllegalStateException("An existing encrypted profile exceeds the size limit; profile edit was aborted.")
            }
            val decrypted = try {
                cipher.decrypt(other.secretKey)
            } catch (failure: Exception) {
                throw IllegalStateException(
                    "An existing profile could not be decrypted safely; profile edit was aborted.",
                    failure,
                )
            }
            if (decrypted.size > NativeProfilePayloadParser.MAX_PAYLOAD_BYTES) {
                throw IllegalStateException("An existing profile payload exceeds the size limit; profile edit was aborted.")
            }
            val otherPayload = try {
                Charsets.UTF_8.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(decrypted))
                    .toString()
            } catch (failure: Exception) {
                throw IllegalStateException(
                    "An existing profile payload is not valid UTF-8; profile edit was aborted.",
                    failure,
                )
            }
            otherPayload == parsed.payload
        }
        require(!duplicate) { "This profile payload is already saved in another profile." }
        val updated = existing.copy(secretKey = cipher.encrypt(parsed.payload.toByteArray(Charsets.UTF_8)))
        repository.save(updated)
        updated
    }
}
