package com.nexo.nativeapp.migration

import com.nexo.nativeapp.data.ProfileRepository
import com.nexo.nativeapp.domain.ProfileReference
import com.nexo.nativeapp.security.ProfilePayloadCipher
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.withLock
import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction
import java.util.UUID
import org.json.JSONObject

/**
 * Validates a Native profile payload, encrypts its full contents with the injected cipher,
 * then persists only the encrypted payload and display metadata. No connection/runtime
 * side effects occur.
 */
class NativeProfileImporter(
    private val repository: ProfileRepository,
    private val cipher: ProfilePayloadCipher,
) {
    suspend fun importVlessLink(rawLink: String, displayName: String? = null): ProfileReference {
        val parsed = ProfileLinkParser.parse(rawLink, displayName)
        // This convenience entry point must enforce the same supported subset as
        // the active Xray converter before persisting the profile.
        com.nexo.nativeapp.nativeengine.NativeVlessConfigConverter.convert(parsed.payload)
        return importValidatedPayload(parsed.payload, parsed.displayName)
    }

    suspend fun importPayload(rawPayload: String, displayName: String? = null): ProfileReference {
        val parsed = NativeProfilePayloadParser.parse(rawPayload, displayName)
        return importValidatedPayload(parsed.payload, parsed.displayName)
    }

    /**
     * Duplicates an existing profile without exposing plaintext outside this repository layer.
     * Flutter ServerModel envelopes receive a fresh ID/name while all other metadata is retained.
     */
    suspend fun duplicateProfile(profileId: String): ProfileReference =
        NativeProfileMutationLock.mutex.withLock {
            require(profileId.isNotBlank()) { "Profile ID is required." }
            val existingProfiles = repository.observeProfiles().first()
            val source = existingProfiles.firstOrNull { it.id == profileId }
                ?: throw IllegalArgumentException("Profile was not found.")
            require(source.secretKey.length <= NativeProfilePayloadParser.MAX_ENCRYPTED_PAYLOAD_CHARS) {
                "Encrypted profile payload exceeds the duplicate size limit."
            }
            val decrypted = cipher.decrypt(source.secretKey)
            val storedPayload = try {
                require(decrypted.size <= NativeProfilePayloadParser.MAX_PAYLOAD_BYTES) {
                    "Profile payload exceeds the duplicate size limit."
                }
                Charsets.UTF_8.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(decrypted))
                    .toString()
            } finally {
                decrypted.fill(0)
            }

            val duplicateId = UUID.randomUUID().toString()
            require(existingProfiles.none { it.id == duplicateId }) { "Could not allocate a unique profile ID." }
            val duplicateName = "Copy of ${source.displayName}".take(120)
            val legacy = NativeLegacyProfilePayloadCodec.decodeOrNull(storedPayload)
            val duplicatePayload = if (legacy != null) {
                require(
                    legacy.id == source.id &&
                        legacy.displayName == source.displayName &&
                        legacy.groupName == source.groupName
                ) { "Stored legacy profile metadata does not match its Native profile record." }
                JSONObject(storedPayload)
                    .put("id", duplicateId)
                    .put("name", duplicateName)
                    .put("customName", duplicateName)
                    .toString()
            } else {
                storedPayload
            }
            NativeProfilePayloadParser.parse(legacy?.uri ?: duplicatePayload, duplicateName)

            val maxSortOrder = existingProfiles.maxOfOrNull { it.sortOrder } ?: -1
            require(maxSortOrder in -1 until Int.MAX_VALUE) { "Profile ordering capacity is exhausted." }
            val plaintext = duplicatePayload.toByteArray(Charsets.UTF_8)
            val encryptedPayload = try {
                require(plaintext.size <= NativeProfilePayloadParser.MAX_PAYLOAD_BYTES) {
                    "Duplicated profile payload exceeds the size limit."
                }
                cipher.encrypt(plaintext)
            } finally {
                plaintext.fill(0)
            }
            val duplicate = ProfileReference(
                id = duplicateId,
                displayName = duplicateName,
                secretKey = encryptedPayload,
                sortOrder = maxSortOrder + 1,
                groupName = source.groupName,
            )
            repository.save(duplicate)
            duplicate
        }

    private suspend fun importValidatedPayload(payload: String, name: String): ProfileReference =
        NativeProfileMutationLock.mutex.withLock {
        val existingProfiles = repository.observeProfiles().first()

        // Reject duplicates before writing. Decode strictly so corrupt UTF-8 cannot
        // be replacement-decoded into a different string and bypass duplicate checks.
        val existingPayloads = existingProfiles.map { existing ->
            if (existing.secretKey.length > NativeProfilePayloadParser.MAX_ENCRYPTED_PAYLOAD_CHARS) {
                throw IllegalStateException("An existing encrypted profile exceeds the size limit; import was aborted.")
            }
            val decrypted = try {
                cipher.decrypt(existing.secretKey)
            } catch (failure: Exception) {
                throw IllegalStateException(
                    "An existing profile could not be decrypted safely; import was aborted.",
                    failure,
                )
            }
            if (decrypted.size > NativeProfilePayloadParser.MAX_PAYLOAD_BYTES) {
                decrypted.fill(0)
                throw IllegalStateException("An existing profile payload exceeds the size limit; import was aborted.")
            }
            val storedPayload = try {
                Charsets.UTF_8.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(decrypted))
                    .toString()
            } catch (failure: Exception) {
                throw IllegalStateException(
                    "An existing profile payload is not valid UTF-8; import was aborted.",
                    failure,
                )
            } finally {
                decrypted.fill(0)
            }
            NativeLegacyProfilePayloadCodec.decodeOrNull(storedPayload)?.uri ?: storedPayload
        }
        require(payload !in existingPayloads) { "This profile is already imported." }

        val maxSortOrder = existingProfiles.maxOfOrNull { it.sortOrder } ?: -1
        require(maxSortOrder in -1 until Int.MAX_VALUE) { "Profile ordering capacity is exhausted." }
        val plaintext = payload.toByteArray(Charsets.UTF_8)
        val encryptedPayload = try {
            cipher.encrypt(plaintext)
        } finally {
            plaintext.fill(0)
        }
        val profile = ProfileReference(
            id = UUID.randomUUID().toString(),
            displayName = name,
            secretKey = encryptedPayload,
            sortOrder = maxSortOrder + 1,
        )
        repository.save(profile)
        profile
    }
}
