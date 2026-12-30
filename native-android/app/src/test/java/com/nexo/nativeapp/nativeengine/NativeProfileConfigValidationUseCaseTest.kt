package com.nexo.nativeapp.nativeengine

import com.nexo.nativeapp.data.MigrationRecordEntity
import com.nexo.nativeapp.data.ProfileRepository
import com.nexo.nativeapp.domain.ProfileReference
import com.nexo.nativeapp.security.ProfilePayloadCipher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.File
import java.io.IOException
import kotlin.io.path.createTempDirectory

class NativeProfileConfigValidationUseCaseTest {
    @Test
    fun activeLibXrayAcceptsCanonicalTunConfigWithoutClaimingVpnConnected() = runTest {
        val root = createTempDirectory(prefix = "nexo-active-libxray-validation").toFile()
        val assets = assetInstaller(root)
        var invoked = false
        val api = NativeLibXrayApi { request ->
            invoked = true
            val envelope = org.json.JSONObject(request)
            assertEquals("testXray", envelope.getString("method"))
            val xrayJson = envelope.getJSONObject("payload").getString("xrayJson")
            assertEquals(
                "tun",
                org.json.JSONObject(xrayJson).getJSONArray("inbounds").getJSONObject(0).getString("protocol"),
            )
            """{"success":true,"data":{},"error":""}"""
        }
        val useCase = useCase(
            api = api,
            assets = assets,
            profilePayload = "vless://123e4567-e89b-12d3-a456-426614174000@server.example:443?type=tcp",
        )

        assertEquals(
            NativeProfileConfigValidationUseCase.Outcome.ConfigAcceptedByEngine,
            useCase.validate("p"),
        )
        assertTrue(invoked)
    }

    @Test
    fun mapsLibXrayRejectedConfigToTypedOutcome() = runTest {
        val root = createTempDirectory(prefix = "nexo-libxray-rejected").toFile()
        val useCase = useCase(
            api = NativeLibXrayApi {
                """{"success":false,"data":null,"error":"engine rejected config"}"""
            },
            assets = assetInstaller(root),
            profilePayload = "vless://123e4567-e89b-12d3-a456-426614174000@server.example:443?type=tcp",
        )

        assertEquals(
            NativeProfileConfigValidationUseCase.Outcome.EngineRejectedConfig,
            useCase.validate("p"),
        )
    }

    @Test
    fun unsupportedProtocolReturnsSafeResolutionFailureWithoutCallingEngine() = runTest {
        val root = createTempDirectory(prefix = "nexo-unsupported-profile").toFile()
        var invoked = false
        val useCase = useCase(
            api = NativeLibXrayApi {
                invoked = true
                """{"success":true,"data":{}}"""
            },
            assets = assetInstaller(root),
            profilePayload = "socks4://user:secret@server.example:1080",
        )

        assertEquals(
            NativeProfileConfigValidationUseCase.Outcome.UnsupportedProfileProtocol,
            useCase.validate("p"),
        )
        assertTrue(!invoked)
    }

    private fun useCase(
        api: NativeLibXrayApi,
        assets: NativeXrayAssetInstaller,
        profilePayload: String,
    ) = NativeProfileConfigValidationUseCase(
        NativeProfileConfigResolver(Repo(profilePayload), Cipher),
        NativeXrayConfigAssembler(),
        api,
        assets,
    )

    private fun assetInstaller(root: File) = NativeXrayAssetInstaller(
        File(root, "assets"),
        NativeXrayAssetInstaller.AssetSource { name ->
            ByteArrayInputStream(
                when (name) {
                    NativeXrayAssetInstaller.GEOIP_ASSET -> "geoip".toByteArray()
                    NativeXrayAssetInstaller.GEOSITE_ASSET -> "geosite".toByteArray()
                    else -> throw IOException("Unexpected asset name")
                },
            )
        },
        NativeXrayAssetInstaller.AtomicPublisher { staged, target -> staged.renameTo(target) },
    )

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
