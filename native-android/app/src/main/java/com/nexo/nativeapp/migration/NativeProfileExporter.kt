package com.nexo.nativeapp.migration

import com.nexo.nativeapp.data.ProfileRepository
import com.nexo.nativeapp.security.ProfilePayloadCipher
import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction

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
        val profile = repository.findById(profileId)
            ?: throw IllegalArgumentException("Profile was not found.")
        require(profile.secretKey.length <= MAX_ENCRYPTED_PROFILE_CHARS) {
            "Encrypted profile payload exceeds the export size limit."
        }
        val plaintext = cipher.decrypt(profile.secretKey)
        require(plaintext.size <= NativeProfilePayloadParser.MAX_PAYLOAD_BYTES) {
            "Decrypted profile payload exceeds the export size limit."
        }
        val link = try {
            Charsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
                .decode(ByteBuffer.wrap(plaintext))
                .toString()
        } catch (failure: Exception) {
            throw IllegalStateException("Decrypted profile payload is not valid UTF-8.", failure)
        }
        // Re-validate supported payload before returning plaintext to the explicit export caller.
        NativeProfilePayloadParser.parse(link, profile.displayName)
        return link
    }

    companion object {
        const val MAX_ENCRYPTED_PROFILE_CHARS = NativeProfilePayloadParser.MAX_ENCRYPTED_PAYLOAD_CHARS
    }
}
