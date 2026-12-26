package com.nexo.nativeapp.nativeengine

import java.io.IOException

/**
 * Explicit boundary for system DNS lookups made by the in-process libXray runtime
 * (and the transitional protected-socket broker).
 *
 * Implementations must resolve on a selected physical Android Network, preserve
 * Android Private DNS behavior, enforce query policy and a finite deadline, and
 * return a complete DNS wire response. The libXray loopback bridge owns and closes
 * the resolver for the lifetime of the VPN session. Never use process-global
 * InetAddress resolution here, which could recurse into the VPN.
 */
internal fun interface NativePhysicalNetworkDnsResolver : java.io.Closeable {
    @Throws(IOException::class)
    fun resolve(query: ByteArray): ByteArray

    override fun close() = Unit
}
