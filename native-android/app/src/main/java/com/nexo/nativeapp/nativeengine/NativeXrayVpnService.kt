package com.nexo.nativeapp.nativeengine

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.TrafficStats
import android.net.VpnService
import android.os.Build
import android.os.Binder
import android.os.IBinder
import android.os.PowerManager
import android.os.Process
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import com.nexo.nativeapp.MainActivity
import com.nexo.nativeapp.R
import com.nexo.nativeapp.data.AppPreferencesRepository
import kotlinx.coroutines.flow.first

/**
 * Sole Native VPN service owner for the in-process upstream libXray runtime.
 *
 * Activity-owned VPN consent, explicit binding, coordinator and Native connect/disconnect
 * controls are now wired through NativeVpnConnectionSession. The implicit ACTION_START
 * command remains fail-closed; only the bound, consent-checked coordinator may run the
 * transaction. The repository and app are now Native Android-only. Real-device
 * traffic, DNS, routing, lifecycle and no-leak acceptance are still required before
 * claiming production readiness.
 */
class NativeXrayVpnService : VpnService() {
    private val localBinder = LocalBinder()
    @Volatile private var resourceOwner = NativeServiceResourceOwner()
    @Volatile private var sessionResourceGroup: NativeVpnSessionResourceGroup? = null
    @Volatile private var protectedRuntimeResources: NativeProtectedRuntimeResources? = null
    @Volatile private var resourceCleanupSucceeded = true
    @Volatile private var foregroundStarted = false
    @Volatile private var activeProfileNotificationName: String? = null
    private val notificationScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    @Volatile private var notificationJob: Job? = null
    @Volatile private var runtimeTransportCommitted = false
    @Volatile private var runtimeXrayProcess: NativeRuntimeProcessResource? = null
    @Volatile private var runtimeTunResource: NativeTunInterfaceResource? = null
    @Volatile private var runtimeForwarder: NativeTun2SocksForwarderResource? = null
    @Volatile private var runtimeLibXray: NativeLibXrayRuntimeResource? = null
    @Volatile private var serviceTerminated = false
    @Volatile private var defaultNetworkCallback: ConnectivityManager.NetworkCallback? = null
    @Volatile private var defaultNetwork: Network? = null

    override fun onCreate() {
        super.onCreate()
        NativeDiagnosticsLogStore.info("Native VPN service created (androidApi=${Build.VERSION.SDK_INT}).")
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                NativeDiagnosticsLogStore.info("Native VPN notification stop action received.")
                serviceTerminated = true
                val cleanupSucceeded = closeProtectedResources()
                NativeDiagnosticsLogStore.info("Native VPN notification stop cleanup completed (success=$cleanupSucceeded).")
                externalStopEvents.tryEmit(cleanupSucceeded)
                stopSelf(startId)
            }
            ACTION_START -> {
                NativeDiagnosticsLogStore.warn("Rejected implicit VPN start command; explicit consent-checked binding is required.")
                // This implicit command always fails closed. Runtime startup is permitted
                // only through the explicit, consent-checked local binder session.
                serviceTerminated = true
                closeProtectedResources()
                stopSelf(startId)
            }
            else -> stopSelf(startId)
        }
        return START_NOT_STICKY
    }

    /**
     * Enters the required foreground lifecycle before creating the broker or TUN.
     * Android 14+ uses the system-exempted type reserved for authorized active VPN apps.
     * Any SecurityException is intentionally propagated so startup can roll back.
     */
    @Synchronized
    internal fun enterForegroundForNativeSession() {
        NativeDiagnosticsLogStore.info("Entering Android foreground-service state for VPN session.")
        check(!serviceTerminated) { "Native VPN service is no longer available." }
        check(!foregroundStarted) { "Native VPN service is already in the foreground." }
        check(VpnService.prepare(this) == null) { "Native VPN consent is missing or was revoked." }
        val notification = buildForegroundNotification()
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SYSTEM_EXEMPTED,
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
        foregroundStarted = true
        NativeDiagnosticsLogStore.info("Android VPN foreground-service state entered successfully.")
        startUnderlyingNetworkTracking()
    }

    /**
     * Builds (but does not establish) a fully explicit TUN request. The active
     * libXray transaction invokes establish() only after consent, foreground
     * eligibility, session ownership, socket protection and physical DNS are ready.
     */
    internal fun createTunBuilder(
        configuration: NativeTunInterfaceConfiguration,
    ): VpnService.Builder = configuration.applyTo(Builder())

    /**
     * Builds TUN policy from the exact prepared session snapshot. The same MTU
     * is emitted into the native Xray TUN inbound, and split-tunnel exclusions come
     * from the same DataStore snapshot that was returned with the prepared config.
     */
    internal fun createTunConfiguration(
        sessionName: String,
        sessionConfig: NativeXraySessionConfig,
        disallowedApplications: List<String>,
    ): NativeTunInterfaceConfiguration = NativeTunInterfaceConfiguration.forXrayFullTunnel(
        sessionName = sessionName,
        mtu = sessionConfig.mtu,
        disallowedApplications = disallowedApplications,
    )

    internal fun createTunBuilder(
        sessionName: String,
        sessionConfig: NativeXraySessionConfig,
        disallowedApplications: List<String>,
    ): VpnService.Builder = createTunBuilder(
        createTunConfiguration(sessionName, sessionConfig, disallowedApplications),
    )

    /**
     * Installs the sole resource group before any runtime resource is created.
     * Must be called after VPN consent and foreground eligibility are established.
     */
    @Synchronized
    internal fun beginSessionResourceGroup(): Boolean {
        NativeDiagnosticsLogStore.info("Creating Native VPN session resource owner.")
        check(foregroundStarted) { "Native VPN service must enter foreground before session initialization." }
        check(VpnService.prepare(this) == null) { "Native VPN consent is missing or was revoked." }
        check(sessionResourceGroup == null) { "Native VPN session resources were already initialized." }
        val group = NativeVpnSessionResourceGroup()
        if (!resourceOwner.install(group)) return false
        sessionResourceGroup = group
        runtimeActiveForGeoData.set(true)
        NativeDiagnosticsLogStore.info("Native VPN session resource owner installed.")
        return true
    }

    /** Add a broker, process supervisor or other resource to the active session owner. */
    @Synchronized
    internal fun addSessionResource(resource: java.io.Closeable): Boolean {
        val group = sessionResourceGroup
        if (group == null) {
            val closed = runCatching { resource.close() }.isSuccess
            check(closed) { "Native VPN resource could not be closed because no session owner exists." }
            return false
        }
        return group.add(resource)
    }

    /**
     * Creates and registers the protected broker/resolver pair before TUN creation.
     * The caller must already have a session group and must invoke this off the main
     * thread after consent/foreground setup. Xray must later complete the positive H
     * protection handshake before the runtime is considered ready.
     */
    @Synchronized
    internal fun createAndOwnProtectedRuntimeResources(): NativeProtectedRuntimeResources {
        check(foregroundStarted) { "Native VPN service must be foreground before broker startup." }
        check(VpnService.prepare(this) == null) { "Native VPN consent is missing or was revoked." }
        check(sessionResourceGroup != null) {
            "Native VPN session resource group must be installed before the protection broker."
        }
        check(protectedRuntimeResources == null) {
            "Native protection broker was already initialized for this service session."
        }
        val connectivity = checkNotNull(getSystemService(ConnectivityManager::class.java)) {
            "Android connectivity service is unavailable."
        }
        val resources = NativeProtectedRuntimeResources.create(this, connectivity) { defaultNetwork }
        val group = checkNotNull(sessionResourceGroup)
        check(group.add(resources)) {
            "Native VPN session is stopping; the protection broker was closed."
        }
        protectedRuntimeResources = resources
        return resources
    }

    /**
     * Establishes one validated TUN from the same prepared profile/MTU/app-exclusion
     * snapshot used to assemble Xray and tun2socks configs, then immediately registers
     * the descriptor with this service's sole session resource owner.
     */
    internal fun establishAndOwnTun(
        sessionName: String,
        sessionConfig: NativeXraySessionConfig,
        disallowedApplications: List<String>,
    ): NativeTunInterfaceResource {
        check(foregroundStarted) { "Native VPN service must be foreground before TUN establishment." }
        val configuration = createTunConfiguration(
            sessionName = sessionName,
            sessionConfig = sessionConfig,
            disallowedApplications = disallowedApplications,
        )
        val group = checkNotNull(sessionResourceGroup) {
            "Native VPN session resource group must be installed before TUN establishment."
        }
        check(VpnService.prepare(this) == null) {
            "Native VPN consent is missing or was revoked."
        }
        val protection = checkNotNull(protectedRuntimeResources) {
            "Protected Xray broker must be installed before TUN establishment."
        }
        check(group.owns(protection) && protection.awaitProtectionHandshake()) {
            "Xray must positively complete the protected-socket handshake before TUN establishment."
        }
        val descriptor = createTunBuilder(configuration).establish()
            ?: error("Android did not establish the Native TUN interface.")
        val resource = NativeTunInterfaceResource(descriptor)
        check(group.add(resource)) {
            "Native VPN session is stopping; the new TUN descriptor was closed."
        }
        return resource
    }

    /**
     * Establishes the Android-owned TUN for the in-process libXray runtime.
     * Unlike the legacy child-process path, socket protection is registered
     * directly with VpnService before this method is called; no broker handshake
     * or tun2socks FD transfer is involved.
     */
    internal fun establishAndOwnTunForLibXray(
        sessionName: String,
        sessionConfig: NativeXraySessionConfig,
        disallowedApplications: List<String>,
    ): NativeTunInterfaceResource {
        check(foregroundStarted) { "Native VPN service must be foreground before TUN establishment." }
        check(VpnService.prepare(this) == null) { "Native VPN consent is missing or was revoked." }
        val group = checkNotNull(sessionResourceGroup) {
            "Native VPN session owner must be installed before TUN establishment."
        }
        check(group.isAccepting) { "Native VPN session is stopping." }
        val descriptor = createTunBuilder(
            sessionName = sessionName,
            sessionConfig = sessionConfig,
            disallowedApplications = disallowedApplications,
        ).establish() ?: error("Android did not establish the Native TUN interface.")
        val resource = NativeTunInterfaceResource(descriptor)
        check(group.add(resource)) {
            "Native VPN session stopped before the TUN descriptor could be owned."
        }
        return resource
    }

    /**
     * Wait for Android's actual active default network to become a validated,
     * internet-capable physical underlay after a network handover. Do not select
     * arbitrary networks from allNetworks: a secondary network is not necessarily
     * the default route used by Android.
     */
    private suspend fun awaitValidatedPhysicalUnderlay(
        connectivity: ConnectivityManager,
    ): Network {
        val startedAt = SystemClock.elapsedRealtime()
        var lastState = "unavailable"
        var lastTransport = "unknown"
        while (SystemClock.elapsedRealtime() - startedAt < PHYSICAL_UNDERLAY_WAIT_MILLIS) {
            val candidate = connectivity.activeNetwork
            val capabilities = candidate?.let(connectivity::getNetworkCapabilities)
            val hasInternet = capabilities?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
            val isValidated = capabilities?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) == true
            val isVpn = capabilities?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true
            lastState = when {
                candidate == null -> "no_active_network"
                capabilities == null -> "capabilities_unavailable"
                isVpn -> "active_network_is_vpn"
                !hasInternet -> "internet_capability_missing"
                !isValidated -> "network_not_validated"
                else -> "eligible"
            }
            lastTransport = when {
                capabilities?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true -> "wifi"
                capabilities?.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) == true -> "cellular"
                capabilities?.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) == true -> "ethernet"
                isVpn -> "vpn"
                else -> "other"
            }
            if (candidate != null && NativeVpnUnderlyingNetworkPolicy.isEligiblePhysicalNetwork(
                    hasInternet = hasInternet,
                    isValidated = isValidated,
                    isVpnTransport = isVpn,
                )
            ) {
                NativeDiagnosticsLogStore.info(
                    "Validated physical underlay became available (transport=$lastTransport, waitMs=${SystemClock.elapsedRealtime() - startedAt}).",
                )
                return candidate
            }
            delay(PHYSICAL_UNDERLAY_POLL_INTERVAL_MILLIS)
        }
        val waitedMs = SystemClock.elapsedRealtime() - startedAt
        NativeDiagnosticsLogStore.warn(
            "No validated physical underlay became available before startup deadline (waitMs=$waitedMs, lastState=$lastState, lastTransport=$lastTransport).",
        )
        error("A validated non-VPN physical Network was not available within the startup wait window.")
    }

    /**
     * Starts the latest upstream libXray runtime directly on Android's TUN FD.
     * The physical-network DNS bridge and socket-protection controller are
     * session-owned and established before Android begins routing traffic into TUN.
     */
    internal suspend fun startLibXrayRuntimeTransport(
        sessionName: String,
        prepared: NativeVpnSessionPreparationUseCase.Outcome.ReadyForRuntime,
        libXray: NativeLibXrayApi,
    ) {
        var startupStage = NativeVpnStartupFailure.Stage.FOREGROUND
        var stageStartedNanos = System.nanoTime()
        fun enterStage(stage: NativeVpnStartupFailure.Stage) {
            val elapsedMs = (System.nanoTime() - stageStartedNanos) / 1_000_000L
            NativeDiagnosticsLogStore.info("Startup stage completed (stage=${startupStage.name}, durationMs=$elapsedMs).")
            startupStage = stage
            stageStartedNanos = System.nanoTime()
            NativeDiagnosticsLogStore.info("Startup stage started (stage=${stage.name}).")
        }
        activeProfileNotificationName = prepared.profileName?.takeIf { it.isNotBlank() }?.take(100)
        NativeDiagnosticsLogStore.info(
            "VPN transport startup requested (xrayExpected=${NativeLibXrayApi.EXPECTED_XRAY_VERSION}, mtu=${prepared.sessionConfig.mtu}, excludedApps=${prepared.disallowedApplications.size}).",
        )
        enterStage(startupStage)
        try {
            check(foregroundStarted) { "Native VPN service must enter foreground before transport startup." }
            enterStage(NativeVpnStartupFailure.Stage.RUNTIME_COMMIT)
            check(beginSessionResourceGroup()) {
                "Native VPN session resource ownership could not be initialized."
            }
            val group = checkNotNull(sessionResourceGroup)
            enterStage(NativeVpnStartupFailure.Stage.PHYSICAL_NETWORK)
            val connectivity = checkNotNull(getSystemService(ConnectivityManager::class.java)) {
                "Android connectivity service is unavailable."
            }
            // A Wi-Fi/cellular handover can briefly expose a null or unvalidated
            // active network. Wait briefly, but only ever accept Android's active
            // default network and never a VPN transport or arbitrary secondary link.
            val underlay = awaitValidatedPhysicalUnderlay(connectivity)
            val underlayCapabilities = checkNotNull(connectivity.getNetworkCapabilities(underlay)) {
                "The validated physical default Network capabilities disappeared during startup."
            }
            defaultNetwork = underlay
            setUnderlyingNetworks(arrayOf(underlay))
            val physicalTransports = buildList {
                if (underlayCapabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) add("wifi")
                if (underlayCapabilities.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)) add("cellular")
                if (underlayCapabilities.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)) add("ethernet")
                if (underlayCapabilities.hasTransport(NetworkCapabilities.TRANSPORT_BLUETOOTH)) add("bluetooth")
            }.ifEmpty { listOf("other") }.joinToString(",")
            NativeDiagnosticsLogStore.info(
                "Validated physical network selected (transports=$physicalTransports, internet=true, validated=true, vpnTransport=false).",
            )

            enterStage(NativeVpnStartupFailure.Stage.DNS_PROXY)
            val resolver = AndroidPhysicalNetworkDnsResolver(
                connectivity = connectivity,
                resolveNetwork = { defaultNetwork },
            )
            val dnsProxy = try {
                NativeLibXrayDnsProxy(resolver)
            } catch (failure: Throwable) {
                resolver.close()
                throw failure
            }
            check(group.add(dnsProxy)) { "Native VPN session stopped during DNS proxy setup." }
            NativeDiagnosticsLogStore.info("Physical-network DNS proxy created and session-owned.")

            enterStage(NativeVpnStartupFailure.Stage.SOCKET_PROTECTION)
            val protection = NativeLibXraySocketProtectionResource(
                api = libXray,
                service = this,
                dnsEndpoint = dnsProxy.endpoint,
            )
            check(group.add(protection)) {
                "Native VPN session stopped during libXray socket protection setup."
            }
            NativeDiagnosticsLogStore.info("libXray socket-protection resource registered.")
            enterStage(NativeVpnStartupFailure.Stage.RUNTIME_VERSION)
            val actualXrayVersion = libXray.xrayVersion()
            NativeDiagnosticsLogStore.info("Packaged Xray runtime version reported (version=$actualXrayVersion).")
            check(actualXrayVersion == NativeLibXrayApi.EXPECTED_XRAY_VERSION) {
                "The packaged libXray runtime is not the expected Xray 26.12.22 build."
            }

            enterStage(NativeVpnStartupFailure.Stage.ASSETS)
            val assetDirectory = NativeXrayAssetInstaller(
                context = this,
                privateDirectory = filesDir,
            ).ensureInstalled().absolutePath
            NativeDiagnosticsLogStore.info("Xray runtime assets installed and available.")
            enterStage(NativeVpnStartupFailure.Stage.TUN)
            val tun = establishAndOwnTunForLibXray(
                sessionName = sessionName,
                sessionConfig = prepared.sessionConfig,
                disallowedApplications = prepared.disallowedApplications,
            )
            NativeDiagnosticsLogStore.info("Android TUN interface established (mtu=${prepared.sessionConfig.mtu}, excludedApps=${prepared.disallowedApplications.size}).")
            enterStage(NativeVpnStartupFailure.Stage.LIBXRAY_START)
            val runtime = NativeLibXrayRuntimeResource(
                api = libXray,
                tun = tun,
                sessionConfig = prepared.sessionConfig,
                assetDirectory = assetDirectory,
            )
            check(group.add(runtime)) {
                "Native VPN session stopped before the libXray runtime could be owned."
            }
            runtime.start()
            NativeDiagnosticsLogStore.info("libXray runXray returned; running=${libXray.isRunning()}, runtimeAlive=${runtime.isAlive}.")

            enterStage(NativeVpnStartupFailure.Stage.RUNTIME_COMMIT)
            val committed = synchronized(this) {
                val tunReady = group.owns(tun) &&
                    runCatching { tun.fileDescriptor.valid() }.getOrDefault(false)
                val runtimeReady = group.owns(runtime) && runtime.isAlive
                val valid = foregroundStarted &&
                    VpnService.prepare(this) == null &&
                    sessionResourceGroup === group &&
                    group.isAccepting &&
                    tunReady &&
                    runtimeReady
                runtimeTransportCommitted = valid
                if (valid) {
                    runtimeTunResource = tun
                    runtimeLibXray = runtime
                }
                valid
            }
            check(committed) {
                "libXray did not complete a session-owned TUN startup."
            }
            NativeDiagnosticsLogStore.info("libXray TUN session ownership committed (tunOwned=true, runtimeOwned=true, foreground=true).")
        } catch (failure: Throwable) {
            val elapsedMs = (System.nanoTime() - stageStartedNanos) / 1_000_000L
            NativeDiagnosticsLogStore.warnFailure(
                "Transport startup failed (stage=${startupStage.name}, stageDurationMs=$elapsedMs)",
                failure,
            )
            val cleanup = runCatching { closeProtectedResources() }
            if (cleanup.isSuccess) {
                NativeDiagnosticsLogStore.info("Startup rollback completed after failure (stage=${startupStage.name}).")
            } else {
                NativeDiagnosticsLogStore.warnFailure("Startup rollback failed", cleanup.exceptionOrNull()!!)
                cleanup.exceptionOrNull()?.let(failure::addSuppressed)
            }
            throw NativeVpnStartupFailure.from(startupStage, failure)
        }
    }

    /**
     * Runs the Native transport startup transaction on a background thread.
     *
     * The prepared profile has already passed Xray config-test validation. This
     * method installs one resource owner, configures physical DNS and socket
     * protection, establishes Android's TUN, and starts in-process libXray on
     * that TUN FD. Any failure rolls the service-owned resources back.
     *
     * IMPORTANT: runtime startup and TUN ownership alone are not a connected state.
     * The authenticated end-to-end packet-path probe must succeed before the UI
     * may report Connected.
     */
    @Deprecated("Legacy child-process path; active VPN sessions use libXray direct TUN.")
    internal fun startRuntimeTransport(
        sessionName: String,
        prepared: NativeVpnSessionPreparationUseCase.Outcome.ReadyForRuntime,
        xrayLauncher: NativeXrayRuntimeLauncher,
        tun2SocksLauncher: NativeTun2SocksRuntimeLauncher,
    ): TransportStartupResult {
        check(foregroundStarted) { "Native VPN service must enter foreground before transport startup." }
        var ownsSessionGroup = false
        try {
            check(beginSessionResourceGroup()) {
                "Native VPN session resource ownership could not be initialized."
            }
            ownsSessionGroup = true
            createAndOwnProtectedRuntimeResources()
            val xrayConfig = writeAndOwnXrayConfig(prepared.sessionConfig)
            val tun2SocksConfig = writeAndOwnTun2SocksConfig(prepared.sessionConfig)
            val xrayProcess = startAndOwnXray(xrayConfig, xrayLauncher)
            val tun = establishAndOwnTun(
                sessionName = sessionName,
                sessionConfig = prepared.sessionConfig,
                disallowedApplications = prepared.disallowedApplications,
            )
            // Xray must pass its protected-socket handshake before TUN creation.
            // Reorder ownership only after that gate so reverse teardown stops
            // tun2socks, then Xray, then closes TUN, and finally releases the broker.
            val group = checkNotNull(sessionResourceGroup)
            check(group.moveToEnd(xrayProcess)) {
                "Native VPN session stopped before Xray teardown ordering was finalized."
            }
            val forwarder = startAndOwnTun2Socks(
                configResource = tun2SocksConfig,
                tunResource = tun,
                xrayProcess = xrayProcess,
                launcher = tun2SocksLauncher,
            )
            check(completeTransportStartup(group, tun, xrayProcess, forwarder)) {
                "Native VPN session stopped before transport startup could be committed."
            }
            return TransportStartupResult.FdHandoffCompleteAwaitingPacketProbe
        } catch (failure: Throwable) {
            // A duplicate/concurrent start must not tear down the session owned by
            // the first caller. Roll back only after this invocation installed the
            // one-shot resource group successfully.
            if (ownsSessionGroup) {
                runCatching { closeProtectedResources() }.onFailure(failure::addSuppressed)
            }
            throw failure
        }
    }

    /**
     * Linearizes the final startup-success decision with stop/revoke/destroy.
     * Startup work remains off the main thread and does not hold the service
     * monitor; only this short commit gate shares the teardown monitor.
     */
    @Synchronized
    private fun completeTransportStartup(
        group: NativeVpnSessionResourceGroup,
        tun: NativeTunInterfaceResource,
        xrayProcess: NativeRuntimeProcessResource,
        forwarder: NativeTun2SocksForwarderResource,
    ): Boolean {
        val tunDescriptorReady = group.owns(tun) &&
            runCatching { tun.fileDescriptor.valid() }.getOrDefault(false)
        // The H latch is intentionally insufficient by itself: the broker may
        // have closed after acknowledging Xray but before the final startup gate.
        // Re-check that the same service-owned broker is still open and verified.
        val protectionReady = protectedRuntimeResources?.let { protection ->
            group.owns(protection) && protection.awaitProtectionHandshake(timeoutMillis = 1L)
        } ?: false
        val committed = foregroundStarted &&
            VpnService.prepare(this) == null &&
            sessionResourceGroup === group &&
            group.isAccepting &&
            protectionReady &&
            tunDescriptorReady &&
            group.owns(xrayProcess) &&
            xrayProcess.isAlive &&
            group.owns(forwarder) &&
            forwarder.isAlive
        runtimeTransportCommitted = committed
        if (committed) {
            runtimeXrayProcess = xrayProcess
            runtimeTunResource = tun
            runtimeForwarder = forwarder
        }
        return committed
    }

    /** Verify child processes, TUN ownership and an authenticated packet path. */
    internal suspend fun verifyRuntimeHealth(
        packetPathProbe: NativeAuthenticatedPacketPathProbe,
    ): Boolean {
        val resourcesReady = synchronized(this) {
            val group = sessionResourceGroup
            val runtime = runtimeLibXray
            val tun = runtimeTunResource
            val consentValid = VpnService.prepare(this) == null
            val groupAccepting = group?.isAccepting == true
            val runtimeOwned = runtime != null && group?.owns(runtime) == true
            val runtimeAlive = runtime?.isAlive == true
            val tunOwned = tun != null && group?.owns(tun) == true
            val tunFdValid = tun?.let { runCatching { it.fileDescriptor.valid() }.getOrDefault(false) } == true
            val ready = runtimeTransportCommitted && foregroundStarted && consentValid &&
                groupAccepting && runtimeOwned && runtimeAlive && tunOwned && tunFdValid
            NativeDiagnosticsLogStore.info(
                "Runtime health snapshot (committed=$runtimeTransportCommitted, foreground=$foregroundStarted, consentValid=$consentValid, ownerAccepting=$groupAccepting, runtimeOwned=$runtimeOwned, runtimeAlive=$runtimeAlive, tunOwned=$tunOwned, tunFdValid=$tunFdValid).",
            )
            ready
        }
        if (!resourcesReady) {
            NativeDiagnosticsLogStore.warn("Runtime health check failed before packet-path verification.")
            return false
        }
        val readiness = packetPathProbe.verifyEngineReadiness()
        NativeDiagnosticsLogStore.info("Engine readiness probe result=$readiness.")
        if (readiness != NativeVpnEngine.StartResult.AuthenticatedPacketPathReady) return false
        return isRuntimeTransportCommitted()
    }

    /** Re-checks service ownership after the HTTPS probe, which may take several seconds. */
    @Synchronized
    private fun isRuntimeTransportCommitted(): Boolean =
        runtimeTransportCommitted &&
            foregroundStarted &&
            VpnService.prepare(this) == null &&
            sessionResourceGroup?.isAccepting == true

    internal enum class TransportStartupResult {
        /** Never map this state to Connected; only the packet-path probe can do that. */
        FdHandoffCompleteAwaitingPacketProbe,
    }

    /**
     * Complete one service-owned startup transaction and prove real traffic before
     * returning a readiness result. Foreground entry must already have happened on
     * the main thread; all process, TUN and HTTPS work is kept off the main thread.
     *
     * Any failed probe or cancellation rolls back the entire service-owned resource
     * group. This is the only safe composition point for transport + packet proof;
     * callers must still serialize it through NativeVpnSessionCoordinator.
     */
    internal suspend fun startRuntimeSession(
        sessionName: String,
        prepared: NativeVpnSessionPreparationUseCase.Outcome.ReadyForRuntime,
        libXray: NativeLibXrayApi,
        packetPathProbe: NativeAuthenticatedPacketPathProbe,
    ): NativeVpnEngine.StartResult {
        try {
            withContext(Dispatchers.IO) {
                startLibXrayRuntimeTransport(
                    sessionName = sessionName,
                    prepared = prepared,
                    libXray = libXray,
                )
            }
            NativeDiagnosticsLogStore.info("Authenticated packet-path probe started.")
            val probeStartedNanos = System.nanoTime()
            val probeResult = packetPathProbe.verify()
            NativeDiagnosticsLogStore.info(
                "Authenticated packet-path probe completed (outcome=${probeResult.safeDiagnosticName()}, durationMs=${(System.nanoTime() - probeStartedNanos) / 1_000_000L}).",
            )
            if (probeResult != NativeAuthenticatedPacketPathProbe.Result.AuthenticatedPacketPathReady) {
                val reason = when (probeResult) {
                    NativeAuthenticatedPacketPathProbe.Result.TimedOut -> NativeVpnStartupFailure.Reason.TIMEOUT
                    is NativeAuthenticatedPacketPathProbe.Result.UnverifiedHttpResponse -> NativeVpnStartupFailure.Reason.REJECTED_RESPONSE
                    NativeAuthenticatedPacketPathProbe.Result.Unavailable -> NativeVpnStartupFailure.Reason.UNAVAILABLE
                    NativeAuthenticatedPacketPathProbe.Result.AuthenticatedPacketPathReady -> error("Unreachable probe state.")
                }
                throw NativeVpnStartupFailure(
                    NativeVpnStartupFailure.Stage.PACKET_PATH_PROBE,
                    reason,
                )
            }
            if (!isRuntimeTransportCommitted()) {
                withContext(NonCancellable + Dispatchers.IO) {
                    check(closeProtectedResources()) {
                        "Native VPN resources could not be rolled back after packet-path verification failed."
                    }
                }
                throw NativeVpnStartupFailure(
                    NativeVpnStartupFailure.Stage.RUNTIME_COMMIT,
                    NativeVpnStartupFailure.Reason.UNAVAILABLE,
                )
            }
            NativeDiagnosticsLogStore.info("VPN session reached authenticated packet-path readiness.")
            startConnectedNotificationUpdates()
            return NativeVpnEngine.StartResult.AuthenticatedPacketPathReady
        } catch (failure: Throwable) {
            NativeDiagnosticsLogStore.warnFailure("VPN session startup or packet-path verification", failure)
            withContext(NonCancellable + Dispatchers.IO) {
                val cleanup = runCatching { closeProtectedResources() }
                if (cleanup.isSuccess) {
                    NativeDiagnosticsLogStore.info("VPN session rollback completed.")
                } else {
                    NativeDiagnosticsLogStore.warnFailure("VPN session rollback failed", cleanup.exceptionOrNull()!!)
                    cleanup.exceptionOrNull()?.let(failure::addSuppressed)
                }
            }
            throw failure
        }
    }

    /**
     * Reports a lost packet path without releasing the Android TUN. Keeping the
     * established VPN interface in place prevents a recovery attempt from briefly
     * removing VPN routes on devices that have not enabled system lockdown.
     */
    @Synchronized
    internal fun markRuntimeDegraded() {
        if (!foregroundStarted || !runtimeTransportCommitted) return
        notificationJob?.cancel()
        notificationJob = null
        runtimeTransportCommitted = false
        getSystemService(NotificationManager::class.java)?.notify(
            NOTIFICATION_ID,
            buildForegroundNotification(
                contentText = "Connection interrupted — reconnect required",
                expandedText = "The VPN tunnel is being retained to prevent traffic from falling back outside the VPN. Reconnect to restore service.",
            ),
        )
        NativeDiagnosticsLogStore.warn("VPN session marked degraded; TUN and session resources remain owned until explicit stop/reconnect.")
    }

    /** Idempotent adapter stop entry point; never leaves the foreground service running. */
    internal fun stopRuntimeSession() {
        NativeDiagnosticsLogStore.info("VPN session stop requested.")
        val stopped = closeProtectedResources(allowNextSession = true)
        NativeDiagnosticsLogStore.info("VPN session stop completed (cleanupSucceeded=$stopped).")
        check(stopped) {
            "Native VPN service resources could not be cleaned up."
        }
    }

    /**
     * Transfers the service-owned TUN FD to an already-started, session-owned
     * tun2socks child. The descriptor lock prevents revoke/teardown from closing
     * the PFD during SCM_RIGHTS send. A successful send is not a readiness signal;
     * the caller must still run the authenticated packet-path probe.
     */
    internal fun handoffTunToTun2Socks(
        tunResource: NativeTunInterfaceResource,
        socketPath: java.io.File,
        forwarder: NativeTun2SocksForwarderResource,
    ): Boolean {
        check(foregroundStarted) { "Native VPN service must remain foreground during TUN handoff." }
        check(VpnService.prepare(this) == null) { "Native VPN consent is missing or was revoked." }
        val group = checkNotNull(sessionResourceGroup) {
            "Native VPN session owner is unavailable during TUN handoff."
        }
        check(group.owns(tunResource) && group.owns(forwarder)) {
            "TUN and tun2socks must both be owned by the active Native VPN session."
        }
        val handoff = NativeTun2SocksFdHandoff(noBackupFilesDir, socketPath)
        return tunResource.withFileDescriptor { descriptor ->
            handoff.send(
                descriptor = descriptor,
                ownsSession = {
                    foregroundStarted && sessionResourceGroup === group && group.isAccepting &&
                        group.owns(tunResource) && group.owns(forwarder)
                },
                workerAlive = forwarder::isAlive,
            )
        }
    }

    /** Writes the assembled Xray JSON into a private file owned by this session. */
    internal fun writeAndOwnXrayConfig(
        sessionConfig: NativeXraySessionConfig,
    ): NativeRuntimeConfigFileResource {
        check(foregroundStarted && VpnService.prepare(this) == null) {
            "Native VPN consent/foreground state is not valid for config preparation."
        }
        val group = checkNotNull(sessionResourceGroup)
        check(group.isAccepting) { "Native VPN session is stopping." }
        val resource = NativeRuntimeConfigFile(noBackupFilesDir).writeOwned(sessionConfig.json)
        check(group.add(resource)) { "Native VPN session stopped while registering Xray config." }
        return resource
    }

    /** Writes tun2socks YAML separately; its lifetime is tied to the same session. */
    internal fun writeAndOwnTun2SocksConfig(
        sessionConfig: NativeXraySessionConfig,
    ): NativeRuntimeConfigFileResource {
        check(foregroundStarted && VpnService.prepare(this) == null) {
            "Native VPN consent/foreground state is not valid for forwarder config preparation."
        }
        val group = checkNotNull(sessionResourceGroup)
        check(group.isAccepting) { "Native VPN session is stopping." }
        val resource = NativeRuntimeConfigFile(
            privateDir = noBackupFilesDir,
            fileName = NativeRuntimeConfigFile.TUN2SOCKS_CONFIG_FILE_NAME,
        ).writeOwned(sessionConfig.tun2SocksYaml())
        check(group.add(resource)) { "Native VPN session stopped while registering tun2socks config." }
        return resource
    }

    /** Starts Xray and waits for its protected H handshake before returning. */
    internal fun startAndOwnXray(
        configResource: NativeRuntimeConfigFileResource,
        launcher: NativeXrayRuntimeLauncher,
    ): NativeRuntimeProcessResource {
        check(foregroundStarted && VpnService.prepare(this) == null) {
            "Native VPN consent/foreground state is not valid for Xray startup."
        }
        val group = checkNotNull(sessionResourceGroup)
        val protection = checkNotNull(protectedRuntimeResources) {
            "Protected broker must be running before Xray startup."
        }
        check(group.owns(configResource) && group.owns(protection)) {
            "Xray config and protected broker must belong to this service session."
        }
        return launcher.startOwned(configResource, protection, group)
    }

    /**
     * Starts the forwarder only after Xray is alive, registers it, then transfers
     * the service-owned TUN FD using the pinned SCM_RIGHTS socket contract.
     */
    internal fun startAndOwnTun2Socks(
        configResource: NativeRuntimeConfigFileResource,
        tunResource: NativeTunInterfaceResource,
        xrayProcess: NativeRuntimeProcessResource,
        launcher: NativeTun2SocksRuntimeLauncher,
    ): NativeTun2SocksForwarderResource {
        check(foregroundStarted && VpnService.prepare(this) == null) {
            "Native VPN consent/foreground state is not valid for tun2socks startup."
        }
        val group = checkNotNull(sessionResourceGroup)
        check(group.owns(tunResource) && group.owns(xrayProcess) && xrayProcess.isAlive) {
            "TUN and Xray must be owned and alive before tun2socks startup."
        }
        val forwarder = launcher.startOwned(configResource, xrayProcess, group)
        try {
            check(handoffTunToTun2Socks(tunResource, forwarder.socketPath, forwarder)) {
                "tun2socks did not accept the TUN descriptor transfer."
            }
            return forwarder
        } catch (failure: Throwable) {
            runCatching { forwarder.close() }.onFailure(failure::addSuppressed)
            throw failure
        }
    }

    /**
     * Keep Android's VPN routing metadata aligned with the current validated
     * physical default network. This does not migrate existing Xray sockets;
     * runtime recovery remains a separate, packet-probe-gated operation.
     */
    @Synchronized
    private fun startUnderlyingNetworkTracking() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M || defaultNetworkCallback != null) return
        val connectivity = checkNotNull(getSystemService(ConnectivityManager::class.java)) {
            "Android connectivity service is unavailable."
        }
        // API 24+ exposes a callback for the app's default network. API 23 only
        // exposes all-network callbacks, so resolve the actual default through
        // activeNetwork instead of treating an arbitrary matching network as default.
        val hasDefaultCallback = Build.VERSION.SDK_INT >= Build.VERSION_CODES.N

        fun describePhysicalNetwork(network: Network?): String {
            if (network == null) return "none"
            val capabilities = connectivity.getNetworkCapabilities(network) ?: return "unavailable"
            val transport = when {
                capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "wifi"
                capabilities.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "cellular"
                capabilities.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "ethernet"
                capabilities.hasTransport(NetworkCapabilities.TRANSPORT_BLUETOOTH) -> "bluetooth"
                capabilities.hasTransport(NetworkCapabilities.TRANSPORT_VPN) -> "vpn"
                else -> "other"
            }
            val internet = capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            val validated = capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
            val vpn = capabilities.hasTransport(NetworkCapabilities.TRANSPORT_VPN)
            return "$transport(internet=$internet,validated=$validated,vpn=$vpn)"
        }

        fun updateUnderlyingNetwork(candidate: Network?, reason: String) {
            val previous = defaultNetwork
            try {
                setUnderlyingNetworks(candidate?.let { arrayOf(it) } ?: emptyArray())
            } catch (failure: Throwable) {
                // Do not keep a possibly lost Network for physical DNS after Android
                // rejected the matching VPN-underlay update. The next callback may
                // install a newly validated default; until then DNS fails closed.
                defaultNetwork = null
                NativeDiagnosticsLogStore.warnFailure(
                    "Updating VPN underlying network metadata (reason=$reason)",
                    failure,
                )
                return
            }
            defaultNetwork = candidate
            if (previous != candidate) {
                NativeDiagnosticsLogStore.info(
                    "VPN underlay changed (reason=$reason, previous=${describePhysicalNetwork(previous)}, current=${describePhysicalNetwork(candidate)}).",
                )
            }
        }

        fun isEligiblePhysical(network: Network): Boolean {
            val capabilities = connectivity.getNetworkCapabilities(network) ?: return false
            return NativeVpnUnderlyingNetworkPolicy.isEligiblePhysicalNetwork(
                hasInternet = capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET),
                isValidated = capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED),
                isVpnTransport = capabilities.hasTransport(NetworkCapabilities.TRANSPORT_VPN),
            )
        }

        fun refreshUnderlyingNetwork(
            callbackNetwork: Network? = null,
            callbackCapabilities: NetworkCapabilities? = null,
        ) {
            val callbackIsVpn = callbackCapabilities?.hasTransport(NetworkCapabilities.TRANSPORT_VPN)
                ?: callbackNetwork?.let(connectivity::getNetworkCapabilities)
                    ?.hasTransport(NetworkCapabilities.TRANSPORT_VPN)
                ?: false
            if (callbackNetwork != null && callbackIsVpn) {
                // The app's default route can become the VPN itself after establish().
                // Keep the last validated physical underlay instead of replacing it
                // with the VPN Network (which would recurse physical DNS).
                val retained = defaultNetwork?.takeIf(::isEligiblePhysical)
                updateUnderlyingNetwork(retained, "vpn_default_callback")
                return
            }

            val active = connectivity.activeNetwork
            val activeIsVpn = active?.let(connectivity::getNetworkCapabilities)
                ?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true
            val eligiblePhysicalNetworks = connectivity.allNetworks.filter(::isEligiblePhysical)
            val candidate = if (hasDefaultCallback) {
                NativeVpnUnderlyingNetworkPolicy.selectForDefaultNetworkCallback(
                    callbackNetwork = callbackNetwork?.takeIf(::isEligiblePhysical),
                    activeNetwork = active?.takeIf(::isEligiblePhysical),
                    previousUnderlay = defaultNetwork,
                    eligiblePhysicalNetworks = eligiblePhysicalNetworks,
                )
            } else {
                NativeVpnUnderlyingNetworkPolicy.selectForAllNetworkCallback(
                    activeNetwork = active,
                    activeNetworkIsVpn = activeIsVpn,
                    previousUnderlay = defaultNetwork,
                    eligiblePhysicalNetworks = eligiblePhysicalNetworks,
                )
            }
            updateUnderlyingNetwork(candidate, "network_callback")
        }

        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                synchronized(this@NativeXrayVpnService) {
                    // The replacement may be available before Android validates it.
                    // Keep the VPN underlay empty until capabilities are confirmed.
                    refreshUnderlyingNetwork(network)
                }
            }

            override fun onCapabilitiesChanged(network: Network, capabilities: NetworkCapabilities) {
                synchronized(this@NativeXrayVpnService) {
                    refreshUnderlyingNetwork(network, capabilities)
                }
            }

            override fun onLost(network: Network) {
                synchronized(this@NativeXrayVpnService) {
                    if (defaultNetwork == network) {
                        NativeDiagnosticsLogStore.warn("Active physical VPN underlay was lost; resolving the new Android default network.")
                        refreshUnderlyingNetwork()
                    }
                }
            }

            override fun onUnavailable() {
                synchronized(this@NativeXrayVpnService) {
                    NativeDiagnosticsLogStore.warn("Android reported that no requested physical network is available.")
                    refreshUnderlyingNetwork()
                }
            }
        }
        defaultNetworkCallback = callback
        try {
            if (hasDefaultCallback) {
                connectivity.registerDefaultNetworkCallback(callback)
            } else {
                connectivity.registerNetworkCallback(
                    NetworkRequest.Builder()
                        .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                        .build(),
                    callback,
                )
                // Resolve the default immediately; the first all-network callback
                // may arrive for a non-default network on API 23.
                refreshUnderlyingNetwork()
            }
            NativeDiagnosticsLogStore.info(
                "Android physical network tracking registered (defaultCallback=$hasDefaultCallback, api=${Build.VERSION.SDK_INT}).",
            )
        } catch (failure: Throwable) {
            defaultNetworkCallback = null
            defaultNetwork = null
            NativeDiagnosticsLogStore.warnFailure("Registering Android physical network tracking", failure)
            throw failure
        }
    }

    @Synchronized
    private fun stopUnderlyingNetworkTracking(): Boolean {
        val callback = defaultNetworkCallback
        val callbackReleased = if (callback == null) {
            true
        } else {
            val connectivity = getSystemService(ConnectivityManager::class.java)
            val released = connectivity != null &&
                runCatching { connectivity.unregisterNetworkCallback(callback) }.isSuccess
            // Keep the callback reference when Android rejects unregistration so a
            // later teardown attempt can retry instead of losing the only owner.
            if (released) defaultNetworkCallback = null
            released
        }
        val networksCleared = runCatching { setUnderlyingNetworks(emptyArray()) }.isSuccess
        if (callbackReleased && networksCleared) {
            defaultNetwork = null
            NativeDiagnosticsLogStore.info("Android physical network tracking stopped and VPN underlay metadata cleared.")
        } else {
            NativeDiagnosticsLogStore.warn(
                "Android physical network tracking cleanup incomplete (callbackReleased=$callbackReleased, networksCleared=$networksCleared).",
            )
        }
        return callbackReleased && networksCleared
    }

    override fun onRevoke() {
        NativeDiagnosticsLogStore.warn("Android VPN permission revoked by the system or user.")
        serviceTerminated = true
        val cleanupSucceeded = closeProtectedResources()
        NativeDiagnosticsLogStore.info("VPN revoke cleanup completed (success=$cleanupSucceeded).")
        externalStopEvents.tryEmit(cleanupSucceeded)
        stopSelf()
        super.onRevoke()
    }

    override fun onDestroy() {
        NativeDiagnosticsLogStore.info("Native VPN service destruction requested.")
        serviceTerminated = true
        val cleanupSucceeded = closeProtectedResources()
        NativeDiagnosticsLogStore.info("Native VPN service destruction cleanup completed (success=$cleanupSucceeded).")
        notificationScope.cancel()
        super.onDestroy()
    }

    /**
     * Serializes stop/revoke/destroy cleanup with foreground/session initialization.
     * Each resource owner is one-shot per session. Only a successful explicit
     * coordinator stop may install a fresh owner; revoke/destroy remain terminal.
     */
    @Synchronized
    private fun closeProtectedResources(allowNextSession: Boolean = false): Boolean {
        val networkTrackingStopped = stopUnderlyingNetworkTracking()
        val currentOwner = resourceOwner
        val ownerClosed = runCatching { currentOwner.close() }.getOrDefault(false)
        sessionResourceGroup = null
        protectedRuntimeResources = null
        runtimeTransportCommitted = false
        notificationJob?.cancel()
        notificationJob = null
        activeProfileNotificationName = null
        runtimeXrayProcess = null
        runtimeTunResource = null
        runtimeForwarder = null
        runtimeLibXray = null

        val foregroundStopped = if (foregroundStarted) {
            runCatching { stopForeground(true) }.isSuccess.also { stopped ->
                // Retain the foreground ownership flag if Android rejects stop so
                // the next bounded teardown attempt can retry it.
                if (stopped) foregroundStarted = false
            }
        } else {
            true
        }

        resourceCleanupSucceeded =
            ownerClosed && foregroundStopped && networkTrackingStopped
        if (resourceCleanupSucceeded) runtimeActiveForGeoData.set(false)
        // The resource owner is terminal after close. A clean coordinator stop may
        // install a fresh owner for the next explicitly requested session while the
        // same bound service remains alive. Revoke/destroy paths never opt into reuse.
        if (allowNextSession && !serviceTerminated && resourceCleanupSucceeded) {
            resourceOwner = NativeServiceResourceOwner()
        }
        return resourceCleanupSucceeded
    }

    /** False when service-owned cleanup failed or a rejected late resource is still closing. */
    internal fun resourceCleanupSucceededForTest(): Boolean =
        resourceCleanupSucceeded && resourceOwner.cleanupSucceededForTest()

    /**
     * Local binding lets the UI own this exact service instance while coordinating
     * VPN consent and NativeVpnSessionCoordinator. Android's system VPN binding is
     * still delegated to VpnService unchanged.
     */
    inner class LocalBinder : Binder() {
        fun getService(): NativeXrayVpnService = this@NativeXrayVpnService
    }

    override fun onBind(intent: Intent?): IBinder? =
        if (intent?.action == VpnService.SERVICE_INTERFACE) super.onBind(intent) else localBinder

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = getSystemService(NotificationManager::class.java)
            // Importance cannot be raised on an existing channel, and many devices hide
            // low-importance (silent) icons from the status bar, so the channel is replaced.
            runCatching { manager.deleteNotificationChannel(LEGACY_CHANNEL_ID) }
            manager.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_ID,
                    "Connection status",
                    NotificationManager.IMPORTANCE_DEFAULT,
                ).apply {
                    description = "Shown only while the VPN is active."
                    setShowBadge(false)
                    setSound(null, null)
                    enableVibration(false)
                },
            )
        }
    }

    private fun buildForegroundNotification(
        contentText: String = "Connecting…",
        expandedText: String? = null,
    ): Notification {
        val launchIntent = Intent(this, MainActivity::class.java)
        val pendingIntent = PendingIntent.getActivity(
            this,
            0,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val stopIntent = Intent(this, NativeXrayVpnService::class.java).setAction(ACTION_STOP)
        val stopPendingIntent = PendingIntent.getForegroundService(
            this,
            STOP_REQUEST_CODE,
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification_nexo)
            .setContentTitle("Nexo")
            .setContentText(contentText)
            .apply { expandedText?.let { setStyle(NotificationCompat.BigTextStyle().bigText(it)) } }
            .setContentIntent(pendingIntent)
            .addAction(
                android.R.drawable.ic_media_pause,
                "Disconnect",
                stopPendingIntent,
            )
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .setShowWhen(false)
            .build()
    }

    /**
     * Keeps the connected notification current: the profile name and, if enabled, the
     * traffic rate of this app's UID. The in-process Xray sockets belong to that UID, so
     * this approximates the tunnel traffic. Setting changes apply on the next tick.
     */
    @Synchronized
    private fun startConnectedNotificationUpdates() {
        if (!foregroundStarted || !runtimeTransportCommitted) return
        notificationJob?.cancel()
        notificationJob = notificationScope.launch {
            val preferences = AppPreferencesRepository(applicationContext)
            val power = getSystemService(PowerManager::class.java)
            val meter = NativeTrafficRateMeter()
            var shown: Pair<String, String?>? = null
            while (isActive) {
                val showName = runCatching { preferences.notificationProfileDetailsEnabled.first() }.getOrDefault(true)
                val showSpeed = runCatching { preferences.notificationTrafficSpeedEnabled.first() }.getOrDefault(true)
                val name = activeProfileNotificationName?.takeIf { showName } ?: "Connected"
                val speed = if (showSpeed) {
                    meter.sample(
                        receivedBytes = TrafficStats.getUidRxBytes(Process.myUid()),
                        sentBytes = TrafficStats.getUidTxBytes(Process.myUid()),
                        nowMillis = SystemClock.elapsedRealtime(),
                    )
                } else {
                    meter.reset()
                    null
                }
                val content = if (speed == null) name to null else "$name • $speed" to "$name\n$speed"
                if (content != shown && postConnectedNotification(content.first, content.second)) shown = content
                delay(if (showSpeed && power?.isInteractive != false) 1_000L else 3_000L)
            }
        }
    }

    /** Shares the teardown monitor so a late tick can never re-post a removed notification. */
    @Synchronized
    private fun postConnectedNotification(contentText: String, expandedText: String?): Boolean {
        if (!foregroundStarted || !runtimeTransportCommitted) return false
        getSystemService(NotificationManager::class.java)
            ?.notify(NOTIFICATION_ID, buildForegroundNotification(contentText, expandedText))
        return true
    }

    companion object {
        private val runtimeActiveForGeoData = java.util.concurrent.atomic.AtomicBoolean(false)

        /** Authoritative process-local gate: true from session ownership through successful teardown. */
        internal fun isRuntimeActive(): Boolean = runtimeActiveForGeoData.get()

        private val externalStopEvents = kotlinx.coroutines.flow.MutableSharedFlow<Boolean>(extraBufferCapacity = 1)
        /** Emits cleanup success when the tunnel is stopped from outside the app UI. */
        internal val externalStops: kotlinx.coroutines.flow.SharedFlow<Boolean> = externalStopEvents
        const val ACTION_START = "com.nexo.nativeapp.nativeengine.action.START"
        const val ACTION_STOP = "com.nexo.nativeapp.nativeengine.action.STOP"
        private const val CHANNEL_ID = "nexo_connection_status"
        private const val LEGACY_CHANNEL_ID = "nexo_native_vpn"
        private const val STOP_REQUEST_CODE = 2
        private const val PHYSICAL_UNDERLAY_WAIT_MILLIS = 10_000L
        private const val PHYSICAL_UNDERLAY_POLL_INTERVAL_MILLIS = 250L
        private const val NOTIFICATION_ID = 4_201
    }
}

private fun NativeAuthenticatedPacketPathProbe.Result.safeDiagnosticName(): String = when (this) {
    NativeAuthenticatedPacketPathProbe.Result.AuthenticatedPacketPathReady -> "authenticated_ready"
    is NativeAuthenticatedPacketPathProbe.Result.UnverifiedHttpResponse -> "http_rejected_$statusCode"
    NativeAuthenticatedPacketPathProbe.Result.TimedOut -> "timeout"
    NativeAuthenticatedPacketPathProbe.Result.Unavailable -> "unavailable"
}
