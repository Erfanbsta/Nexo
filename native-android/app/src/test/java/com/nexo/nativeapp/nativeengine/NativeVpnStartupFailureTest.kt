package com.nexo.nativeapp.nativeengine

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.TimeoutCancellationException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import java.io.IOException
import java.net.SocketTimeoutException

class NativeVpnStartupFailureTest {
    @Test
    fun eachStartupStageProducesAnActionableRedactedMessage() {
        val stages = NativeVpnStartupFailure.Stage.entries
        stages.forEach { stage ->
            val failure = NativeVpnStartupFailure.from(
                stage,
                IOException("secret.example:443 uuid=private-credential"),
            )
            assertEquals(stage, failure.stage)
            assertFalse(failure.safeMessage.contains("secret.example"))
            assertFalse(failure.safeMessage.contains("private-credential"))
            assertFalse(failure.safeMessage.contains("443"))
            assertFalse(failure.safeMessage.contains("IOException"))
        }
    }

    @Test
    fun timeoutAndSecurityFailuresAreClassifiedWithoutRawMessages() {
        val timeout = NativeVpnStartupFailure.from(
            NativeVpnStartupFailure.Stage.PACKET_PATH_PROBE,
            SocketTimeoutException("secret endpoint"),
        )
        assertEquals(NativeVpnStartupFailure.Reason.TIMEOUT, timeout.reason)
        assertFalse(timeout.safeMessage.contains("secret endpoint"))

        val security = NativeVpnStartupFailure.from(
            NativeVpnStartupFailure.Stage.SOCKET_PROTECTION,
            SecurityException("private package detail"),
        )
        assertEquals(NativeVpnStartupFailure.Reason.SECURITY, security.reason)
        assertFalse(security.safeMessage.contains("private package detail"))
    }

    @Test
    fun coroutineTimeoutAndCallerCancellationBothPropagate() = runBlocking {
        val timeoutFailure = try {
            withTimeout(1) { delay(50) }
            throw AssertionError("Expected coroutine timeout.")
        } catch (failure: TimeoutCancellationException) {
            failure
        }
        try {
            NativeVpnStartupFailure.from(
                NativeVpnStartupFailure.Stage.LIBXRAY_START,
                timeoutFailure,
            )
            throw AssertionError("Coordinator timeout must propagate.")
        } catch (_: TimeoutCancellationException) {
            // The coordinator owns this deadline; do not convert it to an engine error.
        }

        try {
            NativeVpnStartupFailure.from(
                NativeVpnStartupFailure.Stage.LIBXRAY_START,
                CancellationException("caller cancellation"),
            )
            throw AssertionError("Caller cancellation must propagate.")
        } catch (_: CancellationException) {
            // Expected: caller cancellation is not a startup failure.
        }
    }

    @Test
    fun exceptionMessageIncludesOnlySafeStartupStageAndReason() {
        val failure = NativeVpnStartupFailure.from(
            NativeVpnStartupFailure.Stage.PHYSICAL_NETWORK,
            IOException("private.example:443 token=do-not-log"),
        )
        assertEquals(
            "Native VPN startup failed (stage=PHYSICAL_NETWORK, reason=UNAVAILABLE).",
            failure.message,
        )
        assertFalse(failure.message.orEmpty().contains("private.example"))
        assertFalse(failure.message.orEmpty().contains("do-not-log"))
    }

    @Test
    fun packetPathOutcomesHaveDistinctSafeMessages() {
        val timeout = NativeVpnStartupFailure(
            NativeVpnStartupFailure.Stage.PACKET_PATH_PROBE,
            NativeVpnStartupFailure.Reason.TIMEOUT,
        )
        val rejected = NativeVpnStartupFailure(
            NativeVpnStartupFailure.Stage.PACKET_PATH_PROBE,
            NativeVpnStartupFailure.Reason.REJECTED_RESPONSE,
        )
        val unavailable = NativeVpnStartupFailure(
            NativeVpnStartupFailure.Stage.PACKET_PATH_PROBE,
            NativeVpnStartupFailure.Reason.UNAVAILABLE,
        )

        assertFalse(timeout.safeMessage == rejected.safeMessage)
        assertFalse(rejected.safeMessage == unavailable.safeMessage)
        assertFalse(timeout.safeMessage == unavailable.safeMessage)
    }
}
