package com.nexo.nativeapp.migration

import com.nexo.nativeapp.data.ProfileRepository
import com.nexo.nativeapp.security.ProfilePayloadCipher

/**
 * Exports a saved profile's original share link on explicit caller request.
 * The caller is responsible for presenting a clear copy/share action and warning about secrets.
 */
class NativeProfileExporter(
    private val repository: ProfileRepository,
    private val cipher: ProfilePayloadCipher,
) {
    suspend fun exportShareLink(profileId: String): String {
        require(profileId.isNotBlank()) { "Profile ID is required." }
        val profile = repository.observeProfilesSnapshot()
            .firstOrNull { it.id == profileId }
            ?: throw IllegalArgumentException("Profile was not found.")
        val plaintext = cipher.decrypt(profile.secretKey)
        val link = plaintext.toString(Charsets.UTF_8)
        // Re-validate the payload before returning plaintext to the explicit export caller.
        ProfileLinkParser.parse(link, profile.displayName)
        return link
    }

    private suspend fun ProfileRepository.observeProfilesSnapshot() =
        kotlinx.coroutines.flow.first(observeProfiles())
}
