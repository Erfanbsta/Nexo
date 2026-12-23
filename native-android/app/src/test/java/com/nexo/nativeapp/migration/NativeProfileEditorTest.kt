package com.nexo.nativeapp.migration

import com.nexo.nativeapp.data.MigrationRecordEntity
import com.nexo.nativeapp.data.ProfileRepository
import com.nexo.nativeapp.domain.ProfileReference
import com.nexo.nativeapp.security.ProfilePayloadCipher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.fail
import org.junit.Test

class NativeProfileEditorTest {
    @Test
    fun abortsEditWhenAnotherStoredProfileContainsMalformedUtf8() = runTest {
        val current = ProfileReference("current", "Current", "current-ciphertext", 0)
        val other = ProfileReference("other", "Other", "invalid-utf8-ciphertext", 1)
        val repository = TestRepository(listOf(current, other))
        val cipher = object : ProfilePayloadCipher {
            override fun encrypt(plaintext: ByteArray): String = plaintext.decodeToString()
            override fun decrypt(encoded: String): ByteArray = when (encoded) {
                "current-ciphertext" -> "vless://123e4567-e89b-12d3-a456-426614174000@old.example:443".toByteArray()
                else -> byteArrayOf(0xC3.toByte(), 0x28)
            }
        }

        try {
            NativeProfileEditor(repository, cipher).updatePayload(
                "current",
                "vless://123e4567-e89b-12d3-a456-426614174001@new.example:443",
            )
            fail("Malformed stored UTF-8 must abort profile editing")
        } catch (failure: IllegalStateException) {
            assertEquals("An existing profile payload is not valid UTF-8; profile edit was aborted.", failure.message)
        }
        assertEquals(0, repository.saves)
    }

    @Test
    fun abortsEditBeforeDecryptingOversizedExistingCiphertext() = runTest {
        val current = ProfileReference("current", "Current", "current-ciphertext", 0)
        val oversized = ProfileReference(
            "other",
            "Other",
            "x".repeat(NativeProfilePayloadParser.MAX_ENCRYPTED_PAYLOAD_CHARS + 1),
            1,
        )
        val repository = TestRepository(listOf(current, oversized))
        val cipher = object : ProfilePayloadCipher {
            override fun encrypt(plaintext: ByteArray): String = plaintext.decodeToString()
            override fun decrypt(encoded: String): ByteArray {
                if (encoded == "current-ciphertext") {
                    return "vless://123e4567-e89b-12d3-a456-426614174000@old.example:443".toByteArray()
                }
                error("Oversized ciphertext must be rejected before decrypt")
            }
        }

        try {
            NativeProfileEditor(repository, cipher).updatePayload(
                "current",
                "vless://123e4567-e89b-12d3-a456-426614174001@new.example:443",
            )
            fail("Oversized stored ciphertext must abort profile editing")
        } catch (failure: IllegalStateException) {
            assertEquals("An existing encrypted profile exceeds the size limit; profile edit was aborted.", failure.message)
        }
        assertEquals(0, repository.saves)
    }

    private class TestRepository(private val profiles: List<ProfileReference>) : ProfileRepository {
        var saves = 0
        override fun observeProfiles(): Flow<List<ProfileReference>> = flowOf(profiles)
        override suspend fun save(profile: ProfileReference) { saves++ }
        override suspend fun remove(id: String) = Unit
        override suspend fun clear() = Unit
        override suspend fun importBatch(profiles: List<ProfileReference>, migrationRecord: MigrationRecordEntity) = Unit
        override suspend fun getMigrationRecord(migrationId: String): MigrationRecordEntity? = null
        override suspend fun existingProfileIds(): Set<String> = profiles.map { it.id }.toSet()
        override suspend fun findById(id: String): ProfileReference? = profiles.firstOrNull { it.id == id }
    }
}
