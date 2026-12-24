package com.nexo.nativeapp.tunnel

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * STARTED means the engine and TUN are running. It does not claim that traffic
 * works; [Status.detail] carries the result of the server delay check.
 */
object TunnelState {
    enum class Phase { STOPPED, STARTING, STARTED, STOPPING, FAILED }

    data class Status(val phase: Phase = Phase.STOPPED, val detail: String = "")

    private val mutable = MutableStateFlow(Status())
    val status: StateFlow<Status> = mutable

    internal fun update(phase: Phase, detail: String = "") {
        mutable.value = Status(phase, detail)
    }
}
