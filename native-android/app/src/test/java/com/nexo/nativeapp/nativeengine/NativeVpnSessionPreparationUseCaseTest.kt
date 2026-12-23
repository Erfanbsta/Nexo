package com.nexo.nativeapp.nativeengine

import com.nexo.nativeapp.data.MigrationRecordEntity
import com.nexo.nativeapp.data.ProfileRepository
import com.nexo.nativeapp.domain.ProfileReference
import com.nexo.nativeapp.security.ProfilePayloadCipher
import java.io.File
import java.io.IOException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

class NativeVpnSessionPreparationUseCaseTest {
    @Test
    fun noSelectedProfileStopsBeforeProfileResolutionOrEngineValidation() = runTest {
        val useCase = useCase(selected = flowOf(null), exclusions = flowOf(listOf("com.example.chat")))
        assertEquals(NativeVpnSessionPreparationUseCase.Outcome.NoProfileSelected, useCase.prepare())
    }

    @Test
    fun malformedPersistedSplitTunnelPolicyFailsBeforeProfileResolution() = runTest {
        val useCase = useCase(
            selected = flowOf("profile-1"),
            exclusions = flowOf(listOf("not a package name")),
        )
        assertEquals(
            NativeVpnSessionPreparationUseCase.Outcome.InvalidSplitTunnelPolicy,
            useCase.prepare(),
        )
    }

    @Test
    fun splitTunnelPreferenceReadFailureStopsPreparation() = runTest {
        val useCase = useCase(
            selected = flowOf("profile-1"),
            exclusions = flow { throw IOException("DataStore unavailable") },
        )
        assertEquals(NativeVpnSessionPreparationUseCase.Outcome.PreferenceReadFailed, useCase.prepare())
    }

    @Test
    fun cancellationWhileReadingPreferencesIsPropagated() = runTest {
        val useCase = useCase(
            selected = flow { throw kotlinx.coroutines.CancellationException("cancelled") },
            exclusions = flowOf(emptyList()),
        )
        try {
            useCase.prepare()
            throw AssertionError("Cancellation must propagate")
        } catch (_: kotlinx.coroutines.CancellationException) {
            // Expected: cancellation must never be converted into a connection error.
        }
    }

    private fun useCase(
        selected: Flow<String?>,
        exclusions: Flow<List<String>>,
    ): NativeVpnSessionPreparationUseCase {
        val root = createTempDir(prefix = "nexo-native-session-preparation")
        val privateDir = File(root, "private").apply { mkdirs() }
        val installer = NativeXrayAssetInstaller(
            privateDir,
            NativeXrayAssetInstaller.AssetSource { throw IOException("Assets are not needed in these early-exit tests") },
        )
        val validator = NativeXrayConfigValidator(
            nativeLibraryDir = File(root, "native"),
            privateDirectory = privateDir,
            assetInstaller = installer,
        )
        val repository = object : ProfileRepository {
            override fun observeProfiles(): Flow<List<ProfileReference>> = flowOf(emptyList())
            override suspend fun save(profile: ProfileReference) = Unit
            override suspend fun remove(id: String) = Unit
            override suspend fun clear() = Unit
            override suspend fun importBatch(profiles: List<ProfileReference>, migrationRecord: MigrationRecordEntity) = Unit
            override suspend fun getMigrationRecord(migrationId: String): MigrationRecordEntity? = null
            override suspend fun existingProfileIds(): Set<String> = emptySet()
            override suspend fun findById(id: String): ProfileReference? =
                throw AssertionError("Profile lookup must not occur for early preference failures")
        }
        val cipher = object : ProfilePayloadCipher {
            override fun encrypt(plaintext: ByteArray): String = error("Not used")
            override fun decrypt(encoded: String): ByteArray = error("Not used")
        }
        return NativeVpnSessionPreparationUseCase(
            selectedProfileId = selected,
            blockedApplications = exclusions,
            resolver = NativeProfileConfigResolver(repository, cipher),
            assembler = NativeXrayConfigAssembler(),
            validator = validator,
        )
    }
}
