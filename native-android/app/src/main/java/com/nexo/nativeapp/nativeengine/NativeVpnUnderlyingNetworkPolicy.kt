package com.nexo.nativeapp.nativeengine

/** Pure eligibility gate for selecting a validated physical network as VPN underlay. */
internal object NativeVpnUnderlyingNetworkPolicy {
    /** A VPN must never be selected as the physical underlay of another VPN. */
    fun isEligiblePhysicalNetwork(
        hasInternet: Boolean,
        isValidated: Boolean,
        isVpnTransport: Boolean,
    ): Boolean = hasInternet && isValidated && !isVpnTransport
}
