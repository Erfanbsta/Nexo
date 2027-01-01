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
 * Validates and encrypts subscription entries before writing them in one repository transaction.
 * Import and refresh are additive: existing entries are skipped and nothing is deleted.
 * No URL fetching, runtime config generation, or VPN activation is performed here.
 */
class NativeSubscriptionImporter(
    private val repository: ProfileRepository,
    private val cipher: ProfilePayloadCipher,
) {
    suspend fun importContent(content: String): List<ProfileReference> =
        importContentDetailed(content).also {
            // Preserve the legacy API's duplicate-only failure behavior.
            require(it.profiles.isNotEmpty()) { "Subscription contains a profile that is already imported." }
        }.profiles

    suspend fun importContentDetailed(content: String): SubscriptionImportResult {
        val outcome = importValidatedContent(content)
        // Detailed callers can show duplicate-only results instead of reporting a false import error.
        return SubscriptionImportResult(
            profiles = outcome.profiles,
            alreadyPresentCount = outcome.alreadyPresentCount,
            skippedCount = outcome.skippedCount,
        )
    }

    /**
     * Safe additive refresh: existing profile payloads are left byte-for-byte untouched,
     * newly seen entries are appended in one Room transaction, and removed subscription
     * entries are never deleted automatically.
     */
    suspend fun refreshContent(content: String, sourceId: String? = null): SubscriptionRefreshResult {
        val outcome = importValidatedContent(content, sourceId = sourceId)
        return SubscriptionRefreshResult(
            addedProfiles = outcome.profiles,
            alreadyPresentCount = outcome.alreadyPresentCount,
            sourceProfileIds = outcome.sourceProfileIds,
            skippedCount = outcome.skippedCount,
        )
    }

    private suspend fun importValidatedContent(
        content: String,
        sourceId: String? = null,
    ): ImportOutcome = NativeProfileMutationLock.mutex.withLock {
        val parsedSubscription = NativeSubscriptionParser.parse(content)
        val parsed = parsedSubscription.profiles
        val existing = repository.observeProfiles().first()
        val existingByPayload = existing.map { profile ->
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
            (NativeLegacyProfilePayloadCodec.decodeOrNull(storedPayload)?.uri ?: storedPayload) to profile
        }.toMap()
        val existingPayloads = existingByPayload.keys
        val incomingPayloads = parsed.map { it.payload }
        val alreadyPresentCount = incomingPayloads.count { it in existingPayloads }
        val profilesToAdd = parsed.filterNot { it.payload in existingPayloads }

        val startOrder = if (profilesToAdd.isEmpty()) 0 else (existing.maxOfOrNull { it.sortOrder } ?: -1) + 1
        require(startOrder >= 0 && profilesToAdd.size <= Int.MAX_VALUE - startOrder) {
            "Profile ordering capacity is exhausted."
        }
        val profiles = profilesToAdd.mapIndexed { index, item ->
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
                protocol = item.protocolName(),
                subscriptionSourceId = sourceId,
            )
        }
        val refreshedExisting = if (sourceId == null) emptyList() else parsed
            .filter { it.payload in existingByPayload }
            .map { item ->
                existingByPayload.getValue(item.payload).copy(
                    protocol = item.protocolName(),
                    subscriptionSourceId = sourceId,
                )
            }
        // New rows and source-link metadata are committed through one repository batch.
        repository.saveBatch(profiles + refreshedExisting)
        val sourceIds = incomingPayloads.mapNotNull { existingByPayload[it]?.id }.toSet() + profiles.map { it.id }
        ImportOutcome(profiles, alreadyPresentCount, sourceIds, parsedSubscription.skippedCount)
    }

    private fun ParsedNativeProfilePayload.protocolName(): String = when (this) {
        is ParsedNativeProfilePayload.ShareLink -> "VLESS"
        is ParsedNativeProfilePayload.GenericShareLink -> protocol.uppercase()
        is ParsedNativeProfilePayload.XrayJson -> "Xray JSON"
        is ParsedNativeProfilePayload.CustomOutbound -> "CUSTOM"
    }

    private data class ImportOutcome(
        val profiles: List<ProfileReference>,
        val alreadyPresentCount: Int,
        val sourceProfileIds: Set<String>,
        val skippedCount: Int,
    )
}

data class SubscriptionImportResult(
    val profiles: List<ProfileReference>,
    val alreadyPresentCount: Int,
    val skippedCount: Int,
)

data class SubscriptionRefreshResult(
    val addedProfiles: List<ProfileReference>,
    val alreadyPresentCount: Int,
    /** IDs of all stored profiles that appear in the refreshed content. */
    val sourceProfileIds: Set<String> = emptySet(),
    val skippedCount: Int = 0,
)
