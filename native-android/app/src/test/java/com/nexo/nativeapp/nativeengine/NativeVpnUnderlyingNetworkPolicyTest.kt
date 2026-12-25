package com.nexo.nativeapp.nativeengine

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NativeVpnUnderlyingNetworkPolicyTest {
    @Test
    fun requiresInternetCapability() {
        assertFalse(NativeVpnUnderlyingNetworkPolicy.isUsable(hasInternet = false, isValidated = true))
    }

    @Test
    fun requiresValidatedConnectivity() {
        assertFalse(NativeVpnUnderlyingNetworkPolicy.isUsable(hasInternet = true, isValidated = false))
    }

    @Test
    fun acceptsValidatedInternetNetwork() {
        assertTrue(NativeVpnUnderlyingNetworkPolicy.isUsable(hasInternet = true, isValidated = true))
    }
}
