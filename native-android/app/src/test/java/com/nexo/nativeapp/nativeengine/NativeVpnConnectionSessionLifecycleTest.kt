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
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test


class NativeVpnConnectionSessionLifecycleTest {
    @Test
    fun failedPreparationWithoutCoordinatorCanReleaseServiceBinding() {
        assertEquals(false, shouldStopEngineBeforeUnbind(coordinatorPresent = false))
    }

    @Test
    fun createdCoordinatorMustConfirmEngineStopBeforeUnbinding() {
        assertEquals(true, shouldStopEngineBeforeUnbind(coordinatorPresent = true))
    }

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

class NativeVpnCoordinatorStateBridgeTest {
    @Test
    fun mirrorsEveryCoordinatorStateIncludingTerminalRecoveryFailure() {
        assertEquals(NativeVpnConnectionSession.State.Disconnected, stateFromCoordinatorState(NativeVpnSessionCoordinator.SessionState.Disconnected))
        assertEquals(NativeVpnConnectionSession.State.Connecting, stateFromCoordinatorState(NativeVpnSessionCoordinator.SessionState.Connecting))
        assertEquals(NativeVpnConnectionSession.State.Connected, stateFromCoordinatorState(NativeVpnSessionCoordinator.SessionState.Connected))
        assertEquals(NativeVpnConnectionSession.State.Disconnecting, stateFromCoordinatorState(NativeVpnSessionCoordinator.SessionState.Disconnecting))
        assertEquals(
            NativeVpnConnectionSession.State.Failed("Native VPN could not recover after network or runtime loss."),
            stateFromCoordinatorState(NativeVpnSessionCoordinator.SessionState.Failed("Native VPN could not recover after network or runtime loss.")),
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

class NativeVpnBindingCancellationPropagationTest {
    @Test
    fun callerCancellationCancelsPendingBindingAndPropagates() = runTest {
        val closeSignal = CompletableDeferred<Unit>()
        var bindingCancelled = false
        val request = launch {
            awaitBindingOrClose(closeSignal) {
                try {
                    awaitCancellation()
                } finally {
                    bindingCancelled = true
                }
            }
        }

        runCurrent()
        request.cancelAndJoin()

        assertEquals(true, bindingCancelled)
    }

    @Test
    fun bindingFailurePropagatesWhenSessionRemainsOpen() = runTest {
        val closeSignal = CompletableDeferred<Unit>()
        val expected = IllegalStateException("simulated bind failure")

        try {
            awaitBindingOrClose(closeSignal) { throw expected }
            fail("Expected the platform binding failure to propagate")
        } catch (actual: IllegalStateException) {
            assertEquals(expected::class.java, actual::class.java)
            assertEquals(expected.message, actual.message)
        }
    }
}

class NativeVpnConnectionSessionFailureStateTest {
    @Test
    fun cancelledConnectPreservesExistingServiceFailure() {
        val failure = NativeVpnConnectionSession.State.Failed("service lost")

        assertEquals(
            failure,
            stateAfterCancelledConnect(
                currentState = failure,
                coordinatorState = NativeVpnSessionCoordinator.SessionState.Disconnected,
            ),
        )
    }

    @Test
    fun cancelledConnectReportsCleanupFailureWhenCoordinatorCannotStop() {
        assertEquals(
            NativeVpnConnectionSession.State.Failed(
                "Native VPN engine cleanup could not be confirmed.",
            ),
            stateAfterCancelledConnect(
                currentState = NativeVpnConnectionSession.State.Connecting,
                coordinatorState = NativeVpnSessionCoordinator.SessionState.Failed("cleanup failed"),
            ),
        )
    }

    @Test
    fun ordinaryCancellationReturnsToDisconnectedOnlyWhenNoFailureExists() {
        assertEquals(
            NativeVpnConnectionSession.State.Disconnected,
            stateAfterCancelledConnect(
                currentState = NativeVpnConnectionSession.State.Connecting,
                coordinatorState = NativeVpnSessionCoordinator.SessionState.Disconnected,
            ),
        )
    }

    @Test
    fun failedConnectDoesNotOverwriteMoreSpecificServiceFailure() {
        val failure = NativeVpnConnectionSession.State.Failed("service disconnected")

        assertEquals(failure, stateAfterFailedConnect(failure))
    }

    @Test
    fun missingCoordinatorDoesNotEraseAnExistingFailure() {
        val failure = NativeVpnConnectionSession.State.Failed("cleanup uncertain")

        assertEquals(failure, stateAfterDisconnectWithoutCoordinator(failure))
    }
}

class NativeVpnBindingTimeoutCleanupTest {
    @Test
    fun platformBindingDeadlineCancelsThePendingCallbackWait() = runTest {
        var bindWaitCancelled = false

        try {
            awaitServiceBinding(1) {
                try {
                    awaitCancellation()
                } finally {
                    bindWaitCancelled = true
                }
            }
            fail("Expected the binding-specific deadline to expire")
        } catch (failure: IllegalStateException) {
            assertEquals("Native VPN service binding timed out.", failure.message)
        }

        assertTrue(bindWaitCancelled)
    }
}
