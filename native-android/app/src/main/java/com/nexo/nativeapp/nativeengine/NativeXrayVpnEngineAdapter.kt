package com.nexo.nativeapp.nativeengine

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Binds the coordinator contract to one already-started NativeXrayVpnService
 * instance. The Android service start/bind and VPN-consent UI flow remain the
 * caller's responsibility; this adapter never creates a second VpnService.
 *
 * The prepared object is immutable session input captured before service startup.
 * Requiring exact equality prevents a stale adapter from applying a newer profile
 * config with an older MTU or split-tunnel policy snapshot.
 */
internal class NativeXrayVpnEngineAdapter(
    private val service: NativeXrayVpnService,
    private val prepared: NativeVpnSessionPreparationUseCase.Outcome.ReadyForRuntime,
    private val sessionName: String,
    private val xrayLauncher: NativeXrayRuntimeLauncher,
    private val tun2SocksLauncher: NativeTun2SocksRuntimeLauncher,
    private val packetPathProbe: NativeAuthenticatedPacketPathProbe,
) : NativeVpnEngine {

    init {
        require(sessionName.isNotBlank()) { "Native VPN session name is required." }
    }

    override suspend fun start(configJson: String): NativeVpnEngine.StartResult {
        require(prepared.disallowedApplications.isEmpty()) {
            "Native VPN adapter requires the prepared split-tunnel policy overload."
        }
        return start(configJson, emptyList())
    }

    override suspend fun start(
        configJson: String,
        disallowedApplications: List<String>,
    ): NativeVpnEngine.StartResult {
        require(configJson == prepared.sessionConfig.json) {
            "Native VPN adapter received a config different from its prepared snapshot."
        }
        require(disallowedApplications == prepared.disallowedApplications) {
            "Native VPN adapter received a split-tunnel policy different from its prepared snapshot."
        }

        // Android requires foreground entry from the main thread. The expensive
        // process/TUN/probe transaction is moved to Dispatchers.IO by the service.
        withContext(Dispatchers.Main.immediate) {
            service.enterForegroundForNativeSession()
        }
        return service.startRuntimeSession(
            sessionName = sessionName,
            prepared = prepared,
            xrayLauncher = xrayLauncher,
            tun2SocksLauncher = tun2SocksLauncher,
            packetPathProbe = packetPathProbe,
        )
    }

    override suspend fun stop() {
        withContext(Dispatchers.IO) {
            service.stopRuntimeSession()
        }
    }
}
