package com.nexo.nativeapp.nativeengine

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class NativeVpnStartupFailureCoordinatorTest {
    @Test
    fun coordinatorPreservesTypedSafeStartupStageWithoutLeakingCause() = runTest {
        val failure = NativeVpnStartupFailure(
            stage = NativeVpnStartupFailure.Stage.TUN,
            reason = NativeVpnStartupFailure.Reason.SECURITY,
            cause = SecurityException("secret.example:443 private-token"),
        )
        val engine = object : NativeVpnEngine {
            override suspend fun start(configJson: String): NativeVpnEngine.StartResult {
                throw failure
            }

            override suspend fun stop() = Unit
        }
        val coordinator = NativeVpnSessionCoordinator(engine)

        try {
            coordinator.connect("{}")
            throw AssertionError("Expected typed startup failure.")
        } catch (_: NativeVpnStartupFailure) {
            // Expected; coordinator state must retain only the safe category.
        }

        val state = coordinator.state.value as NativeVpnSessionCoordinator.SessionState.Failed
        assertEquals(
            "Android could not establish the VPN tunnel interface.",
            state.message,
        )
        assertFalse(state.message.contains("secret.example"))
        assertFalse(state.message.contains("private-token"))
        assertFalse(state.message.contains("SecurityException"))
    }

    @Test
    fun connectionSessionPreservesCoordinatorStageFailure() {
        val safeMessage = "Android could not establish the VPN tunnel interface."
        assertEquals(
            NativeVpnConnectionSession.State.Failed(safeMessage),
            stateAfterFailedConnect(
                currentState = NativeVpnConnectionSession.State.Connecting,
                coordinatorState = NativeVpnSessionCoordinator.SessionState.Failed(safeMessage),
            ),
        )
    }
}
