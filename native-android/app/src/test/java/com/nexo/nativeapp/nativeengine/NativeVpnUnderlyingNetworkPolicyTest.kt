package com.nexo.nativeapp.nativeengine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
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
    @Test
    fun api23SelectionUsesActivePhysicalDefaultNotCallbackArrivalOrder() {
        val selected = NativeVpnUnderlyingNetworkPolicy.selectForAllNetworkCallback(
            activeNetwork = "wifi-default",
            activeNetworkIsVpn = false,
            previousUnderlay = null,
            eligiblePhysicalNetworks = listOf("wifi-default", "cellular-non-default"),
        )

        assertEquals("wifi-default", selected)
    }

    @Test
    fun api23SelectionRetainsPreviousUnderlayWhenVpnBecomesActive() {
        val selected = NativeVpnUnderlyingNetworkPolicy.selectForAllNetworkCallback(
            activeNetwork = "vpn",
            activeNetworkIsVpn = true,
            previousUnderlay = "wifi-default",
            eligiblePhysicalNetworks = listOf("wifi-default", "cellular"),
        )

        assertEquals("wifi-default", selected)
    }

    @Test
    fun api23SelectionUsesReplacementOnlyWhenSinglePhysicalNetworkIsEligible() {
        val selected = NativeVpnUnderlyingNetworkPolicy.selectForAllNetworkCallback(
            activeNetwork = "vpn",
            activeNetworkIsVpn = true,
            previousUnderlay = "lost-wifi",
            eligiblePhysicalNetworks = listOf("cellular"),
        )

        assertEquals("cellular", selected)
    }

    @Test
    fun api23SelectionFailsClosedWhenReplacementUnderlayIsAmbiguous() {
        val selected = NativeVpnUnderlyingNetworkPolicy.selectForAllNetworkCallback(
            activeNetwork = "vpn",
            activeNetworkIsVpn = true,
            previousUnderlay = "lost-wifi",
            eligiblePhysicalNetworks = listOf("cellular", "ethernet"),
        )

        assertNull(selected)
    }

    @Test
    fun api23SelectionDoesNotFallbackToAnArbitraryNetworkWhenActiveDefaultIsUnknown() {
        val selected = NativeVpnUnderlyingNetworkPolicy.selectForAllNetworkCallback(
            activeNetwork = null,
            activeNetworkIsVpn = false,
            previousUnderlay = null,
            eligiblePhysicalNetworks = listOf("wifi", "cellular"),
        )

        assertNull(selected)
    }

}
