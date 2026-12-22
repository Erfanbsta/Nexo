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
import java.io.File

class NativeProfileConfigValidationUseCaseTest {
    @Test
    fun mapsEngineAcceptedConfigWithoutClaimingVpnConnected() = runTest {
        val root = createTempDir(prefix = "nexo-config-pipeline")
        val nativeDir = File(root, "native").apply { mkdirs() }
        File(nativeDir, "libxray.so").apply {
            writeText("test executable")
            setExecutable(true)
        }
        val privateDir = File(root, "private").apply { mkdirs() }
        val validator = NativeXrayConfigValidator(nativeDir, privateDir) { command, _, _, _ ->
            assertTrue(command.contains("-test"))
            NativeXrayConfigValidator.CommandResult(0, false)
        }
        val link = "vless://123e4567-e89b-12d3-a456-426614174000@server.example:443?type=tcp"
        val useCase = NativeProfileConfigValidationUseCase(
            NativeProfileConfigResolver(Repo(link), Cipher),
            validator,
        )
        assertEquals(
            NativeProfileConfigValidationUseCase.Outcome.ConfigAcceptedByEngine,
            useCase.validate("p"),
        )
    }

    @Test
    fun mapsEngineRejectedConfigToTypedOutcome() = runTest {
        val root = createTempDir(prefix = "nexo-config-pipeline")
        val nativeDir = File(root, "native").apply { mkdirs() }
        File(nativeDir, "libxray.so").apply { writeText("test executable"); setExecutable(true) }
        val validator = NativeXrayConfigValidator(nativeDir, File(root, "private")) { _, _, _, _ ->
            NativeXrayConfigValidator.CommandResult(1, false)
        }
        val link = "vless://123e4567-e89b-12d3-a456-426614174000@server.example:443?type=tcp"
        val useCase = NativeProfileConfigValidationUseCase(NativeProfileConfigResolver(Repo(link), Cipher), validator)
        assertEquals(
            NativeProfileConfigValidationUseCase.Outcome.EngineRejectedConfig,
            useCase.validate("p"),
        )
    }

    @Test
    fun unsupportedProtocolReturnsSafeResolutionFailure() = runTest {
        val root = createTempDir(prefix = "nexo-config-pipeline")
        val nativeDir = File(root, "native").apply { mkdirs() }
        File(nativeDir, "libxray.so").apply { writeText("test executable"); setExecutable(true) }
        val validator = NativeXrayConfigValidator(nativeDir, File(root, "private")) { _, _, _, _ ->
            error("Engine must not run when profile conversion fails")
        }
        val useCase = NativeProfileConfigValidationUseCase(
            NativeProfileConfigResolver(Repo("hysteria2://secret@server.example:443"), Cipher),
            validator,
        )
        assertEquals(
            NativeProfileConfigValidationUseCase.Outcome.ProfileResolutionFailed,
            useCase.validate("p"),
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
