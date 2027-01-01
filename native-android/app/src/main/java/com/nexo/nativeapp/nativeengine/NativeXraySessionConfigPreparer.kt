package com.nexo.nativeapp.nativeengine

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.nexo.nativeapp.data.NativeProxyPreferences

/**
 * Owns Xray session assembly and validates the canonical native-TUN config
 * with the same pinned libXray Core used by live sessions.
 *
 * The official in-process API is mandatory: this production path must never
 * silently fall back to an external CLI or a different Xray runtime.
 */
class NativeXraySessionConfigPreparer internal constructor(
    private val assembler: NativeXrayConfigAssembler,
    private val libXray: NativeLibXrayApi,
    private val assetInstaller: NativeXrayAssetInstaller,
) {
    suspend fun prepare(
        rawConfig: String,
        mtu: Int = NativeXrayConfigAssembler.DEFAULT_TUN_MTU,
        dnsPolicy: NativeXrayDnsPolicy = NativeXrayDnsPolicy.ProfileDefault,
        customRoutingRules: List<NativeXrayRoutingRule> = emptyList(),
        proxyPreferences: NativeProxyPreferences = NativeProxyPreferences(),
    ): Result {
        val assemblyStartedNanos = System.nanoTime()
        NativeDiagnosticsLogStore.info("Xray session config assembly started (mtu=$mtu, customRoutingRules=${customRoutingRules.size}).")
        val sessionConfig = try {
            withContext(Dispatchers.Default) { assembler.assemble(rawConfig, mtu, dnsPolicy, customRoutingRules, proxyPreferences) }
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
        NativeDiagnosticsLogStore.info("Nexo Xray compatibility policy check started.")
        if (!NativeXrayConfigCompatibilityValidator.isSupported(sessionConfig.xrayTestJson())) {
            NativeDiagnosticsLogStore.warn("Xray config rejected by Nexo compatibility policy.")
            return Result.InvalidProfileConfig
        }
        NativeDiagnosticsLogStore.info("Nexo Xray compatibility policy accepted the config.")

        NativeDiagnosticsLogStore.info("Xray runtime asset preparation started.")
        val assetDirectory = try {
            withContext(Dispatchers.IO) { assetInstaller.ensureInstalled().absolutePath }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            NativeDiagnosticsLogStore.warnFailure("Xray asset preparation", failure)
            return Result.RuntimeAssetsUnavailable
        }
        NativeDiagnosticsLogStore.info("Xray runtime assets are ready.")
        val testConfig = sessionConfig.libXrayTestJson(assetDirectory)
        NativeDiagnosticsLogStore.info("libXray config test started (testConfigBytes=${testConfig.toByteArray(Charsets.UTF_8).size}).")
        try {
            withContext(Dispatchers.IO) { libXray.testXray(testConfig) }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            NativeDiagnosticsLogStore.warnFailure("libXray config test", failure)
            return Result.EngineRejectedConfig
        }
        NativeDiagnosticsLogStore.info("libXray config test accepted; prepared session is ready.")
        return Result.Ready(sessionConfig)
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
