package com.nexo.nativeapp.connection

import android.content.Intent
import android.os.SystemClock
import com.nexo.nativeapp.nativeengine.NativeVpnConnectionSession
import com.nexo.nativeapp.nativeengine.NativeXrayVpnService
import com.nexo.nativeapp.nativeengine.toSafeUiMessage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Process-scoped owner of the VPN session. The tunnel must survive Activity destruction
 * and screen changes, so connect/disconnect never run in a UI coroutine scope.
 */
class ConnectionController(
    private val session: NativeVpnConnectionSession,
    private val scope: CoroutineScope,
) {
    val state: StateFlow<NativeVpnConnectionSession.State> = session.state
    val canRetryDisconnect: Boolean get() = session.canRetryDisconnect

    private val mutableConnectedSince = MutableStateFlow<Long?>(null)
    /** [SystemClock.elapsedRealtime] at which the current session became connected. */
    val connectedSince: StateFlow<Long?> = mutableConnectedSince.asStateFlow()

    private val mutableMessage = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = mutableMessage.asStateFlow()

    private val mutableConsentRequest = MutableStateFlow<Intent?>(null)
    /** Android VPN consent Intent that the visible Activity should launch. */
    val consentRequest: StateFlow<Intent?> = mutableConsentRequest.asStateFlow()
    private var pendingConsent: CompletableDeferred<Boolean>? = null

    init {
        scope.launch {
            session.state.collect { current ->
                if (current != NativeVpnConnectionSession.State.Connected) {
                    mutableConnectedSince.value = null
                } else if (mutableConnectedSince.value == null) {
                    mutableConnectedSince.value = SystemClock.elapsedRealtime()
                }
            }
        }
        scope.launch {
            // Notification "Disconnect" and system revocation bypass the UI.
            NativeXrayVpnService.externalStops.collect { cleanupSucceeded ->
                session.releaseAfterExternalStop(cleanupSucceeded)
            }
        }
    }

    fun connect() {
        mutableMessage.value = null
        scope.launch {
            val result = session.connect { consent ->
                val deferred = CompletableDeferred<Boolean>()
                pendingConsent = deferred
                mutableConsentRequest.value = consent
                deferred.await()
            }
            mutableMessage.value = when (result) {
                NativeVpnConnectionSession.ConnectResult.Connected,
                NativeVpnConnectionSession.ConnectResult.AlreadyConnected -> null
                NativeVpnConnectionSession.ConnectResult.ConsentRequired -> "Android VPN permission is required."
                NativeVpnConnectionSession.ConnectResult.StartFailed ->
                    (session.state.value as? NativeVpnConnectionSession.State.Failed)?.message
                        ?: "The VPN could not start. Check the config and retry."
                NativeVpnConnectionSession.ConnectResult.SessionClosed -> "The VPN session is no longer available."
                is NativeVpnConnectionSession.ConnectResult.PreparationFailed ->
                    result.reason.toSafeUiMessage()
            }
        }
    }

    fun disconnect() {
        mutableMessage.value = null
        scope.launch {
            try {
                session.disconnect()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                mutableMessage.value = "VPN cleanup could not be confirmed. Retry disconnect."
            }
        }
    }

    fun consentLaunched() {
        mutableConsentRequest.value = null
    }

    fun consentResult(accepted: Boolean) {
        pendingConsent?.complete(accepted)
        pendingConsent = null
    }
}


/** Map preparation failures to actionable messages without exposing profile secrets or raw engine output. */
private fun com.nexo.nativeapp.nativeengine.NativeVpnSessionPreparationUseCase.Outcome.toSafeUiMessage(): String =
    when (this) {
        com.nexo.nativeapp.nativeengine.NativeVpnSessionPreparationUseCase.Outcome.PreferenceReadFailed ->
            "Saved VPN settings could not be read."
        com.nexo.nativeapp.nativeengine.NativeVpnSessionPreparationUseCase.Outcome.NoProfileSelected ->
            "Select a config before connecting."
        com.nexo.nativeapp.nativeengine.NativeVpnSessionPreparationUseCase.Outcome.InvalidSplitTunnelPolicy ->
            "The saved split-tunnel app selection is invalid."
        com.nexo.nativeapp.nativeengine.NativeVpnSessionPreparationUseCase.Outcome.ProxyOnlyUnsupportedProfile ->
            "Proxy Only cannot be used with MasterDNS tunnel profiles."
        com.nexo.nativeapp.nativeengine.NativeVpnSessionPreparationUseCase.Outcome.InvalidDnsPolicy ->
            "The saved DNS settings are invalid."
        com.nexo.nativeapp.nativeengine.NativeVpnSessionPreparationUseCase.Outcome.InvalidRoutingPolicy ->
            "The saved routing rules are invalid."
        is com.nexo.nativeapp.nativeengine.NativeVpnSessionPreparationUseCase.Outcome.ProfileResolutionFailed ->
            this.failure.toSafeUiMessage()
        com.nexo.nativeapp.nativeengine.NativeVpnSessionPreparationUseCase.Outcome.UnsupportedProfileProtocol ->
            "This config protocol is not supported by the current Xray-only engine."
        com.nexo.nativeapp.nativeengine.NativeVpnSessionPreparationUseCase.Outcome.InvalidProfileConfig ->
            "The selected config contains invalid Xray configuration."
        com.nexo.nativeapp.nativeengine.NativeVpnSessionPreparationUseCase.Outcome.SessionAssemblyFailed ->
            "Nexo could not prepare the VPN tunnel configuration."
        com.nexo.nativeapp.nativeengine.NativeVpnSessionPreparationUseCase.Outcome.EngineValidationFailed ->
            "Xray could not validate this config. Check its settings and supported features."
        com.nexo.nativeapp.nativeengine.NativeVpnSessionPreparationUseCase.Outcome.EngineValidationTimedOut ->
            "Xray configuration validation timed out. Try again."
        com.nexo.nativeapp.nativeengine.NativeVpnSessionPreparationUseCase.Outcome.EngineRejectedConfig ->
            "The installed Xray engine rejected this configuration."
        com.nexo.nativeapp.nativeengine.NativeVpnSessionPreparationUseCase.Outcome.RuntimeUnavailable ->
            "The Xray runtime is missing or could not be started."
        com.nexo.nativeapp.nativeengine.NativeVpnSessionPreparationUseCase.Outcome.RuntimeAssetsUnavailable ->
            "Xray geodata assets are missing or unavailable."
        com.nexo.nativeapp.nativeengine.NativeVpnSessionPreparationUseCase.Outcome.PrivateStorageFailure ->
            "Nexo could not securely prepare the temporary VPN configuration."
        is com.nexo.nativeapp.nativeengine.NativeVpnSessionPreparationUseCase.Outcome.ReadyForRuntime ->
            "The VPN config is ready."
    }
