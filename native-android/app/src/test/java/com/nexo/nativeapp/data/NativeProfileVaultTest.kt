package com.nexo.nativeapp.data

import com.nexo.nativeapp.domain.ProfileReference
import com.nexo.nativeapp.security.ProfilePayloadCipher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertNotEquals
import org.junit.Test

class NativeProfileVaultTest {
    @Test
    fun savePersistsOnlyCiphertextAndLoadReturnsOriginalPayload() = runTest {
        val repository = InMemoryProfileRepository()
        val cipher = TestCipher()
        val vault = NativeProfileVault(repository, cipher)
        val original = """{"type":"vless","id":"sensitive-user-token"}""".toByteArray()

        vault.save("profile-1", "Test profile", original, groupName = "Imported")

        val stored = repository.items.value.single()
        assertNotEquals(String(original), stored.secretKey)
        assertEquals("Test profile", stored.displayName)
        assertArrayEquals(original, vault.loadPayload("profile-1"))
    }

    @Test
    fun loadMissingProfileReturnsNull() = runTest {
        val vault = NativeProfileVault(InMemoryProfileRepository(), TestCipher())
        assertNull(vault.loadPayload("missing"))
    }

    private class TestCipher : ProfilePayloadCipher {
        override fun encrypt(plaintext: ByteArray): String =
            "test-encrypted:" + plaintext.decodeToString()
        override fun decrypt(encoded: String): ByteArray =
            encoded.removePrefix("test-encrypted:").toByteArray()
    }

    private class InMemoryProfileRepository : ProfileRepository {
        val items = MutableStateFlow<List<ProfileReference>>(emptyList())
        override fun observeProfiles(): Flow<List<ProfileReference>> = items
        override suspend fun save(profile: ProfileReference) {
            items.value = items.value.filterNot { it.id == profile.id } + profile
        }
        override suspend fun remove(id: String) {
            items.value = items.value.filterNot { it.id == id }
        }
        override suspend fun clear() {
            items.value = emptyList()
        }
    }
}
