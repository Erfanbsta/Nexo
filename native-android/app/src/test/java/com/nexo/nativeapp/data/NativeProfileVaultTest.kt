package com.nexo.nativeapp.data
import com.nexo.nativeapp.domain.ProfileReference
import com.nexo.nativeapp.security.ProfilePayloadCipher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test
class NativeProfileVaultTest {
    @Test fun savePersistsOnlyCiphertextAndLoadReturnsOriginalPayload() = runTest {
        val repo = InMemoryProfileRepository(); val vault = NativeProfileVault(repo, TestCipher())
        val original = """{"type":"vless","id":"sensitive-user-token"}""".toByteArray()
        vault.save("profile-1", "Test profile", original, groupName = "Imported")
        val stored = repo.items.value.single()
        assertNotEquals(String(original), stored.secretKey); assertEquals("Test profile", stored.displayName)
        assertArrayEquals(original, vault.loadPayload("profile-1"))
    }
    @Test fun vaultAcceptsMaximumSupportedPayload() = runTest {
        val repo = InMemoryProfileRepository()
        NativeProfileVault(repo, TestCipher()).save(
            "profile-large", "Large profile", ByteArray(NativeProfileVault.MAX_PROFILE_PAYLOAD_BYTES),
        )
        assertEquals(1, repo.items.value.size)
    }
    @Test fun vaultRejectsOversizedPayloadBeforeEncryption() = runTest {
        val repo = InMemoryProfileRepository()
        try {
            NativeProfileVault(repo, TestCipher()).save(
                "profile-large", "Large profile", ByteArray(NativeProfileVault.MAX_PROFILE_PAYLOAD_BYTES + 1),
            )
            fail("Oversized profile must be rejected")
        } catch (_: IllegalArgumentException) {}
        assertTrue(repo.items.value.isEmpty())
    }
    @Test fun loadMissingProfileReturnsNull() = runTest { assertNull(NativeProfileVault(InMemoryProfileRepository(), TestCipher()).loadPayload("missing")) }
    private class TestCipher : ProfilePayloadCipher {
        override fun encrypt(plaintext: ByteArray) = "test-encrypted:" + plaintext.decodeToString()
        override fun decrypt(encoded: String) = encoded.removePrefix("test-encrypted:").toByteArray()
    }
    private class InMemoryProfileRepository : ProfileRepository {
        val items = MutableStateFlow<List<ProfileReference>>(emptyList()); val migrations = mutableMapOf<String, MigrationRecordEntity>()
        override fun observeProfiles(): Flow<List<ProfileReference>> = items
        override suspend fun save(profile: ProfileReference) { items.value = items.value.filterNot { it.id == profile.id } + profile }
        override suspend fun remove(id: String) { items.value = items.value.filterNot { it.id == id } }
        override suspend fun clear() { items.value = emptyList() }
        override suspend fun importBatch(profiles: List<ProfileReference>, migrationRecord: MigrationRecordEntity) { items.value += profiles; migrations[migrationRecord.migrationId] = migrationRecord }
        override suspend fun getMigrationRecord(migrationId: String) = migrations[migrationId]
        override suspend fun existingProfileIds() = items.value.map { it.id }.toSet()
    }
}
