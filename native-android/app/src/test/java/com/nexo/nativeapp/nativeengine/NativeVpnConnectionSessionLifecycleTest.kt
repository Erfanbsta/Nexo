package com.nexo.nativeapp.nativeengine

import org.junit.Assert.assertEquals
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
