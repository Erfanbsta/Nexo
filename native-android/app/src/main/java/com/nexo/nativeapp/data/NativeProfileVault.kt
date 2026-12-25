package com.nexo.nativeapp.data

import com.nexo.nativeapp.domain.ProfileReference
import com.nexo.nativeapp.security.ProfilePayloadCipher
import kotlinx.coroutines.flow.first

/**
 * Owns the native profile payload lifecycle.
 *
 * Room receives only profile metadata plus the Keystore-encrypted opaque payload.
 * Plain configuration bytes are passed directly to the cipher and are never
 * included in a ProfileReference or exposed through the profile list Flow.
 */
class NativeProfileVault(
    private val profiles: ProfileRepository,
    private val cipher: ProfilePayloadCipher,
) {
    companion object {
        const val MAX_PROFILE_PAYLOAD_BYTES = 1024 * 1024
    }
    suspend fun save(
        id: String,
        displayName: String,
        configPayload: ByteArray,
        sortOrder: Int = 0,
        groupName: String? = null,
    ) {
        require(configPayload.size in 1..MAX_PROFILE_PAYLOAD_BYTES) {
            "Profile payload is empty or exceeds the supported size."
        }

        val reference = ProfileReference(id, displayName, cipher.encrypt(configPayload), sortOrder, groupName)
        require(reference.isValid()) { "Profile metadata or encrypted payload is invalid." }
        profiles.save(reference)
    }

    suspend fun loadPayload(id: String): ByteArray? {
        require(id.isNotBlank()) { "Profile id must not be blank." }
        val reference = profiles.observeProfiles().first().firstOrNull { it.id == id } ?: return null
        require(reference.secretKey.length <= ProfileReference.MAX_ENCRYPTED_PAYLOAD_CHARS) {
            "Encrypted profile payload exceeds the supported size."
        }
        val payload = cipher.decrypt(reference.secretKey)
        if (payload.size > MAX_PROFILE_PAYLOAD_BYTES) {
            payload.fill(0)
            throw IllegalArgumentException("Decrypted profile payload exceeds the supported size.")
        }
        return payload
    }

    suspend fun remove(id: String) {
        profiles.remove(id)
    }

    suspend fun clear() {
        profiles.clear()
    }
}
