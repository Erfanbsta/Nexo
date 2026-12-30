package com.nexo.nativeapp.nativeengine

/**
 * Serializes GeoData publication against VPN session ownership. The gate lock is held
 * for the complete update, so a connect request cannot begin halfway through a pair swap.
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
