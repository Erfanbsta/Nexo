package com.nexo.nativeapp.data

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.nexo.nativeapp.migration.NativeSubscriptionFetcher
import com.nexo.nativeapp.security.ProfilePayloadCipher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.UUID
import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction

private val Context.nativeSubscriptionSources by preferencesDataStore(name = "nexo_native_subscription_sources")

/** Fetch metadata describes one exact endpoint and must not survive an endpoint change. */
internal fun subscriptionFetchMetadataIsStale(previousUrl: String, updatedUrl: String): Boolean =
    previousUrl != updatedUrl

/**
 * Computes source-owned profiles that may be removed after a complete refresh.
 * A partial parse must never remove entries, and the selected profile is retained
 * until a later successful refresh confirms that it is still absent.
 */
internal fun subscriptionProfileIdsToRemove(
    previous: Set<String>,
    refreshed: Set<String>,
    keepProfileId: String?,
    removeMissing: Boolean,
): Set<String> {
    if (!removeMissing) return emptySet()
    val missing = previous - refreshed
    return if (keepProfileId == null) missing else missing - keepProfileId
}

/** Metadata for a saved subscription source. URL is never exposed in this model. */
data class NativeSubscriptionSource(
    val id: String,
    val displayName: String,
    val lastFetchAtMillis: Long? = null,
    val lastFetchStatus: String? = null,
)

/**
 * Persists source identity/name separately from the encrypted URL. DataStore edit is atomic,
 * and deleting a source removes its URL and index entry together. This does not refresh or
 * reconcile profiles automatically; callers must fetch, review, then explicitly import.
 */
class NativeSubscriptionSourceRepository(
    private val context: Context,
    private val cipher: ProfilePayloadCipher,
    private val profileRepository: ProfileRepository,
) {
    private val idsKey = stringSetPreferencesKey("source_ids")
    // Serializes the cross-DataStore/Room reconciliation and source deletion sequence.
    private val profileLinkMutationMutex = Mutex()

    val sources: Flow<List<NativeSubscriptionSource>> =
        context.nativeSubscriptionSources.data.map { prefs ->
            prefs[idsKey].orEmpty().sorted().mapNotNull { id ->
                val name = prefs[nameKey(id)] ?: return@mapNotNull null
                NativeSubscriptionSource(id, name, prefs[fetchTimeKey(id)], prefs[fetchStatusKey(id)])
            }
        }

    /** Profile IDs last seen in each source. Profiles stay even if a source is removed. */
    val links: Flow<Map<String, Set<String>>> =
        context.nativeSubscriptionSources.data.map { prefs ->
            prefs[idsKey].orEmpty().associateWith { prefs[profilesKey(it)].orEmpty() }
        }

    /**
     * Stores what a refresh found. Configs this source delivered earlier and no longer lists are
     * deleted, except [keepProfileId] (the selected one), which stays listed until a later refresh.
     */
    suspend fun replaceLinkedProfiles(
        id: String,
        profileIds: Set<String>,
        keepProfileId: String?,
        removeMissing: Boolean,
    ) = profileLinkMutationMutex.withLock {
        val snapshot = context.nativeSubscriptionSources.data.first()
        require(id in snapshot[idsKey].orEmpty()) { "Subscription source was not found." }
        val previous = snapshot[profilesKey(id)].orEmpty()
        val stale = subscriptionProfileIdsToRemove(previous, profileIds, keepProfileId, removeMissing)
        val retained = (previous - profileIds) - stale

        /*
         * Room and DataStore cannot share one transaction. Delete Room rows first,
         * then publish the new DataStore link set. If the process dies part-way through
         * deletion, the old link set remains and the next refresh retries the remaining
         * deletions. Publishing links first would orphan rows permanently after a crash.
         */
        if (stale.isNotEmpty()) {
            profileRepository.observeProfiles().first()
                .filter { it.id in stale && it.subscriptionSourceId == id }
                .forEach { profileRepository.remove(it.id) }
        }

        context.nativeSubscriptionSources.edit { prefs ->
            require(id in prefs[idsKey].orEmpty()) { "Subscription source was not found." }
            prefs[profilesKey(id)] = profileIds + retained
        }
    }

    suspend fun add(sourceUrl: String, displayName: String): NativeSubscriptionSource {
        val url = NativeSubscriptionFetcher.validateSource(sourceUrl).toExternalForm()
        val name = displayName.trim()
        require(name.isNotEmpty() && name.length <= MAX_NAME_LENGTH) {
            "Subscription name must contain 1–120 characters."
        }
        val id = UUID.randomUUID().toString()
        val plaintextUrl = url.toByteArray(Charsets.UTF_8)
        val encryptedUrl = try {
            cipher.encrypt(plaintextUrl)
        } finally {
            plaintextUrl.fill(0)
        }
        context.nativeSubscriptionSources.edit { prefs ->
            val current = prefs[idsKey].orEmpty()
            current.filter { it != id }.forEach { existingId ->
                val existingEncrypted = prefs[urlKey(existingId)]
                    ?: error("Saved subscription source data is incomplete; repair or remove it first.")
                val existingUrl = decodeStoredUrl(existingEncrypted)
                require(existingUrl != url) { "This subscription URL is already saved." }
            }
            require(current.size < MAX_SOURCES) { "Maximum of 50 subscription sources reached." }
            prefs[nameKey(id)] = name
            prefs[urlKey(id)] = encryptedUrl
            prefs[idsKey] = current + id
        }
        return NativeSubscriptionSource(id, name)
    }

    suspend fun getUrl(id: String): String {
        require(id.matches(UUID_PATTERN)) { "Invalid subscription source ID." }
        val prefs = context.nativeSubscriptionSources.data.first()
        require(id in prefs[idsKey].orEmpty()) { "Subscription source was not found." }
        val encrypted = prefs[urlKey(id)] ?: error("Saved subscription URL is missing.")
        val url = decodeStoredUrl(encrypted)
        NativeSubscriptionFetcher.validateSource(url)
        return url
    }

    @Suppress("UNUSED_PARAMETER")
    suspend fun recordFetchResult(id: String, success: Boolean, message: String) {
        require(id.matches(UUID_PATTERN)) { "Invalid subscription source ID." }
        // Never persist exception text: platform errors can contain the full URL and query token.
        val safeStatus = if (success) "OK: Fetched and validated." else "ERROR: Fetch failed; details omitted for privacy."
        context.nativeSubscriptionSources.edit { prefs ->
            require(id in prefs[idsKey].orEmpty()) { "Subscription source was not found." }
            prefs[fetchTimeKey(id)] = System.currentTimeMillis()
            prefs[fetchStatusKey(id)] = safeStatus
        }
    }

    /** Atomically validates and updates a source's name and encrypted URL as one DataStore edit. */
    suspend fun update(id: String, displayName: String, sourceUrl: String) {
        require(id.matches(UUID_PATTERN)) { "Invalid subscription source ID." }
        val name = displayName.trim()
        require(name.isNotEmpty() && name.length <= MAX_NAME_LENGTH) {
            "Subscription name must contain 1–120 characters."
        }
        val url = NativeSubscriptionFetcher.validateSource(sourceUrl).toExternalForm()
        val plaintextUrl = url.toByteArray(Charsets.UTF_8)
        val encryptedUrl = try {
            cipher.encrypt(plaintextUrl)
        } finally {
            plaintextUrl.fill(0)
        }
        context.nativeSubscriptionSources.edit { prefs ->
            val current = prefs[idsKey].orEmpty()
            require(id in current) { "Subscription source was not found." }
            val previousEncrypted = prefs[urlKey(id)]
                ?: error("Saved subscription URL is missing; repair or remove that source first.")
            val previousUrl = decodeStoredUrl(previousEncrypted)
            current.filter { it != id }.forEach { otherId ->
                val otherEncrypted = prefs[urlKey(otherId)]
                    ?: error("Saved subscription source data is incomplete; repair or remove it first.")
                val otherUrl = decodeStoredUrl(otherEncrypted)
                require(otherUrl != url) { "This subscription URL is already saved." }
            }
            prefs[nameKey(id)] = name
            prefs[urlKey(id)] = encryptedUrl
            // A previous fetch result belongs to the previous URL, not the renamed/updated source.
            if (subscriptionFetchMetadataIsStale(previousUrl, url)) {
                prefs.remove(fetchTimeKey(id))
                prefs.remove(fetchStatusKey(id))
            }
        }
    }

    suspend fun updateUrl(id: String, sourceUrl: String) {
        require(id.matches(UUID_PATTERN)) { "Invalid subscription source ID." }
        val url = NativeSubscriptionFetcher.validateSource(sourceUrl).toExternalForm()
        val plaintextUrl = url.toByteArray(Charsets.UTF_8)
        val encryptedUrl = try {
            cipher.encrypt(plaintextUrl)
        } finally {
            plaintextUrl.fill(0)
        }
        context.nativeSubscriptionSources.edit { prefs ->
            val current = prefs[idsKey].orEmpty()
            require(id in current) { "Subscription source was not found." }
            val previousEncrypted = prefs[urlKey(id)]
                ?: error("Saved subscription URL is missing; repair or remove that source first.")
            val previousUrl = decodeStoredUrl(previousEncrypted)
            current.filter { it != id }.forEach { otherId ->
                val otherEncrypted = prefs[urlKey(otherId)]
                    ?: error("Saved subscription source data is incomplete; repair or remove it first.")
                require(decodeStoredUrl(otherEncrypted) != url) {
                    "This subscription URL is already saved."
                }
            }
            prefs[urlKey(id)] = encryptedUrl
            if (subscriptionFetchMetadataIsStale(previousUrl, url)) {
                prefs.remove(fetchTimeKey(id))
                prefs.remove(fetchStatusKey(id))
            }
        }
    }

    suspend fun rename(id: String, displayName: String) {
        require(id.matches(UUID_PATTERN)) { "Invalid subscription source ID." }
        val name = displayName.trim()
        require(name.isNotEmpty() && name.length <= MAX_NAME_LENGTH) {
            "Subscription name must contain 1–120 characters."
        }
        // Keep the update inside one DataStore transaction; never read an old URL and
        // write it back later, which could undo a concurrent endpoint change.
        context.nativeSubscriptionSources.edit { prefs ->
            require(id in prefs[idsKey].orEmpty()) { "Subscription source was not found." }
            prefs[nameKey(id)] = name
        }
    }

    suspend fun remove(id: String) = profileLinkMutationMutex.withLock {
        require(id.matches(UUID_PATTERN)) { "Invalid subscription source ID." }
        val currentPrefs = context.nativeSubscriptionSources.data.first()
        require(id in currentPrefs[idsKey].orEmpty()) { "Subscription source was not found." }
        val linkedIds = currentPrefs[profilesKey(id)].orEmpty()
        if (linkedIds.isNotEmpty()) {
            val detached = profileRepository.observeProfiles().first()
                .filter { it.id in linkedIds && it.subscriptionSourceId == id }
                .map { it.copy(subscriptionSourceId = null) }
            if (detached.isNotEmpty()) profileRepository.saveBatch(detached)
        }
        context.nativeSubscriptionSources.edit { prefs ->
            require(id in prefs[idsKey].orEmpty()) { "Subscription source was not found." }
            prefs[idsKey] = prefs[idsKey].orEmpty() - id
            prefs.remove(nameKey(id))
            prefs.remove(urlKey(id))
            prefs.remove(fetchTimeKey(id))
            prefs.remove(fetchStatusKey(id))
            prefs.remove(profilesKey(id))
        }
    }

    private fun decodeStoredUrl(encrypted: String): String {
        if (encrypted.length > MAX_ENCRYPTED_URL_CHARS) {
            throw IllegalStateException("Saved subscription URL exceeds the size limit; repair or remove that source first.")
        }
        val bytes = try {
            cipher.decrypt(encrypted)
        } catch (failure: Exception) {
            throw IllegalStateException("Saved subscription URL could not be decrypted; repair or remove that source first.", failure)
        }
        return try {
            Charsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
                .decode(ByteBuffer.wrap(bytes))
                .toString()
        } catch (failure: Exception) {
            throw IllegalStateException("Saved subscription URL is not valid UTF-8; repair or remove that source first.", failure)
        } finally {
            bytes.fill(0)
        }
    }

    private fun profilesKey(id: String) = stringSetPreferencesKey("source_profiles_$id")
    private fun nameKey(id: String) = stringPreferencesKey("source_name_$id")
    private fun urlKey(id: String) = stringPreferencesKey("source_url_encrypted_$id")
    private fun fetchTimeKey(id: String) = androidx.datastore.preferences.core.longPreferencesKey("source_fetch_time_$id")
    private fun fetchStatusKey(id: String) = stringPreferencesKey("source_fetch_status_$id")

    companion object {
        private const val MAX_ENCRYPTED_URL_CHARS = 8_192
        const val MAX_SOURCES = 50
        const val MAX_NAME_LENGTH = 120
        private val UUID_PATTERN = Regex("[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}")
    }
}
