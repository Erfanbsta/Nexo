package com.nexo.nativeapp.nativeengine

import com.nexo.nativeapp.data.ProfileRepository
import com.nexo.nativeapp.security.ProfilePayloadCipher
import com.nexo.nativeapp.migration.NativeProfilePayloadParser
import com.nexo.nativeapp.migration.NativeLegacyProfilePayloadCodec
import com.nexo.nativeapp.migration.ParsedNativeProfilePayload
import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction

/**
 * Resolves an encrypted Native profile into the Xray JSON input expected by
 * the engine adapter. It never starts a process or VPN service.
 */
class UnsupportedProfileProtocolException(message: String) : IllegalArgumentException(message)

class NativeProfileConfigResolver(
    private val repository: ProfileRepository,
    private val cipher: ProfilePayloadCipher,
) {
    suspend fun resolve(profileId: String): String {
        require(profileId.isNotBlank()) { "Profile ID is required." }
        val profile = repository.findById(profileId) ?: error("Selected Native profile was not found.")
        require(profile.secretKey.length <= MAX_ENCRYPTED_PROFILE_CHARS) { "Encrypted Native profile payload exceeds the size limit." }
        require(profile.secretKey.isNotBlank()) { "Encrypted Native profile payload is empty." }
        val decrypted = try {
            cipher.decrypt(profile.secretKey)
        } catch (failure: Exception) {
            throw IllegalStateException("Native profile could not be decrypted safely.", failure)
        }
        if (decrypted.size > MAX_PROFILE_PAYLOAD_BYTES) {
            // The decryptor has already materialized plaintext; clear it before
            // rejecting an oversized payload so this early exit does not retain it.
            decrypted.fill(0)
            throw IllegalArgumentException("Native profile payload exceeds the size limit.")
        }
        // Reject malformed UTF-8 instead of silently replacing bytes with U+FFFD.
        // Replacement decoding can alter credentials or config tokens before validation.
        val payload = try {
            Charsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
                .decode(ByteBuffer.wrap(decrypted))
                .toString()
        } catch (failure: Exception) {
            throw IllegalStateException("Native profile payload is not valid UTF-8.", failure)
        } finally {
            // The cipher-owned plaintext buffer is no longer needed after decoding.
            // Clear it on both success and malformed-input failure.
            decrypted.fill(0)
        }
        val raw = payload.trim()
        require(raw.isNotBlank()) { "Native profile payload is empty." }
        val legacyPayload = NativeLegacyProfilePayloadCodec.decodeOrNull(raw)
        if (legacyPayload != null) {
            require(
                legacyPayload.id == profile.id &&
                    legacyPayload.displayName == profile.displayName &&
                    legacyPayload.groupName == profile.groupName
            ) { "Stored legacy profile metadata does not match its Native profile record." }
        }
        val connectionPayload = legacyPayload?.uri?.trim() ?: raw
        require(connectionPayload.isNotBlank()) { "Native profile connection URI is empty." }
        return when {
            connectionPayload.startsWith("hysteria2://", ignoreCase = true) || connectionPayload.startsWith("hy2://", ignoreCase = true) ->
                throw UnsupportedProfileProtocolException("Hysteria2 is not supported by the Xray-only runtime. This profile needs a compatible engine.")
            connectionPayload.startsWith("vless://", ignoreCase = true) -> NativeVlessConfigConverter.convert(connectionPayload)
            connectionPayload.startsWith("trojan://", ignoreCase = true) -> NativeTrojanConfigConverter.convert(connectionPayload)
            connectionPayload.startsWith("vmess://", ignoreCase = true) -> NativeVmessConfigConverter.convert(connectionPayload)
            connectionPayload.startsWith("ss://", ignoreCase = true) -> NativeShadowsocksConfigConverter.convert(connectionPayload)
            connectionPayload.startsWith("socks://", ignoreCase = true) || connectionPayload.startsWith("socks5://", ignoreCase = true) -> NativeSocksConfigConverter.convert(connectionPayload)
            connectionPayload.startsWith("{") -> {
                // Apply the same bounded import/schema checks to stored raw configs;
                // full engine-specific schema acceptance still requires Xray -test.
                val parsed = NativeProfilePayloadParser.parse(connectionPayload)
                require(parsed is ParsedNativeProfilePayload.XrayJson) {
                    "Stored Xray config could not be validated."
                }
                connectionPayload
            }
            else -> error("This Native profile protocol does not yet have an Xray config converter.")
        }
    }

    suspend fun resolveSelected(selectedProfileId: String?): String {
        require(!selectedProfileId.isNullOrBlank()) { "No Native profile is selected." }
        return resolve(selectedProfileId)
    }

    companion object {
        const val MAX_PROFILE_PAYLOAD_BYTES = NativeProfilePayloadParser.MAX_PAYLOAD_BYTES
        const val MAX_ENCRYPTED_PROFILE_CHARS = NativeProfilePayloadParser.MAX_ENCRYPTED_PAYLOAD_CHARS
    }
}
