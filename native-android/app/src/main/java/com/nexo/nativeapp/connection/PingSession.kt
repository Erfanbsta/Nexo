package com.nexo.nativeapp.connection

import com.nexo.nativeapp.domain.ProfileReference
import com.nexo.nativeapp.nativeengine.NativeXrayOutboundLatencyTester
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.Job

/** Process-scoped ping results, so they survive moving between screens. */
internal class PingSession(
    private val tester: NativeXrayOutboundLatencyTester,
    private val scope: CoroutineScope,
) {
    data class State(
        /** Results of the running or last test. */
        val latencies: Map<String, Long> = emptyMap(),
        /** Results of the last finished test; used for sorting so rows do not jump mid-test. */
        val completed: Map<String, Long> = emptyMap(),
        val testing: Boolean = false,
        val cancelling: Boolean = false,
        val total: Int = 0,
    )

    private val mutableState = MutableStateFlow(State())
    private var testJob: Job? = null
    val state: StateFlow<State> = mutableState.asStateFlow()

    /** One tap starts a test; a second tap requests cancellation. */
    fun toggleTest(targets: List<ProfileReference>) {
        if (mutableState.value.testing) {
            if (!mutableState.value.cancelling) {
                mutableState.value = mutableState.value.copy(cancelling = true)
                testJob?.cancel(CancellationException("Ping test cancelled by user."))
            }
            return
        }
        if (targets.isEmpty()) return
        mutableState.value = State(completed = mutableState.value.completed, testing = true, total = targets.size)
        testJob = scope.launch {
            try {
                val results = tester.measure(targets) { partial ->
                    mutableState.value = mutableState.value.copy(latencies = partial)
                }
                mutableState.value = mutableState.value.copy(latencies = results, completed = results)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                // Keep the partial results; the tester already marks failed servers.
            } finally {
                mutableState.value = mutableState.value.copy(testing = false, cancelling = false)
                testJob = null
            }
        }
    }
}
