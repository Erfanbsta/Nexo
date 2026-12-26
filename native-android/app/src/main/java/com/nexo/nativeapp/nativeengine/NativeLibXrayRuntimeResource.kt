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
        val version = api.xrayVersion()
        check(version.startsWith(EXPECTED_XRAY_VERSION)) {
            "Unexpected Xray core version from the pinned libXray runtime."
        }
        tun.withRawFileDescriptor { fd ->
            api.runXray(sessionConfig.libXrayTunJson(fd, assetDirectory))
            check(api.isRunning()) { "libXray did not retain its managed Xray instance." }
        }
        started = true
    }

    private companion object {
        const val EXPECTED_XRAY_VERSION = "26.12.22"
    }

    override fun close() {
        closeOnce.close {
            synchronized(lock) {
                try {
                    // StopXray is idempotent in libXray and also closes a partially
                    // started Core instance if startup failed before state was committed.
                    api.stopXray()
                } finally {
                    started = false
                }
            }
        }
    }
}
