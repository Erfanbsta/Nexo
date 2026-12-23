package com.nexo.nativeapp.data
import com.nexo.nativeapp.domain.ProfileReference
import com.nexo.nativeapp.security.ProfilePayloadCipher
/** Explicit-consent importer. Profiles and durable completion marker commit atomically; source stays untouched. */
class LegacyProfileMigrationExecutor(
    private val repository: ProfileRepository, private val cipher: ProfilePayloadCipher,
    private val backupVerifier: MigrationBackupVerifier, private val clock: () -> Long = System::currentTimeMillis,
) {
    suspend fun import(plan: LegacyProfileImportPlan, migrationId: String, snapshotSha256: String,
        userConsent: Boolean, backupId: String): LegacyProfileMigrationResult {
        require(userConsent) { "Explicit user consent is required before profile migration." }
        require(migrationId.isNotBlank() && migrationId.length <= MAX_MIGRATION_ID_LENGTH &&
            migrationId.none(Char::isISOControl) && snapshotSha256.matches(SHA256_PATTERN)) {
            "Migration identity or hash is invalid."
        }
        require(backupVerifier.isVerifiedAndRestorable(backupId, snapshotSha256)) { "Verified restorable encrypted backup required." }
        // Re-run side-effect-free validation at the write boundary; callers may construct
        // LegacyProfileImportPlan directly without going through the UI/preflight path.
        LegacyProfileMigrationPreflight.prepare(
            LegacyProfileExportSnapshot(
                LegacyProfileMigrationPreflight.SUPPORTED_SCHEMA_VERSION,
                plan.selectedProfileId,
                plan.profiles,
            ),
        )
        repository.getMigrationRecord(migrationId)?.let { previous ->
            require(previous.snapshotSha256.equals(snapshotSha256, ignoreCase = true)) { "Migration ID reused for different snapshot." }
            require(previous.importedCount == plan.profiles.size && previous.selectedProfileId == plan.selectedProfileId) {
                "Migration retry does not match the committed import plan."
            }
            return LegacyProfileMigrationResult(plan.profiles.map { it.id }, plan.selectedProfileId, true)
        }
        require(plan.profiles.none { it.id in repository.existingProfileIds() }) { "Native profile ID collision; no writes made." }
        val refs = plan.profiles.mapIndexed { index, profile ->
            val plaintext = profile.payloadJson.toByteArray(Charsets.UTF_8)
            val encrypted = try {
                cipher.encrypt(plaintext)
            } finally {
                plaintext.fill(0)
            }
            ProfileReference(profile.id, profile.displayName, encrypted, index, profile.groupName)
                .also { require(it.isValid()) { "Legacy profile cannot be represented by the Native profile model." } }
        }
        repository.importBatch(refs, MigrationRecordEntity(migrationId, snapshotSha256.lowercase(),
            refs.size, plan.selectedProfileId, clock()))
        return LegacyProfileMigrationResult(refs.map { it.id }, plan.selectedProfileId, false)
    }

    private companion object {
        const val MAX_MIGRATION_ID_LENGTH = 128
        val SHA256_PATTERN = Regex("[a-fA-F0-9]{64}")
    }
}
fun interface MigrationBackupVerifier {
    suspend fun isVerifiedAndRestorable(backupId: String, snapshotSha256: String): Boolean
}
data class LegacyProfileMigrationResult(val importedProfileIds: List<String>, val selectedProfileId: String?, val alreadyCommitted: Boolean)
