package com.nexo.nativeapp.migration

import com.nexo.nativeapp.data.ProfileRepository
import com.nexo.nativeapp.domain.ProfileReference
import com.nexo.nativeapp.security.ProfilePayloadCipher
import kotlinx.coroutines.flow.first
import java.util.UUID

/**
 * Validates and encrypts a complete subscription payload before writing it in one repository
 * transaction. No URL fetching, runtime config generation, or VPN activation is performed.
 */
class NativeSubscriptionImporter(
    private val repository: ProfileRepository,
    private val cipher: ProfilePayloadCipher,
) {
    suspend fun importContent(content: String): List<ProfileReference> {
        val parsed = NativeSubscriptionParser.parse(content).profiles
        val existing = repository.observeProfiles().first()
        val existingPayloads = existing.mapNotNull { profile ->
            runCatching { cipher.decrypt(profile.secretKey).toString(Charsets.UTF_8) }.getOrNull()
        }.toSet()
        val incomingPayloads = parsed.map { it.payload }
        require(incomingPayloads.none { it in existingPayloads }) {
            "Subscription contains a profile that is already imported."
        }

        val startOrder = (existing.maxOfOrNull { it.sortOrder } ?: -1) + 1
        val profiles = parsed.mapIndexed { index, item ->
            ProfileReference(
                id = UUID.randomUUID().toString(),
                displayName = item.displayName,
                secretKey = cipher.encrypt(item.payload.toByteArray(Charsets.UTF_8)),
                sortOrder = startOrder + index,
            )
        }
        repository.saveBatch(profiles)
        return profiles
    }
}
