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
import org.json.JSONObject

class NativeProfileEditorTest {
    @Test
    fun preservesLegacySubscriptionAndDisplayMetadataWhenEditingMigratedProfile() = runTest {
        val originalLink = "vless://123e4567-e89b-12d3-a456-426614174000@old.example:443?type=tcp"
        val original = JSONObject().apply {
            put("id", "current")
            put("name", "Current")
            put("providerName", "Provider name")
            put("customName", "Current")
            put("uri", originalLink)
            put("protocol", "VLESS")
            put("createdAt", "2026-12-24T00:00:00.000Z")
            put("subscriptionUrl", "https://sub.example.test/token")
            put("subscriptionUserAgent", "Nexo/4.1.1")
            put("groupName", "Work")
            put("rawInput", originalLink)
            put("isFavorite", true)
            put("allowInsecureHttp", false)
            put("allowInsecureCertificate", true)
        }.toString()
        val repository = TestRepository(listOf(ProfileReference("current", "Current", original, 0, "Work")))
        val cipher = object : ProfilePayloadCipher {
            override fun encrypt(plaintext: ByteArray): String = plaintext.decodeToString()
            override fun decrypt(encoded: String): ByteArray = encoded.toByteArray()
        }
        val updatedLink = "vless://123e4567-e89b-12d3-a456-426614174001@new.example:443?type=tcp"
        NativeProfileEditor(repository, cipher).updatePayload("current", updatedLink)
        val stored = requireNotNull(repository.savedProfile)
        val envelope = requireNotNull(NativeLegacyProfilePayloadCodec.decodeOrNull(stored.secretKey))
        assertEquals(updatedLink, envelope.uri)
        val metadata = JSONObject(stored.secretKey)
        assertEquals("https://sub.example.test/token", metadata.getString("subscriptionUrl"))
        assertEquals("Nexo/4.1.1", metadata.getString("subscriptionUserAgent"))
        assertEquals("Provider name", metadata.getString("providerName"))
        assertEquals(true, metadata.getBoolean("isFavorite"))
        assertEquals(true, metadata.getBoolean("allowInsecureCertificate"))
    }

    @Test
    fun payloadAndRenameAreCommittedTogetherForMigratedProfiles() = runTest {
        val originalLink = "vless://123e4567-e89b-12d3-a456-426614174000@old.example:443"
        val envelope = JSONObject().apply {
            put("id", "current")
            put("name", "Current")
            put("providerName", "Provider")
            put("customName", "Current")
            put("uri", originalLink)
            put("protocol", "VLESS")
            put("createdAt", "2026-12-24T00:00:00.000Z")
            put("subscriptionUrl", "https://sub.example.test/token")
            put("groupName", "Work")
        }.toString()
        val repository = TestRepository(listOf(ProfileReference("current", "Current", envelope, 0, "Work")))
        val cipher = object : ProfilePayloadCipher {
            override fun encrypt(plaintext: ByteArray): String = plaintext.decodeToString()
            override fun decrypt(encoded: String): ByteArray = encoded.toByteArray()
        }
        val updatedLink = "vless://123e4567-e89b-12d3-a456-426614174001@new.example:443"
        val updated = NativeProfileEditor(repository, cipher)
            .updatePayload("current", updatedLink, "Renamed")

        assertEquals(1, repository.saves)
        assertEquals("Renamed", updated.displayName)
        val stored = JSONObject(updated.secretKey)
        assertEquals("Renamed", stored.getString("name"))
        assertEquals("Renamed", stored.getString("customName"))
        assertEquals(updatedLink, stored.getString("uri"))
        assertEquals("Work", stored.getString("groupName"))
        assertEquals("https://sub.example.test/token", stored.getString("subscriptionUrl"))
    }

    @Test
    fun renameAndGroupUpdateKeepLegacyEnvelopeInSyncAndPreserveOtherMetadata() = runTest {
        val originalLink = "trojan://secret@example.test:443#Original"
        val envelope = JSONObject().apply {
            put("id", "current")
            put("name", "Current")
            put("providerName", "Provider")
            put("customName", "Friendly")
            put("uri", originalLink)
            put("protocol", "TROJAN")
            put("createdAt", "2026-12-24T00:00:00.000Z")
            put("subscriptionUrl", "https://sub.example.test/token")
            put("subscriptionUserAgent", "Nexo/4.1.1")
            put("groupName", "Work")
            put("rawInput", originalLink)
            put("isFavorite", true)
            put("allowInsecureHttp", false)
            put("allowInsecureCertificate", true)
        }.toString()
        val repository = TestRepository(listOf(ProfileReference("current", "Current", envelope, 0, "Work")))
        val cipher = object : ProfilePayloadCipher {
            override fun encrypt(plaintext: ByteArray): String = plaintext.decodeToString()
            override fun decrypt(encoded: String): ByteArray = encoded.toByteArray()
        }

        val updated = NativeProfileEditor(repository, cipher)
            .updateMetadata("current", "Renamed", "Personal")

        assertEquals("Renamed", updated.displayName)
        assertEquals("Personal", updated.groupName)
        val storedEnvelope = JSONObject(updated.secretKey)
        assertEquals("Renamed", storedEnvelope.getString("name"))
        assertEquals("Personal", storedEnvelope.getString("groupName"))
        assertEquals(originalLink, storedEnvelope.getString("uri"))
        assertEquals("Provider", storedEnvelope.getString("providerName"))
        assertEquals("Renamed", storedEnvelope.getString("customName"))
        assertEquals("https://sub.example.test/token", storedEnvelope.getString("subscriptionUrl"))
        assertEquals("Nexo/4.1.1", storedEnvelope.getString("subscriptionUserAgent"))
        assertEquals(true, storedEnvelope.getBoolean("isFavorite"))
        assertEquals(true, storedEnvelope.getBoolean("allowInsecureCertificate"))
    }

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
        var savedProfile: ProfileReference? = null
        override fun observeProfiles(): Flow<List<ProfileReference>> = flowOf(profiles)
        override suspend fun save(profile: ProfileReference) { saves++; savedProfile = profile }
        override suspend fun remove(id: String) = Unit
        override suspend fun clear() = Unit
        override suspend fun importBatch(profiles: List<ProfileReference>, migrationRecord: MigrationRecordEntity) = Unit
        override suspend fun getMigrationRecord(migrationId: String): MigrationRecordEntity? = null
        override suspend fun existingProfileIds(): Set<String> = profiles.map { it.id }.toSet()
        override suspend fun findById(id: String): ProfileReference? = profiles.firstOrNull { it.id == id }
    }
}
