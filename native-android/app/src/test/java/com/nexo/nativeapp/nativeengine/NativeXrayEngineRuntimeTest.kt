package com.nexo.nativeapp.nativeengine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.FileDescriptor

class NativeXrayEngineRuntimeTest {
    @Test
    fun startsXrayBeforeForwarderAndStopsInReverseOrder() {
        val events = mutableListOf<String>()
        val xray = FakeXray(events)
        val tun = FakeTun(events)
        val runtime = NativeXrayEngineRuntime(xray, tun)

        assertTrue(runtime.start(sessionConfig(), FakeBroker(), FileDescriptor()))
        assertEquals(listOf("xray.start", "tun.start"), events)
        assertTrue(runtime.stop())
        assertEquals(listOf("xray.start", "tun.start", "tun.stop", "xray.stop"), events)
    }

    @Test
    fun failedForwarderStartRollsBackXrayOnlyAfterForwarderCleanup() {
        val events = mutableListOf<String>()
        val xray = FakeXray(events)
        val tun = FakeTun(events, startResult = false)
        val runtime = NativeXrayEngineRuntime(xray, tun)

        assertFalse(runtime.start(sessionConfig(), FakeBroker(), FileDescriptor()))
        assertEquals(listOf("xray.start", "tun.start", "tun.stop", "xray.stop"), events)
    }

    @Test
    fun failedForwarderCleanupKeepsXrayRunningForSafeRetry() {
        val events = mutableListOf<String>()
        val xray = FakeXray(events)
        val tun = FakeTun(events, startResult = false, stopResult = false)
        val runtime = NativeXrayEngineRuntime(xray, tun)

        assertTrue(runCatching { runtime.start(sessionConfig(), FakeBroker(), FileDescriptor()) }.isFailure)
        assertEquals(listOf("xray.start", "tun.start", "tun.stop", "tun.stop"), events)
        assertFalse(runtime.stop())
        assertEquals("tun.stop", events.last())
    }

    @Test
    fun unexpectedXrayExitStopsForwarderAndReportsCleanupResult() {
        val events = mutableListOf<String>()
        val xray = FakeXray(events)
        val tun = FakeTun(events)
        val runtime = NativeXrayEngineRuntime(xray, tun)
        var reported: Triple<NativeXrayEngineRuntime.Component, Int, Boolean>? = null

        assertTrue(runtime.start(sessionConfig(), FakeBroker(), FileDescriptor()) { component, code, cleaned ->
            reported = Triple(component, code, cleaned)
        })
        xray.exitCallback?.invoke(23)

        assertEquals(listOf("xray.start", "tun.start", "tun.stop"), events)
        assertEquals(Triple(NativeXrayEngineRuntime.Component.XRAY, 23, true), reported)
    }

    @Test
    fun unexpectedForwarderExitStopsXrayAndReportsCleanupResult() {
        val events = mutableListOf<String>()
        val xray = FakeXray(events)
        val tun = FakeTun(events)
        val runtime = NativeXrayEngineRuntime(xray, tun)
        var reported: Triple<NativeXrayEngineRuntime.Component, Int, Boolean>? = null

        assertTrue(runtime.start(sessionConfig(), FakeBroker(), FileDescriptor()) { component, code, cleaned ->
            reported = Triple(component, code, cleaned)
        })
        tun.exitCallback?.invoke(19)

        assertEquals(listOf("xray.start", "tun.start", "xray.stop"), events)
        assertEquals(Triple(NativeXrayEngineRuntime.Component.TUN2SOCKS, 19, true), reported)
    }

    private fun sessionConfig() = NativeXraySessionConfig("{}", 20_001, "user", "password", 1500)

    private class FakeBroker : NativeXraySocketProtectionBroker {
        var closed = false
        override fun awaitVerified() = true
        override fun configureXrayEnvironment(environment: MutableMap<String, String>) {
            environment["FLUTTER_VLESS_PROTECT_SOCKET"] = "test-socket"
        }
        override fun close() { closed = true }
    }

    private class FakeXray(
        private val events: MutableList<String>,
        private val startResult: Boolean = true,
        private val stopResult: Boolean = true,
    ) : NativeXrayProcessRuntime {
        var exitCallback: ((Int) -> Unit)? = null
        override fun start(
            sessionConfig: NativeXraySessionConfig,
            broker: NativeXraySocketProtectionBroker,
            ownsGeneration: () -> Boolean,
            onUnexpectedExit: (Int) -> Unit,
        ): Boolean {
            events += "xray.start"
            exitCallback = onUnexpectedExit
            return startResult
        }
        override fun stop(): Boolean {
            events += "xray.stop"
            return stopResult
        }
    }

    private class FakeTun(
        private val events: MutableList<String>,
        private val startResult: Boolean = true,
        private val stopResult: Boolean = true,
    ) : NativeTun2SocksRuntime {
        var exitCallback: ((Int) -> Unit)? = null
        override fun start(
            tunFileDescriptor: FileDescriptor,
            sessionConfig: NativeXraySessionConfig,
            ownsGeneration: () -> Boolean,
            onUnexpectedExit: (Int) -> Unit,
        ): Boolean {
            events += "tun.start"
            exitCallback = onUnexpectedExit
            return startResult
        }
        override fun stop(): Boolean {
            events += "tun.stop"
            return stopResult
        }
    }
}
