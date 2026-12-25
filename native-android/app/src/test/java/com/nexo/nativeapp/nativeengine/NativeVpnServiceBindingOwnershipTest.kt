package com.nexo.nativeapp.nativeengine

import org.junit.Assert.assertEquals
import org.junit.Test

class NativeVpnServiceBindingOwnershipTest {
    @Test
    fun activeConnectionAcceptsItsOwnCallback() {
        val connection = Any()

        assertEquals(
            true,
            shouldHandleServiceBindingCallback(
                activeConnection = connection,
                callbackConnection = connection,
                isBound = true,
            ),
        )
    }

    @Test
    fun obsoleteConnectionCallbackCannotMutateCurrentOwner() {
        val currentConnection = Any()
        val obsoleteConnection = Any()

        assertEquals(
            false,
            shouldHandleServiceBindingCallback(
                activeConnection = currentConnection,
                callbackConnection = obsoleteConnection,
                isBound = true,
            ),
        )
    }

    @Test
    fun callbackIsIgnoredAfterOwnerWasReleased() {
        val connection = Any()

        assertEquals(
            false,
            shouldHandleServiceBindingCallback(
                activeConnection = connection,
                callbackConnection = connection,
                isBound = false,
            ),
        )
    }
}
