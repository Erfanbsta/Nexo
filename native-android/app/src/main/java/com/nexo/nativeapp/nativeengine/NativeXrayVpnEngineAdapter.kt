package com.nexo.nativeapp.nativeengine

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Binds the coordinator contract to one locally-bound NativeXrayVpnService.
 * The same bound service can own successive sessions after a clean coordinator
 * stop; its one-shot resource owner is replaced only after successful cleanup.
 *
 * This adapter accepts the typed prepared snapshot so MTU and split-tunnel policy
 * cannot be lost while switching profiles or replacing a session.
 */
internal class NativeXrayVpnEngineAdapter(
    private val service: NativeXrayVpnService,
    private val sessionName: String,
    private val libXray: NativeLibXrayApi,
    private val packetPathProbe: NativeAuthenticatedPacketPathProbe,
) : NativeVpnEngine {

    init {
        require(sessionName.isNotBlank()) { "Native VPN session name is required." }
    }

    override suspend fun start(configJson: String): NativeVpnEngine.StartResult =
        error("Native service startup requires a typed prepared session snapshot.")

    override suspend fun start(
        configJson: String,
        disallowedApplications: List<String>,
    ): NativeVpnEngine.StartResult =
        error("Native service startup requires a typed prepared session snapshot.")

    override suspend fun start(
        prepared: NativeVpnSessionPreparationUseCase.Outcome.ReadyForRuntime,
    ): NativeVpnEngine.StartResult {
        // Android requires foreground entry from the main thread. The expensive
        // libXray/TUN/probe startup transaction is moved to Dispatchers.IO by the service.
        try {
            withContext(Dispatchers.Main.immediate) {
                if (prepared.proxyOnlyMode) service.enterForegroundForProxyOnlySession()
                else service.enterForegroundForNativeSession()
            }
        } catch (failure: Throwable) {
            throw NativeVpnStartupFailure.from(NativeVpnStartupFailure.Stage.FOREGROUND, failure)
        }
        return if (prepared.proxyOnlyMode) service.startProxyOnlyRuntimeSession(prepared, libXray)
        else service.startRuntimeSession(
            sessionName = sessionName,
            prepared = prepared,
            libXray = libXray,
            packetPathProbe = packetPathProbe,
        )
    }

    override val supportsHealthMonitoring: Boolean
        get() = true

    override val healthCheckIntervalMillis: Long
        get() = if (service.hasMasterDnsSession) 60_000L else 0L

    override val healthCheckTimeoutMillis: Long
        get() = if (service.hasMasterDnsSession) 20_000L else 0L

    override suspend fun isSessionHealthy(): Boolean =
        withContext(Dispatchers.IO) {
            service.verifyRuntimeHealth(packetPathProbe)
        }

    override suspend fun stop() {
        withContext(Dispatchers.IO) {
            service.stopRuntimeSession()
        }
    }

    override suspend fun markSessionUnhealthy() {
        withContext(Dispatchers.Main.immediate) {
            service.markRuntimeDegraded()
        }
    }
}
