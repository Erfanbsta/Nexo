package com.nexo.nativeapp.nativeengine

import java.io.Closeable

/**
 * Owns one managed in-process libXray VPN instance.
 *
 * Resource-group order must register the TUN before this resource, so reverse
 * teardown stops Xray before the service closes the descriptor it duplicated.
 */
internal class NativeLibXrayRuntimeResource(
    private val api: NativeLibXrayApi,
    private val tun: NativeTunInterfaceResource,
    private val sessionConfig: NativeXraySessionConfig,
    private val assetDirectory: String,
) : Closeable {
    private val lock = Any()
    private val closeOnce = NativeCloseOnce()
    @Volatile private var started = false

    val isAlive: Boolean
        get() = !closeOnce.isClosed && started && runCatching(api::isRunning).getOrDefault(false)

    fun start() = synchronized(lock) {
        check(!closeOnce.isClosed && !started) { "libXray session resource is not startable." }
        tun.withRawFileDescriptor { fd ->
            api.runXray(sessionConfig.libXrayTunJson(fd, assetDirectory))
            check(api.isRunning()) { "libXray did not retain its managed Xray instance." }
        }
        started = true
    }

    override fun close() {
        closeOnce.close {
            synchronized(lock) {
                try {
                    if (runCatching(api::isRunning).getOrDefault(false)) api.stopXray()
                    else api.resetDns()
                } finally {
                    started = false
                }
            }
        }
    }
}
