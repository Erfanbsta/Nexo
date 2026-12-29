package com.nexo.nativeapp.nativeengine

import com.nexo.nativeapp.data.MigrationRecordEntity
import com.nexo.nativeapp.data.ProfileRepository
import com.nexo.nativeapp.domain.ProfileReference
import com.nexo.nativeapp.security.ProfilePayloadCipher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.fail
import org.junit.Test

class NativeProfileConfigResolverTest {
    @Test
    fun resolvesVlessShareLinkToXrayJson() = runTest {
        val link = "vless://123e4567-e89b-12d3-a456-426614174000@server.example:443?type=tcp&security=tls&sni=front.example"
        val resolver = NativeProfileConfigResolver(FakeRepository(link), PlainCipher)
        val config = JSONObject(resolver.resolve("profile-1"))
        assertEquals("vless", config.getJSONArray("outbounds").getJSONObject(0).getString("protocol"))
    }

    @Test
    fun resolvesFlutterExportedServerModelEnvelopeToXrayJson() = runTest {
        val link = "vless://123e4567-e89b-12d3-a456-426614174000@server.example:443?type=tcp&security=tls&sni=front.example"
        val legacyPayload = JSONObject().apply {
            put("id", "profile-1")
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
        val config = JSONObject(NativeProfileConfigResolver(FakeRepository(legacyPayload), PlainCipher).resolve("profile-1"))
        assertEquals("vless", config.getJSONArray("outbounds").getJSONObject(0).getString("protocol"))
    }

    @Test
    fun returnsStoredXrayJsonAfterStructuralCheck() = runTest {
        val raw = """{"outbounds":[{"protocol":"vless","settings":{}}]}"""
        assertEquals(raw, NativeProfileConfigResolver(FakeRepository(raw), PlainCipher).resolve("profile-1"))
    }

    @Test
    fun rejectsRawConfigWithoutProxyOutbound() = runTest {
        val raw = """{"outbounds":[{"protocol":"freedom"}]}"""
        try {
            NativeProfileConfigResolver(FakeRepository(raw), PlainCipher).resolve("profile-1")
            fail("Raw config without proxy outbound must be rejected")
        } catch (_: IllegalArgumentException) { }
    }

    @Test
    fun resolvesHysteria2AndHttpsShareLinks() = runTest {
        val hysteria = NativeProfileConfigResolver(
            FakeRepository("hy2://secret@server.example:443?sni=front.example"), PlainCipher,
        ).resolve("profile-1")
        val hysteriaOutbound = JSONObject(hysteria).getJSONArray("outbounds").getJSONObject(0)
        assertEquals("hysteria", hysteriaOutbound.getString("protocol"))
        assertEquals("front.example", hysteriaOutbound.getJSONObject("streamSettings")
            .getJSONObject("tlsSettings").getString("serverName"))

        val https = NativeProfileConfigResolver(
            FakeRepository("https://user:pass@proxy.example:443"), PlainCipher,
        ).resolve("profile-1")
        val httpsOutbound = JSONObject(https).getJSONArray("outbounds").getJSONObject(0)
        assertEquals("http", httpsOutbound.getString("protocol"))
        assertEquals("tls", httpsOutbound.getJSONObject("streamSettings").getString("security"))
    }

    @Test
    fun rejectsUnsupportedProtocolsAndMissingProfile() = runTest {
        try {
            NativeProfileConfigResolver(FakeRepository("socks4://user@server.example:1080"), PlainCipher).resolve("profile-1")
            fail("Unsupported SOCKS4 protocol must not be silently converted")
        } catch (_: IllegalArgumentException) { }
        try {
            NativeProfileConfigResolver(FakeRepository(null), PlainCipher).resolve("missing")
            fail("Missing profile must fail")
        } catch (failure: NativeProfileResolutionException) {
            assertEquals(NativeProfileResolutionFailure.PROFILE_NOT_FOUND, failure.failure)
        }
    }

    @Test
    fun rejectsOversizedEncryptedPayloadBeforeDecryption() = runTest {
        val oversized = "x".repeat(NativeProfileConfigResolver.MAX_ENCRYPTED_PROFILE_CHARS + 1)
        try {
            NativeProfileConfigResolver(FakeRepository(oversized), object : ProfilePayloadCipher {
                override fun encrypt(plaintext: ByteArray): String = error("Not used")
                override fun decrypt(encoded: String): ByteArray = error("Oversized data must be rejected before decrypt")
            }).resolve("profile-1")
            fail("Oversized encrypted profile must be rejected")
        } catch (_: IllegalArgumentException) { }
    }

    @Test
    fun rejectsEmptyEncryptedPayloadBeforeDecryption() = runTest {
        val resolver = NativeProfileConfigResolver(FakeRepository(""), object : ProfilePayloadCipher {
            override fun encrypt(plaintext: ByteArray): String = error("Not used")
            override fun decrypt(encoded: String): ByteArray = error("Empty ciphertext must fail before decrypt")
        })
        try {
            resolver.resolve("profile-1")
            fail("Empty encrypted payload must be rejected")
        } catch (_: IllegalArgumentException) { }
    }

    @Test
    fun clearsOversizedDecryptedPlaintextBeforeRejecting() = runTest {
        val plaintext = ByteArray(NativeProfileConfigResolver.MAX_PROFILE_PAYLOAD_BYTES + 1) { 1 }
        val resolver = NativeProfileConfigResolver(FakeRepository("encrypted"), object : ProfilePayloadCipher {
            override fun encrypt(plaintext: ByteArray): String = error("Not used")
            override fun decrypt(encoded: String): ByteArray = plaintext
        })
        try {
            resolver.resolve("profile-1")
            fail("Oversized plaintext must be rejected")
        } catch (_: IllegalArgumentException) { }

        assertEquals(0, plaintext.count { it != 0.toByte() })
    }

    @Test
    fun clearsDecryptedPlaintextBufferAfterSuccessfulResolution() = runTest {
        val plaintext = "vless://123e4567-e89b-12d3-a456-426614174000@server.example:443?type=tcp&security=tls&sni=front.example"
            .toByteArray()
        val resolver = NativeProfileConfigResolver(FakeRepository("encrypted"), object : ProfilePayloadCipher {
            override fun encrypt(plaintext: ByteArray): String = error("Not used")
            override fun decrypt(encoded: String): ByteArray = plaintext
        })

        resolver.resolve("profile-1")

        assertEquals(0, plaintext.count { it != 0.toByte() })
    }

    @Test
    fun clearsDecryptedPlaintextBufferWhenUtf8IsMalformed() = runTest {
        val plaintext = byteArrayOf(0xC3.toByte(), 0x28)
        val resolver = NativeProfileConfigResolver(FakeRepository("encrypted"), object : ProfilePayloadCipher {
            override fun encrypt(plaintext: ByteArray): String = error("Not used")
            override fun decrypt(encoded: String): ByteArray = plaintext
        })
        try {
            resolver.resolve("profile-1")
            fail("Malformed UTF-8 must be rejected")
        } catch (failure: NativeProfileResolutionException) {
            assertEquals(NativeProfileResolutionFailure.INVALID_ENCODING, failure.failure)
        }

        assertEquals(0, plaintext.count { it != 0.toByte() })
    }

    @Test
    fun rejectsMalformedUtf8AfterDecryption() = runTest {
        val resolver = NativeProfileConfigResolver(FakeRepository("invalid-utf8"), object : ProfilePayloadCipher {
            override fun encrypt(plaintext: ByteArray): String = error("Not used")
            override fun decrypt(encoded: String): ByteArray = byteArrayOf(0xC3.toByte(), 0x28)
        })
        try {
            resolver.resolve("profile-1")
            fail("Malformed UTF-8 must be rejected")
        } catch (failure: NativeProfileResolutionException) {
            assertEquals(NativeProfileResolutionFailure.INVALID_ENCODING, failure.failure)
        }
    }

    @Test
    fun classifiesDecryptionFailureWithoutExposingCiphertextOrCauseText() = runTest {
        val resolver = NativeProfileConfigResolver(FakeRepository("sensitive-ciphertext"), object : ProfilePayloadCipher {
            override fun encrypt(plaintext: ByteArray): String = error("Not used")
            override fun decrypt(encoded: String): ByteArray = error("sensitive decrypt detail")
        })
        try {
            resolver.resolve("profile-1")
            fail("Decryption failure must be reported")
        } catch (failure: NativeProfileResolutionException) {
            assertEquals(NativeProfileResolutionFailure.DECRYPTION_FAILED, failure.failure)
            assertEquals("Native profile resolution failed: DECRYPTION_FAILED", failure.message)
            assertEquals("IllegalStateException", failure.causeType)
        }
    }

    @Test
    fun selectedResolverRequiresSelection() = runTest {
        try {
            NativeProfileConfigResolver(FakeRepository(null), PlainCipher).resolveSelected(null)
            fail("Missing selection must fail")
        } catch (_: IllegalArgumentException) { }
    }

    private class FakeRepository(payload: String?) : ProfileRepository {
        private val profile = payload?.let { ProfileReference("profile-1", "Test", it, 0) }
        override fun observeProfiles(): Flow<List<ProfileReference>> = flowOf(listOfNotNull(profile))
        override suspend fun save(profile: ProfileReference) = Unit
        override suspend fun remove(id: String) = Unit
        override suspend fun clear() = Unit
        override suspend fun importBatch(profiles: List<ProfileReference>, migrationRecord: MigrationRecordEntity) = Unit
        override suspend fun getMigrationRecord(migrationId: String): MigrationRecordEntity? = null
        override suspend fun existingProfileIds(): Set<String> = setOfNotNull(profile?.id)
        override suspend fun findById(id: String): ProfileReference? = profile?.takeIf { it.id == id }
    }

    private object PlainCipher : ProfilePayloadCipher {
        override fun encrypt(plaintext: ByteArray): String = plaintext.decodeToString()
        override fun decrypt(encoded: String): ByteArray = encoded.toByteArray()
    }
}
