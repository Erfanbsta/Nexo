package com.nexo.nativeapp.domain
/**
 * Native profile metadata. `secretKey` stores only the encrypted payload envelope (ciphertext + IV);
 * plaintext share links/configs must never enter Room or UI state. The encryption key stays in
 * Android Keystore via ProfileSecretStore.
 */
data class ProfileReference(
    val id: String,
    val displayName: String,
    val secretKey: String,
    val sortOrder: Int = 0,
    val groupName: String? = null,
    val protocol: String = "Local",
    val subscriptionSourceId: String? = null,
) {
    fun isValid(): Boolean = id.isNotBlank() && id.length <= 128 &&
        displayName.isNotBlank() && displayName.length <= 120 &&
        (groupName == null || groupName.length <= 120) &&
        protocol.isNotBlank() && protocol.length <= 32 &&
        (subscriptionSourceId == null || subscriptionSourceId.length <= 128) &&
        secretKey.isNotBlank() && secretKey.length <= MAX_ENCRYPTED_PAYLOAD_CHARS && sortOrder >= 0

    companion object {
        // A 1 MiB plaintext payload expands to about 1.4 MiB after AES-GCM + Base64.
        const val MAX_ENCRYPTED_PAYLOAD_CHARS = 3 * 1024 * 1024
    }
}

/** Search profile names/groups and apply the requested presentation order without mutating storage. */
internal fun filterAndSortProfiles(
    profiles: List<ProfileReference>,
    query: String,
    sortByName: Boolean,
): List<ProfileReference> {
    val normalizedQuery = query.trim()
    val matching = profiles.filter { profile ->
        normalizedQuery.isEmpty() ||
            profile.displayName.contains(normalizedQuery, ignoreCase = true) ||
            profile.groupName.orEmpty().contains(normalizedQuery, ignoreCase = true)
    }
    return if (sortByName) matching.sortedBy { it.displayName.lowercase() }
    else matching.sortedBy { it.sortOrder }
}
