package com.nexo.nativeapp.nativeengine

import com.nexo.nativeapp.data.AppPreferencesRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

/**
 * Prepares one selected Native profile for a future VPN session.
 *
 * This is intentionally a preparation boundary only: it resolves the encrypted
 * selected profile, assembles the private Xray/tun2socks session config and asks
 * the pinned engine to validate it. It does not start a service or claim traffic
 * readiness. Callers must still own consent, foreground, rollback and packet probes.
 */
class NativeVpnSessionPreparationUseCase(
    private val selectedProfileId: Flow<String?>,
    private val blockedApplications: Flow<List<String>>,
    private val resolver: NativeProfileConfigResolver,
    private val assembler: NativeXrayConfigAssembler,
    private val validator: NativeXrayConfigValidator,
) {
    suspend fun prepare(mtu: Int = NativeXrayConfigAssembler.DEFAULT_TUN_MTU): Outcome {
        val preferenceSnapshot = try {
            combine(selectedProfileId, blockedApplications) { selected, excluded ->
                selected to excluded
            }.first()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            return Outcome.PreferenceReadFailed
        }
        val (selection, storedExclusions) = preferenceSnapshot
        if (selection.isNullOrBlank()) return Outcome.NoProfileSelected
        val excludedApplications = try {
            AppPreferencesRepository.validateBlockedApplications(storedExclusions)
        } catch (_: IllegalArgumentException) {
            return Outcome.InvalidSplitTunnelPolicy
        }

        val rawConfig = try {
            resolver.resolveSelected(selection)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            return Outcome.ProfileResolutionFailed
        }

        val sessionConfig = try {
            withContext(Dispatchers.Default) { assembler.assemble(rawConfig, mtu) }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: IllegalArgumentException) {
            return Outcome.InvalidProfileConfig
        } catch (_: Exception) {
            return Outcome.SessionAssemblyFailed
        }

        val validation = try {
            withContext(Dispatchers.IO) { validator.validate(sessionConfig.json) }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            return Outcome.EngineValidationFailed
        }
        return when (validation) {
            NativeXrayConfigValidator.ValidationResult.Valid -> Outcome.ReadyForRuntime(sessionConfig, excludedApplications)
            NativeXrayConfigValidator.ValidationResult.InvalidInput,
            NativeXrayConfigValidator.ValidationResult.ConfigTooLarge,
            NativeXrayConfigValidator.ValidationResult.UnsupportedFeature -> Outcome.InvalidProfileConfig
            NativeXrayConfigValidator.ValidationResult.AssetsUnavailable -> Outcome.RuntimeAssetsUnavailable
            NativeXrayConfigValidator.ValidationResult.RuntimeUnavailable -> Outcome.RuntimeUnavailable
            NativeXrayConfigValidator.ValidationResult.StorageFailure -> Outcome.PrivateStorageFailure
            NativeXrayConfigValidator.ValidationResult.TimedOut -> Outcome.EngineValidationTimedOut
            NativeXrayConfigValidator.ValidationResult.Rejected -> Outcome.EngineRejectedConfig
        }
    }

    sealed interface Outcome {
        data class ReadyForRuntime(
            val sessionConfig: NativeXraySessionConfig,
            val disallowedApplications: List<String>,
        ) : Outcome
        data object PreferenceReadFailed : Outcome
        data object NoProfileSelected : Outcome
        data object InvalidSplitTunnelPolicy : Outcome
        data object ProfileResolutionFailed : Outcome
        data object InvalidProfileConfig : Outcome
        data object SessionAssemblyFailed : Outcome
        data object EngineValidationFailed : Outcome
        data object EngineValidationTimedOut : Outcome
        data object EngineRejectedConfig : Outcome
        data object RuntimeUnavailable : Outcome
        data object RuntimeAssetsUnavailable : Outcome
        data object PrivateStorageFailure : Outcome
    }
}
