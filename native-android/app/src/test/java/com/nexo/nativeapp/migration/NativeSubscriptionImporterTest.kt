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
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class NativeSubscriptionImporterTest {
    private val repository = MemoryRepository()
    private val cipher = TestCipher()

    @Test
    fun importsValidatedSubscriptionAsEncryptedBatch() = runBlocking {
        val content = """
            vless://123e4567-e89b-12d3-a456-426614174000@one.example:443?type=tcp#One
            vless://123e4567-e89b-12d3-a456-426614174001@two.example:443?type=tcp#Two
        """.trimIndent()
        val imported = NativeSubscriptionImporter(repository, cipher).importContent(content)
        assertEquals(2, imported.size)
        assertEquals(2, repository.observeProfiles().first().size)
        assertEquals("One", imported[0].displayName)
        assertEquals("Two", imported[1].displayName)
        assertEquals(0, imported[0].sortOrder)
        assertEquals(1, imported[1].sortOrder)
        assertEquals(content.lines().map { it.trim() }.filter { it.isNotBlank() }, imported.map {
            cipher.decrypt(it.secretKey).toString(Charsets.UTF_8)
        })
    }

    @Test
    fun pastedListSkipsExistingEntriesAndAddsTheRest() = runBlocking {
        val existing = "vless://123e4567-e89b-12d3-a456-426614174000@one.example:443?type=tcp#One"
        NativeProfileImporter(repository, cipher).importVlessLink(existing)
        val second = "vless://123e4567-e89b-12d3-a456-426614174001@two.example:443?type=tcp#Two"
        val added = NativeSubscriptionImporter(repository, cipher).importContent("$existing\n$second")
        assertEquals(listOf("Two"), added.map { it.displayName })
        assertEquals(2, repository.observeProfiles().first().size)
    }

    @Test
    fun detailedImportReportsDuplicateOnlyInputWithoutThrowing() = runBlocking {
        val link = "vless://123e4567-e89b-12d3-a456-426614174000@one.example:443?type=tcp#One"
        NativeProfileImporter(repository, cipher).importVlessLink(link)

        val result = NativeSubscriptionImporter(repository, cipher).importContentDetailed(link)

        assertTrue(result.profiles.isEmpty())
        assertEquals(1, result.alreadyPresentCount)
        assertEquals(0, result.skippedCount)
        assertEquals(1, repository.observeProfiles().first().size)
    }

    @Test
    fun additiveRefreshAddsOnlyNewProfilesAndPreservesExistingMetadata() = runBlocking {
        val existingLink = "vless://123e4567-e89b-12d3-a456-426614174000@one.example:443?type=tcp#One"
        val newLink = "vless://123e4567-e89b-12d3-a456-426614174001@two.example:443?type=tcp#Two"
        val existing = NativeProfileImporter(repository, cipher).importVlessLink(existingLink)
        val preserved = existing.copy(groupName = "Favorites", displayName = "My renamed server")
        repository.save(preserved)
        val content = "$existingLink\n$newLink"
        val importer = NativeSubscriptionImporter(repository, cipher)

        val firstRefresh = importer.refreshContent(content)
        assertEquals(1, firstRefresh.addedProfiles.size)
        assertEquals(1, firstRefresh.alreadyPresentCount)
        assertEquals("Two", firstRefresh.addedProfiles.single().displayName)
        assertEquals(2, repository.observeProfiles().first().size)
        assertEquals(preserved, repository.findById(existing.id))

        val secondRefresh = importer.refreshContent(content)
        assertTrue(secondRefresh.addedProfiles.isEmpty())
        assertEquals(2, secondRefresh.alreadyPresentCount)
        assertEquals(2, repository.observeProfiles().first().size)
        assertEquals(preserved, repository.findById(existing.id))
    }

    @Test
    fun refreshLinksProfilesToSourceAndStoresDetectedProtocol() = runBlocking {
        val link = "trojan://secret@example.com:443#Trojan"
        val importer = NativeSubscriptionImporter(repository, cipher)
        val first = importer.refreshContent(link, sourceId = "source-123")
        val profile = first.addedProfiles.single()
        assertEquals("TROJAN", profile.protocol)
        assertEquals("source-123", profile.subscriptionSourceId)
        val repeated = importer.refreshContent(link, sourceId = "source-123")
        assertEquals(1, repeated.alreadyPresentCount)
        assertEquals("TROJAN", repository.findById(profile.id)?.protocol)
        assertEquals("source-123", repository.findById(profile.id)?.subscriptionSourceId)
    }
    @Test
    fun emptyAdditiveRefreshFailsWithoutDeletingLastGoodProfiles(): Unit = runBlocking {
        val link = "vless://123e4567-e89b-12d3-a456-426614174030@stable.example:443?type=tcp#Stable"
        val existing = NativeProfileImporter(repository, cipher).importVlessLink(link)
        val failure = assertThrows(IllegalArgumentException::class.java) {
            runBlocking { NativeSubscriptionImporter(repository, cipher).refreshContent("") }
        }
        assertEquals("Subscription content is empty.", failure.message)
        assertEquals(listOf(existing), repository.observeProfiles().first())
    }

    @Test
    fun additiveRefreshSkipsDuplicateEntriesWithinOneSubscription(): Unit = runBlocking {
        val link = "vless://123e4567-e89b-12d3-a456-426614174020@same.example:443?type=tcp#Same"
        val result = NativeSubscriptionImporter(repository, cipher).refreshContent("$link\n$link")
        assertEquals(1, result.addedProfiles.size)
        assertEquals(1, result.skippedCount)
        assertEquals(1, repository.observeProfiles().first().size)
    }
    @Test
    fun rejectsSubscriptionLinkAlreadyStoredInsideMigratedProfileEnvelope(): Unit = runBlocking {
        val link = "vless://123e4567-e89b-12d3-a456-426614174000@legacy.example:443?type=tcp#Legacy"
        val envelope = org.json.JSONObject().apply {
            put("id", "legacy-profile")
            put("name", "Legacy")
            put("providerName", "Legacy")
            put("customName", org.json.JSONObject.NULL)
            put("uri", link)
            put("protocol", "VLESS")
            put("createdAt", "2026-12-24T00:00:00.000Z")
            put("subscriptionUrl", "https://sub.example.test/token")
            put("subscriptionUserAgent", "Nexo/4.1.1")
            put("groupName", org.json.JSONObject.NULL)
            put("rawInput", link)
            put("isFavorite", false)
            put("allowInsecureHttp", false)
            put("allowInsecureCertificate", false)
        }.toString()
        repository.save(ProfileReference(
            "legacy-profile",
            "Legacy",
            cipher.encrypt(envelope.toByteArray(Charsets.UTF_8)),
            0,
        ))

        val failure = assertThrows(IllegalArgumentException::class.java) {
            runBlocking { NativeSubscriptionImporter(repository, cipher).importContent(link) }
        }
        assertEquals("Subscription contains a profile that is already imported.", failure.message)
        assertEquals(1, repository.observeProfiles().first().size)
    }

    @Test
    fun concurrentSubscriptionImportsDoNotCreateDuplicateProfiles(): Unit = runBlocking {
        val content = "vless://123e4567-e89b-12d3-a456-426614174060@same.example:443?type=tcp#Same"
        val first = NativeSubscriptionImporter(repository, cipher)
        val second = NativeSubscriptionImporter(repository, cipher)

        val outcomes = listOf(
            async(Dispatchers.Default) { runCatching { first.importContent(content) } },
            async(Dispatchers.Default) { runCatching { second.importContent(content) } },
        ).map { it.await() }

        assertEquals(1, outcomes.count { it.isSuccess })
        assertEquals(1, repository.observeProfiles().first().size)
    }

    @Test
    fun manualImportKeepsOneCopyOfDuplicateEntries(): Unit = runBlocking {
        val link = "vless://123e4567-e89b-12d3-a456-426614174020@same.example:443?type=tcp#Same"
        val imported = NativeSubscriptionImporter(repository, cipher).importContent("$link\n$link")
        assertEquals(1, imported.size)
        assertEquals(1, repository.observeProfiles().first().size)
    }
    @Test
    fun rejectsOversizedExistingCiphertextBeforeSubscriptionImportDecryptsIt(): Unit = runBlocking {
        repository.save(ProfileReference(
            id = "oversized-existing",
            displayName = "Oversized",
            secretKey = "x".repeat(NativeProfilePayloadParser.MAX_ENCRYPTED_PAYLOAD_CHARS + 1),
            sortOrder = 0,
        ))

        val failure = assertThrows(IllegalStateException::class.java) {
            runBlocking {
                NativeSubscriptionImporter(repository, cipher).importContent(
                    "vless://123e4567-e89b-12d3-a456-426614174010@new.example:443?type=tcp#New"
                )
            }
        }

        assertEquals("An existing encrypted profile exceeds the size limit; subscription import was aborted.", failure.message)
        assertEquals(1, repository.observeProfiles().first().size)
    }

    @Test
    fun abortsSubscriptionImportWhenExistingPayloadHasMalformedUtf8(): Unit = runBlocking {
        repository.save(ProfileReference(
            id = "invalid-utf8-existing",
            displayName = "Invalid UTF-8 profile",
            secretKey = Base64.getEncoder().encodeToString(byteArrayOf(0xC3.toByte(), 0x28)),
            sortOrder = 0,
        ))

        val failure = assertThrows(IllegalStateException::class.java) {
            runBlocking {
                NativeSubscriptionImporter(repository, cipher).importContent(
                    "vless://123e4567-e89b-12d3-a456-426614174010@new.example:443?type=tcp#New"
                )
            }
        }

        assertTrue(failure.cause is java.nio.charset.CharacterCodingException)
        assertEquals(1, repository.observeProfiles().first().size)
    }

    private class TestCipher : ProfilePayloadCipher {
        override fun encrypt(plaintext: ByteArray): String = Base64.getEncoder().encodeToString(plaintext)
        override fun decrypt(encoded: String): ByteArray = Base64.getDecoder().decode(encoded)
    }

    private class MemoryRepository : ProfileRepository {
        private val rows = linkedMapOf<String, ProfileReference>()
        override fun observeProfiles(): Flow<List<ProfileReference>> = flowOf(rows.values.toList())
        override suspend fun save(profile: ProfileReference) { rows[profile.id] = profile }
        override suspend fun saveBatch(profiles: List<ProfileReference>) {
            require(profiles.map { it.id }.distinct().size == profiles.size)
            profiles.forEach { rows[it.id] = it }
        }
        override suspend fun move(id: String, direction: Int) { throw UnsupportedOperationException() }
        override suspend fun remove(id: String) { rows.remove(id) }
        override suspend fun clear() { rows.clear() }
        override suspend fun importBatch(profiles: List<ProfileReference>, migrationRecord: MigrationRecordEntity) {
            profiles.forEach { rows[it.id] = it }
        }
        override suspend fun getMigrationRecord(migrationId: String): MigrationRecordEntity? = null
        override suspend fun existingProfileIds(): Set<String> = rows.keys
        override suspend fun findById(id: String): ProfileReference? = rows[id]
    }
}
