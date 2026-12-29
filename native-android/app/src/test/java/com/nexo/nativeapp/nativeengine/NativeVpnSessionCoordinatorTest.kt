package com.nexo.nativeapp.nativeengine

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.fail
import org.junit.Test

class NativeVpnSessionCoordinatorTest {
    @Test
    fun successfulConnectAndDisconnectReportAccurateStates() = runTest {
        val engine = FakeEngine()
        val coordinator = NativeVpnSessionCoordinator(engine)
        coordinator.connect("{}")
        assertEquals(NativeVpnSessionCoordinator.SessionState.Connected, coordinator.state.value)
        assertEquals(1, engine.starts)
        coordinator.disconnect()
        assertEquals(NativeVpnSessionCoordinator.SessionState.Disconnected, coordinator.state.value)
        assertEquals(1, engine.stops)
    }

    @Test
    fun oneTransientHealthProbeFailureDoesNotInterruptActiveSession() = runBlocking {
        val engine = TransientHealthFailureEngine()
        val coordinator = NativeVpnSessionCoordinator(
            engine = engine,
            healthCheckIntervalMillis = 1,
        )
        coordinator.connect("{}")

        withTimeout(3_000) {
            while (engine.healthChecks < 2) delay(5)
        }

        assertEquals(1, engine.starts)
        assertEquals(0, engine.stops)
        assertEquals(NativeVpnSessionCoordinator.SessionState.Connected, coordinator.state.value)
        coordinator.disconnect()
    }

    @Test
    fun repeatedHealthFailureRetainsTunnelAndRequiresExplicitReconnect() = runBlocking {
        val engine = DegradedHealthEngine()
        val coordinator = NativeVpnSessionCoordinator(
            engine = engine,
            healthCheckIntervalMillis = 1,
        )
        coordinator.connect("{}")

        withTimeout(3_000) {
            while (coordinator.state.value !is NativeVpnSessionCoordinator.SessionState.Failed) {
                delay(5)
            }
        }

        assertEquals(1, engine.starts)
        assertEquals(0, engine.stops)
        assertEquals(1, engine.degradedNotifications)
        assertEquals(
            NativeVpnSessionCoordinator.SessionState.Failed(
                "VPN connection was interrupted. Reconnect to restore service.",
            ),
            coordinator.state.value,
        )

        // A user-initiated reconnect is allowed to clean up the retained TUN,
        // but only before the replacement runtime starts.
        engine.healthy = true
        coordinator.connect("{\"outbounds\":[1]}")
        assertEquals(2, engine.starts)
        assertEquals(1, engine.stops)
        assertEquals(NativeVpnSessionCoordinator.SessionState.Connected, coordinator.state.value)
        coordinator.disconnect()
        assertEquals(2, engine.stops)
    }

    @Test
    fun disconnectWhileAlreadyDisconnectedDoesNotStopEngine() = runTest {
        val engine = FakeEngine()
        val coordinator = NativeVpnSessionCoordinator(engine)

        coordinator.disconnect()

        assertEquals(0, engine.starts)
        assertEquals(0, engine.stops)
        assertEquals(NativeVpnSessionCoordinator.SessionState.Disconnected, coordinator.state.value)
    }

    @Test
    fun fdHandoffWithoutAuthenticatedPacketProbeNeverReportsConnectedAndCleansUp() = runTest {
        val engine = FakeEngine(startResult = NativeVpnEngine.StartResult.AwaitingPacketPathProbe)
        val coordinator = NativeVpnSessionCoordinator(engine)
        try {
            coordinator.connect("{}")
            fail("FD handoff without authenticated packet-path proof must not connect")
        } catch (_: IllegalStateException) { }
        assertEquals(1, engine.starts)
        assertEquals(1, engine.stops)
        assertEquals(
            NativeVpnSessionCoordinator.SessionState.Failed("Native VPN engine operation failed."),
            coordinator.state.value,
        )
    }

    @Test
    fun repeatedConnectDoesNotStartSecondEngineSession() = runTest {
        val engine = FakeEngine()
        val coordinator = NativeVpnSessionCoordinator(engine)
        coordinator.connect("{}")
        coordinator.connect("{}")
        assertEquals(1, engine.starts)
        assertEquals(0, engine.stops)
    }

    @Test
    fun changedConfigStopsPreviousSessionBeforeStartingReplacement() = runTest {
        val engine = FakeEngine()
        val coordinator = NativeVpnSessionCoordinator(engine)
        coordinator.connect("{\"outbounds\":[1]}")
        coordinator.connect("{\"outbounds\":[2]}")
        assertEquals(2, engine.starts)
        assertEquals(1, engine.stops)
        assertEquals(NativeVpnSessionCoordinator.SessionState.Connected, coordinator.state.value)
    }

    @Test
    fun failedStartAttemptsCleanupAndExposeRedactedFailureState() = runTest {
        val engine = FakeEngine(failStart = true)
        val coordinator = NativeVpnSessionCoordinator(engine)
        try {
            coordinator.connect("{}")
            fail("Expected engine startup failure")
        } catch (_: IllegalStateException) { }
        assertEquals(1, engine.stops)
        assertEquals(
            NativeVpnSessionCoordinator.SessionState.Failed("Native VPN engine operation failed."),
            coordinator.state.value,
        )
    }

    @Test
    fun failedStartupRollbackIsVisibleInRedactedSessionState() = runTest {
        val engine = FakeEngine(failStart = true).apply { failStop = true }
        val coordinator = NativeVpnSessionCoordinator(engine)

        try {
            coordinator.connect("{}")
            fail("Expected engine startup failure")
        } catch (_: IllegalStateException) { }

        assertEquals(1, engine.starts)
        assertEquals(1, engine.stops)
        assertEquals(
            NativeVpnSessionCoordinator.SessionState.Failed("Native VPN engine cleanup failed."),
            coordinator.state.value,
        )
    }

    @Test
    fun startTimeoutTriggersCleanupAndRedactedTimeoutState() = runTest {
        val engine = FakeEngine(startDelayMillis = 100)
        val coordinator = NativeVpnSessionCoordinator(engine, startTimeoutMillis = 10)
        try {
            coordinator.connect("{}")
            fail("Expected engine startup timeout")
        } catch (_: TimeoutCancellationException) { }
        assertEquals(1, engine.stops)
        assertEquals(
            NativeVpnSessionCoordinator.SessionState.Failed("Native VPN engine operation timed out."),
            coordinator.state.value,
        )
    }

    @Test
    fun failedStopPreventsReplacementAndKeepsRedactedFailedState() = runTest {
        val engine = FakeEngine()
        val coordinator = NativeVpnSessionCoordinator(engine)
        coordinator.connect("{\"outbounds\":[1]}")
        engine.failStop = true

        try {
            coordinator.connect("{\"outbounds\":[2]}")
            fail("A replacement must not start while the previous runtime cannot stop")
        } catch (_: IllegalStateException) { }

        assertEquals(1, engine.starts)
        assertEquals(1, engine.stops)
        assertEquals(
            NativeVpnSessionCoordinator.SessionState.Failed("Native VPN engine cleanup failed."),
            coordinator.state.value,
        )
    }

    @Test
    fun stopTimeoutPreventsReplacementAndReportsCleanupFailure() = runTest {
        val engine = FakeEngine(stopDelayMillis = 100)
        val coordinator = NativeVpnSessionCoordinator(engine, stopTimeoutMillis = 10)
        coordinator.connect("{\"outbounds\":[1]}")

        try {
            coordinator.connect("{\"outbounds\":[2]}")
            fail("A replacement must not start when previous-session stop times out")
        } catch (_: TimeoutCancellationException) { }

        assertEquals(1, engine.starts)
        assertEquals(1, engine.stops)
        assertEquals(
            NativeVpnSessionCoordinator.SessionState.Failed("Native VPN engine cleanup failed."),
            coordinator.state.value,
        )
    }

    @Test
    fun disconnectStopTimeoutLeavesSessionInCleanupFailureState() = runTest {
        val engine = FakeEngine(stopDelayMillis = 100)
        val coordinator = NativeVpnSessionCoordinator(engine, stopTimeoutMillis = 10)
        coordinator.connect("{}")

        try {
            coordinator.disconnect()
            fail("Disconnect must surface a bounded stop timeout")
        } catch (_: TimeoutCancellationException) { }

        assertEquals(1, engine.starts)
        assertEquals(1, engine.stops)
        assertEquals(
            NativeVpnSessionCoordinator.SessionState.Failed("Native VPN engine cleanup failed."),
            coordinator.state.value,
        )
    }

    @Test
    fun failedSessionRetryDoesNotStartReplacementWhenCleanupFails() = runTest {
        val engine = FakeEngine(failStart = true)
        val coordinator = NativeVpnSessionCoordinator(engine)

        try {
            coordinator.connect("{}")
            fail("Expected initial startup failure")
        } catch (_: IllegalStateException) { }

        engine.failStart = false
        engine.failStop = true
        try {
            coordinator.connect("{\"outbounds\":[1]}")
            fail("Replacement must not start when previous-session cleanup fails")
        } catch (_: IllegalStateException) { }

        assertEquals(1, engine.starts)
        assertEquals(2, engine.stops)
        assertEquals(
            NativeVpnSessionCoordinator.SessionState.Failed("Native VPN engine cleanup failed."),
            coordinator.state.value,
        )
    }

    @Test
    fun failedSessionCanRetryOnlyAfterCleanupSucceeds() = runTest {
        val engine = FakeEngine(failStart = true)
        val coordinator = NativeVpnSessionCoordinator(engine)

        try {
            coordinator.connect("{}")
            fail("Expected initial startup failure")
        } catch (_: IllegalStateException) { }

        engine.failStart = false
        coordinator.connect("{\"outbounds\":[1]}")

        assertEquals(2, engine.starts)
        assertEquals(2, engine.stops)
        assertEquals(NativeVpnSessionCoordinator.SessionState.Connected, coordinator.state.value)
    }

    @Test
    fun concurrentIdenticalConnectCallsCreateOnlyOneEngineSession() = runTest {
        val engine = GatedEngine()
        val coordinator = NativeVpnSessionCoordinator(engine)
        val first = launch { coordinator.connect("{}") }
        runCurrent()
        val second = launch { coordinator.connect("{}") }
        runCurrent()

        assertEquals(1, engine.starts)
        engine.allowStart.complete(Unit)
        first.join()
        second.join()

        assertEquals(1, engine.starts)
        assertEquals(0, engine.stops)
        assertEquals(NativeVpnSessionCoordinator.SessionState.Connected, coordinator.state.value)
    }

    @Test
    fun callerCancellationDuringDisconnectStillCompletesEngineCleanup() = runTest {
        val engine = GatedStopEngine()
        val coordinator = NativeVpnSessionCoordinator(engine)
        coordinator.connect("{}")

        val disconnect = launch { coordinator.disconnect() }
        runCurrent()
        assertEquals(1, engine.stops)

        disconnect.cancel()
        runCurrent()
        assertEquals(NativeVpnSessionCoordinator.SessionState.Disconnecting, coordinator.state.value)

        engine.allowStop.complete(Unit)
        disconnect.join()

        assertEquals(1, engine.stops)
        assertEquals(NativeVpnSessionCoordinator.SessionState.Disconnected, coordinator.state.value)
    }

    @Test
    fun callerCancellationDuringProfileReplacementLeavesStoppedStateAndSkipsReplacement() = runTest {
        val engine = GatedStopEngine()
        val coordinator = NativeVpnSessionCoordinator(engine)
        coordinator.connect("{\"outbounds\":[1]}")

        val replacement = launch { coordinator.connect("{\"outbounds\":[2]}") }
        runCurrent()
        assertEquals(1, engine.stops)

        replacement.cancel()
        runCurrent()
        engine.allowStop.complete(Unit)
        replacement.join()

        assertEquals(1, engine.starts)
        assertEquals(1, engine.stops)
        assertEquals(NativeVpnSessionCoordinator.SessionState.Disconnected, coordinator.state.value)
    }

    @Test
    fun disconnectWaitsForInFlightStartThenStopsTheSameSession() = runTest {
        val engine = GatedEngine()
        val coordinator = NativeVpnSessionCoordinator(engine)
        val connect = launch { coordinator.connect("{}") }
        runCurrent()
        val disconnect = launch { coordinator.disconnect() }
        runCurrent()

        assertEquals(1, engine.starts)
        assertEquals(0, engine.stops)
        engine.allowStart.complete(Unit)
        connect.join()
        disconnect.join()

        assertEquals(1, engine.starts)
        assertEquals(1, engine.stops)
        assertEquals(NativeVpnSessionCoordinator.SessionState.Disconnected, coordinator.state.value)
    }

    @Test
    fun callerCancellationDuringStartRunsNonCancellableCleanup() = runTest {
        val engine = BlockingEngine()
        val coordinator = NativeVpnSessionCoordinator(engine)
        val connectJob = launch { coordinator.connect("{}") }

        runCurrent()
        assertEquals(NativeVpnSessionCoordinator.SessionState.Connecting, coordinator.state.value)
        connectJob.cancelAndJoin()

        assertEquals(1, engine.starts)
        assertEquals(1, engine.stops)
        assertEquals(
            NativeVpnSessionCoordinator.SessionState.Failed("Native VPN engine operation was cancelled."),
            coordinator.state.value,
        )
    }

    @Test
    fun callerCancellationDuringFailedSessionRetryPreservesSuccessfulCleanup() = runTest {
        val engine = RetryGatedStopEngine()
        val coordinator = NativeVpnSessionCoordinator(engine)

        try {
            coordinator.connect("{}")
            fail("Expected initial startup failure")
        } catch (_: IllegalStateException) { }

        assertEquals(1, engine.starts)
        assertEquals(1, engine.stops)

        val retry = launch { coordinator.connect("{\"outbounds\":[1]}") }
        runCurrent()
        assertEquals(2, engine.stops)
        assertEquals(1, engine.starts)

        retry.cancel()
        runCurrent()
        engine.allowRetryStop.complete(Unit)
        retry.join()

        assertEquals(1, engine.starts)
        assertEquals(2, engine.stops)
        assertEquals(NativeVpnSessionCoordinator.SessionState.Disconnected, coordinator.state.value)
    }

    @Test
    fun cancellationDuringFailedSessionCleanupDoesNotInterruptEngineStop() = runTest {
        val engine = RetryCleanupEngine()
        val coordinator = NativeVpnSessionCoordinator(engine)

        try {
            coordinator.connect("{}")
            fail("Expected initial startup failure")
        } catch (_: IllegalStateException) { }

        assertEquals(1, engine.stops)
        assertEquals(
            NativeVpnSessionCoordinator.SessionState.Failed("Native VPN engine cleanup failed."),
            coordinator.state.value,
        )

        val retry = launch { coordinator.connect("{\"outbounds\":[1]}") }
        runCurrent()
        assertEquals(2, engine.stops)
        assertEquals(1, engine.starts)

        retry.cancel()
        runCurrent()
        assertEquals(2, engine.stops)

        engine.allowRetryCleanup.complete(Unit)
        retry.join()

        assertEquals(1, engine.starts)
        assertEquals(NativeVpnSessionCoordinator.SessionState.Disconnected, coordinator.state.value)
    }

    @Test
    fun oversizedConfigRejectedBeforeEngineStarts() = runTest {
        val engine = FakeEngine()
        val coordinator = NativeVpnSessionCoordinator(engine)
        try {
            coordinator.connect("x".repeat(NativeVpnSessionCoordinator.MAX_CONFIG_BYTES + 1))
            fail("Oversized config must be rejected")
        } catch (_: IllegalArgumentException) { }
        assertEquals(0, engine.starts)
        assertEquals(NativeVpnSessionCoordinator.SessionState.Disconnected, coordinator.state.value)
    }

    @Test
    fun multibyteConfigRejectedByUtf8ByteLimit() = runTest {
        val engine = FakeEngine()
        val coordinator = NativeVpnSessionCoordinator(engine)
        try {
            coordinator.connect("é".repeat(NativeVpnSessionCoordinator.MAX_CONFIG_BYTES / 2 + 1))
            fail("Oversized UTF-8 config must be rejected")
        } catch (_: IllegalArgumentException) { }
        assertEquals(0, engine.starts)
    }

    @Test
    fun emptyConfigRejectedBeforeEngineStarts() = runTest {
        val engine = FakeEngine()
        val coordinator = NativeVpnSessionCoordinator(engine)
        try {
            coordinator.connect(" ")
            fail("Empty config must be rejected")
        } catch (_: IllegalArgumentException) { }
        assertEquals(0, engine.starts)
        assertEquals(NativeVpnSessionCoordinator.SessionState.Disconnected, coordinator.state.value)
    }

    private class DegradedHealthEngine : NativeVpnEngine {
        var starts = 0
        var stops = 0
        var degradedNotifications = 0
        var healthy = false
        override val supportsHealthMonitoring: Boolean = true

        override suspend fun start(configJson: String): NativeVpnEngine.StartResult {
            starts++
            return NativeVpnEngine.StartResult.AuthenticatedPacketPathReady
        }

        override suspend fun isSessionHealthy(): Boolean = healthy

        override suspend fun markSessionUnhealthy() {
            degradedNotifications++
        }

        override suspend fun stop() {
            stops++
        }
    }

    private class TransientHealthFailureEngine : NativeVpnEngine {
        var starts = 0
        var stops = 0
        var healthChecks = 0
        override val supportsHealthMonitoring: Boolean = true

        override suspend fun start(configJson: String): NativeVpnEngine.StartResult {
            starts++
            return NativeVpnEngine.StartResult.AuthenticatedPacketPathReady
        }

        override suspend fun isSessionHealthy(): Boolean {
            healthChecks++
            return healthChecks > 1
        }

        override suspend fun stop() {
            stops++
        }
    }

    private class RecoveryExhaustionEngine : NativeVpnEngine {
        var starts = 0
        var stops = 0
        override val supportsHealthMonitoring: Boolean = true

        override suspend fun start(configJson: String): NativeVpnEngine.StartResult {
            starts++
            return NativeVpnEngine.StartResult.AuthenticatedPacketPathReady
        }

        // The packet-path health probe stays false even after each fresh start.
        override suspend fun isSessionHealthy(): Boolean = false

        override suspend fun stop() {
            stops++
        }
    }

    private class RecoveringEngine : NativeVpnEngine {
        var starts = 0
        var stops = 0
        override val supportsHealthMonitoring: Boolean = true

        override suspend fun start(configJson: String): NativeVpnEngine.StartResult {
            starts++
            return NativeVpnEngine.StartResult.AuthenticatedPacketPathReady
        }

        override suspend fun isSessionHealthy(): Boolean = starts >= 2

        override suspend fun stop() {
            stops++
        }
    }

    private class RetryGatedStopEngine : NativeVpnEngine {
        val allowRetryStop = CompletableDeferred<Unit>()
        var starts = 0
        var stops = 0

        override suspend fun start(configJson: String): NativeVpnEngine.StartResult {
            starts++
            if (starts == 1) error("simulated initial startup failure")
            return NativeVpnEngine.StartResult.AuthenticatedPacketPathReady
        }

        override suspend fun stop() {
            stops++
            if (stops == 2) allowRetryStop.await()
        }
    }

    private class RetryCleanupEngine : NativeVpnEngine {
        val allowRetryCleanup = CompletableDeferred<Unit>()
        var starts = 0
        var stops = 0

        override suspend fun start(configJson: String): NativeVpnEngine.StartResult {
            starts++
            if (starts == 1) error("simulated startup failure")
            return NativeVpnEngine.StartResult.AuthenticatedPacketPathReady
        }

        override suspend fun stop() {
            stops++
            if (stops == 1) error("simulated first cleanup failure")
            allowRetryCleanup.await()
        }
    }

    private class GatedStopEngine : NativeVpnEngine {
        val allowStop = CompletableDeferred<Unit>()
        var starts = 0
        var stops = 0

        override suspend fun start(configJson: String): NativeVpnEngine.StartResult {
            starts++
            return NativeVpnEngine.StartResult.AuthenticatedPacketPathReady
        }

        override suspend fun stop() {
            stops++
            allowStop.await()
        }
    }

    private class GatedEngine : NativeVpnEngine {
        val allowStart = CompletableDeferred<Unit>()
        var starts = 0
        var stops = 0

        override suspend fun start(configJson: String): NativeVpnEngine.StartResult {
            starts++
            allowStart.await()
            return NativeVpnEngine.StartResult.AuthenticatedPacketPathReady
        }

        override suspend fun stop() {
            stops++
        }
    }

    private class BlockingEngine : NativeVpnEngine {
        var starts = 0
        var stops = 0

        override suspend fun start(configJson: String): NativeVpnEngine.StartResult {
            starts++
            awaitCancellation()
        }

        override suspend fun stop() {
            stops++
        }
    }

    private class FakeEngine(
        var failStart: Boolean = false,
        private val startDelayMillis: Long = 0,
        private val stopDelayMillis: Long = 0,
        private val startResult: NativeVpnEngine.StartResult = NativeVpnEngine.StartResult.AuthenticatedPacketPathReady,
    ) : NativeVpnEngine {
        var starts = 0
        var stops = 0
        var failStop = false

        override suspend fun start(configJson: String): NativeVpnEngine.StartResult {
            starts++
            if (startDelayMillis > 0) delay(startDelayMillis)
            if (failStart) error("simulated start failure with private endpoint details")
            return startResult
        }

        override suspend fun stop() {
            stops++
            if (stopDelayMillis > 0) delay(stopDelayMillis)
            if (failStop) error("simulated stop failure with private endpoint details")
        }
    }
}


class NativeVpnConnectionSessionStateRegressionTest {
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
    fun cancelledConnectDoesNotHideCoordinatorFailure() {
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

    @Test
    fun disconnectWithoutCoordinatorPreservesExistingFailure() {
        val failure = NativeVpnConnectionSession.State.Failed(
            "Native VPN service disconnected.",
        )
        assertEquals(failure, stateAfterDisconnectWithoutCoordinator(failure))
    }

    @Test
    fun disconnectWithoutCoordinatorCanRemainDisconnectedWhenNoFailureExists() {
        assertEquals(
            NativeVpnConnectionSession.State.Disconnected,
            stateAfterDisconnectWithoutCoordinator(NativeVpnConnectionSession.State.Connecting),
        )
    }

}
