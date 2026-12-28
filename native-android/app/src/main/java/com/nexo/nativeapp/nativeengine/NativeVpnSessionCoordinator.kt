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
            preparedSession = prepared,
        )

    suspend fun connect(configJson: String, disallowedApplications: List<String>) =
        connectInternal(configJson, disallowedApplications, preparedSession = null)

    private suspend fun connectInternal(
        configJson: String,
        disallowedApplications: List<String>,
        preparedSession: NativeVpnSessionPreparationUseCase.Outcome.ReadyForRuntime?,
    ) {
        require(configJson.isNotBlank()) { "Xray config is empty." }
        // Avoid allocating an encoded copy when even the UTF-16 code-unit
        // count already exceeds the maximum possible UTF-8 byte budget.
        require(configJson.length <= MAX_CONFIG_BYTES) { "Xray config exceeds the Native engine limit." }
        val configBytes = configJson.toByteArray(Charsets.UTF_8)
        require(configBytes.size <= MAX_CONFIG_BYTES) { "Xray config exceeds the Native engine limit." }
        val requestedPolicy = disallowedApplications.toList()
        NativeDiagnosticsLogStore.info("VPN coordinator connect requested (configChars=${configJson.length}, excludedApps=${requestedPolicy.size}, preparedSession=${preparedSession != null}).")
        // Exclusion order has no VPN semantics; canonicalize only the fingerprint so
        // a reordered preference list does not tear down an otherwise identical session.
        val policyBytes = requestedPolicy.sorted().joinToString("\u0000").toByteArray(Charsets.UTF_8)
        val digest = MessageDigest.getInstance("SHA-256")
        val sessionMetadataBytes = preparedSession?.sessionConfig?.mtu
            ?.toString()?.toByteArray(Charsets.UTF_8) ?: byteArrayOf()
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
                    val startResult = withTimeout(startTimeoutMillis) {
                        if (preparedSession != null) engine.start(preparedSession)
                        else engine.start(configJson, requestedPolicy)
                    }
                    NativeDiagnosticsLogStore.info("VPN engine start returned (result=$startResult, durationMs=${(System.nanoTime() - engineStartNanos) / 1_000_000L}).")
                    check(startResult == NativeVpnEngine.StartResult.AuthenticatedPacketPathReady) {
                        "Native transport started but authenticated packet-path readiness was not proven."
                    }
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
        NativeDiagnosticsLogStore.info("Engine health monitoring started (intervalMs=$healthCheckIntervalMillis).")
        healthMonitorJob = healthScope.launch {
            var consecutiveHealthFailures = 0
            while (isActive) {
                delay(healthCheckIntervalMillis)
                transitionLock.withLock {
                    if (!isActive || mutableState.value != SessionState.Connected) return@withLock
                    val request = activeStartRequest ?: run {
                        mutableState.value = SessionState.Failed("Native VPN recovery context is unavailable.")
                        return@withLock
                    }
                    val healthStartedNanos = System.nanoTime()
                    val healthCheck = runCatching {
                        withTimeout(HEALTH_CHECK_TIMEOUT_MILLIS) { engine.isSessionHealthy() }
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
                    NativeDiagnosticsLogStore.warn("VPN engine health check failed repeatedly; automatic recovery is starting (consecutiveFailures=$consecutiveHealthFailures).")
                    consecutiveHealthFailures = 0

                    // Xray sockets are not assumed to migrate to a new underlay.
                    // Tear down the complete session before creating fresh sockets.
                    mutableState.value = SessionState.Connecting
                    val stopped = withContext(NonCancellable) {
                        runCatching { withTimeout(stopTimeoutMillis) { engine.stop() } }
                    }
                    if (stopped.isFailure) {
                        NativeDiagnosticsLogStore.warnFailure("Engine stop before automatic recovery", stopped.exceptionOrNull()!!)
                        clearActiveConfigFingerprint()
                        clearActiveStartRequest()
                        mutableState.value = SessionState.Failed("Native VPN recovery cleanup failed.")
                        return@withLock
                    }
                    clearActiveConfigFingerprint()

                    NativeDiagnosticsLogStore.info("Engine stopped; automatic recovery attempts will begin (maxAttempts=$MAX_AUTOMATIC_RECOVERY_ATTEMPTS).")
                    var recovered = false
                    var recoveryCleanupSucceeded = true
                    val recoveryStartedNanos = System.nanoTime()
                    for (attempt in 0 until MAX_AUTOMATIC_RECOVERY_ATTEMPTS) {
                        if (recovered || !recoveryCleanupSucceeded) break
                        try {
                            val attemptStartedNanos = System.nanoTime()
                            NativeDiagnosticsLogStore.info("Automatic VPN recovery attempt started (attempt=${attempt + 1}/$MAX_AUTOMATIC_RECOVERY_ATTEMPTS).")
                            delay(RECOVERY_BACKOFF_MILLIS * (attempt + 1))
                            val result = withTimeout(startTimeoutMillis) {
                                if (request.preparedSession != null) engine.start(request.preparedSession)
                                else engine.start(request.configJson, request.disallowedApplications)
                            }
                            val engineReady = result == NativeVpnEngine.StartResult.AuthenticatedPacketPathReady
                            val healthReady = engineReady &&
                                withTimeout(HEALTH_CHECK_TIMEOUT_MILLIS) { engine.isSessionHealthy() }
                            NativeDiagnosticsLogStore.info(
                                "Automatic VPN recovery verification completed (attempt=${attempt + 1}, engineReady=$engineReady, healthReady=$healthReady, durationMs=${(System.nanoTime() - attemptStartedNanos) / 1_000_000L}).",
                            )
                            if (healthReady) {
                                activeConfigFingerprint = request.fingerprint.copyOf()
                                mutableState.value = SessionState.Connected
                                recovered = true
                                NativeDiagnosticsLogStore.info("Automatic VPN recovery succeeded (attempt=${attempt + 1}).")
                            } else {
                                NativeDiagnosticsLogStore.warn(
                                    "Automatic VPN recovery did not prove a healthy packet path; rolling back attempt (attempt=${attempt + 1}).",
                                )
                                withContext(NonCancellable) {
                                    withTimeout(stopTimeoutMillis) { engine.stop() }
                                }
                                NativeDiagnosticsLogStore.info(
                                    "Automatic VPN recovery attempt rollback completed (attempt=${attempt + 1}).",
                                )
                            }
                        } catch (cancelled: CancellationException) {
                            withContext(NonCancellable) {
                                runCatching { withTimeout(stopTimeoutMillis) { engine.stop() } }
                            }
                            throw cancelled
                        } catch (failure: Throwable) {
                            val startupContext = (failure as? NativeVpnStartupFailure)?.let {
                                " (stage=${it.stage.name}, reason=${it.reason.name})"
                            }.orEmpty()
                            NativeDiagnosticsLogStore.warnFailure(
                                "Automatic VPN recovery attempt ${attempt + 1}$startupContext",
                                failure,
                            )
                            recoveryCleanupSucceeded = withContext(NonCancellable) {
                                runCatching { withTimeout(stopTimeoutMillis) { engine.stop() } }.isSuccess
                            }
                            NativeDiagnosticsLogStore.info(
                                "Automatic VPN recovery failure cleanup completed (attempt=${attempt + 1}, success=$recoveryCleanupSucceeded).",
                            )
                        }
                    }
                    NativeDiagnosticsLogStore.info(
                        "Automatic VPN recovery cycle finished (recovered=$recovered, cleanupSucceeded=$recoveryCleanupSucceeded, durationMs=${(System.nanoTime() - recoveryStartedNanos) / 1_000_000L}).",
                    )
                    if (!recovered) {
                        NativeDiagnosticsLogStore.warn("Automatic VPN recovery exhausted or cleanup failed.")
                        clearActiveConfigFingerprint()
                        clearActiveStartRequest()
                        mutableState.value = SessionState.Failed("Native VPN could not recover after network or runtime loss.")
                    }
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
        private const val MAX_AUTOMATIC_RECOVERY_ATTEMPTS = 2
        private const val RECOVERY_BACKOFF_MILLIS = 1_000L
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

    suspend fun isSessionHealthy(): Boolean = true

    suspend fun stop()

    sealed interface StartResult {
        /** The full packet path was verified using an authenticated end-to-end probe. */
        data object AuthenticatedPacketPathReady : StartResult

        /** Config/process/FD setup completed, but real traffic is not yet verified. */
        data object AwaitingPacketPathProbe : StartResult
    }
}
