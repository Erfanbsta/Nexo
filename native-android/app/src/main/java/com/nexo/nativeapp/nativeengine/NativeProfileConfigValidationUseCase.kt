package com.nexo.nativeapp.nativeengine

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Resolves the selected encrypted profile, assembles the canonical native-TUN
 * session configuration, and validates it with the active libXray runtime when
 * available. The legacy CLI remains a fallback only for deprecated callers.
 * Results are deliberately non-sensitive and never imply a live VPN connection.
 */
class NativeProfileConfigValidationUseCase internal constructor(
    private val resolver: NativeProfileConfigResolver,
    private val configAssembler: NativeXrayConfigAssembler,
    private val validator: NativeXrayConfigValidator,
    private val libXray: NativeLibXrayApi? = null,
    private val assetInstaller: NativeXrayAssetInstaller? = null,
) {
    suspend fun validate(profileId: String): Outcome {
        val manualValidationStartedNanos = System.nanoTime()
        NativeDiagnosticsLogStore.info("Manual selected-profile validation requested.")
        NativeDiagnosticsLogStore.info("Resolving selected profile for manual validation.")
        val config = try {
            resolver.resolve(profileId)
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (failure: NativeProfileResolutionException) {
            NativeDiagnosticsLogStore.warn("Manual profile resolution failed (category=${failure.failure.name}).")
            return if (failure.failure == NativeProfileResolutionFailure.UNSUPPORTED_PROTOCOL) {
                Outcome.UnsupportedProfileProtocol
            } else {
                Outcome.ProfileResolutionFailed(failure.failure)
            }
        } catch (failure: Exception) {
            NativeDiagnosticsLogStore.warnFailure("Manual profile resolution", failure)
            return Outcome.ProfileResolutionFailed(NativeProfileResolutionFailure.INTERNAL_ERROR)
        }
        val assemblyStartedNanos = System.nanoTime()
        NativeDiagnosticsLogStore.info("Selected profile config assembly started.")
        val sessionConfig = try {
            withContext(Dispatchers.IO) { configAssembler.assemble(config) }
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (failure: org.json.JSONException) {
            NativeDiagnosticsLogStore.warnFailure("Selected profile config assembly", failure)
            return Outcome.InvalidConfig
        } catch (failure: IllegalArgumentException) {
            NativeDiagnosticsLogStore.warnFailure("Selected profile config assembly", failure)
            return Outcome.InvalidConfig
        } catch (failure: Exception) {
            NativeDiagnosticsLogStore.warnFailure("Selected profile config assembly", failure)
            return Outcome.SessionAssemblyFailed
        }
        NativeDiagnosticsLogStore.info("Selected profile config assembly completed (durationMs=${(System.nanoTime() - assemblyStartedNanos) / 1_000_000L}, configBytes=${sessionConfig.json.toByteArray(Charsets.UTF_8).size}).")
        if (libXray != null) {
            NativeDiagnosticsLogStore.info("Selected profile Nexo compatibility policy check started.")
            if (!NativeXrayConfigCompatibilityValidator.isSupported(sessionConfig.xrayTestJson())) {
                NativeDiagnosticsLogStore.warn("Selected profile rejected by Nexo compatibility policy.")
                return Outcome.UnsupportedFeature
            }
            NativeDiagnosticsLogStore.info("Selected profile passed Nexo compatibility policy.")
            NativeDiagnosticsLogStore.info("Selected profile Xray runtime asset preparation started.")
            val assetDirectory = try {
                withContext(Dispatchers.IO) {
                    requireNotNull(assetInstaller) {
                        "libXray validation requires the app-private Xray asset installer."
                    }.ensureInstalled().absolutePath
                }
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                NativeDiagnosticsLogStore.warnFailure("Selected profile Xray asset preparation", failure)
                return Outcome.AssetsUnavailable
            }
            NativeDiagnosticsLogStore.info("Selected profile Xray runtime assets are ready.")
            val engineTestStartedNanos = System.nanoTime()
            NativeDiagnosticsLogStore.info("Selected profile libXray config test started (testConfigBytes=${sessionConfig.libXrayTestJson(assetDirectory).toByteArray(Charsets.UTF_8).size}).")
            try {
                withContext(Dispatchers.IO) {
                    libXray.testXray(sessionConfig.libXrayTestJson(assetDirectory))
                }
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                NativeDiagnosticsLogStore.warnFailure("Selected profile libXray config test", failure)
                return Outcome.EngineRejectedConfig
            }
            NativeDiagnosticsLogStore.info("Selected profile libXray config test accepted (engineTestDurationMs=${(System.nanoTime() - engineTestStartedNanos) / 1_000_000L}).")
            NativeDiagnosticsLogStore.info("Manual profile validation accepted by libXray (totalDurationMs=${(System.nanoTime() - manualValidationStartedNanos) / 1_000_000L}).")
            return Outcome.ConfigAcceptedByEngine
        }

        // Legacy-only fallback; production Nexo wiring injects the in-process libXray API.
        val result = withContext(Dispatchers.IO) { validator.validate(sessionConfig.xrayTestJson()) }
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
        data class ProfileResolutionFailed(val failure: NativeProfileResolutionFailure) : Outcome
        data object UnsupportedProfileProtocol : Outcome
        data object InvalidConfig : Outcome
        data object UnsupportedFeature : Outcome
        data object SessionAssemblyFailed : Outcome
        data object ConfigTooLarge : Outcome
        data object RuntimeUnavailable : Outcome
        data object AssetsUnavailable : Outcome
        data object ValidationStorageFailure : Outcome
        data object EngineTestTimedOut : Outcome
        data object EngineRejectedConfig : Outcome
    }
}
