package com.nexo.nativeapp.nativeengine

/** Pure eligibility gate for selecting a validated physical network as VPN underlay. */
internal object NativeVpnUnderlyingNetworkPolicy {
    /** A VPN must never be selected as the physical underlay of another VPN. */
    fun isEligiblePhysicalNetwork(
        hasInternet: Boolean,
        isValidated: Boolean,
        isVpnTransport: Boolean,
    ): Boolean = hasInternet && isValidated && !isVpnTransport

    /**
     * API 23 has only all-network callbacks, not a default-network callback.
     * Never promote whichever network happened to emit onAvailable into the VPN
     * underlay. Prefer the actual active physical default; once Android reports
     * the VPN itself as active, retain the last validated underlay or select a
     * replacement only when exactly one eligible physical network remains.
     */
    fun <T : Any> selectForAllNetworkCallback(
        activeNetwork: T?,
        activeNetworkIsVpn: Boolean,
        previousUnderlay: T?,
        eligiblePhysicalNetworks: List<T>,
    ): T? = if (!activeNetworkIsVpn) {
        activeNetwork?.takeIf(eligiblePhysicalNetworks::contains)
    } else {
        previousUnderlay?.takeIf(eligiblePhysicalNetworks::contains)
            ?: eligiblePhysicalNetworks.singleOrNull()
    }
}
