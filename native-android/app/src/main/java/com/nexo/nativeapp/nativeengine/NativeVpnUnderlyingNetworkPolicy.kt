package com.nexo.nativeapp.nativeengine

/** Pure eligibility gate for choosing an Android default network as VPN underlay. */
internal object NativeVpnUnderlyingNetworkPolicy {
    fun isUsable(hasInternet: Boolean, isValidated: Boolean): Boolean =
        hasInternet && isValidated

    /** DNS may only use a validated physical network, never another VPN as its underlay. */
    fun isEligiblePhysicalDnsNetwork(
        hasInternet: Boolean,
        isValidated: Boolean,
        isVpnTransport: Boolean,
    ): Boolean = hasInternet && isValidated && !isVpnTransport
}
