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

    /**
     * API 24+ callbacks identify the app's default network, but onLost/onUnavailable
     * may not carry a replacement. Never fall back to the first arbitrary network:
     * prefer a validated callback/default, retain a still-valid previous underlay,
     * and use a replacement only when it is unambiguous.
     */
    fun <T : Any> selectForDefaultNetworkCallback(
        callbackNetwork: T?,
        activeNetwork: T?,
        previousUnderlay: T?,
        eligiblePhysicalNetworks: List<T>,
    ): T? =
        callbackNetwork?.takeIf(eligiblePhysicalNetworks::contains)
            ?: activeNetwork?.takeIf(eligiblePhysicalNetworks::contains)
            ?: previousUnderlay?.takeIf(eligiblePhysicalNetworks::contains)
            ?: eligiblePhysicalNetworks.singleOrNull()
}
