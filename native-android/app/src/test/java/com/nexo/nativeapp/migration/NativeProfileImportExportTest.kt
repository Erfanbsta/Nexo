package com.nexo.nativeapp.migration

import com.nexo.nativeapp.data.MigrationRecordEntity
import com.nexo.nativeapp.data.ProfileRepository
import com.nexo.nativeapp.domain.ProfileReference
import com.nexo.nativeapp.security.ProfilePayloadCipher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.async
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import java.util.Base64
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import org.json.JSONObject

class NativeProfileImportExportTest {
    private val repository = InMemoryProfileRepository()
    private val cipher = Base64TestCipher()

    @Test
    fun importStoresEncryptedPayloadAndExportReturnsOriginalLink(): Unit = runBlocking {
        val link = "vless://123e4567-e89b-12d3-a456-426614174000@example.com:443?type=tcp#Office"
        val saved = NativeProfileImporter(repository, cipher).importVlessLink(link)

        assertNotEquals(link, saved.secretKey)
        assertEquals(link, NativeProfileExporter(repository, cipher).exportShareLink(saved.id))
    }

    @Test
    fun importsAndExportsRawXrayJsonWithoutPlaintextStorage(): Unit = runBlocking {
        val config = """{"outbounds":[{"protocol":"vless","tag":"proxy"}],"remarks":"JSON profile"}"""
        val saved = NativeProfileImporter(repository, cipher).importPayload(config)
        assertNotEquals(config, saved.secretKey)
        assertEquals(config, NativeProfileExporter(repository, cipher).exportShareLink(saved.id))
    }

    @Test
    fun editorPreservesProfileIdentityMetadataAndEncryptsUpdatedPayload(): Unit = runBlocking {
        val link = "vless://123e4567-e89b-12d3-a456-426614174000@example.com:443#Original"
        val saved = NativeProfileImporter(repository, cipher).importVlessLink(link)
        repository.save(saved.copy(groupName = "Favorites"))
        val updatedPayload = "trojan://secret@example.net:443#Edited"
        val updated = NativeProfileEditor(repository, cipher).updatePayload(saved.id, updatedPayload)
        assertEquals(saved.id, updated.id)
        assertEquals(saved.displayName, updated.displayName)
        assertEquals(saved.sortOrder, updated.sortOrder)
        assertEquals("Favorites", updated.groupName)
        assertEquals(updatedPayload, cipher.decrypt(updated.secretKey).toString(Charsets.UTF_8))
    }

    @Test
    fun importingSameLinkTwiceIsRejectedWithoutAddingSecondRow(): Unit = runBlocking {
        val link = "vless://123e4567-e89b-12d3-a456-426614174000@example.com:443?type=tcp#Office"
        NativeProfileImporter(repository, cipher).importVlessLink(link)
        assertThrows(IllegalArgumentException::class.java) {
            runBlocking { NativeProfileImporter(repository, cipher).importVlessLink(link) }
        }
        assertEquals(1, repository.observeProfiles().first().size)
    }

    @Test
    fun rejectsLinkAlreadyPresentInsideMigratedFlutterProfileEnvelope(): Unit = runBlocking {
        val link = "vless://123e4567-e89b-12d3-a456-426614174000@example.com:443?type=tcp#Office"
        val legacyEnvelope = JSONObject().apply {
            put("id", "legacy-profile")
            put("name", "Office")
            put("providerName", "Office")
            put("customName", JSONObject.NULL)
            put("uri", link)
            put("protocol", "VLESS")
            put("createdAt", "2026-12-24T00:00:00.000Z")
            put("subscriptionUrl", JSONObject.NULL)
            put("subscriptionUserAgent", JSONObject.NULL)
            put("groupName", JSONObject.NULL)
            put("rawInput", link)
            put("isFavorite", false)
            put("allowInsecureHttp", false)
            put("allowInsecureCertificate", false)
        }.toString()
        repository.save(ProfileReference(
            "legacy-profile",
            "Office",
            cipher.encrypt(legacyEnvelope.toByteArray(Charsets.UTF_8)),
            0,
        ))

        assertThrows(IllegalArgumentException::class.java) {
            runBlocking { NativeProfileImporter(repository, cipher).importPayload(link) }
        }
        assertEquals(1, repository.observeProfiles().first().size)
    }

    @Test
    fun concurrentDuplicateImportsSerializeBeforePersisting(): Unit = runBlocking {
        val link = "vless://123e4567-e89b-12d3-a456-426614174050@example.org:443#Concurrent"
        val first = NativeProfileImporter(repository, cipher)
        val second = NativeProfileImporter(repository, cipher)

        val outcomes = listOf(
            async(Dispatchers.Default) { runCatching { first.importPayload(link) } },
            async(Dispatchers.Default) { runCatching { second.importPayload(link) } },
        ).map { it.await() }

        assertEquals(1, outcomes.count { it.isSuccess })
        assertEquals(1, repository.observeProfiles().first().size)
    }

    @Test
    fun importingSameNonVlessProfileTwiceUsesProtocolNeutralDuplicateError(): Unit = runBlocking {
        val link = "trojan://secret@example.net:443#Node"
        NativeProfileImporter(repository, cipher).importPayload(link)

        val failure = assertThrows(IllegalArgumentException::class.java) {
            runBlocking { NativeProfileImporter(repository, cipher).importPayload(link) }
        }

        assertEquals("This profile is already imported.", failure.message)
        assertEquals(1, repository.observeProfiles().first().size)
    }

    @Test
    fun importingFailsClosedWhenExistingPayloadContainsMalformedUtf8(): Unit = runBlocking {
        repository.save(ProfileReference(
            id = "invalid-utf8-existing",
            displayName = "Invalid UTF-8 profile",
            secretKey = Base64.getEncoder().encodeToString(byteArrayOf(0xC3.toByte(), 0x28)),
            sortOrder = 0,
        ))

        val failure = assertThrows(IllegalStateException::class.java) {
            runBlocking {
                NativeProfileImporter(repository, cipher).importVlessLink(
                    "vless://123e4567-e89b-12d3-a456-426614174009@example.org:443#New"
                )
            }
        }

        assertEquals("An existing profile payload is not valid UTF-8; import was aborted.", failure.message)
        assertEquals(1, repository.observeProfiles().first().size)
    }

    @Test
    fun importRejectsOversizedExistingCiphertextBeforeDecrypting(): Unit = runBlocking {
        repository.save(ProfileReference(
            id = "oversized-existing",
            displayName = "Oversized",
            secretKey = "x".repeat(NativeProfilePayloadParser.MAX_ENCRYPTED_PAYLOAD_CHARS + 1),
            sortOrder = 0,
        ))

        val failure = assertThrows(IllegalStateException::class.java) {
            runBlocking {
                NativeProfileImporter(repository, cipher).importVlessLink(
                    "vless://123e4567-e89b-12d3-a456-426614174099@example.org:443#New"
                )
            }
        }

        assertEquals("An existing encrypted profile exceeds the size limit; import was aborted.", failure.message)
        assertEquals(1, repository.observeProfiles().first().size)
    }

    @Test
    fun importingFailsClosedWhenExistingEncryptedPayloadCannotBeDecrypted(): Unit = runBlocking {
        repository.save(ProfileReference(
            id = "corrupt-existing",
            displayName = "Unreadable profile",
            secretKey = "not-valid-base64!",
            sortOrder = 0,
        ))
        assertThrows(IllegalStateException::class.java) {
            runBlocking {
                NativeProfileImporter(repository, cipher).importVlessLink(
                    "vless://123e4567-e89b-12d3-a456-426614174009@example.org:443#New"
                )
            }
        }
        assertEquals(1, repository.observeProfiles().first().size)
    }

    @Test
    fun newProfileSortOrderAppendsAfterExistingProfiles(): Unit = runBlocking {
        val first = NativeProfileImporter(repository, cipher).importVlessLink(
            "vless://123e4567-e89b-12d3-a456-426614174000@example.com:443?type=tcp#First"
        )
        val second = NativeProfileImporter(repository, cipher).importVlessLink(
            "vless://123e4567-e89b-12d3-a456-426614174001@example.net:443?type=tcp#Second"
        )
        assertEquals(0, first.sortOrder)
        assertEquals(1, second.sortOrder)
    }

    @Test
    fun importRejectsCorruptNegativeSortOrderWithoutPersistingProfile(): Unit = runBlocking {
        repository.save(ProfileReference(
            id = "negative-order",
            displayName = "Corrupt order",
            secretKey = cipher.encrypt("trojan://secret@example.net:443".toByteArray(Charsets.UTF_8)),
            sortOrder = -2,
        ))

        val failure = assertThrows(IllegalArgumentException::class.java) {
            runBlocking {
                NativeProfileImporter(repository, cipher).importVlessLink(
                    "vless://123e4567-e89b-12d3-a456-426614174031@example.org:443#New"
                )
            }
        }

        assertEquals("Profile ordering capacity is exhausted.", failure.message)
        assertEquals(1, repository.observeProfiles().first().size)
    }

    @Test
    fun importRejectsSortOrderOverflowWithoutPersistingProfile(): Unit = runBlocking {
        repository.save(ProfileReference(
            id = "max-order",
            displayName = "Last profile",
            secretKey = cipher.encrypt("trojan://secret@example.net:443".toByteArray(Charsets.UTF_8)),
            sortOrder = Int.MAX_VALUE,
        ))

        val failure = assertThrows(IllegalArgumentException::class.java) {
            runBlocking {
                NativeProfileImporter(repository, cipher).importVlessLink(
                    "vless://123e4567-e89b-12d3-a456-426614174030@example.org:443#New"
                )
            }
        }

        assertEquals("Profile ordering capacity is exhausted.", failure.message)
        assertEquals(1, repository.observeProfiles().first().size)
    }

    @Test
    fun exportRejectsUnknownProfileId(): Unit = runBlocking {
        assertThrows(IllegalArgumentException::class.java) {
            runBlocking { NativeProfileExporter(repository, cipher).exportShareLink("missing") }
        }
    }

    private class Base64TestCipher : ProfilePayloadCipher {
        override fun encrypt(plaintext: ByteArray): String =
            Base64.getEncoder().encodeToString(plaintext)
        override fun decrypt(encoded: String): ByteArray =
            Base64.getDecoder().decode(encoded)
    }

    private class InMemoryProfileRepository : ProfileRepository {
        private val profiles = linkedMapOf<String, ProfileReference>()
        override fun observeProfiles(): Flow<List<ProfileReference>> = flowOf(profiles.values.toList())
        override suspend fun save(profile: ProfileReference) { profiles[profile.id] = profile }
        override suspend fun saveBatch(profiles: List<ProfileReference>) { profiles.forEach { this.profiles[it.id] = it } }
        override suspend fun remove(id: String) { profiles.remove(id) }
        override suspend fun clear() { profiles.clear() }
        override suspend fun importBatch(profiles: List<ProfileReference>, migrationRecord: MigrationRecordEntity) {
            profiles.forEach { this.profiles[it.id] = it }
        }
        override suspend fun getMigrationRecord(migrationId: String): MigrationRecordEntity? = null
        override suspend fun existingProfileIds(): Set<String> = profiles.keys
        override suspend fun findById(id: String): ProfileReference? = profiles[id]
    }
}
