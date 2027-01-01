package com.nexo.nativeapp.nativeengine

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.security.MessageDigest

/**
 * Serialized Native engine session owner.
 *
 * The adapter is the one Nexo-owned VPN service/runtime implementation. This
 * coordinator must never create a second VpnService or delegate ownership to an
 * external framework.
 *
 * Connected is accepted only after the Native service completes its authenticated
 * HTTPS packet-path probe. Process launch, protection handshake and TUN-FD handoff
 * are intermediate states and never satisfy that readiness gate.
 */
class NativeVpnSessionCoordinator(
    private val engine: NativeVpnEngine,
    private val startTimeoutMillis: Long = DEFAULT_START_TIMEOUT_MILLIS,
    private val stopTimeoutMillis: Long = DEFAULT_STOP_TIMEOUT_MILLIS,
    private val healthCheckIntervalMillis: Long = DEFAULT_HEALTH_CHECK_INTERVAL_MILLIS,
) {
    private val transitionLock = Mutex()
    private val healthScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var healthMonitorJob: Job? = null
    private var activeStartRequest: StartRequest? = null
    private val mutableState = MutableStateFlow<SessionState>(SessionState.Disconnected)
    private var activeConfigFingerprint: ByteArray? = null
    val state: StateFlow<SessionState> = mutableState.asStateFlow()

    init {
        require(startTimeoutMillis in 1..MAX_OPERATION_TIMEOUT_MILLIS)
        require(stopTimeoutMillis in 1..MAX_OPERATION_TIMEOUT_MILLIS)
        require(healthCheckIntervalMillis in 1..MAX_HEALTH_CHECK_INTERVAL_MILLIS)
    }

    suspend fun connect(configJson: String) = connect(configJson, emptyList())

    /**
     * Starts from the exact prepared policy snapshot. The excluded-app list is
     * passed alongside the assembled JSON so a service adapter cannot silently
     * rebuild or re-read split-tunnel preferences during startup.
     */
    suspend fun connect(prepared: NativeVpnSessionPreparationUseCase.Outcome.ReadyForRuntime) =
        connectInternal(
            configJson = prepared.sessionConfig.json,
            disallowedApplications = prepared.disallowedApplications,
            allowedApplications = prepared.allowedApplications,
            preparedSession = prepared,
        )

    suspend fun connect(configJson: String, disallowedApplications: List<String>) =
        connectInternal(configJson, disallowedApplications, emptyList(), preparedSession = null)

    private suspend fun connectInternal(
        configJson: String,
        disallowedApplications: List<String>,
        allowedApplications: List<String>,
        preparedSession: NativeVpnSessionPreparationUseCase.Outcome.ReadyForRuntime?,
    ) {
        require(configJson.isNotBlank()) { "Xray config is empty." }
        // Avoid allocating an encoded copy when even the UTF-16 code-unit
        // count already exceeds the maximum possible UTF-8 byte budget.
        require(configJson.length <= MAX_CONFIG_BYTES) { "Xray config exceeds the Native engine limit." }
        val configBytes = configJson.toByteArray(Charsets.UTF_8)
        require(configBytes.size <= MAX_CONFIG_BYTES) { "Xray config exceeds the Native engine limit." }
        val requestedPolicy = disallowedApplications.toList()
        val requestedAllowList = allowedApplications.toList()
        require(requestedPolicy.isEmpty() || requestedAllowList.isEmpty()) {
            "Per-app allow-list and bypass policies cannot be active together."
        }
        NativeDiagnosticsLogStore.info("VPN coordinator connect requested (configChars=${configJson.length}, excludedApps=${requestedPolicy.size}, allowedApps=${requestedAllowList.size}, preparedSession=${preparedSession != null}).")
        // App order has no VPN semantics; include the policy kind and canonicalized
        // packages so switching allow-list/bypass or changing selected apps restarts TUN.
        val policyBytes = (
            (if (requestedAllowList.isNotEmpty()) "allow" else "bypass") + "\u0001" +
                requestedPolicy.sorted().joinToString("\u0000") + "\u0002" +
                requestedAllowList.sorted().joinToString("\u0000")
            ).toByteArray(Charsets.UTF_8)
        val digest = MessageDigest.getInstance("SHA-256")
        val sessionMetadataBytes = preparedSession?.let {
            "${it.sessionConfig.mtu}|${it.proxyOnlyMode}|${it.proxyPort}".toByteArray(Charsets.UTF_8)
        } ?: byteArrayOf()
        digest.update(configBytes)
        digest.update(0.toByte())
        digest.update(policyBytes)
        digest.update(0.toByte())
        digest.update(sessionMetadataBytes)
        val requestedFingerprint = digest.digest()
        configBytes.fill(0)
        policyBytes.fill(0)
        sessionMetadataBytes.fill(0)
        try {
            transitionLock.withLock {
                when (mutableState.value) {
                    SessionState.Connected -> {
                        val active = activeConfigFingerprint
                        if (active != null && MessageDigest.isEqual(active, requestedFingerprint)) {
                            return@withLock
                        }
                        stopConnectedSession()
                    }
                    SessionState.Connecting, SessionState.Disconnecting ->
                        error("A Native VPN transition is already in progress.")
                    is SessionState.Failed -> cleanupBeforeRetry()
                    SessionState.Disconnected -> Unit
                }
                // A cancellation requested while a previous session was being
                // stopped must not start a replacement after cleanup completes.
                currentCoroutineContext().ensureActive()
                mutableState.value = SessionState.Connecting
                NativeDiagnosticsLogStore.info("VPN coordinator entered Connecting state; engine startup started (timeoutMs=$startTimeoutMillis).")
                try {
                    val engineStartNanos = System.nanoTime()
                    // A DNS tunnel has to test its resolvers before it can carry traffic.
                    val timeoutMillis = if (preparedSession?.masterDns != null) {
                        MAX_OPERATION_TIMEOUT_MILLIS
                    } else {
                        startTimeoutMillis
                    }
                    val startResult = withTimeout(timeoutMillis) {
                        if (preparedSession != null) engine.start(preparedSession)
                        else engine.start(configJson, requestedPolicy)
                    }
                    NativeDiagnosticsLogStore.info("VPN engine start returned (result=$startResult, durationMs=${(System.nanoTime() - engineStartNanos) / 1_000_000L}).")
                    val expected = if (preparedSession?.proxyOnlyMode == true) NativeVpnEngine.StartResult.LocalProxyReady
                        else NativeVpnEngine.StartResult.AuthenticatedPacketPathReady
                    check(startResult == expected) { "Native transport did not prove readiness for the selected mode." }
                    clearActiveConfigFingerprint()
                    activeConfigFingerprint = requestedFingerprint.copyOf()
                    activeStartRequest = StartRequest(
                        configJson = configJson,
                        disallowedApplications = requestedPolicy,
                        preparedSession = preparedSession,
                        fingerprint = requestedFingerprint.copyOf(),
                    )
                    mutableState.value = SessionState.Connected
                    NativeDiagnosticsLogStore.info("VPN coordinator entered Connected state after authenticated packet-path verification.")
                    startHealthMonitor()
                } catch (failure: Throwable) {
                    NativeDiagnosticsLogStore.warnFailure("VPN coordinator engine startup", failure)
                    val cleanupFailure = withContext(NonCancellable) {
                        runCatching { withTimeout(stopTimeoutMillis) { engine.stop() } }.exceptionOrNull()
                    }
                    if (cleanupFailure == null) {
                        NativeDiagnosticsLogStore.info("Engine rollback after failed startup completed.")
                    } else {
                        NativeDiagnosticsLogStore.warnFailure("Engine rollback after failed startup", cleanupFailure)
                    }
                    stopHealthMonitor()
                    clearActiveStartRequest()
                    clearActiveConfigFingerprint()
                    mutableState.value = SessionState.Failed(
                        if (cleanupFailure == null) failure.safeStateMessage()
                        else "Native VPN engine cleanup failed.",
                    )
                    throw failure
                }
            }
        } finally {
            requestedFingerprint.fill(0)
        }
    }

    private suspend fun stopConnectedSession() {
        NativeDiagnosticsLogStore.info("Replacing an active VPN session; stopping previous engine session.")
        stopHealthMonitor()
        mutableState.value = SessionState.Disconnecting
        var stopCompleted = false
        try {
            withContext(NonCancellable) {
                withTimeout(stopTimeoutMillis) { engine.stop() }
                stopCompleted = true
            }
            clearActiveConfigFingerprint()
            clearActiveStartRequest()
            mutableState.value = SessionState.Disconnected
            NativeDiagnosticsLogStore.info("Previous VPN engine session stopped successfully.")
        } catch (failure: Throwable) {
            NativeDiagnosticsLogStore.warnFailure("Stopping previous VPN engine session", failure)
            clearActiveConfigFingerprint()
            mutableState.value = if (failure is kotlinx.coroutines.CancellationException && stopCompleted) {
                SessionState.Disconnected
            } else {
                SessionState.Failed("Native VPN engine cleanup failed.")
            }
            throw failure
        }
    }

    suspend fun disconnect() = transitionLock.withLock {
        NativeDiagnosticsLogStore.info("VPN coordinator disconnect requested (state=${mutableState.value}).")
        if (mutableState.value == SessionState.Disconnected) return@withLock
        stopHealthMonitor()
        mutableState.value = SessionState.Disconnecting
        var stopCompleted = false
        try {
            withContext(NonCancellable) {
                withTimeout(stopTimeoutMillis) { engine.stop() }
                stopCompleted = true
            }
            clearActiveConfigFingerprint()
            clearActiveStartRequest()
            mutableState.value = SessionState.Disconnected
            NativeDiagnosticsLogStore.info("VPN coordinator disconnect completed; engine cleanup succeeded.")
        } catch (failure: Throwable) {
            NativeDiagnosticsLogStore.warnFailure("VPN coordinator disconnect", failure)
            clearActiveConfigFingerprint()
            mutableState.value = if (failure is kotlinx.coroutines.CancellationException && stopCompleted) {
                SessionState.Disconnected
            } else {
                SessionState.Failed("Native VPN engine cleanup failed.")
            }
            throw failure
        }
    }

    private suspend fun cleanupBeforeRetry() {
        stopHealthMonitor()
        // A caller cancelling a retry must not interrupt cleanup of the previous
        // failed runtime. The replacement is still forbidden until stop succeeds.
        var stopCompleted = false
        try {
            withContext(NonCancellable) {
                withTimeout(stopTimeoutMillis) { engine.stop() }
                stopCompleted = true
            }
        } catch (failure: Throwable) {
            clearActiveConfigFingerprint()
            mutableState.value = if (failure is kotlinx.coroutines.CancellationException && stopCompleted) {
                SessionState.Disconnected
            } else {
                SessionState.Failed("Native VPN engine cleanup failed.")
            }
            throw failure
        }
        clearActiveConfigFingerprint()
        clearActiveStartRequest()
        mutableState.value = SessionState.Disconnected
    }

    private fun clearActiveStartRequest() {
        activeStartRequest?.fingerprint?.fill(0)
        activeStartRequest = null
    }

    private fun stopHealthMonitor() {
        healthMonitorJob?.cancel()
        healthMonitorJob = null
    }

    private fun startHealthMonitor() {
        stopHealthMonitor()
        if (!engine.supportsHealthMonitoring) {
            NativeDiagnosticsLogStore.info("Engine health monitoring is not supported by the active adapter.")
            return
        }
        NativeDiagnosticsLogStore.info("Engine health monitoring started (intervalMs=${engine.healthCheckIntervalMillis.takeIf { it > 0L } ?: healthCheckIntervalMillis}).")
        healthMonitorJob = healthScope.launch {
            var consecutiveHealthFailures = 0
            while (isActive) {
                delay(engine.healthCheckIntervalMillis.takeIf { it > 0L } ?: healthCheckIntervalMillis)
                transitionLock.withLock {
                    if (!isActive || mutableState.value != SessionState.Connected) return@withLock
                    if (activeStartRequest == null) {
                        mutableState.value = SessionState.Failed("Native VPN recovery context is unavailable.")
                        return@withLock
                    }
                    val healthStartedNanos = System.nanoTime()
                    val healthCheck = runCatching {
                        withTimeout(engine.healthCheckTimeoutMillis.takeIf { it > 0L } ?: HEALTH_CHECK_TIMEOUT_MILLIS) { engine.isSessionHealthy() }
                    }
                    val healthDurationMs = (System.nanoTime() - healthStartedNanos) / 1_000_000L
                    val healthy = healthCheck.getOrDefault(false)
                    NativeDiagnosticsLogStore.info(
                        "VPN health cycle completed (healthy=$healthy, durationMs=$healthDurationMs, timedOut=${healthCheck.exceptionOrNull() is kotlinx.coroutines.TimeoutCancellationException}).",
                    )
                    if (!isActive) return@withLock
                    if (healthy) {
                        if (consecutiveHealthFailures > 0) {
                            NativeDiagnosticsLogStore.info("VPN engine health probe recovered (previousConsecutiveFailures=$consecutiveHealthFailures); active session retained.")
                        }
                        consecutiveHealthFailures = 0
                        return@withLock
                    }
                    consecutiveHealthFailures++
                    healthCheck.exceptionOrNull()?.let { NativeDiagnosticsLogStore.warnFailure("VPN engine health check", it) }
                    if (consecutiveHealthFailures < MAX_CONSECUTIVE_HEALTH_FAILURES) {
                        NativeDiagnosticsLogStore.warn("VPN engine health probe failed transiently; retaining active VPN session (consecutiveFailures=$consecutiveHealthFailures, requiredFailures=$MAX_CONSECUTIVE_HEALTH_FAILURES).")
                        return@withLock
                    }
                    NativeDiagnosticsLogStore.warn(
                        "VPN health checks failed repeatedly; retaining the Android TUN and requiring an explicit reconnect.",
                    )
                    // Do not stop/recreate the VpnService session here. Closing its TUN
                    // removes Android's VPN routes and can expose traffic on devices
                    // where Always-on VPN lockdown is not enabled. Keep the established
                    // TUN owned by the service (traffic remains contained/black-holed),
                    // mark the session failed, and wait for an explicit user reconnect
                    // or disconnect to perform the serialized cleanup.
                    runCatching { engine.markSessionUnhealthy() }
                        .onFailure { NativeDiagnosticsLogStore.warnFailure("Marking VPN session unhealthy", it) }
                    clearActiveConfigFingerprint()
                    clearActiveStartRequest()
                    val proxyOnly = activeStartRequest?.preparedSession?.proxyOnlyMode == true
                    mutableState.value = SessionState.Failed(
                        if (proxyOnly) "Local proxy was interrupted. Reconnect to restore the listener."
                        else "VPN connection was interrupted. Reconnect to restore service.",
                    )
                    NativeDiagnosticsLogStore.warn(
                        if (proxyOnly) "Proxy Only session entered failed state; local listener resources remain owned until explicit cleanup."
                        else "VPN session entered fail-closed state; Android TUN retained until explicit cleanup.",
                    )
                }
                if (mutableState.value != SessionState.Connected) break
            }
        }
    }

    internal fun dispose() {
        stopHealthMonitor()
        healthScope.cancel()
    }

    private data class StartRequest(
        val configJson: String,
        val disallowedApplications: List<String>,
        val preparedSession: NativeVpnSessionPreparationUseCase.Outcome.ReadyForRuntime?,
        val fingerprint: ByteArray,
    )

    private fun clearActiveConfigFingerprint() {
        activeConfigFingerprint?.fill(0)
        activeConfigFingerprint = null
    }

    // Never surface adapter/process output here: it may contain server details
    // or credentials. The original exception is still rethrown to the caller.
    private fun Throwable.safeStateMessage(): String = when (this) {
        is NativeVpnStartupFailure -> safeMessage
        is kotlinx.coroutines.TimeoutCancellationException -> "Native VPN engine operation timed out."
        is kotlinx.coroutines.CancellationException -> "Native VPN engine operation was cancelled."
        else -> "Native VPN engine operation failed."
    }

    companion object {
        const val MAX_CONFIG_BYTES = 2 * 1024 * 1024
        const val DEFAULT_START_TIMEOUT_MILLIS = 30_000L
        const val DEFAULT_STOP_TIMEOUT_MILLIS = 10_000L
        const val MAX_OPERATION_TIMEOUT_MILLIS = 120_000L
        const val DEFAULT_HEALTH_CHECK_INTERVAL_MILLIS = 15_000L
        private const val MAX_HEALTH_CHECK_INTERVAL_MILLIS = 120_000L
        private const val HEALTH_CHECK_TIMEOUT_MILLIS = 8_000L
        private const val MAX_CONSECUTIVE_HEALTH_FAILURES = 3
    }

    sealed interface SessionState {
        data object Disconnected : SessionState
        data object Connecting : SessionState
        data object Connected : SessionState
        data object Disconnecting : SessionState
        data class Failed(val message: String) : SessionState
    }
}

/** Runtime/service adapter contract implemented by NativeXrayVpnEngineAdapter. */
interface NativeVpnEngine {
    /**
     * Start the sole Native VPN service/runtime. Returning AwaitingPacketPathProbe
     * is deliberately treated as startup failure by the coordinator: the session
     * is stopped and can never be exposed as Connected until an authenticated
     * probe has verified traffic through the TUN. Must support cancellation and
     * cleanup on coordinator timeout.
     */
    suspend fun start(configJson: String): StartResult

    /**
     * Starts with the exact split-tunnel policy snapshot captured during profile
     * preparation. Legacy adapters may handle only an empty policy; they must fail
     * closed rather than silently dropping non-empty exclusions.
     */
    suspend fun start(configJson: String, disallowedApplications: List<String>): StartResult {
        require(disallowedApplications.isEmpty()) {
            "This Native VPN adapter cannot apply split-tunnel exclusions."
        }
        return start(configJson)
    }

    /** Preserves typed MTU/config metadata for adapters that establish the Android TUN. */
    suspend fun start(
        prepared: NativeVpnSessionPreparationUseCase.Outcome.ReadyForRuntime,
    ): StartResult = start(prepared.sessionConfig.json, prepared.disallowedApplications)

    val supportsHealthMonitoring: Boolean
        get() = false

    /** Slower transports can request less frequent, longer health probes. */
    val healthCheckIntervalMillis: Long
        get() = 0L

    val healthCheckTimeoutMillis: Long
        get() = 0L

    suspend fun isSessionHealthy(): Boolean = true

    suspend fun stop()

    /** Update user-visible status without releasing the active Android TUN. */
    suspend fun markSessionUnhealthy() = Unit

    sealed interface StartResult {
        /** The full packet path was verified using an authenticated end-to-end probe. */
        data object AuthenticatedPacketPathReady : StartResult
        data object LocalProxyReady : StartResult

        /** Config/process/FD setup completed, but real traffic is not yet verified. */
        data object AwaitingPacketPathProbe : StartResult
    }
}
