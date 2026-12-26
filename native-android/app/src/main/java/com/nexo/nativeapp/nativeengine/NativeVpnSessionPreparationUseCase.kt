package com.nexo.nativeapp.nativeengine

import com.nexo.nativeapp.data.AppPreferencesRepository
import com.nexo.nativeapp.data.NativeNetworkPreferences
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf

/**
 * Prepares one selected Native profile for a future VPN session.
 *
 * This is intentionally a preparation boundary only: it resolves the encrypted
 * selected profile, assembles the canonical Xray session config for the direct libXray TUN runtime and asks
 * the pinned engine to validate it. It does not start a service or claim traffic
 * readiness. Callers must still own consent, foreground, rollback and packet probes.
 */
class NativeVpnSessionPreparationUseCase(
    private val selectedProfileId: Flow<String?>,
    private val blockedApplications: Flow<List<String>>,
    private val resolver: NativeProfileConfigResolver,
    private val xrayConfigPreparer: NativeXraySessionConfigPreparer,
    private val networkPreferences: Flow<NativeNetworkPreferences> = flowOf(NativeNetworkPreferences(null, null, null, null)),
) {
    suspend fun prepare(mtu: Int = NativeXrayConfigAssembler.DEFAULT_TUN_MTU): Outcome {
        val preferenceSnapshot = try {
            combine(selectedProfileId, blockedApplications, networkPreferences) { selected, excluded, network ->
                PreferenceSnapshot(selected, excluded, network)
            }.first()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            return Outcome.PreferenceReadFailed
        }
        val (selection, storedExclusions, storedNetwork) = preferenceSnapshot
        if (selection.isNullOrBlank()) return Outcome.NoProfileSelected
        val excludedApplications = try {
            AppPreferencesRepository.validateBlockedApplications(storedExclusions)
        } catch (_: IllegalArgumentException) {
            return Outcome.InvalidSplitTunnelPolicy
        }

        val dnsPolicy = try {
            NativeXrayDnsPolicy.fromPreferences(
                mode = storedNetwork.dnsMode,
                customEndpoint = storedNetwork.customDnsEndpoint,
                customBootstrap = storedNetwork.customDnsBootstrap,
            )
        } catch (_: IllegalArgumentException) {
            return Outcome.InvalidDnsPolicy
        }
        val customRoutingRules = try {
            require(!storedNetwork.routingRulesUnreadable) {
                "Saved custom routing rules could not be decrypted."
            }
            NativeXrayRoutingPolicy.parse(storedNetwork.routingRules)
        } catch (_: IllegalArgumentException) {
            return Outcome.InvalidRoutingPolicy
        }

        val rawConfig = try {
            resolver.resolveSelected(selection)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: NativeProfileResolutionException) {
            return when (failure.failure) {
                NativeProfileResolutionFailure.UNSUPPORTED_PROTOCOL -> Outcome.UnsupportedProfileProtocol
                else -> Outcome.ProfileResolutionFailed(failure.failure)
            }
        } catch (_: Exception) {
            return Outcome.ProfileResolutionFailed(NativeProfileResolutionFailure.INTERNAL_ERROR)
        }

        return when (val result = xrayConfigPreparer.prepare(rawConfig, mtu, dnsPolicy, customRoutingRules)) {
            is NativeXraySessionConfigPreparer.Result.Ready ->
                Outcome.ReadyForRuntime(result.sessionConfig, excludedApplications)
            NativeXraySessionConfigPreparer.Result.InvalidProfileConfig -> Outcome.InvalidProfileConfig
            NativeXraySessionConfigPreparer.Result.SessionAssemblyFailed -> Outcome.SessionAssemblyFailed
            NativeXraySessionConfigPreparer.Result.EngineValidationFailed -> Outcome.EngineValidationFailed
            NativeXraySessionConfigPreparer.Result.EngineValidationTimedOut -> Outcome.EngineValidationTimedOut
            NativeXraySessionConfigPreparer.Result.EngineRejectedConfig -> Outcome.EngineRejectedConfig
            NativeXraySessionConfigPreparer.Result.RuntimeUnavailable -> Outcome.RuntimeUnavailable
            NativeXraySessionConfigPreparer.Result.RuntimeAssetsUnavailable -> Outcome.RuntimeAssetsUnavailable
            NativeXraySessionConfigPreparer.Result.PrivateStorageFailure -> Outcome.PrivateStorageFailure
        }
    }

    private data class PreferenceSnapshot(
        val selectedProfileId: String?,
        val blockedApplications: List<String>,
        val network: NativeNetworkPreferences,
    )

    sealed interface Outcome {
        data class ReadyForRuntime(
            val sessionConfig: NativeXraySessionConfig,
            val disallowedApplications: List<String>,
        ) : Outcome
        data object PreferenceReadFailed : Outcome
        data object NoProfileSelected : Outcome
        data object InvalidSplitTunnelPolicy : Outcome
        data object InvalidDnsPolicy : Outcome
        data object InvalidRoutingPolicy : Outcome
        data class ProfileResolutionFailed(val failure: NativeProfileResolutionFailure) : Outcome
        data object UnsupportedProfileProtocol : Outcome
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
