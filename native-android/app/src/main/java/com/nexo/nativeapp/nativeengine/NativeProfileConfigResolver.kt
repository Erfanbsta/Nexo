package com.nexo.nativeapp.nativeengine

import com.nexo.nativeapp.data.ProfileRepository
import com.nexo.nativeapp.security.ProfilePayloadCipher
import org.json.JSONObject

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
                // Basic structural check here; full schema acceptance is delegated to Xray -test.
                val json = JSONObject(raw)
                val outboundCount = json.optJSONArray("outbounds")?.length() ?: 0
                require(outboundCount in 1..128) {
                    "Stored Xray config must contain 1–128 outbounds."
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
