package com.nexo.nativeapp.data

import com.nexo.nativeapp.migration.NativeLegacyProfilePayloadCodec
import com.nexo.nativeapp.migration.NativeProfilePayloadParser
import java.net.Inet6Address
import java.net.InetAddress
import java.net.URI

/**
 * Versioned in-memory profiles exported by the legacy Flutter store. The full
 * source record remains opaque JSON until encrypted by NativeProfileVault.
 */
data class LegacyProfileImportRecord(
    val id: String,
    val displayName: String,
    val groupName: String?,
    val payloadJson: String,
)

data class LegacyAppSettings(
    val dnsMode: String? = null,
    val routingRules: String? = null,
    val blockedApplications: List<String> = emptyList(),
    val subscriptionUserAgent: String? = null,
    val customDnsEndpoint: String? = null,
    val customDnsBootstrap: String? = null,
    val engineOptionsJson: String? = null,
    val theme: String? = null,
    val hapticsEnabled: Boolean? = null,
    val reduceMotion: Boolean? = null,
    val textScale: Float? = null,
)

data class LegacyProfileExportSnapshot(
    val schemaVersion: Int,
    val selectedProfileId: String?,
    val profiles: List<LegacyProfileImportRecord>,
    val settings: LegacyAppSettings? = null,
)

data class LegacyProfileImportPlan(
    val profiles: List<LegacyProfileImportRecord>,
    val selectedProfileId: String?,
    val settings: LegacyAppSettings? = null,
    val schemaVersion: Int = LegacyProfileMigrationPreflight.SUPPORTED_SCHEMA_VERSION,
)

/** Encrypted journal used to finish preference application after a process restart. */
data class PendingLegacyMigration(
    val migrationId: String,
    val snapshotSha256: String,
    val profileCount: Int,
    val selectedProfileId: String?,
    val settings: LegacyAppSettings?,
    val schemaVersion: Int,
)

/** Side-effect-free validation before any future migration writes. */
object LegacyProfileMigrationPreflight {
    const val SUPPORTED_SCHEMA_VERSION = 2
    const val LEGACY_SCHEMA_VERSION = 1
    const val MAX_PROFILE_COUNT = 500
    const val MAX_PROFILE_ID_LENGTH = 128
    const val MAX_DISPLAY_NAME_LENGTH = 120
    const val MAX_GROUP_NAME_LENGTH = 120
    const val MAX_PAYLOAD_BYTES = 1_048_576

    fun prepare(
        snapshot: LegacyProfileExportSnapshot,
        existingNativeProfileIds: Set<String> = emptySet(),
    ): LegacyProfileImportPlan {
        require(snapshot.schemaVersion in LEGACY_SCHEMA_VERSION..SUPPORTED_SCHEMA_VERSION) {
            "Unsupported legacy profile export version."
        }
        require(snapshot.schemaVersion != SUPPORTED_SCHEMA_VERSION || snapshot.settings != null) {
            "Version 2 migration snapshot is missing application settings."
        }
        snapshot.settings?.let(::validateSettings)
        require(snapshot.profiles.size <= MAX_PROFILE_COUNT) {
            "Legacy profile export exceeds the supported profile count."
        }

        val seen = HashSet<String>(snapshot.profiles.size)
        snapshot.profiles.forEach { profile ->
            require(profile.id.isNotBlank()) { "Legacy profile id must not be blank." }
            require(profile.id.length <= MAX_PROFILE_ID_LENGTH) { "Legacy profile id is too long." }
            require(profile.displayName.isNotBlank()) { "Legacy profile name must not be blank." }
            require(profile.displayName.length <= MAX_DISPLAY_NAME_LENGTH) { "Legacy profile name is too long." }
            require(profile.groupName == null || profile.groupName.length <= MAX_GROUP_NAME_LENGTH) {
                "Legacy profile group name is too long."
            }
            require(profile.payloadJson.isNotBlank()) { "Legacy profile payload must not be empty." }
            val payloadBytes = profile.payloadJson.toByteArray(Charsets.UTF_8)
            try {
                require(payloadBytes.size <= MAX_PAYLOAD_BYTES) {
                    "Legacy profile payload exceeds the supported size."
                }
            } finally {
                payloadBytes.fill(0)
            }
            val legacyPayload = NativeLegacyProfilePayloadCodec.decodeOrNull(profile.payloadJson)
                ?: throw IllegalArgumentException("Legacy profile record does not match the supported Flutter ServerModel schema.")
            require(legacyPayload.id == profile.id && legacyPayload.displayName == profile.displayName &&
                legacyPayload.groupName == profile.groupName
            ) { "Legacy profile metadata does not match its exported record." }
            if (!legacyPayload.uri.trimStart().startsWith("{")) {
                val uriProtocol = legacyPayload.uri.substringBefore("://", "").uppercase()
                require(uriProtocol.isNotBlank() && legacyPayload.protocol.equals(uriProtocol, ignoreCase = true)) {
                    "Legacy profile protocol does not match its connection URI."
                }
            }
            // Validate the actual connection URI before consent/backup/import. A profile
            // must never be committed if the Native engine cannot parse its protocol link.
            NativeProfilePayloadParser.parse(legacyPayload.uri, legacyPayload.displayName)
            require(seen.add(profile.id)) { "Duplicate profile id in legacy export." }
            require(profile.id !in existingNativeProfileIds) {
                "A native profile already uses an imported profile id."
            }
        }

        val selectedId = snapshot.selectedProfileId
        require(selectedId == null || selectedId in seen) {
            "Selected profile id is missing from the legacy export."
        }

        // No data is written here. The caller must obtain explicit consent, verify
        // an encrypted backup, and commit through the transactional importer.
        return LegacyProfileImportPlan(snapshot.profiles.toList(), selectedId, snapshot.settings, snapshot.schemaVersion)
    }

    private fun validateSettings(settings: LegacyAppSettings) {
        require(settings.dnsMode == null || settings.dnsMode in setOf("profile", "cloudflare", "google", "quad9", "custom")) {
            "Legacy DNS mode is invalid."
        }
        require(settings.routingRules == null ||
            settings.routingRules.length <= 64 * 1024 &&
                settings.routingRules.none { it.isISOControl() && it !in setOf('\n', '\r', '\t') }) {
            "Legacy routing rules exceed the supported size or contain control characters."
        }
        require(settings.blockedApplications.size <= 256 &&
            settings.blockedApplications.distinct().size == settings.blockedApplications.size &&
            settings.blockedApplications.all { it.length in 1..255 && PACKAGE_NAME.matches(it) && it != NEXO_APPLICATION_ID }) {
            "Legacy split-tunnelling application list is invalid."
        }
        require(settings.subscriptionUserAgent == null || settings.subscriptionUserAgent.length <= 512 &&
            settings.subscriptionUserAgent.none(Char::isISOControl)) {
            "Legacy subscription User-Agent is invalid."
        }
        require(settings.customDnsEndpoint == null || settings.customDnsEndpoint.length <= 2048) {
            "Legacy custom DNS endpoint is too long."
        }
        require(settings.customDnsBootstrap == null || settings.customDnsBootstrap.length <= 128) {
            "Legacy custom DNS bootstrap value is too long."
        }
        val customEndpoint = settings.customDnsEndpoint?.takeIf { it.isNotBlank() }
        val customBootstrap = settings.customDnsBootstrap?.takeIf { it.isNotBlank() }
        require((customEndpoint == null) == (customBootstrap == null)) {
            "Legacy custom DNS endpoint and bootstrap address must be supplied together."
        }
        if (customEndpoint != null && customBootstrap != null) {
            val uri = runCatching { URI(customEndpoint) }.getOrNull()
            require(uri != null && uri.scheme.equals("https", ignoreCase = true) &&
                !uri.host.isNullOrBlank() && (uri.port == -1 || uri.port in 1..65535) &&
                uri.rawUserInfo == null && uri.rawQuery == null && uri.rawFragment == null) {
                "Legacy custom DNS endpoint must be a credential-free HTTPS URL without query or fragment."
            }
            require(isNumericIpAddress(customBootstrap)) {
                "Legacy custom DNS bootstrap must be a numeric IP address."
            }
        }
        require(settings.dnsMode != "custom" || customEndpoint != null) {
            "Custom DNS mode requires a saved endpoint and numeric bootstrap address."
        }
        settings.engineOptionsJson?.let { options ->
            val optionsBytes = options.toByteArray(Charsets.UTF_8)
            try {
                require(optionsBytes.size <= 64 * 1024) {
                    "Legacy engine options exceed the supported size."
                }
            } finally {
                optionsBytes.fill(0)
            }
        }
        require(settings.theme == null || settings.theme in setOf("system", "light", "dark")) {
            "Legacy theme preference is invalid."
        }
        require(settings.textScale == null || settings.textScale.isFinite() && settings.textScale in 0.9f..1.3f) {
            "Legacy text scale is invalid."
        }
    }

    private fun isNumericIpAddress(value: String): Boolean {
        val candidate = value.trim()
        val ipv4Octets = candidate.split('.')
        if (ipv4Octets.size == 4 && ipv4Octets.all { octet ->
                octet.isNotEmpty() && octet.length <= 3 &&
                    octet.all(Char::isDigit) && octet.toIntOrNull()?.let { it in 0..255 } == true
            }) return true
        return candidate.contains(':') && '%' !in candidate &&
            runCatching { InetAddress.getByName(candidate) is Inet6Address }.getOrDefault(false)
    }

    private const val NEXO_APPLICATION_ID = "com.nexo.nexo_vpn"
    private val PACKAGE_NAME = Regex("[A-Za-z_][A-Za-z0-9_]*(?:\\\\.[A-Za-z_][A-Za-z0-9_]*)+")
}
