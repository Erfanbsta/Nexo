package com.nexo.nativeapp.data
import com.nexo.nativeapp.domain.ProfileReference
import com.nexo.nativeapp.security.ProfilePayloadCipher
import com.nexo.nativeapp.migration.NativeLegacyProfilePayloadCodec
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test
import org.json.JSONObject
class LegacyProfileMigrationExecutorTest {
    @Test fun importsEncryptedBatchAndRecordsSelectedProfile() = runTest {
        val repo = FakeRepository(); val result = executor(repo).import(plan(), "migration-1", HASH, true, "backup-1")
        assertEquals(listOf("a","b"), result.importedProfileIds); assertEquals("b", result.selectedProfileId)
        assertEquals(listOf("a","b"), repo.items.value.map { it.id }); assertTrue(repo.items.value.all { it.secretKey.startsWith("enc:") })
        val storedEnvelope = IdentityCipher.decrypt(repo.items.value.first().secretKey).toString(Charsets.UTF_8)
        val decodedLegacy = requireNotNull(NativeLegacyProfilePayloadCodec.decodeOrNull(storedEnvelope))
        assertEquals("a", decodedLegacy.id)
        assertEquals("Alpha", decodedLegacy.displayName)
        assertEquals("Group", decodedLegacy.groupName)
        assertEquals(HASH, repo.records["migration-1"]?.snapshotSha256); assertEquals(2, repo.records["migration-1"]?.importedCount)
    }
    @Test fun refusesWithoutConsentOrVerifiedBackup() = runTest {
        val repo = FakeRepository()
        try { executor(repo).import(plan(), "migration-1", HASH, false, "backup-1"); fail("Consent required") } catch (_: IllegalArgumentException) {}
        assertTrue(repo.items.value.isEmpty()); repo.backupValid = false
        try { executor(repo).import(plan(), "migration-1", HASH, true, "backup-1"); fail("Backup required") } catch (_: IllegalArgumentException) {}
        assertTrue(repo.items.value.isEmpty())
    }
    @Test fun exactRepeatIsIdempotentAndChangedSnapshotRejected() = runTest {
        val repo = FakeRepository(); val ex = executor(repo)
        ex.import(plan(), "migration-1", HASH, true, "backup-1")
        assertTrue(ex.import(plan(), "migration-1", HASH, true, "backup-1").alreadyCommitted)
        assertEquals(2, repo.items.value.size)
        try { ex.import(plan(), "migration-1", "a".repeat(64), true, "backup-1"); fail("Changed snapshot rejected") } catch (_: IllegalArgumentException) {}
    }
    @Test fun retryWithDifferentSelectedProfileIsRejected() = runTest {
        val repo = FakeRepository(); val ex = executor(repo)
        ex.import(plan(), "migration-1", HASH, true, "backup-1")
        val changedPlan = LegacyProfileMigrationPreflight.prepare(
            LegacyProfileExportSnapshot(1, null, plan().profiles),
        )
        try {
            ex.import(changedPlan, "migration-1", HASH, true, "backup-1")
            fail("Changed import plan must be rejected")
        } catch (_: IllegalArgumentException) {}
        assertEquals(2, repo.items.value.size)
    }

    @Test fun rejectsOversizedOrControlCharacterMigrationIds() = runTest {
        val repo = FakeRepository()
        for (invalidId in listOf("x".repeat(129), "migration\n1")) {
            try {
                executor(repo).import(plan(), invalidId, HASH, true, "backup-1")
                fail("Invalid migration id must be rejected")
            } catch (_: IllegalArgumentException) {}
        }
        assertTrue(repo.items.value.isEmpty())
        assertTrue(repo.records.isEmpty())
    }

    @Test fun rejectsPlansThatBypassPreflightBeforeAnyWrites() = runTest {
        val repo = FakeRepository()
        val invalidPlans = listOf(
            LegacyProfileImportPlan(
                listOf(LegacyProfileImportRecord("x".repeat(129), "Name", null, """{"uri":"x"}""")),
                null,
            ),
            LegacyProfileImportPlan(
                listOf(LegacyProfileImportRecord("valid-id", "n".repeat(121), null, """{"uri":"x"}""")),
                null,
            ),
            LegacyProfileImportPlan(
                listOf(LegacyProfileImportRecord("valid-id", "Name", null, "x".repeat(1_048_577))),
                null,
            ),
        )
        invalidPlans.forEach { invalid ->
            try {
                executor(repo).import(invalid, "migration-1", HASH, true, "backup-1")
                fail("Invalid import plan must be rejected")
            } catch (_: IllegalArgumentException) {}
        }
        assertTrue(repo.items.value.isEmpty())
        assertTrue(repo.records.isEmpty())
    }

    @Test fun batchFailureLeavesNoPartialRowsOrMarker() = runTest {
        val repo = FakeRepository(failBatch = true)
        try { executor(repo).import(plan(), "migration-1", HASH, true, "backup-1"); fail("Expected failure") } catch (_: IllegalStateException) {}
        assertTrue(repo.items.value.isEmpty()); assertTrue(repo.records.isEmpty())
    }
    private fun executor(repo: FakeRepository) = LegacyProfileMigrationExecutor(repo, IdentityCipher,
        MigrationBackupVerifier { id, hash -> repo.backupValid && id == "backup-1" && hash == HASH })
    private fun plan() = LegacyProfileMigrationPreflight.prepare(LegacyProfileExportSnapshot(1, "b",
        listOf(legacyRecord("a", "Alpha", "Group"), legacyRecord("b", "Beta", null))))

    private fun legacyRecord(id: String, name: String, group: String?) = LegacyProfileImportRecord(
        id, name, group,
        JSONObject().apply {
            put("id", id)
            put("name", name)
            put("providerName", name)
            put("customName", JSONObject.NULL)
            put("uri", "vless://123e4567-e89b-12d3-a456-426614174000@example.test:443?type=tcp&security=tls&sni=example.test")
            put("protocol", "VLESS")
            put("createdAt", "2026-12-24T00:00:00.000Z")
            put("subscriptionUrl", JSONObject.NULL)
            put("subscriptionUserAgent", JSONObject.NULL)
            put("groupName", group ?: JSONObject.NULL)
            put("rawInput", JSONObject.NULL)
            put("isFavorite", false)
            put("allowInsecureHttp", false)
            put("allowInsecureCertificate", false)
        }.toString(),
    )
    private class FakeRepository(private val failBatch: Boolean = false) : ProfileRepository {
        val items = MutableStateFlow<List<ProfileReference>>(emptyList()); val records = mutableMapOf<String,MigrationRecordEntity>(); var backupValid = true
        override fun observeProfiles(): Flow<List<ProfileReference>> = items
        override suspend fun save(profile: ProfileReference) { items.value = items.value.filterNot { it.id == profile.id } + profile }
        override suspend fun remove(id: String) { items.value = items.value.filterNot { it.id == id } }
        override suspend fun clear() { items.value = emptyList() }
        override suspend fun importBatch(profiles: List<ProfileReference>, migrationRecord: MigrationRecordEntity) {
            if (failBatch) error("simulated transaction failure")
            items.value += profiles; records[migrationRecord.migrationId] = migrationRecord
        }
        override suspend fun getMigrationRecord(migrationId: String) = records[migrationId]
        override suspend fun existingProfileIds() = items.value.map { it.id }.toSet()
    }
    private object IdentityCipher : ProfilePayloadCipher {
        override fun encrypt(plaintext: ByteArray) = "enc:" + plaintext.decodeToString()
        override fun decrypt(encoded: String) = encoded.removePrefix("enc:").toByteArray()
    }
    private companion object { val HASH = "0123456789abcdef".repeat(4) }
}
