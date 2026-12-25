package com.nexo.nativeapp.nativeengine

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NativeVpnUnderlyingNetworkPolicyTest {
    @Test
    fun rejectsNetworkWithoutInternetCapability() {
        assertFalse(
            NativeVpnUnderlyingNetworkPolicy.isEligiblePhysicalNetwork(
                hasInternet = false,
                isValidated = true,
                isVpnTransport = false,
            ),
        )
    }

    @Test
    fun rejectsNetworkWithoutValidation() {
        assertFalse(
            NativeVpnUnderlyingNetworkPolicy.isEligiblePhysicalNetwork(
                hasInternet = true,
                isValidated = false,
                isVpnTransport = false,
            ),
        )
    }

    @Test
    fun rejectsVpnTransportEvenWhenInternetIsValidated() {
        assertFalse(
            NativeVpnUnderlyingNetworkPolicy.isEligiblePhysicalNetwork(
                hasInternet = true,
                isValidated = true,
                isVpnTransport = true,
            ),
        )
    }

    @Test
    fun rejectsVpnTransportWhenOtherCapabilitiesAreMissingToo() {
        assertFalse(
            NativeVpnUnderlyingNetworkPolicy.isEligiblePhysicalNetwork(
                hasInternet = false,
                isValidated = false,
                isVpnTransport = true,
            ),
        )
    }

    @Test
    fun acceptsValidatedPhysicalInternetNetwork() {
        assertTrue(
            NativeVpnUnderlyingNetworkPolicy.isEligiblePhysicalNetwork(
                hasInternet = true,
                isValidated = true,
                isVpnTransport = false,
            ),
        )
    }
}
