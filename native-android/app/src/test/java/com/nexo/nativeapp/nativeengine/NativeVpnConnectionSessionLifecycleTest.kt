package com.nexo.nativeapp.nativeengine

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.fail
import org.junit.Test


class NativeVpnConnectionSessionLifecycleTest {
    @Test
    fun bindingTimeoutIsReportedAsSafeFailureRatherThanCallerCancellation() {
        assertEquals(
            NativeVpnConnectionSession.State.Failed(
                "Native VPN service binding timed out.",
            ),
            stateAfterBindingTimeout(),
        )
    }
}

class NativeVpnServiceBindingTimeoutTest {
    @Test
    fun bindingDeadlineIsReportedAsBindingFailure() = runTest {
        try {
            awaitServiceBinding(1) { awaitCancellation() }
            fail("Expected the binding-specific deadline to expire")
        } catch (failure: IllegalStateException) {
            assertEquals("Native VPN service binding timed out.", failure.message)
        }
    }

    @Test
    fun callerDeadlineIsNotTranslatedIntoBindingFailure() = runTest {
        try {
            withTimeout(1) {
                awaitServiceBinding(15_000) { awaitCancellation() }
            }
            fail("Expected the caller deadline to propagate")
        } catch (_: TimeoutCancellationException) {
            // The caller owns this deadline; it is not a platform bind failure.
        }
    }
}


class NativeVpnConsentCloseRaceTest {
    @Test
    fun sessionCloseCancelsPendingConsentRequest() = runTest {
        val closeSignal = CompletableDeferred<Unit>()
        var consentCancelled = false
        val request = launch {
            awaitConsentOrClose(
                requestConsent = {
                    try {
                        awaitCancellation()
                    } finally {
                        consentCancelled = true
                    }
                },
                closeSignal = closeSignal,
            )
        }

        runCurrent()
        closeSignal.complete(Unit)
        request.join()

        assertEquals(true, consentCancelled)
    }

    @Test
    fun consentResultWinsWhenReturnedBeforeSessionClose() = runTest {
        val closeSignal = CompletableDeferred<Unit>()
        val accepted = awaitConsentOrClose(
            requestConsent = { true },
            closeSignal = closeSignal,
        )

        assertEquals(true, accepted)
        assertEquals(false, closeSignal.isCompleted)
    }

    @Test
    fun sessionCloseReturnsClosedOutcomeWithoutLaunchingConsent() = runTest {
        val closeSignal = CompletableDeferred<Unit>()
        closeSignal.complete(Unit)
        var consentStarted = false

        val result = awaitConsentOrClose(
            requestConsent = {
                consentStarted = true
                awaitCancellation()
            },
            closeSignal = closeSignal,
        )

        assertEquals(null, result)
        assertEquals(false, consentStarted)
    }

    @Test
    fun callerCancellationCancelsPendingConsentRequest() = runTest {
        val closeSignal = CompletableDeferred<Unit>()
        var consentCancelled = false
        val request = launch {
            awaitConsentOrClose(
                requestConsent = {
                    try {
                        awaitCancellation()
                    } finally {
                        consentCancelled = true
                    }
                },
                closeSignal = closeSignal,
            )
        }

        runCurrent()
        request.cancelAndJoin()

        assertEquals(true, consentCancelled)
    }
}


class NativeVpnBindingCloseRaceTest {
    @Test
    fun sessionCloseCancelsPendingServiceBinding() = runTest {
        val closeSignal = CompletableDeferred<Unit>()
        var bindingCancelled = false
        val request = async {
            awaitBindingOrClose(closeSignal) {
                try {
                    awaitCancellation()
                } finally {
                    bindingCancelled = true
                }
            }
        }

        runCurrent()
        closeSignal.complete(Unit)

        assertEquals(null, request.await())
        assertEquals(true, bindingCancelled)
    }

    @Test
    fun successfulBindingResultWinsBeforeSessionClose() = runTest {
        val closeSignal = CompletableDeferred<Unit>()

        val service = awaitBindingOrClose(closeSignal) { "bound-service" }

        assertEquals("bound-service", service)
        assertEquals(false, closeSignal.isCompleted)
    }

    @Test
    fun preClosedSessionDoesNotStartServiceBinding() = runTest {
        val closeSignal = CompletableDeferred<Unit>()
        closeSignal.complete(Unit)
        var bindingStarted = false

        val service = awaitBindingOrClose(closeSignal) {
            bindingStarted = true
            "bound-service"
        }

        assertEquals(null, service)
        assertEquals(false, bindingStarted)
    }
}
