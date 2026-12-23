package com.nexo.nativeapp.data

import com.nexo.nativeapp.migration.NativeLegacyProfilePayloadCodec
import com.nexo.nativeapp.migration.NativeProfilePayloadParser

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

data class LegacyProfileExportSnapshot(
    val schemaVersion: Int,
    val selectedProfileId: String?,
    val profiles: List<LegacyProfileImportRecord>,
)

data class LegacyProfileImportPlan(
    val profiles: List<LegacyProfileImportRecord>,
    val selectedProfileId: String?,
)

/** Side-effect-free validation before any future migration writes. */
object LegacyProfileMigrationPreflight {
    const val SUPPORTED_SCHEMA_VERSION = 1
    const val MAX_PROFILE_COUNT = 500
    const val MAX_PROFILE_ID_LENGTH = 128
    const val MAX_DISPLAY_NAME_LENGTH = 120
    const val MAX_GROUP_NAME_LENGTH = 120
    const val MAX_PAYLOAD_BYTES = 1_048_576

    fun prepare(
        snapshot: LegacyProfileExportSnapshot,
        existingNativeProfileIds: Set<String> = emptySet(),
    ): LegacyProfileImportPlan {
        require(snapshot.schemaVersion == SUPPORTED_SCHEMA_VERSION) {
            "Unsupported legacy profile export version."
        }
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
            require(profile.payloadJson.toByteArray(Charsets.UTF_8).size <= MAX_PAYLOAD_BYTES) {
                "Legacy profile payload exceeds the supported size."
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

        // No data is written here. Future migration must verify an encrypted
        // backup, obtain user consent, and commit via a Room transaction.
        return LegacyProfileImportPlan(snapshot.profiles.toList(), selectedId)
    }
}
