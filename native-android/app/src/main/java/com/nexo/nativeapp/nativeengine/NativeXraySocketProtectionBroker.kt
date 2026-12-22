package com.nexo.nativeapp.nativeengine

import java.io.Closeable

/** Process-facing subset of the socket broker owned by one existing VPN service. */
interface NativeXraySocketProtectionBroker : Closeable {
    fun awaitVerified(): Boolean
    fun configureXrayEnvironment(environment: MutableMap<String, String>)
}
