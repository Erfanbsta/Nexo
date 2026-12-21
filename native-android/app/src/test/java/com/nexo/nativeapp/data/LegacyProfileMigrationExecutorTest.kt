package com.nexo.nativeapp.data

import com.nexo.nativeapp.domain.ProfileReference
import com.nexo.nativeapp.security.ProfilePayloadCipher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.fail
import org.junit.Test

class LegacyProfileMigrationExecutorTest {
    @Test
    fun importsInSourceOrderAndReturnsSelectedProfile() = runTest {
        val repository = FakeRepository()
        val executor = LegacyProfileMigrationExecutor(NativeProfileVault(repository, IdentityCipher))
        val plan = validPlan()
        val result = executor.import(plan)
        assertEquals(listOf("a", "b"), result.importedProfileIds)
        assertEquals("b", result.selectedProfileId)
        assertEquals(listOf("a", "b"), repository.items.value.map { it.id })
        assertEquals(listOf(0, 1), repository.items.value.map { it.sortOrder })
    }

    @Test
    fun failureRollsBackRecordsWrittenByThisInvocation() = runTest {
        val repository = FakeRepository(failOnId = "b")
        val executor = LegacyProfileMigrationExecutor(NativeProfileVault(repository, IdentityCipher))
        try {
            executor.import(validPlan())
            fail("Expected migration failure")
        } catch (error: LegacyProfileMigrationException) {
            assertEquals(listOf("a"), error.importedProfileIds)
            assertEquals(emptyList<ProfileReference>(), repository.items.value)
        }
    }

    private fun validPlan() = LegacyProfileMigrationPreflight.prepare(LegacyProfileExportSnapshot(
        schemaVersion = 1, selectedProfileId = "b", profiles = listOf(
            LegacyProfileImportRecord("a", "Alpha", "Group", """{"uri":"a"}"""),
            LegacyProfileImportRecord("b", "Beta", null, """{"uri":"b"}"""),
        ),
    ))

    private class FakeRepository(private val failOnId: String? = null) : ProfileRepository {
        val items = MutableStateFlow<List<ProfileReference>>(emptyList())
        override fun observeProfiles(): Flow<List<ProfileReference>> = items
        override suspend fun save(profile: ProfileReference) {
            if (profile.id == failOnId) error("simulated persistence failure")
            items.value = items.value.filterNot { it.id == profile.id } + profile
        }
        override suspend fun remove(id: String) { items.value = items.value.filterNot { it.id == id } }
        override suspend fun clear() { items.value = emptyList() }
    }

    private object IdentityCipher : ProfilePayloadCipher {
        override fun encrypt(plaintext: ByteArray): String = plaintext.decodeToString()
        override fun decrypt(encoded: String): ByteArray = encoded.toByteArray()
    }
}
