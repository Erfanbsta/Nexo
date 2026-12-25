package com.nexo.nativeapp.nativeengine

/** Pure eligibility gate for choosing an Android default network as VPN underlay. */
internal object NativeVpnUnderlyingNetworkPolicy {
    fun isUsable(hasInternet: Boolean, isValidated: Boolean): Boolean =
        hasInternet && isValidated
}
