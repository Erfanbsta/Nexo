package com.nexo.nativeapp.migration

import com.nexo.nativeapp.data.ProfileRepository
import com.nexo.nativeapp.domain.ProfileReference
import com.nexo.nativeapp.security.ProfilePayloadCipher
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.withLock
import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction
import java.util.UUID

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
        return importValidatedPayload(parsed.payload, parsed.displayName)
    }

    suspend fun importPayload(rawPayload: String, displayName: String? = null): ProfileReference {
        val parsed = NativeProfilePayloadParser.parse(rawPayload, displayName)
        return importValidatedPayload(parsed.payload, parsed.displayName)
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
