package com.nexo.nativeapp.nativeengine

import android.content.Context
import android.content.Intent
import android.net.VpnService
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

/**
 * Activity-owned orchestration boundary for Native VPN consent, service binding,
 * profile preparation and authenticated session startup.
 *
 * The Activity supplies the platform consent launcher. This class independently
 * re-checks VpnService.prepare() after the result, so a caller cannot accidentally
 * proceed merely because an activity-result callback returned RESULT_OK.
 *
 * Constructing this object is inert. No consent prompt, service binding, process
 * launch or tunnel ownership change occurs until [connect] is explicitly called.
 */
class NativeVpnConnectionSession(
    context: Context,
    private val preparation: NativeVpnSessionPreparationUseCase,
    private val coordinatorFactory: (NativeXrayVpnService) -> NativeVpnSessionCoordinator,
) {
    private val appContext = context.applicationContext
    private val serviceBinding = NativeVpnServiceBinding(appContext)
    private val transitionLock = Mutex()
    // close() completes this before waiting for the transition lock, so a connect
    // suspended in an external Activity Result callback can always unwind.
    private val closeSignal = CompletableDeferred<Unit>()
    private val mutableState = MutableStateFlow<State>(State.Disconnected)
    // Binder callbacks run on Android's main thread while connect/disconnect may
    // execute on an Activity coroutine dispatcher.
    @Volatile private var coordinator: NativeVpnSessionCoordinator? = null
    private var coordinatorStateJob: Job? = null
    @Volatile private var serviceAvailable = false
    @Volatile private var boundService: NativeXrayVpnService? = null
    @Volatile private var closed = false

    val state: StateFlow<State> = mutableState.asStateFlow()

    /** True only when a failed session still has an engine owner that can retry teardown. */
    internal val canRetryDisconnect: Boolean
        get() = mutableState.value is State.Failed && coordinator != null

    /**
     * [requestConsent] must launch the supplied Android VPN consent Intent and
     * return true only for an accepted activity result. Consent is revalidated
     * against the OS before any service binding or runtime startup.
     */
    suspend fun connect(
        requestConsent: suspend (Intent) -> Boolean,
    ): ConnectResult = transitionLock.withLock {
        val connectStartedNanos = System.nanoTime()
        NativeDiagnosticsLogStore.info("Connection session connect requested.")
        if (closed) {
            NativeDiagnosticsLogStore.warn("Connection request rejected because the session is closed.")
            return@withLock ConnectResult.SessionClosed
        }
        if (mutableState.value == State.Connected) return@withLock ConnectResult.AlreadyConnected
        mutableState.value = State.Connecting

        try {
            val consentIntent = VpnService.prepare(appContext)
            NativeDiagnosticsLogStore.info("Android VPN consent state checked (required=${consentIntent != null}).")
            if (consentIntent != null) {
                val accepted = awaitConsentOrClose(
                    requestConsent = { requestConsent(consentIntent) },
                    closeSignal = closeSignal,
                ) ?: run {
                    mutableState.value = State.Disconnected
                    return@withLock ConnectResult.SessionClosed
                }
                if (closed) {
                    mutableState.value = State.Disconnected
                    return@withLock ConnectResult.SessionClosed
                }
                NativeDiagnosticsLogStore.info("Android VPN consent activity returned (accepted=$accepted).")
                if (!accepted || VpnService.prepare(appContext) != null) {
                    NativeDiagnosticsLogStore.warn("Connection stopped because Android VPN consent was not granted or is no longer valid.")
                    mutableState.value = State.Disconnected
                    return@withLock ConnectResult.ConsentRequired
                }
            }

            if (closed) return@withLock ConnectResult.SessionClosed
            // Android normally delivers ServiceConnection callbacks promptly, but
            // a missing callback must not hold the lifecycle transition lock forever.
            // withTimeoutOrNull catches only this timeout. Catching
            // TimeoutCancellationException directly would also swallow a timeout
            // inherited from the caller and misreport it as a binding failure.
            NativeDiagnosticsLogStore.info("Binding to Native VPN service (timeoutMs=$BIND_SERVICE_TIMEOUT_MILLIS).")
            val service = awaitServiceBinding(BIND_SERVICE_TIMEOUT_MILLIS) {
                bindService()
            }
            NativeDiagnosticsLogStore.info("Native VPN service binding completed.")
            if (closed) return@withLock ConnectResult.SessionClosed
            check(serviceAvailable) { "Native VPN service disconnected during startup." }
            NativeDiagnosticsLogStore.info("Native VPN profile preparation phase started.")
            val prepared = when (val outcome = preparation.prepare()) {
                is NativeVpnSessionPreparationUseCase.Outcome.ReadyForRuntime -> outcome
                else -> {
                    NativeDiagnosticsLogStore.warn("Native VPN profile preparation rejected (outcome=${outcome::class.simpleName ?: "Unknown"}).")
                    mutableState.value = State.Failed(outcome.safeMessage())
                    return@withLock ConnectResult.PreparationFailed(outcome)
                }
            }

            if (closed) return@withLock ConnectResult.SessionClosed
            check(serviceAvailable) { "Native VPN service disconnected during profile preparation." }
            val activeCoordinator = coordinator ?: coordinatorFactory(service).also { coordinator = it }
            NativeDiagnosticsLogStore.info("Native VPN coordinator startup transaction started.")
            activeCoordinator.connect(prepared)
            NativeDiagnosticsLogStore.info("Native VPN coordinator startup transaction returned successfully (durationMs=${(System.nanoTime() - connectStartedNanos) / 1_000_000L}).")
            observeCoordinatorState(activeCoordinator)
            check(serviceAvailable && coordinator === activeCoordinator) {
                "Native VPN service disconnected during session startup."
            }
            mutableState.value = State.Connected
            ConnectResult.Connected
        } catch (failure: ServiceBindingTimeoutException) {
            NativeDiagnosticsLogStore.warnFailure("Native VPN service binding", failure)
            // Complete the platform unbind before releasing the transition lock.
            // Otherwise an immediate retry could race the cancellation handler's
            // posted cleanup and be rejected as a duplicate binding.
            releaseServiceBindingAfterFailedBind()
            mutableState.value = stateAfterBindingTimeout()
            ConnectResult.StartFailed
        } catch (cancelled: CancellationException) {
            NativeDiagnosticsLogStore.warnFailure("Native VPN connection session cancelled", cancelled)
            // The coordinator performs non-cancellable engine rollback when startup
            // is cancelled. Preserve its failed state if cleanup could not be
            // confirmed; never report Disconnected merely because the caller left.
            mutableState.value = stateAfterCancelledConnect(
                currentState = mutableState.value,
                coordinatorState = coordinator?.state?.value,
            )
            throw cancelled
        } catch (failure: SessionClosedException) {
            NativeDiagnosticsLogStore.info("Connection request ended because the session was closed.")
            mutableState.value = State.Disconnected
            ConnectResult.SessionClosed
        } catch (failure: Exception) {
            NativeDiagnosticsLogStore.warnFailure("Native VPN connection session", failure)
            // A binder callback may already have recorded the more useful service-loss
            // state immediately before this coroutine observes the failed ownership check.
            mutableState.value = stateAfterFailedConnect(
                currentState = mutableState.value,
                coordinatorState = coordinator?.state?.value,
            )
            ConnectResult.StartFailed
        }
    }

    suspend fun disconnect() = transitionLock.withLock {
        NativeDiagnosticsLogStore.info("Connection session disconnect requested.")
        val activeCoordinator = coordinator
        if (activeCoordinator == null) {
            // A missing coordinator can mean the service process died. Do not turn
            // an already-recorded failure into a clean disconnect without an engine
            // instance that can confirm resource teardown.
            mutableState.value = stateAfterDisconnectWithoutCoordinator(mutableState.value)
            return@withLock
        }
        mutableState.value = State.Disconnecting
        try {
            activeCoordinator.disconnect()
            mutableState.value = State.Disconnected
            NativeDiagnosticsLogStore.info("Connection session disconnected successfully.")
        } catch (cancelled: CancellationException) {
            NativeDiagnosticsLogStore.warnFailure("Connection session disconnect cancelled", cancelled)
            mutableState.value = State.Failed("Native VPN disconnection was cancelled.")
            throw cancelled
        } catch (failure: Exception) {
            NativeDiagnosticsLogStore.warnFailure("Connection session disconnect", failure)
            mutableState.value = State.Failed("Native VPN cleanup could not be confirmed.")
            throw IllegalStateException("Native VPN cleanup could not be confirmed.")
        }
    }

    /**
     * The service already tore its tunnel down (notification action or revocation).
     * Drop the terminal service instance so the next connect binds a fresh one.
     */
    internal suspend fun releaseAfterExternalStop(cleanupSucceeded: Boolean) = transitionLock.withLock {
        coordinatorStateJob?.cancel()
        coordinatorStateJob = null
        coordinator?.dispose()
        coordinator = null
        withContext(Dispatchers.Main.immediate) { runCatching { serviceBinding.unbind() } }
        boundService = null
        serviceAvailable = false
        mutableState.value = if (cleanupSucceeded) State.Disconnected
        else State.Failed("Native VPN cleanup could not be confirmed.")
    }

    /**
     * Call when the Activity/lifecycle owner is permanently disposing this
     * session. A connected tunnel is stopped before the service binding is
     * released. A failed stop deliberately prevents silent unbinding.
     */
    suspend fun close() {
        when (closeAndReport()) {
            CloseResult.Closed -> Unit
            CloseResult.EngineStopFailed ->
                throw IllegalStateException("Native VPN engine cleanup could not be confirmed.")
            CloseResult.ServiceUnbindFailed ->
                throw IllegalStateException("Native VPN service binding release could not be confirmed.")
        }
    }

    /**
     * Permanently disposes the Activity-owned session without hiding a teardown
     * failure. The close signal always wins over an in-flight consent/bind wait,
     * but a failed coordinator stop leaves the Android binding owned and retryable.
     */
    internal suspend fun closeAndReport(): CloseResult {
        closed = true
        closeSignal.complete(Unit)
        return withContext(NonCancellable) {
            // A coordinator exists only after the engine startup transaction is entered.
            // Without one, preparation failed before runtime launch or Android has already
            // reported service-process death (which also tears down its VPN interface).
            // Neither case has a live engine owner that can be stopped through this session.
            if (shouldStopEngineBeforeUnbind(coordinator != null)) {
                val stopSucceeded = runCatching { disconnect() }.isSuccess
                if (!stopSucceeded) return@withContext CloseResult.EngineStopFailed
            }
            val bindingReleased = runCatching {
                withContext(Dispatchers.Main.immediate) {
                    serviceBinding.unbind()
                }
            }.isSuccess
            if (!bindingReleased) return@withContext CloseResult.ServiceUnbindFailed
            coordinatorStateJob?.cancel()
            coordinatorStateJob = null
            coordinator?.dispose()
            coordinator = null
            boundService = null
            serviceAvailable = false
            CloseResult.Closed
        }
    }

    internal enum class CloseResult {
        Closed,
        EngineStopFailed,
        ServiceUnbindFailed,
    }

    /** Mirrors automatic runtime/network recovery into the process-level UI state. */
    private fun observeCoordinatorState(activeCoordinator: NativeVpnSessionCoordinator) {
        coordinatorStateJob?.cancel()
        coordinatorStateJob = kotlinx.coroutines.CoroutineScope(Dispatchers.Main.immediate).launch {
            activeCoordinator.state.collect { current ->
                if (coordinator !== activeCoordinator) return@collect
                mutableState.value = stateFromCoordinatorState(current)
            }
        }
    }

    private suspend fun releaseServiceBindingAfterFailedBind() {
        withContext(NonCancellable + Dispatchers.Main.immediate) {
            val released = runCatching { serviceBinding.unbind() }.isSuccess
            if (released) {
                boundService = null
                serviceAvailable = false
                coordinator = null
            }
        }
    }

    private suspend fun bindService(): NativeXrayVpnService {
        // Keep and reuse the existing Android binding across disconnect/retry cycles.
        // Calling bindService again for the same lifecycle owner is rejected by
        // NativeVpnServiceBinding and would make every reconnect fail.
        boundService?.takeIf { serviceAvailable }?.let { return it }
        return withContext(Dispatchers.Main.immediate) {
            // A previous service-death callback may have failed to unbind at the
            // platform layer. Retry releasing that stale owner before creating a
            // new binding; otherwise NativeVpnServiceBinding correctly rejects a
            // duplicate bind and every reconnect would remain stuck.
            serviceBinding.unbind()
            awaitBindingOrClose(closeSignal) {
                suspendCancellableCoroutine { continuation ->
                    val accepted = try {
                        serviceBinding.bind(
                            onConnected = { service ->
                                boundService = service
                                serviceAvailable = true
                                if (continuation.isActive) continuation.resume(service)
                            },
                            onDisconnected = {
                                // The bound service process is gone; never reuse its adapter.
                                serviceAvailable = false
                                boundService = null
                                coordinatorStateJob?.cancel()
                                coordinatorStateJob = null
                                coordinator?.dispose()
                                coordinator = null
                                mutableState.value = State.Failed("Native VPN service disconnected.")
                                if (continuation.isActive) {
                                    continuation.resumeWith(
                                        Result.failure(IllegalStateException("Native VPN service disconnected."))
                                    )
                                }
                            },
                        )
                    } catch (failure: Exception) {
                        continuation.resumeWith(Result.failure(failure))
                        return@suspendCancellableCoroutine
                    }
                    if (!accepted && continuation.isActive) {
                        continuation.resumeWith(
                            Result.failure(IllegalStateException("Android rejected the Native VPN service binding."))
                        )
                    }
                    continuation.invokeOnCancellation {
                        // bindService callbacks and unbindService are main-thread APIs.
                        // Clear the cached binder only when Android confirms unbinding;
                        // if release fails, retain ownership so a later connect can reuse
                        // the still-live binding rather than attempting a duplicate bind.
                        android.os.Handler(android.os.Looper.getMainLooper()).post {
                            val released = runCatching { serviceBinding.unbind() }.isSuccess
                            if (released) {
                                boundService = null
                                serviceAvailable = false
                                coordinator = null
                            }
                        }
                    }
                }
            } ?: throw SessionClosedException()
        }
    }

    private fun NativeVpnSessionPreparationUseCase.Outcome.safeMessage(): String = when (this) {
        NativeVpnSessionPreparationUseCase.Outcome.NoProfileSelected ->
            "Select a Native profile before connecting."
        NativeVpnSessionPreparationUseCase.Outcome.InvalidSplitTunnelPolicy ->
            "The saved split-tunnel policy is invalid."
        NativeVpnSessionPreparationUseCase.Outcome.InvalidDnsPolicy ->
            "The saved DNS resolver settings are invalid."
        NativeVpnSessionPreparationUseCase.Outcome.InvalidRoutingPolicy ->
            "The saved custom routing rules are invalid."
        NativeVpnSessionPreparationUseCase.Outcome.RuntimeUnavailable,
        NativeVpnSessionPreparationUseCase.Outcome.RuntimeAssetsUnavailable ->
            "The Native VPN runtime is unavailable."
        else -> "The selected Native profile could not be prepared."
    }

    sealed interface State {
        data object Disconnected : State
        data object Connecting : State
        data object Connected : State
        data object Disconnecting : State
        data class Failed(val message: String) : State
    }

    sealed interface ConnectResult {
        data object Connected : ConnectResult
        data object AlreadyConnected : ConnectResult
        data object ConsentRequired : ConnectResult
        data object StartFailed : ConnectResult
        data object SessionClosed : ConnectResult
        data class PreparationFailed(
            val reason: NativeVpnSessionPreparationUseCase.Outcome,
        ) : ConnectResult
    }
}


/** Engine teardown is required before unbinding only while a coordinator still owns it. */
internal fun stateFromCoordinatorState(
    state: NativeVpnSessionCoordinator.SessionState,
): NativeVpnConnectionSession.State = when (state) {
    NativeVpnSessionCoordinator.SessionState.Disconnected -> NativeVpnConnectionSession.State.Disconnected
    NativeVpnSessionCoordinator.SessionState.Connecting -> NativeVpnConnectionSession.State.Connecting
    NativeVpnSessionCoordinator.SessionState.Connected -> NativeVpnConnectionSession.State.Connected
    NativeVpnSessionCoordinator.SessionState.Disconnecting -> NativeVpnConnectionSession.State.Disconnecting
    is NativeVpnSessionCoordinator.SessionState.Failed -> NativeVpnConnectionSession.State.Failed(state.message)
}

internal fun shouldStopEngineBeforeUnbind(coordinatorPresent: Boolean): Boolean = coordinatorPresent


/**
 * Cancellation is not proof that rollback succeeded. Preserve service-loss or
 * engine-cleanup failures instead of presenting a potentially live tunnel as stopped.
 */
internal fun stateAfterCancelledConnect(
    currentState: NativeVpnConnectionSession.State,
    coordinatorState: NativeVpnSessionCoordinator.SessionState?,
): NativeVpnConnectionSession.State = when {
    currentState is NativeVpnConnectionSession.State.Failed -> currentState
    coordinatorState is NativeVpnSessionCoordinator.SessionState.Failed ->
        NativeVpnConnectionSession.State.Failed("Native VPN engine cleanup could not be confirmed.")
    else -> NativeVpnConnectionSession.State.Disconnected
}


/** Preserve an asynchronous service-loss failure instead of overwriting it generically. */
internal fun stateAfterFailedConnect(
    currentState: NativeVpnConnectionSession.State,
    coordinatorState: NativeVpnSessionCoordinator.SessionState? = null,
): NativeVpnConnectionSession.State = when {
    currentState is NativeVpnConnectionSession.State.Failed -> currentState
    coordinatorState is NativeVpnSessionCoordinator.SessionState.Failed ->
        NativeVpnConnectionSession.State.Failed(coordinatorState.message)
    else -> NativeVpnConnectionSession.State.Failed("Native VPN connection could not be established.")
}


/** Do not claim a clean disconnect when no engine owner remains to confirm teardown. */
internal fun stateAfterDisconnectWithoutCoordinator(
    currentState: NativeVpnConnectionSession.State,
): NativeVpnConnectionSession.State =
    if (currentState is NativeVpnConnectionSession.State.Failed) currentState
    else NativeVpnConnectionSession.State.Disconnected


/**
 * Races one Android service bind against permanent session closure. The child
 * bind is cancelled when closure wins, so each attempt releases its callback
 * without retaining a completion listener on the long-lived close signal.
 */
internal suspend fun <T : Any> awaitBindingOrClose(
    closeSignal: Deferred<Unit>,
    bind: suspend () -> T,
): T? = coroutineScope {
    if (closeSignal.isCompleted) return@coroutineScope null
    val binding = async { bind() }
    try {
        select<T?> {
            binding.onAwait { it }
            closeSignal.onAwait {
                binding.cancel()
                null
            }
        }
    } finally {
        if (!binding.isCompleted) binding.cancel()
    }
}


/**
 * Races an Activity Result consent request against permanent session closure.
 * The external request is cancelled when close wins, preventing close() from
 * waiting forever for an Activity callback that can no longer arrive.
 */
internal suspend fun awaitConsentOrClose(
    requestConsent: suspend () -> Boolean,
    closeSignal: Deferred<Unit>,
): Boolean? = coroutineScope {
    // Do not launch an Activity Result request when lifecycle closure already won.
    // This also makes the pre-closed case deterministic for undispatched callers.
    if (closeSignal.isCompleted) return@coroutineScope null
    val consent = async { requestConsent() }
    try {
        select<Boolean?> {
            consent.onAwait { it }
            closeSignal.onAwait {
                consent.cancel()
                null
            }
        }
    } finally {
        if (!consent.isCompleted) consent.cancel()
    }
}


private const val BIND_SERVICE_TIMEOUT_MILLIS = 15_000L

/**
 * Applies a binding-specific deadline without consuming a timeout inherited
 * from the caller. [bind] must return a non-null service after a successful bind.
 */
internal suspend fun <T : Any> awaitServiceBinding(
    timeoutMillis: Long,
    bind: suspend () -> T,
): T = withTimeoutOrNull(timeoutMillis) { bind() }
    ?: throw ServiceBindingTimeoutException()

/** Keep platform binding timeouts distinguishable from caller cancellation. */
internal fun stateAfterBindingTimeout(): NativeVpnConnectionSession.State =
    NativeVpnConnectionSession.State.Failed("Native VPN service binding timed out.")

private class ServiceBindingTimeoutException :
    IllegalStateException("Native VPN service binding timed out.")

private class SessionClosedException : IllegalStateException("Native VPN connection session is closed.")
