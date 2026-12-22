package com.nexo.nativeapp.nativeengine

import com.nexo.nativeapp.data.ProfileRepository
import com.nexo.nativeapp.security.ProfilePayloadCipher
import com.nexo.nativeapp.migration.NativeProfilePayloadParser
import com.nexo.nativeapp.migration.ParsedNativeProfilePayload

/**
 * Resolves an encrypted Native profile into the Xray JSON input expected by
 * the engine adapter. It never starts a process or VPN service.
 */
class NativeProfileConfigResolver(
    private val repository: ProfileRepository,
    private val cipher: ProfilePayloadCipher,
) {
    suspend fun resolve(profileId: String): String {
        require(profileId.isNotBlank()) { "Profile ID is required." }
        val profile = repository.findById(profileId) ?: error("Selected Native profile was not found.")
        require(profile.secretKey.length <= MAX_ENCRYPTED_PROFILE_CHARS) { "Encrypted Native profile payload exceeds the size limit." }
        val payload = try {
            cipher.decrypt(profile.secretKey).toString(Charsets.UTF_8)
        } catch (failure: Exception) {
            throw IllegalStateException("Native profile could not be decrypted safely.", failure)
        }
        val raw = payload.trim()
        require(raw.isNotBlank()) { "Native profile payload is empty." }
        require(raw.toByteArray(Charsets.UTF_8).size <= MAX_PROFILE_PAYLOAD_BYTES) { "Native profile payload exceeds the size limit." }
        return when {
            raw.startsWith("vless://", ignoreCase = true) -> NativeVlessConfigConverter.convert(raw)
            raw.startsWith("trojan://", ignoreCase = true) -> NativeTrojanConfigConverter.convert(raw)
            raw.startsWith("vmess://", ignoreCase = true) -> NativeVmessConfigConverter.convert(raw)
            raw.startsWith("ss://", ignoreCase = true) -> NativeShadowsocksConfigConverter.convert(raw)
            raw.startsWith("socks://", ignoreCase = true) || raw.startsWith("socks5://", ignoreCase = true) -> NativeSocksConfigConverter.convert(raw)
            raw.startsWith("{") -> {
                // Apply the same bounded import/schema checks to stored raw configs;
                // full engine-specific schema acceptance still requires Xray -test.
                val parsed = NativeProfilePayloadParser.parse(raw)
                require(parsed is ParsedNativeProfilePayload.XrayJson) {
                    "Stored Xray config could not be validated."
                }
                raw
            }
            else -> error("This Native profile protocol does not yet have an Xray config converter.")
        }
    }

    suspend fun resolveSelected(selectedProfileId: String?): String {
        require(!selectedProfileId.isNullOrBlank()) { "No Native profile is selected." }
        return resolve(selectedProfileId)
    }

    companion object {
        const val MAX_PROFILE_PAYLOAD_BYTES = 2 * 1024 * 1024
        const val MAX_ENCRYPTED_PROFILE_CHARS = 3 * 1024 * 1024
    }
}
