package com.nexo.nativeapp.nativeengine

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Owns Xray session assembly and validates against both the transitional runtime
 * contract and the pinned upstream libXray Core before a session can start.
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
        val sessionConfig = try {
            withContext(Dispatchers.Default) { assembler.assemble(rawConfig, mtu, dnsPolicy, customRoutingRules) }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: IllegalArgumentException) {
            return Result.InvalidProfileConfig
        } catch (_: Exception) {
            return Result.SessionAssemblyFailed
        }

        val validation = try {
            withContext(Dispatchers.IO) { validator.validate(sessionConfig.xrayTestJson()) }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            return Result.EngineValidationFailed
        }

        if (validation == NativeXrayConfigValidator.ValidationResult.Valid && libXray != null) {
            try {
                withContext(Dispatchers.IO) {
                    val assetDirectory = requireNotNull(assetInstaller) {
                        "libXray validation requires the app-private Xray asset installer."
                    }.ensureInstalled().absolutePath
                    libXray.testXray(sessionConfig.libXrayTestJson(assetDirectory))
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                return Result.EngineRejectedConfig
            }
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
