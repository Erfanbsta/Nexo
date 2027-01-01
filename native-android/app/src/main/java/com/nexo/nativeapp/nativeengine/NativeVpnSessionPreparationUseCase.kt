package com.nexo.nativeapp.nativeengine

import com.nexo.nativeapp.data.AppPreferencesRepository
import com.nexo.nativeapp.data.NativeNetworkPreferences
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import org.json.JSONObject

/**
 * Prepares one selected Native profile for a future VPN or Proxy Only session.
 *
 * This is intentionally a preparation boundary only: it resolves the encrypted
 * selected profile, assembles the canonical Xray session config for the direct libXray runtime and asks
 * the pinned engine to validate it. It does not start a service or claim traffic
 * readiness. Callers must still own consent, foreground, rollback and packet probes.
 */
class NativeVpnSessionPreparationUseCase(
    private val selectedProfileId: Flow<String?>,
    private val blockedApplications: Flow<List<String>>,
    private val resolver: NativeProfileConfigResolver,
    private val xrayConfigPreparer: NativeXraySessionConfigPreparer,
    private val networkPreferences: Flow<NativeNetworkPreferences> = flowOf(NativeNetworkPreferences(null, null, null, null)),
    private val perAppProxyEnabled: Flow<Boolean> = flowOf(false),
    private val bypassSelectedApps: Flow<Boolean> = flowOf(true),
    private val proxySettings: Flow<Pair<Boolean, Int>> = flowOf(false to 10808),
    /** Display name shown in the VPN notification; never affects the tunnel itself. */
    private val profileDisplayName: suspend (String) -> String? = { null },
) {
    suspend fun prepare(mtu: Int = NativeXrayConfigAssembler.DEFAULT_TUN_MTU): Outcome {
        val preparationStartedNanos = System.nanoTime()
        NativeDiagnosticsLogStore.info("VPN session preparation started (mtu=$mtu).")
        NativeDiagnosticsLogStore.info("Reading selected profile and network preference snapshot.")
        val preferenceSnapshot = try {
            combine(selectedProfileId, blockedApplications, networkPreferences, perAppProxyEnabled, bypassSelectedApps) {
                    selected, selectedApps, network, perAppEnabled, bypass ->
                PreferenceSnapshot(selected, selectedApps, network, perAppEnabled, bypass)
            }.combine(proxySettings) { snapshot, proxy ->
                snapshot.copy(proxyOnlyMode = proxy.first, proxyPort = proxy.second)
            }.first()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            NativeDiagnosticsLogStore.warnFailure("VPN preference snapshot read", failure)
            return Outcome.PreferenceReadFailed
        }
        val (selection, storedSelectedApps, storedNetwork, perAppEnabled, bypassSelected) = preferenceSnapshot
        NativeDiagnosticsLogStore.info("Preference snapshot ready (selectedApps=${storedSelectedApps.size}, perAppEnabled=$perAppEnabled, dnsMode=${storedNetwork.dnsMode}, customDnsConfigured=${!storedNetwork.customDnsEndpoint.isNullOrBlank()}, routingRulesUnreadable=${storedNetwork.routingRulesUnreadable}).")
        if (preferenceSnapshot.proxyPort !in 1024..65535) return Outcome.PreferenceReadFailed
        if (selection.isNullOrBlank()) {
            NativeDiagnosticsLogStore.warn("VPN preparation stopped: no profile is selected.")
            return Outcome.NoProfileSelected
        }
        // Preserve the existing split-tunneling behavior: saved app exclusions
        // remain active by default. The new per-app toggle adds allow-list mode;
        // it must not silently disable previously configured bypass entries.
        val selectedApplications = try {
            if (!preferenceSnapshot.proxyOnlyMode) {
                AppPreferencesRepository.validateBlockedApplications(storedSelectedApps)
            } else emptyList()
        } catch (failure: IllegalArgumentException) {
            NativeDiagnosticsLogStore.warnFailure("Per-app proxy policy validation", failure)
            return Outcome.InvalidSplitTunnelPolicy
        }
        val excludedApplications = selectedApplications
            .takeIf { !perAppEnabled || bypassSelected }
            .orEmpty()
        val allowedApplications = selectedApplications
            .takeIf { perAppEnabled && !bypassSelected }
            .orEmpty()
        NativeDiagnosticsLogStore.info(
            "Per-app policy validated (enabled=$perAppEnabled, mode=${if (bypassSelected) "bypass" else "allow_list"}, selectedApps=${selectedApplications.size}).",
        )

        val dnsPolicy = try {
            NativeXrayDnsPolicy.fromPreferences(
                mode = storedNetwork.dnsMode,
                customEndpoint = storedNetwork.customDnsEndpoint,
                customBootstrap = storedNetwork.customDnsBootstrap,
            )
        } catch (failure: IllegalArgumentException) {
            NativeDiagnosticsLogStore.warnFailure("DNS policy validation", failure)
            return Outcome.InvalidDnsPolicy
        }
        NativeDiagnosticsLogStore.info("DNS policy validated (mode=${storedNetwork.dnsMode}, customEndpointConfigured=${!storedNetwork.customDnsEndpoint.isNullOrBlank()}, bootstrapConfigured=${!storedNetwork.customDnsBootstrap.isNullOrBlank()}).")
        val customRoutingRules = try {
            require(!storedNetwork.routingRulesUnreadable) {
                "Saved custom routing rules could not be decrypted."
            }
            NativeXrayRoutingPolicy.parse(storedNetwork.routingRules)
        } catch (failure: IllegalArgumentException) {
            NativeDiagnosticsLogStore.warnFailure("Custom routing policy validation", failure)
            return Outcome.InvalidRoutingPolicy
        }
        NativeDiagnosticsLogStore.info("Custom routing policy validated (rules=${customRoutingRules.size}).")

        NativeDiagnosticsLogStore.info("Resolving selected encrypted profile.")
        val resolved = try {
            resolver.resolveSelectedDetailed(selection)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: NativeProfileResolutionException) {
            NativeDiagnosticsLogStore.warn("Profile resolution failed (category=${failure.failure.name}).")
            return when (failure.failure) {
                NativeProfileResolutionFailure.UNSUPPORTED_PROTOCOL -> Outcome.UnsupportedProfileProtocol
                else -> Outcome.ProfileResolutionFailed(failure.failure)
            }
        } catch (failure: Exception) {
            NativeDiagnosticsLogStore.warnFailure("Selected profile resolution", failure)
            return Outcome.ProfileResolutionFailed(NativeProfileResolutionFailure.INTERNAL_ERROR)
        }
        if (preferenceSnapshot.proxyOnlyMode && resolved.masterDns != null) return Outcome.ProxyOnlyUnsupportedProfile
        val rawConfig = resolved.configJson
        NativeDiagnosticsLogStore.info("Selected profile resolved (configBytes=${rawConfig.toByteArray(Charsets.UTF_8).size}, outboundProtocols=${safeOutboundProtocolSummary(rawConfig)}).")

        val profileName = try {
            profileDisplayName(selection)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            null
        }

        val outcome = when (val result = xrayConfigPreparer.prepare(rawConfig, mtu, dnsPolicy, customRoutingRules)) {
            is NativeXraySessionConfigPreparer.Result.Ready ->
                Outcome.ReadyForRuntime(
                    sessionConfig = result.sessionConfig,
                    disallowedApplications = excludedApplications,
                    profileName = profileName,
                    masterDns = resolved.masterDns,
                    allowedApplications = allowedApplications,
                    proxyOnlyMode = preferenceSnapshot.proxyOnlyMode,
                    proxyPort = preferenceSnapshot.proxyPort,
                )
            NativeXraySessionConfigPreparer.Result.InvalidProfileConfig -> Outcome.InvalidProfileConfig
            NativeXraySessionConfigPreparer.Result.SessionAssemblyFailed -> Outcome.SessionAssemblyFailed
            NativeXraySessionConfigPreparer.Result.EngineValidationFailed -> Outcome.EngineValidationFailed
            NativeXraySessionConfigPreparer.Result.EngineValidationTimedOut -> Outcome.EngineValidationTimedOut
            NativeXraySessionConfigPreparer.Result.EngineRejectedConfig -> Outcome.EngineRejectedConfig
            NativeXraySessionConfigPreparer.Result.RuntimeUnavailable -> Outcome.RuntimeUnavailable
            NativeXraySessionConfigPreparer.Result.RuntimeAssetsUnavailable -> Outcome.RuntimeAssetsUnavailable
            NativeXraySessionConfigPreparer.Result.PrivateStorageFailure -> Outcome.PrivateStorageFailure
        }
        val outcomeName = when (outcome) {
            is Outcome.ReadyForRuntime -> "ReadyForRuntime"
            is Outcome.ProfileResolutionFailed -> "ProfileResolutionFailed:${outcome.failure.name}"
            else -> outcome::class.simpleName ?: "Unknown"
        }
        val elapsedMs = (System.nanoTime() - preparationStartedNanos) / 1_000_000L
        if (outcome is Outcome.ReadyForRuntime) {
            NativeDiagnosticsLogStore.info("VPN session preparation accepted (durationMs=$elapsedMs, excludedApps=${outcome.disallowedApplications.size}, allowedApps=${outcome.allowedApplications.size}).")
        } else {
            NativeDiagnosticsLogStore.warn("VPN session preparation rejected (outcome=$outcomeName, durationMs=$elapsedMs).")
        }
        return outcome
    }

    private data class PreferenceSnapshot(
        val selectedProfileId: String?,
        val blockedApplications: List<String>,
        val network: NativeNetworkPreferences,
        val perAppProxyEnabled: Boolean,
        val bypassSelectedApps: Boolean,
        val proxyOnlyMode: Boolean = false,
        val proxyPort: Int = 10808,
    )

    sealed interface Outcome {
        data class ReadyForRuntime(
            val sessionConfig: NativeXraySessionConfig,
            val disallowedApplications: List<String>,
            val profileName: String? = null,
            val masterDns: NativeMasterDnsSession? = null,
            val allowedApplications: List<String> = emptyList(),
            val proxyOnlyMode: Boolean = false,
            val proxyPort: Int = 10808,
        ) : Outcome
        data object PreferenceReadFailed : Outcome
        data object NoProfileSelected : Outcome
        data object InvalidSplitTunnelPolicy : Outcome
        data object ProxyOnlyUnsupportedProfile : Outcome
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


/** Returns protocol names only; never emits tags, endpoints, credentials or raw profile JSON. */
private fun safeOutboundProtocolSummary(configJson: String): String = runCatching {
    val outbounds = JSONObject(configJson).optJSONArray("outbounds")
        ?: return@runCatching "unavailable"
    (0 until outbounds.length())
        .mapNotNull { outbounds.optJSONObject(it)?.optString("protocol")?.takeIf { it.isNotBlank() } }
        .distinct()
        .joinToString(",")
        .ifBlank { "none" }
}.getOrDefault("unavailable")
