package com.nexo.nativeapp.nativeengine

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Resolves the selected encrypted profile and runs Xray's config-test mode.
 * Results are deliberately non-sensitive and never imply a live VPN connection.
 */
class NativeProfileConfigValidationUseCase(
    private val resolver: NativeProfileConfigResolver,
    private val validator: NativeXrayConfigValidator,
) {
    suspend fun validate(profileId: String): Outcome {
        val config = try {
            resolver.resolve(profileId)
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            return Outcome.ProfileResolutionFailed
        }
        val result = withContext(Dispatchers.IO) { validator.validate(config) }
        return when (result) {
            NativeXrayConfigValidator.ValidationResult.Valid -> Outcome.ConfigAcceptedByEngine
            NativeXrayConfigValidator.ValidationResult.InvalidInput -> Outcome.InvalidConfig
            NativeXrayConfigValidator.ValidationResult.UnsupportedFeature -> Outcome.UnsupportedFeature
            NativeXrayConfigValidator.ValidationResult.ConfigTooLarge -> Outcome.ConfigTooLarge
            NativeXrayConfigValidator.ValidationResult.RuntimeUnavailable -> Outcome.RuntimeUnavailable
            NativeXrayConfigValidator.ValidationResult.AssetsUnavailable -> Outcome.AssetsUnavailable
            NativeXrayConfigValidator.ValidationResult.StorageFailure -> Outcome.ValidationStorageFailure
            NativeXrayConfigValidator.ValidationResult.TimedOut -> Outcome.EngineTestTimedOut
            NativeXrayConfigValidator.ValidationResult.Rejected -> Outcome.EngineRejectedConfig
        }
    }

    sealed interface Outcome {
        data object ConfigAcceptedByEngine : Outcome
        data object ProfileResolutionFailed : Outcome
        data object InvalidConfig : Outcome
        data object UnsupportedFeature : Outcome
        data object ConfigTooLarge : Outcome
        data object RuntimeUnavailable : Outcome
        data object AssetsUnavailable : Outcome
        data object ValidationStorageFailure : Outcome
        data object EngineTestTimedOut : Outcome
        data object EngineRejectedConfig : Outcome
    }
}
