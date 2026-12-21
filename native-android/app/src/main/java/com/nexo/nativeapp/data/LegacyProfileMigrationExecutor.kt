package com.nexo.nativeapp.data

/**
 * Executes a validated legacy import without deleting or modifying the source store.
 * Caller must obtain consent, verify a backup, and provide a preflight-approved snapshot.
 * If a write fails, records written by this invocation are removed best-effort.
 */
class LegacyProfileMigrationExecutor(private val vault: NativeProfileVault) {
    suspend fun import(plan: LegacyProfileImportPlan): LegacyProfileMigrationResult {
        val importedIds = mutableListOf<String>()
        try {
            plan.profiles.forEachIndexed { index, profile ->
                vault.save(profile.id, profile.displayName,
                    profile.payloadJson.toByteArray(Charsets.UTF_8), index, profile.groupName)
                importedIds += profile.id
            }
            return LegacyProfileMigrationResult(importedIds.toList(), plan.selectedProfileId)
        } catch (failure: Throwable) {
            importedIds.asReversed().forEach { id -> runCatching { vault.remove(id) } }
            throw LegacyProfileMigrationException(importedIds.toList(), failure)
        }
    }
}

data class LegacyProfileMigrationResult(
    val importedProfileIds: List<String>,
    val selectedProfileId: String?,
)

class LegacyProfileMigrationException(
    val importedProfileIds: List<String>,
    cause: Throwable,
) : IllegalStateException(
    "Legacy profile migration failed; source data was not changed. " +
        "Native rollback was attempted for " + importedProfileIds.size + " imported profiles.",
    cause,
)
