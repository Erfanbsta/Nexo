package com.nexo.nativeapp.nativeengine

import kotlinx.coroutines.test.runTest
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
    fun repeatedConnectDoesNotStartSecondEngineSession() = runTest {
        val engine = FakeEngine()
        val coordinator = NativeVpnSessionCoordinator(engine)
        coordinator.connect("{}")
        coordinator.connect("{}")
        assertEquals(1, engine.starts)
    }

    @Test
    fun failedStartAttemptsCleanupAndExposeSafeFailureState() = runTest {
        val engine = FakeEngine(failStart = true)
        val coordinator = NativeVpnSessionCoordinator(engine)
        try {
            coordinator.connect("{}")
            fail("Expected engine startup failure")
        } catch (_: IllegalStateException) { }
        assertEquals(1, engine.stops)
        assertEquals(NativeVpnSessionCoordinator.SessionState.Failed("Native VPN engine operation failed."), coordinator.state.value)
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

    private class FakeEngine(private val failStart: Boolean = false) : NativeVpnEngine {
        var starts = 0
        var stops = 0
        override suspend fun start(configJson: String) {
            starts++
            if (failStart) error("simulated start failure")
        }
        override suspend fun stop() { stops++ }
    }
}
