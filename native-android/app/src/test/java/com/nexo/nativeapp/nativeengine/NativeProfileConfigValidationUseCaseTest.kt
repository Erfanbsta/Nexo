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
    fun activeLibXrayIsAuthoritativeForProfileConfigValidation() = runTest {
        val root = createTempDirectory(prefix = "nexo-active-libxray-validation").toFile()
        val assets = NativeXrayAssetInstaller(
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
        val api = NativeLibXrayApi { request ->
            val envelope = org.json.JSONObject(request)
            assertEquals("testXray", envelope.getString("method"))
            val xrayJson = envelope.getJSONObject("payload").getString("xrayJson")
            assertEquals(
                "tun",
                org.json.JSONObject(xrayJson).getJSONArray("inbounds").getJSONObject(0).getString("protocol"),
            )
            """{"success":true,"data":{},"error":""}"""
        }
        val useCase = NativeProfileConfigValidationUseCase(
            NativeProfileConfigResolver(
                Repo("vless://123e4567-e89b-12d3-a456-426614174000@server.example:443?type=tcp"),
                Cipher,
            ),
            NativeXrayConfigAssembler(portAllocator = { 24_325 }),
            validator(root) { _, _, _, _, _ ->
                throw AssertionError("The legacy CLI must not gate active libXray validation.")
            },
            libXray = api,
            assetInstaller = assets,
        )

        assertEquals(
            NativeProfileConfigValidationUseCase.Outcome.ConfigAcceptedByEngine,
            useCase.validate("p"),
        )
    }

    @Test
    fun mapsEngineAcceptedConfigWithoutClaimingVpnConnected() = runTest {
        val root = createTempDirectory(prefix = "nexo-config-pipeline").toFile()
        val validator = validator(root) { command, _, _, _, _ ->
            assertTrue(command.contains("-test"))
            NativeXrayConfigValidator.CommandResult(0, false)
        }
        val link = "vless://123e4567-e89b-12d3-a456-426614174000@server.example:443?type=tcp"
        val useCase = NativeProfileConfigValidationUseCase(
            NativeProfileConfigResolver(Repo(link), Cipher),
            NativeXrayConfigAssembler(),
            validator,
        )
        assertEquals(
            NativeProfileConfigValidationUseCase.Outcome.ConfigAcceptedByEngine,
            useCase.validate("p"),
        )
    }

    @Test
    fun mapsEngineRejectedConfigToTypedOutcome() = runTest {
        val root = createTempDirectory(prefix = "nexo-config-pipeline").toFile()
        val validator = validator(root) { _, _, _, _, _ ->
            NativeXrayConfigValidator.CommandResult(1, false)
        }
        val link = "vless://123e4567-e89b-12d3-a456-426614174000@server.example:443?type=tcp"
        val useCase = NativeProfileConfigValidationUseCase(
            NativeProfileConfigResolver(Repo(link), Cipher),
            NativeXrayConfigAssembler(),
            validator,
        )
        assertEquals(
            NativeProfileConfigValidationUseCase.Outcome.EngineRejectedConfig,
            useCase.validate("p"),
        )
    }

    @Test
    fun unsupportedProtocolReturnsSafeResolutionFailure() = runTest {
        val root = createTempDirectory(prefix = "nexo-config-pipeline").toFile()
        val validator = validator(root) { _, _, _, _, _ ->
            error("Engine must not run when profile conversion fails")
        }
        val useCase = NativeProfileConfigValidationUseCase(
            NativeProfileConfigResolver(Repo("socks4://user:secret@server.example:1080"), Cipher),
            NativeXrayConfigAssembler(),
            validator,
        )
        assertEquals(
            NativeProfileConfigValidationUseCase.Outcome.UnsupportedProfileProtocol,
            useCase.validate("p"),
        )
    }

    private fun validator(
        root: File,
        runner: (List<String>, File, Long, Int, Map<String, String>) -> NativeXrayConfigValidator.CommandResult,
    ): NativeXrayConfigValidator {
        val nativeDir = File(root, "native").apply { mkdirs() }
        File(nativeDir, "libxray.so").apply {
            writeText("#!/bin/sh\nif [ \"\$1\" = \"version\" ]; then echo \"Xray 26.11.9\"; fi\nexit 0\n")
            check(setExecutable(true))
        }
        File(nativeDir, "libtun2socks.so").apply {
            writeText("#!/bin/sh\nexit 0\n")
            check(setExecutable(true))
        }
        val privateDir = File(root, "private").apply { mkdirs() }
        val assetDir = File(root, "assets").apply { mkdirs() }
        val assets = NativeXrayAssetInstaller(
            assetDir,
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
        return NativeXrayConfigValidator(
            nativeDir,
            privateDir,
            assets,
            commandRunner = NativeXrayConfigValidator.CommandRunner { command, directory, timeout, maxOutput, environment ->
                runner(command, directory, timeout, maxOutput, environment)
            },
        )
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
