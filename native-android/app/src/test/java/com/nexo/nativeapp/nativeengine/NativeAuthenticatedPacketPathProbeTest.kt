package com.nexo.nativeapp.nativeengine

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.net.SocketTimeoutException

class NativeAuthenticatedPacketPathProbeTest {
    @Test
    fun onlyExpectedNoContentResponseProvesPacketPath() = runTest {
        var requestedUrl: java.net.URL? = null
        val probe = NativeAuthenticatedPacketPathProbe(request = { url ->
            requestedUrl = url
            204
        })

        assertEquals(
            NativeAuthenticatedPacketPathProbe.Result.AuthenticatedPacketPathReady,
            probe.verify(),
        )
        assertEquals(
            "https://connectivitycheck.gstatic.com/generate_204",
            requestedUrl?.toString(),
        )
    }

    @Test
    fun redirectsAndOtherSuccessfulStatusesDoNotProvePacketPath() = runTest {
        for (status in listOf(200, 301, 302, 403, 500)) {
            val probe = NativeAuthenticatedPacketPathProbe(request = { status })
            assertEquals(
                NativeAuthenticatedPacketPathProbe.Result.UnverifiedHttpResponse(status),
                probe.verify(),
            )
        }
    }

    @Test
    fun timeoutIsReportedAsUnverified() = runTest {
        val probe = NativeAuthenticatedPacketPathProbe(
            request = { throw SocketTimeoutException("private network detail") },
        )

        assertEquals(NativeAuthenticatedPacketPathProbe.Result.TimedOut, probe.verify())
    }

    @Test
    fun ioFailureIsRedacted() = runTest {
        val probe = NativeAuthenticatedPacketPathProbe(
            request = { throw IOException("server credentials or endpoint details") },
        )

        assertEquals(NativeAuthenticatedPacketPathProbe.Result.Unavailable, probe.verify())
    }

    @Test
    fun unexpectedFailureIsRedacted() = runTest {
        val probe = NativeAuthenticatedPacketPathProbe(
            request = { throw IllegalStateException("sensitive process output") },
        )

        assertEquals(NativeAuthenticatedPacketPathProbe.Result.Unavailable, probe.verify())
    }

    @Test
    fun cancellationIsNotConvertedIntoProbeFailure() = runTest {
        val probe = NativeAuthenticatedPacketPathProbe(
            request = { throw CancellationException("cancelled") },
        )

        try {
            probe.verify()
            throw AssertionError("Cancellation must propagate.")
        } catch (_: CancellationException) {
            assertTrue(true)
        }
    }

    @Test
    fun onlyAuthenticatedProbeSuccessMapsToEngineReady() = runTest {
        val ready = NativeAuthenticatedPacketPathProbe(request = { 204 })
            .verifyEngineReadiness()
        val rejected = NativeAuthenticatedPacketPathProbe(request = { 200 })
            .verifyEngineReadiness()
        val timedOut = NativeAuthenticatedPacketPathProbe(
            request = { throw SocketTimeoutException() },
        ).verifyEngineReadiness()
        val unavailable = NativeAuthenticatedPacketPathProbe(
            request = { throw IOException() },
        ).verifyEngineReadiness()

        assertEquals(
            NativeVpnEngine.StartResult.AuthenticatedPacketPathReady,
            ready,
        )
        assertEquals(
            NativeVpnEngine.StartResult.AwaitingPacketPathProbe,
            rejected,
        )
        assertEquals(
            NativeVpnEngine.StartResult.AwaitingPacketPathProbe,
            timedOut,
        )
        assertEquals(
            NativeVpnEngine.StartResult.AwaitingPacketPathProbe,
            unavailable,
        )
    }

    @Test
    fun timeoutsAreBounded() {
        try {
            NativeAuthenticatedPacketPathProbe(connectTimeoutMillis = 0)
            throw AssertionError("Zero timeout must be rejected.")
        } catch (_: IllegalArgumentException) { }

        try {
            NativeAuthenticatedPacketPathProbe(readTimeoutMillis = 15_001)
            throw AssertionError("Timeout above the maximum must be rejected.")
        } catch (_: IllegalArgumentException) { }
    }
}
