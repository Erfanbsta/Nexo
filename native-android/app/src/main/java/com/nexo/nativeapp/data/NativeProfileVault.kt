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
    suspend fun save(
        id: String,
        displayName: String,
        configPayload: ByteArray,
        sortOrder: Int = 0,
        groupName: String? = null,
    ) {
        require(id.isNotBlank()) { "Profile id must not be blank." }
        require(displayName.isNotBlank()) { "Profile name must not be blank." }
        require(configPayload.isNotEmpty()) { "Profile payload must not be empty." }

        val encryptedPayload = cipher.encrypt(configPayload)
        profiles.save(ProfileReference(id, displayName, encryptedPayload, sortOrder, groupName))
    }

    suspend fun loadPayload(id: String): ByteArray? {
        require(id.isNotBlank()) { "Profile id must not be blank." }
        val reference = profiles.observeProfiles().first().firstOrNull { it.id == id } ?: return null
        return cipher.decrypt(reference.secretKey)
    }

    suspend fun remove(id: String) {
        profiles.remove(id)
    }

    suspend fun clear() {
        profiles.clear()
    }
}
