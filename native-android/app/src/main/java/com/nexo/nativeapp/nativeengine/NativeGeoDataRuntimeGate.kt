package com.nexo.nativeapp.nativeengine

/**
 * Serializes the brief GeoData pair-publication window against VPN session ownership.
 * Downloads run outside the gate; a connect request cannot begin halfway through a swap.
 */
internal interface NativeGeoDataRuntimeGate {
    fun <T> whileStopped(block: () -> T): T
}

internal object NativeVpnGeoDataRuntimeGate : NativeGeoDataRuntimeGate {
    private val lock = Any()
    @Volatile private var active = false

    override fun <T> whileStopped(block: () -> T): T = synchronized(lock) {
        check(!active) { "GeoData can only be replaced while the VPN runtime is stopped." }
        block()
    }

    fun markActive() = synchronized(lock) { active = true }

    fun markStopped() = synchronized(lock) { active = false }

    fun isActive(): Boolean = active
}
