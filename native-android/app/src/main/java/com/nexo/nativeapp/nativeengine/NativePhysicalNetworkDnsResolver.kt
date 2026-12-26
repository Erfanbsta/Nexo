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
 * AndroidPhysicalNetworkDnsResolver is the concrete implementation. It must be
 * explicitly owned by the Native service and injected into the broker; until that
 * lifecycle wiring exists, passing null keeps D fail-closed. Never implement this
 * with process-global InetAddress resolution, which could recurse into the VPN.
 */
internal fun interface NativePhysicalNetworkDnsResolver : java.io.Closeable {
    @Throws(IOException::class)
    fun resolve(query: ByteArray): ByteArray

    override fun close() = Unit
}
