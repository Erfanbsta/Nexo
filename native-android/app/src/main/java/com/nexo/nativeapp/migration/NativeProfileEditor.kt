package com.nexo.nativeapp.migration

import com.nexo.nativeapp.data.ProfileRepository
import com.nexo.nativeapp.domain.ProfileReference
import com.nexo.nativeapp.security.ProfilePayloadCipher
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.withLock
import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction

/** Edits a saved encrypted payload without changing its profile ID/order/group or selection. */
class NativeProfileEditor(
    private val repository: ProfileRepository,
    private val cipher: ProfilePayloadCipher,
) {
    /** Rename using the latest repository row under the shared profile mutation lock. */
    suspend fun rename(profileId: String, displayName: String): ProfileReference =
        NativeProfileMutationLock.mutex.withLock {
            require(profileId.isNotBlank()) { "Profile ID is required." }
            val existing = repository.findById(profileId) ?: error("Profile was not found.")
            updateMetadataLocked(existing, displayName, existing.groupName)
        }

    /** Change only the group, preserving the latest name and encrypted payload. */
    suspend fun updateGroup(profileId: String, groupName: String?): ProfileReference =
        NativeProfileMutationLock.mutex.withLock {
            require(profileId.isNotBlank()) { "Profile ID is required." }
            val existing = repository.findById(profileId) ?: error("Profile was not found.")
            updateMetadataLocked(existing, existing.displayName, groupName)
        }

    /** Full metadata operation for migration/tests; both values are committed under one lock. */
    suspend fun updateMetadata(
        profileId: String,
        displayName: String,
        groupName: String?,
    ): ProfileReference = NativeProfileMutationLock.mutex.withLock {
        require(profileId.isNotBlank()) { "Profile ID is required." }
        val existing = repository.findById(profileId) ?: error("Profile was not found.")
        updateMetadataLocked(existing, displayName, groupName)
    }

    private suspend fun updateMetadataLocked(
        existing: ProfileReference,
        displayName: String,
        groupName: String?,
    ): ProfileReference {
        val name = displayName.trim()
        val group = groupName?.trim()?.takeIf(String::isNotEmpty)
        require(name.isNotEmpty() && name.length <= 120) {
            "Profile name must contain 1–120 characters."
        }
        require(group == null || group.length <= 120) {
            "Profile group must be at most 120 characters."
        }
        if (existing.displayName == name && existing.groupName == group) return existing
        require(existing.secretKey.length <= NativeProfilePayloadParser.MAX_ENCRYPTED_PAYLOAD_CHARS) {
            "Stored encrypted profile exceeds the size limit; metadata update was aborted."
        }
        val currentBytes = try {
            cipher.decrypt(existing.secretKey)
        } catch (failure: Exception) {
            throw IllegalStateException("Stored profile could not be decrypted safely; metadata update was aborted.", failure)
        }
        if (currentBytes.size > NativeProfilePayloadParser.MAX_PAYLOAD_BYTES) {
            currentBytes.fill(0)
            throw IllegalStateException("Stored profile payload exceeds the size limit; metadata update was aborted.")
        }
        val currentPayload = try {
            decodeUtf8(currentBytes)
        } catch (failure: Exception) {
            throw IllegalStateException("Stored profile payload is not valid UTF-8; metadata update was aborted.", failure)
        } finally {
            currentBytes.fill(0)
        }
        val legacy = NativeLegacyProfilePayloadCodec.decodeOrNull(currentPayload)
        val updatedSecret = if (legacy != null) {
            require(
                legacy.id == existing.id &&
                    legacy.displayName == existing.displayName &&
                    legacy.groupName == existing.groupName
            ) { "Stored legacy profile metadata does not match its Native profile record." }
            val updatedPayload = NativeLegacyProfilePayloadCodec.replaceMetadata(currentPayload, name, group)
            val plaintext = updatedPayload.toByteArray(Charsets.UTF_8)
            try {
                cipher.encrypt(plaintext)
            } finally {
                plaintext.fill(0)
            }
        } else {
            existing.secretKey
        }
        val updated = existing.copy(displayName = name, groupName = group, secretKey = updatedSecret)
        repository.save(updated)
        return updated
    }

    suspend fun updatePayload(
        profileId: String,
        editedPayload: String,
        displayName: String? = null,
    ): ProfileReference =
        NativeProfileMutationLock.mutex.withLock {
            require(profileId.isNotBlank()) { "Profile ID is required." }
            val existing = repository.findById(profileId) ?: error("Profile was not found.")
            val updatedName = displayName?.trim() ?: existing.displayName
            require(updatedName.isNotEmpty() && updatedName.length <= 120) {
                "Profile name must contain 1–120 characters."
            }
            val parsed = NativeProfilePayloadParser.parse(editedPayload, updatedName)
            val profiles = repository.observeProfiles().first()
            val duplicate = profiles.filterNot { it.id == profileId }.any { other ->
                if (other.secretKey.length > NativeProfilePayloadParser.MAX_ENCRYPTED_PAYLOAD_CHARS) {
                    throw IllegalStateException(
                        "An existing encrypted profile exceeds the size limit; profile edit was aborted.",
                    )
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
                    decrypted.fill(0)
                    throw IllegalStateException(
                        "An existing profile payload exceeds the size limit; profile edit was aborted.",
                    )
                }
                val otherPayload = try {
                    decodeUtf8(decrypted)
                } catch (failure: Exception) {
                    throw IllegalStateException(
                        "An existing profile payload is not valid UTF-8; profile edit was aborted.",
                        failure,
                    )
                } finally {
                    decrypted.fill(0)
                }
                val comparablePayload = NativeLegacyProfilePayloadCodec.decodeOrNull(otherPayload)?.uri
                    ?: otherPayload
                comparablePayload == parsed.payload
            }
            require(!duplicate) { "This profile payload is already saved in another profile." }

            require(existing.secretKey.length <= NativeProfilePayloadParser.MAX_ENCRYPTED_PAYLOAD_CHARS) {
                "Stored encrypted profile exceeds the size limit; profile edit was aborted."
            }
            val currentBytes = try {
                cipher.decrypt(existing.secretKey)
            } catch (failure: Exception) {
                throw IllegalStateException("Stored profile could not be decrypted safely; profile edit was aborted.", failure)
            }
            if (currentBytes.size > NativeProfilePayloadParser.MAX_PAYLOAD_BYTES) {
                currentBytes.fill(0)
                throw IllegalStateException("Stored profile payload exceeds the size limit; profile edit was aborted.")
            }
            val currentPayload = try {
                decodeUtf8(currentBytes)
            } finally {
                currentBytes.fill(0)
            }
            val legacy = NativeLegacyProfilePayloadCodec.decodeOrNull(currentPayload)
            if (legacy != null) {
                require(
                    legacy.id == existing.id &&
                        legacy.displayName == existing.displayName &&
                        legacy.groupName == existing.groupName
                ) { "Stored legacy profile metadata does not match its Native profile record." }
            }
            // Preserve the complete Flutter ServerModel envelope when editing a migrated
            // profile; the connection URI/protocol and display name are user-editable here.
            val persistedPayload = if (legacy != null) {
                val withUpdatedUri = NativeLegacyProfilePayloadCodec.replaceUri(currentPayload, parsed.payload)
                if (updatedName != existing.displayName) {
                    NativeLegacyProfilePayloadCodec.replaceMetadata(withUpdatedUri, updatedName, existing.groupName)
                } else withUpdatedUri
            } else {
                parsed.payload
            }
            val plaintext = persistedPayload.toByteArray(Charsets.UTF_8)
            val encrypted = try {
                cipher.encrypt(plaintext)
            } finally {
                plaintext.fill(0)
            }
            val protocol = when (parsed) {
                is ParsedNativeProfilePayload.ShareLink -> "VLESS"
                is ParsedNativeProfilePayload.GenericShareLink -> parsed.protocol.uppercase()
                is ParsedNativeProfilePayload.XrayJson -> "Xray JSON"
                is ParsedNativeProfilePayload.CustomOutbound -> "CUSTOM"
            }
            val updated = existing.copy(secretKey = encrypted, protocol = protocol, displayName = updatedName)
            repository.save(updated)
            updated
        }

    private fun decodeUtf8(bytes: ByteArray): String =
        Charsets.UTF_8.newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
            .decode(ByteBuffer.wrap(bytes))
            .toString()
}
