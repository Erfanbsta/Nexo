package com.nexo.nativeapp.nativeengine

import com.nexo.nativeapp.data.ProfileRepository
import com.nexo.nativeapp.security.ProfilePayloadCipher
import com.nexo.nativeapp.migration.NativeProfilePayloadParser
import com.nexo.nativeapp.migration.NativeLegacyProfilePayloadCodec
import com.nexo.nativeapp.migration.ParsedNativeProfilePayload
import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction
import kotlinx.coroutines.CancellationException

/**
 * Resolves an encrypted Native profile into the Xray JSON input expected by
 * the engine adapter. It never starts a process or VPN service.
 */
class UnsupportedProfileProtocolException :
    NativeProfileResolutionException(NativeProfileResolutionFailure.UNSUPPORTED_PROTOCOL)

class NativeProfileConfigResolver(
    private val repository: ProfileRepository,
    private val cipher: ProfilePayloadCipher,
) {
    /** The Xray input, plus the companion client it needs when the profile is not a native Xray protocol. */
    class Resolved(val configJson: String, val masterDns: NativeMasterDnsSession? = null)

    suspend fun resolve(profileId: String): String = resolveDetailed(profileId).configJson

    suspend fun resolveDetailed(profileId: String): Resolved {
        if (profileId.isBlank()) {
            throw NativeProfileResolutionException(NativeProfileResolutionFailure.INVALID_PROFILE_ID)
        }
        val profile = try {
            repository.findById(profileId)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            throw NativeProfileResolutionException(NativeProfileResolutionFailure.INTERNAL_ERROR, failure)
        } ?: throw NativeProfileResolutionException(NativeProfileResolutionFailure.PROFILE_NOT_FOUND)

        if (profile.secretKey.length > MAX_ENCRYPTED_PROFILE_CHARS || profile.secretKey.isBlank()) {
            throw NativeProfileResolutionException(NativeProfileResolutionFailure.INVALID_STORED_PAYLOAD)
        }
        val decrypted = try {
            cipher.decrypt(profile.secretKey)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            throw NativeProfileResolutionException(NativeProfileResolutionFailure.DECRYPTION_FAILED, failure)
        }
        if (decrypted.size > MAX_PROFILE_PAYLOAD_BYTES) {
            // The decryptor has already materialized plaintext; clear it before
            // rejecting an oversized payload so this early exit does not retain it.
            decrypted.fill(0)
            throw NativeProfileResolutionException(NativeProfileResolutionFailure.INVALID_STORED_PAYLOAD)
        }

        // Reject malformed UTF-8 instead of silently replacing bytes with U+FFFD.
        // Replacement decoding can alter credentials or config tokens before validation.
        val payload = try {
            Charsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
                .decode(ByteBuffer.wrap(decrypted))
                .toString()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            throw NativeProfileResolutionException(NativeProfileResolutionFailure.INVALID_ENCODING, failure)
        } finally {
            // The cipher-owned plaintext buffer is no longer needed after decoding.
            decrypted.fill(0)
        }

        val raw = payload.trim()
        if (raw.isBlank()) {
            throw NativeProfileResolutionException(NativeProfileResolutionFailure.INVALID_STORED_PAYLOAD)
        }
        val legacyPayload = try {
            NativeLegacyProfilePayloadCodec.decodeOrNull(raw)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            throw NativeProfileResolutionException(NativeProfileResolutionFailure.INVALID_PROFILE_FORMAT, failure)
        }
        if (legacyPayload != null && (
                legacyPayload.id != profile.id ||
                    legacyPayload.displayName != profile.displayName ||
                    legacyPayload.groupName != profile.groupName
            )
        ) {
            throw NativeProfileResolutionException(NativeProfileResolutionFailure.INVALID_LEGACY_METADATA)
        }

        val connectionPayload = legacyPayload?.uri?.trim() ?: raw
        if (connectionPayload.isBlank()) {
            throw NativeProfileResolutionException(NativeProfileResolutionFailure.INVALID_STORED_PAYLOAD)
        }
        return try {
            if (NativeMasterDnsLink.isLink(connectionPayload)) {
                val session = NativeMasterDnsSession.create(NativeMasterDnsLink.decode(connectionPayload))
                return Resolved(session.xrayConfig(), session)
            }
            Resolved(when {
                connectionPayload.startsWith("vless://", ignoreCase = true) ->
                    NativeVlessConfigConverter.convert(connectionPayload)
                connectionPayload.startsWith("trojan://", ignoreCase = true) ->
                    NativeTrojanConfigConverter.convert(connectionPayload)
                connectionPayload.startsWith("vmess://", ignoreCase = true) ->
                    NativeVmessConfigConverter.convert(connectionPayload)
                connectionPayload.startsWith("ss://", ignoreCase = true) ->
                    NativeShadowsocksConfigConverter.convert(connectionPayload)
                connectionPayload.startsWith("socks://", ignoreCase = true) ||
                    connectionPayload.startsWith("socks5://", ignoreCase = true) ->
                    NativeSocksConfigConverter.convert(connectionPayload)
                connectionPayload.startsWith("http://", ignoreCase = true) ||
                    connectionPayload.startsWith("https://", ignoreCase = true) ->
                    NativeHttpConfigConverter.convert(connectionPayload)
                connectionPayload.startsWith("hysteria2://", ignoreCase = true) ||
                    connectionPayload.startsWith("hy2://", ignoreCase = true) ->
                    NativeHysteria2ConfigConverter.convert(connectionPayload)
                connectionPayload.startsWith("masque://", ignoreCase = true) ->
                    NativeMasqueConfigConverter.convert(connectionPayload)
                connectionPayload.startsWith("wireguard://", ignoreCase = true) ||
                    connectionPayload.startsWith("wg://", ignoreCase = true) ->
                    NativeWireGuardConfigConverter.convert(connectionPayload)
                connectionPayload.startsWith("{") -> {
                    // Apply the same bounded import/schema checks to stored raw configs;
                    // full engine-specific schema acceptance still requires Xray -test.
                    val parsed = NativeProfilePayloadParser.parse(connectionPayload)
                    when (parsed) {
                        is ParsedNativeProfilePayload.XrayJson -> connectionPayload
                        is ParsedNativeProfilePayload.CustomOutbound -> NativeCustomOutboundConfigConverter.convert(connectionPayload)
                        else -> throw IllegalArgumentException("Unsupported stored JSON profile format.")
                    }
                }
                else -> throw NativeProfileResolutionException(NativeProfileResolutionFailure.UNSUPPORTED_PROTOCOL)
            })
        } catch (failure: NativeProfileResolutionException) {
            throw failure
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            throw NativeProfileResolutionException(NativeProfileResolutionFailure.INVALID_PROFILE_FORMAT, failure)
        }
    }

    suspend fun resolveSelected(selectedProfileId: String?): String =
        resolveSelectedDetailed(selectedProfileId).configJson

    suspend fun resolveSelectedDetailed(selectedProfileId: String?): Resolved {
        if (selectedProfileId.isNullOrBlank()) {
            throw NativeProfileResolutionException(NativeProfileResolutionFailure.INVALID_PROFILE_ID)
        }
        return resolveDetailed(selectedProfileId)
    }

    companion object {
        const val MAX_PROFILE_PAYLOAD_BYTES = NativeProfilePayloadParser.MAX_PAYLOAD_BYTES
        const val MAX_ENCRYPTED_PROFILE_CHARS = NativeProfilePayloadParser.MAX_ENCRYPTED_PAYLOAD_CHARS
    }
}
