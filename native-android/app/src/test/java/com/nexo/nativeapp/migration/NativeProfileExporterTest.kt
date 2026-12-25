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

class NativeProfileExporterTest {
    @Test
    fun exportsOriginalSupportedVlessLink() = runTest {
        val link = "vless://123e4567-e89b-12d3-a456-426614174000@server.example:443?type=tcp"
        assertEquals(link, NativeProfileExporter(Repo(link), Cipher).exportShareLink("p"))
    }

    @Test
    fun exportsConnectionUriFromMigratedFlutterServerModel() = runTest {
        val link = "vless://123e4567-e89b-12d3-a456-426614174000@server.example:443?type=tcp"
        val legacy = JSONObject().apply {
            put("id", "p")
            put("name", "Test")
            put("providerName", "Provider")
            put("customName", JSONObject.NULL)
            put("uri", link)
            put("protocol", "VLESS")
            put("createdAt", "2026-12-24T00:00:00.000Z")
            put("subscriptionUrl", "https://sub.example.test/token")
            put("subscriptionUserAgent", "Nexo/4.1.1")
            put("groupName", JSONObject.NULL)
            put("rawInput", link)
            put("isFavorite", true)
            put("allowInsecureHttp", false)
            put("allowInsecureCertificate", false)
        }.toString()
        assertEquals(link, NativeProfileExporter(Repo(legacy), Cipher).exportShareLink("p"))
    }

    @Test
    fun rejectsOversizedDecryptedPayloadBeforeParsing() = runTest {
        val cipher = object : ProfilePayloadCipher {
            override fun encrypt(plaintext: ByteArray): String = error("Not used")
            override fun decrypt(encoded: String): ByteArray =
                ByteArray(NativeProfilePayloadParser.MAX_PAYLOAD_BYTES + 1)
        }
        try {
            NativeProfileExporter(Repo("small-ciphertext"), cipher).exportShareLink("p")
            fail("Oversized plaintext must be rejected")
        } catch (_: IllegalArgumentException) { }
    }

    @Test
    fun rejectsMalformedUtf8BeforeReturningExportedProfile() = runTest {
        val cipher = object : ProfilePayloadCipher {
            override fun encrypt(plaintext: ByteArray): String = error("Not used")
            override fun decrypt(encoded: String): ByteArray = byteArrayOf(0xC3.toByte(), 0x28)
        }
        try {
            NativeProfileExporter(Repo("small-ciphertext"), cipher).exportShareLink("p")
            fail("Malformed UTF-8 must not be replacement-decoded")
        } catch (failure: IllegalStateException) {
            assertEquals("Decrypted profile payload is not valid UTF-8.", failure.message)
        }
    }

    @Test
    fun rejectsOversizedEncryptedPayloadBeforeDecrypt() = runTest {
        val payload = "x".repeat(NativeProfileExporter.MAX_ENCRYPTED_PROFILE_CHARS + 1)
        val cipher = object : ProfilePayloadCipher {
            override fun encrypt(plaintext: ByteArray): String = error("Not used")
            override fun decrypt(encoded: String): ByteArray = error("Must reject before decrypt")
        }
        try {
            NativeProfileExporter(Repo(payload), cipher).exportShareLink("p")
            fail("Oversized encrypted profile must be rejected")
        } catch (_: IllegalArgumentException) { }
    }

    private class Repo(payload: String) : ProfileRepository {
        private val profile = ProfileReference("p", "Test", payload, 0)
        override fun observeProfiles(): Flow<List<ProfileReference>> = flowOf(listOf(profile))
        override suspend fun save(profile: ProfileReference) = Unit
        override suspend fun remove(id: String) = Unit
        override suspend fun clear() = Unit
        override suspend fun importBatch(profiles: List<ProfileReference>, migrationRecord: MigrationRecordEntity) = Unit
        override suspend fun getMigrationRecord(migrationId: String): MigrationRecordEntity? = null
        override suspend fun existingProfileIds(): Set<String> = setOf(profile.id)
        override suspend fun findById(id: String): ProfileReference? = profile.takeIf { it.id == id }
    }

    private object Cipher : ProfilePayloadCipher {
        override fun encrypt(plaintext: ByteArray): String = plaintext.decodeToString()
        override fun decrypt(encoded: String): ByteArray = encoded.toByteArray()
    }
}
