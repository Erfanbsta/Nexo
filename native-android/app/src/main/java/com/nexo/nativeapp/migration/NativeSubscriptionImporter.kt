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
 * Validates and encrypts a complete subscription payload before writing it in one repository
 * transaction. No URL fetching, runtime config generation, or VPN activation is performed.
 */
class NativeSubscriptionImporter(
    private val repository: ProfileRepository,
    private val cipher: ProfilePayloadCipher,
) {
    suspend fun importContent(content: String): List<ProfileReference> =
        NativeProfileMutationLock.mutex.withLock {
        val parsed = NativeSubscriptionParser.parse(content).profiles
        val existing = repository.observeProfiles().first()
        val existingPayloads = existing.map { profile ->
            if (profile.secretKey.length > NativeProfilePayloadParser.MAX_ENCRYPTED_PAYLOAD_CHARS) {
                throw IllegalStateException("An existing encrypted profile exceeds the size limit; subscription import was aborted.")
            }
            val decrypted = try {
                cipher.decrypt(profile.secretKey)
            } catch (failure: Exception) {
                throw IllegalStateException(
                    "An existing profile could not be decrypted safely; subscription import was aborted.",
                    failure,
                )
            }
            if (decrypted.size > NativeProfilePayloadParser.MAX_PAYLOAD_BYTES) {
                decrypted.fill(0)
                throw IllegalStateException("An existing profile payload exceeds the size limit; subscription import was aborted.")
            }
            val storedPayload = try {
                Charsets.UTF_8.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(decrypted))
                    .toString()
            } catch (failure: Exception) {
                throw IllegalStateException(
                    "An existing profile payload is not valid UTF-8; subscription import was aborted.",
                    failure,
                )
            } finally {
                decrypted.fill(0)
            }
            NativeLegacyProfilePayloadCodec.decodeOrNull(storedPayload)?.uri ?: storedPayload
        }.toSet()
        val incomingPayloads = parsed.map { it.payload }
        require(incomingPayloads.distinct().size == incomingPayloads.size) {
            "Subscription contains duplicate profiles."
        }
        require(incomingPayloads.none { it in existingPayloads }) {
            "Subscription contains a profile that is already imported."
        }

        val startOrder = (existing.maxOfOrNull { it.sortOrder } ?: -1) + 1
        require(startOrder >= 0 && parsed.size <= Int.MAX_VALUE - startOrder) {
            "Profile ordering capacity is exhausted."
        }
        val profiles = parsed.mapIndexed { index, item ->
            val plaintext = item.payload.toByteArray(Charsets.UTF_8)
            val encrypted = try {
                cipher.encrypt(plaintext)
            } finally {
                plaintext.fill(0)
            }
            ProfileReference(
                id = UUID.randomUUID().toString(),
                displayName = item.displayName,
                secretKey = encrypted,
                sortOrder = startOrder + index,
            )
        }
        repository.saveBatch(profiles)
        profiles
    }
}
