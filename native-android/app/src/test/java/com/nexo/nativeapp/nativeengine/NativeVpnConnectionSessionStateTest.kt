package com.nexo.nativeapp.nativeengine

import org.junit.Assert.assertEquals
import org.junit.Test

class NativeVpnConnectionSessionStateTest {
    @Test
    fun cancelledConnectPreservesServiceLossFailure() {
        val serviceLoss = NativeVpnConnectionSession.State.Failed(
            "Native VPN service disconnected.",
        )

        assertEquals(
            serviceLoss,
            stateAfterCancelledConnect(
                currentState = serviceLoss,
                coordinatorState = NativeVpnSessionCoordinator.SessionState.Disconnected,
            ),
        )
    }

    @Test
    fun cancelledConnectDoesNotHideCoordinatorCleanupFailure() {
        assertEquals(
            NativeVpnConnectionSession.State.Failed(
                "Native VPN engine cleanup could not be confirmed.",
            ),
            stateAfterCancelledConnect(
                currentState = NativeVpnConnectionSession.State.Connecting,
                coordinatorState = NativeVpnSessionCoordinator.SessionState.Failed(
                    "Native VPN engine cleanup failed.",
                ),
            ),
        )
    }

    @Test
    fun cancelledConnectReportsDisconnectedOnlyWhenNoFailureWasRecorded() {
        assertEquals(
            NativeVpnConnectionSession.State.Disconnected,
            stateAfterCancelledConnect(
                currentState = NativeVpnConnectionSession.State.Connecting,
                coordinatorState = NativeVpnSessionCoordinator.SessionState.Disconnected,
            ),
        )
    }
    @Test
    fun failedConnectPreservesAsynchronousServiceLossFailure() {
        val serviceLoss = NativeVpnConnectionSession.State.Failed(
            "Native VPN service disconnected.",
        )

        assertEquals(serviceLoss, stateAfterFailedConnect(serviceLoss))
    }

    @Test
    fun failedConnectUsesSafeFallbackWhenNoFailureWasRecorded() {
        assertEquals(
            NativeVpnConnectionSession.State.Failed(
                "Native VPN connection could not be established.",
            ),
            stateAfterFailedConnect(NativeVpnConnectionSession.State.Connecting),
        )
    }

}
