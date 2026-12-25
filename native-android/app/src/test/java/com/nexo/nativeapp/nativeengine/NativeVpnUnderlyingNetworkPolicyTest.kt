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

    @Test
    fun physicalDnsRejectsVpnTransportEvenWhenValidated() {
        assertFalse(
            NativeVpnUnderlyingNetworkPolicy.isEligiblePhysicalDnsNetwork(
                hasInternet = true,
                isValidated = true,
                isVpnTransport = true,
            ),
        )
    }

    @Test
    fun physicalDnsRequiresInternetAndValidation() {
        assertFalse(
            NativeVpnUnderlyingNetworkPolicy.isEligiblePhysicalDnsNetwork(
                hasInternet = false,
                isValidated = true,
                isVpnTransport = false,
            ),
        )
        assertFalse(
            NativeVpnUnderlyingNetworkPolicy.isEligiblePhysicalDnsNetwork(
                hasInternet = true,
                isValidated = false,
                isVpnTransport = false,
            ),
        )
    }

    @Test
    fun physicalDnsAcceptsValidatedNonVpnNetwork() {
        assertTrue(
            NativeVpnUnderlyingNetworkPolicy.isEligiblePhysicalDnsNetwork(
                hasInternet = true,
                isValidated = true,
                isVpnTransport = false,
            ),
        )
    }
}
