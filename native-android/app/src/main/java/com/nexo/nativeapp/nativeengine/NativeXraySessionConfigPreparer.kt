package com.nexo.nativeapp.nativeengine

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Owns Xray session assembly and validates the canonical native-TUN config
 * with the same pinned libXray Core used by live sessions. The legacy packaged
 * CLI validator is used only when no in-process binding is supplied.
 *
 * Profile lookup and user policy remain in the application use case. This class
 * does not start a process, create a service, or claim packet-path readiness.
 */
class NativeXraySessionConfigPreparer internal constructor(
    private val assembler: NativeXrayConfigAssembler,
    private val validator: NativeXrayConfigValidator,
    private val libXray: NativeLibXrayApi? = null,
    private val assetInstaller: NativeXrayAssetInstaller? = null,
) {
    suspend fun prepare(
        rawConfig: String,
        mtu: Int = NativeXrayConfigAssembler.DEFAULT_TUN_MTU,
        dnsPolicy: NativeXrayDnsPolicy = NativeXrayDnsPolicy.ProfileDefault,
        customRoutingRules: List<NativeXrayRoutingRule> = emptyList(),
    ): Result {
        val assemblyStartedNanos = System.nanoTime()
        NativeDiagnosticsLogStore.info("Xray session config assembly started (mtu=$mtu, customRoutingRules=${customRoutingRules.size}).")
        val sessionConfig = try {
            withContext(Dispatchers.Default) { assembler.assemble(rawConfig, mtu, dnsPolicy, customRoutingRules) }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: IllegalArgumentException) {
            NativeDiagnosticsLogStore.warnFailure("Xray session config assembly", failure)
            return Result.InvalidProfileConfig
        } catch (failure: Exception) {
            NativeDiagnosticsLogStore.warnFailure("Xray session config assembly", failure)
            return Result.SessionAssemblyFailed
        }

        NativeDiagnosticsLogStore.info("Xray session config assembly completed (durationMs=${(System.nanoTime() - assemblyStartedNanos) / 1_000_000L}, configBytes=${sessionConfig.json.toByteArray(Charsets.UTF_8).size}).")

        // The in-process libXray engine is authoritative for the active VPN path.
        // The legacy packaged CLI is retained only for deprecated child-process flows;
        // its older core version must not veto a config that the active runtime accepts.
        if (libXray != null) {
            NativeDiagnosticsLogStore.info("Nexo Xray compatibility policy check started.")
            if (!NativeXrayConfigCompatibilityValidator.isSupported(sessionConfig.xrayTestJson())) {
                NativeDiagnosticsLogStore.warn("Xray config rejected by Nexo compatibility policy.")
                return Result.InvalidProfileConfig
            }
            NativeDiagnosticsLogStore.info("Nexo Xray compatibility policy accepted the config.")
            NativeDiagnosticsLogStore.info("Xray runtime asset preparation started.")
            val assetDirectory = try {
                withContext(Dispatchers.IO) {
                    requireNotNull(assetInstaller) {
                        "libXray validation requires the app-private Xray asset installer."
                    }.ensureInstalled().absolutePath
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                NativeDiagnosticsLogStore.warnFailure("Xray asset preparation", failure)
                return Result.RuntimeAssetsUnavailable
            }
            NativeDiagnosticsLogStore.info("Xray runtime assets are ready.")
            NativeDiagnosticsLogStore.info("libXray config test started (testConfigBytes=${sessionConfig.libXrayTestJson(assetDirectory).toByteArray(Charsets.UTF_8).size}).")
            try {
                withContext(Dispatchers.IO) {
                    libXray.testXray(sessionConfig.libXrayTestJson(assetDirectory))
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                NativeDiagnosticsLogStore.warnFailure("libXray config test", failure)
                return Result.EngineRejectedConfig
            }
            NativeDiagnosticsLogStore.info("libXray config test accepted; prepared session is ready.")
            return Result.Ready(sessionConfig)
        }

        // Compatibility fallback for isolated legacy callers/tests that have no
        // in-process libXray binding. Production Nexo wiring always supplies libXray.
        val validation = try {
            withContext(Dispatchers.IO) { validator.validate(sessionConfig.xrayTestJson()) }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            return Result.EngineValidationFailed
        }

        return when (validation) {
            NativeXrayConfigValidator.ValidationResult.Valid -> Result.Ready(sessionConfig)
            NativeXrayConfigValidator.ValidationResult.InvalidInput,
            NativeXrayConfigValidator.ValidationResult.ConfigTooLarge,
            NativeXrayConfigValidator.ValidationResult.UnsupportedFeature -> Result.InvalidProfileConfig
            NativeXrayConfigValidator.ValidationResult.AssetsUnavailable -> Result.RuntimeAssetsUnavailable
            NativeXrayConfigValidator.ValidationResult.RuntimeUnavailable -> Result.RuntimeUnavailable
            NativeXrayConfigValidator.ValidationResult.StorageFailure -> Result.PrivateStorageFailure
            NativeXrayConfigValidator.ValidationResult.TimedOut -> Result.EngineValidationTimedOut
            NativeXrayConfigValidator.ValidationResult.Rejected -> Result.EngineRejectedConfig
        }
    }

    sealed interface Result {
        data class Ready(val sessionConfig: NativeXraySessionConfig) : Result
        data object InvalidProfileConfig : Result
        data object SessionAssemblyFailed : Result
        data object EngineValidationFailed : Result
        data object EngineValidationTimedOut : Result
        data object EngineRejectedConfig : Result
        data object RuntimeUnavailable : Result
        data object RuntimeAssetsUnavailable : Result
        data object PrivateStorageFailure : Result
    }
}
