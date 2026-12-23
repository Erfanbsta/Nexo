package com.nexo.nativeapp.nativeengine

import java.io.IOException

/**
 * Explicit boundary for DNS delegated by the Xray protected-socket broker.
 *
 * Implementations must be bound to a selected physical Android Network (never the
 * VPN/default process resolver), preserve Android Private DNS behavior, enforce
 * query policy and a finite deadline, and return a complete DNS wire response.
 * The broker independently validates response size and correlation before sending.
 *
 * No production implementation is supplied yet: passing null to the broker keeps
 * D fail-closed. Do not implement this with InetAddress.getByName() or a global
 * resolver, which could recurse into the VPN or bypass network policy.
 */
internal fun interface NativePhysicalNetworkDnsResolver {
    @Throws(IOException::class)
    fun resolve(query: ByteArray): ByteArray
}
