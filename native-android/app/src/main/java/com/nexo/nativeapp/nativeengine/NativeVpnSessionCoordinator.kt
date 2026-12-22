package com.nexo.nativeapp.nativeengine

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Serialized Native engine session owner.
 *
 * The adapter must be the one Nexo-owned VPN service/runtime implementation;
 * do not connect this coordinator to the Flutter service or instantiate a
 * second Android VpnService. The current production tunnel remains Flutter's.
 */
class NativeVpnSessionCoordinator(
    private val engine: NativeVpnEngine,
) {
    private val transitionLock = Mutex()
    private val mutableState = MutableStateFlow<SessionState>(SessionState.Disconnected)
    val state: StateFlow<SessionState> = mutableState.asStateFlow()

    suspend fun connect(configJson: String) = transitionLock.withLock {
        require(configJson.isNotBlank()) { "Xray config is empty." }
        when (mutableState.value) {
            SessionState.Connected -> return@withLock
            SessionState.Connecting, SessionState.Disconnecting -> error("A Native VPN transition is already in progress.")
            is SessionState.Failed -> engine.stop()
            SessionState.Disconnected -> Unit
        }
        mutableState.value = SessionState.Connecting
        try {
            engine.start(configJson)
            mutableState.value = SessionState.Connected
        } catch (failure: Exception) {
            runCatching { engine.stop() }
            mutableState.value = SessionState.Failed(failure.safeMessage())
            throw failure
        }
    }

    suspend fun disconnect() = transitionLock.withLock {
        if (mutableState.value == SessionState.Disconnected) return@withLock
        mutableState.value = SessionState.Disconnecting
        try {
            engine.stop()
            mutableState.value = SessionState.Disconnected
        } catch (failure: Exception) {
            mutableState.value = SessionState.Failed(failure.safeMessage())
            throw failure
        }
    }

    private fun Exception.safeMessage(): String =
        message?.take(240)?.takeIf { it.isNotBlank() } ?: "Native VPN engine operation failed."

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
    suspend fun start(configJson: String)
    suspend fun stop()
}
