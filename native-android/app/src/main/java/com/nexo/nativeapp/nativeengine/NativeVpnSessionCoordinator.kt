package com.nexo.nativeapp.nativeengine

import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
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
 * The adapter must be the one Nexo-owned VPN service/runtime implementation;
 * do not connect this coordinator to the Flutter service or instantiate a
 * second Android VpnService. The current production tunnel remains Flutter's.
 *
 * This class accepts Connected only when the adapter explicitly reports
 * authenticated packet-path readiness. Process launch, protection handshake
 * and TUN-FD handoff are intermediate states and must never satisfy that gate.
 */
class NativeVpnSessionCoordinator(
    private val engine: NativeVpnEngine,
    private val startTimeoutMillis: Long = DEFAULT_START_TIMEOUT_MILLIS,
    private val stopTimeoutMillis: Long = DEFAULT_STOP_TIMEOUT_MILLIS,
) {
    private val transitionLock = Mutex()
    private val mutableState = MutableStateFlow<SessionState>(SessionState.Disconnected)
    private var activeConfigFingerprint: ByteArray? = null
    val state: StateFlow<SessionState> = mutableState.asStateFlow()

    init {
        require(startTimeoutMillis in 1..MAX_OPERATION_TIMEOUT_MILLIS)
        require(stopTimeoutMillis in 1..MAX_OPERATION_TIMEOUT_MILLIS)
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
                try {
                    val startResult = withTimeout(startTimeoutMillis) {
                        if (preparedSession != null) engine.start(preparedSession)
                        else engine.start(configJson, requestedPolicy)
                    }
                    check(startResult == NativeVpnEngine.StartResult.AuthenticatedPacketPathReady) {
                        "Native transport started but authenticated packet-path readiness was not proven."
                    }
                    clearActiveConfigFingerprint()
                    activeConfigFingerprint = requestedFingerprint.copyOf()
                    mutableState.value = SessionState.Connected
                } catch (failure: Throwable) {
                    val cleanupFailure = withContext(NonCancellable) {
                        runCatching { withTimeout(stopTimeoutMillis) { engine.stop() } }.exceptionOrNull()
                    }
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
        mutableState.value = SessionState.Disconnecting
        var stopCompleted = false
        try {
            withContext(NonCancellable) {
                withTimeout(stopTimeoutMillis) { engine.stop() }
                stopCompleted = true
            }
            clearActiveConfigFingerprint()
            mutableState.value = SessionState.Disconnected
        } catch (failure: Throwable) {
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
        if (mutableState.value == SessionState.Disconnected) return@withLock
        mutableState.value = SessionState.Disconnecting
        var stopCompleted = false
        try {
            withContext(NonCancellable) {
                withTimeout(stopTimeoutMillis) { engine.stop() }
                stopCompleted = true
            }
            clearActiveConfigFingerprint()
            mutableState.value = SessionState.Disconnected
        } catch (failure: Throwable) {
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
        mutableState.value = SessionState.Disconnected
    }

    private fun clearActiveConfigFingerprint() {
        activeConfigFingerprint?.fill(0)
        activeConfigFingerprint = null
    }

    // Never surface adapter/process output here: it may contain server details
    // or credentials. The original exception is still rethrown to the caller.
    private fun Throwable.safeStateMessage(): String = when (this) {
        is kotlinx.coroutines.TimeoutCancellationException -> "Native VPN engine operation timed out."
        is kotlinx.coroutines.CancellationException -> "Native VPN engine operation was cancelled."
        else -> "Native VPN engine operation failed."
    }

    companion object {
        const val MAX_CONFIG_BYTES = 2 * 1024 * 1024
        const val DEFAULT_START_TIMEOUT_MILLIS = 30_000L
        const val DEFAULT_STOP_TIMEOUT_MILLIS = 10_000L
        const val MAX_OPERATION_TIMEOUT_MILLIS = 120_000L
    }

    sealed interface SessionState {
        data object Disconnected : SessionState
        data object Connecting : SessionState
        data object Connected : SessionState
        data object Disconnecting : SessionState
        data class Failed(val message: String) : SessionState
    }
}

/** Runtime/service adapter contract. A production implementation is still pending. */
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

    suspend fun stop()

    sealed interface StartResult {
        /** The full packet path was verified using an authenticated end-to-end probe. */
        data object AuthenticatedPacketPathReady : StartResult

        /** Config/process/FD setup completed, but real traffic is not yet verified. */
        data object AwaitingPacketPathProbe : StartResult
    }
}
