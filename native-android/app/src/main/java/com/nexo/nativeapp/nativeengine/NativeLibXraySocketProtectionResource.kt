package com.nexo.nativeapp.nativeengine

import android.net.VpnService
import java.io.Closeable

/**
 * Registers VpnService.protect callbacks and routes Go's system DNS lookups
 * through the session-owned Android physical-network DNS proxy.
 */
internal class NativeLibXraySocketProtectionResource(
    private val api: NativeLibXrayApi,
    service: VpnService,
    dnsEndpoint: String,
) : Closeable {
    private val closeOnce = NativeCloseOnce()
    private val serviceOwner = service

    init {
        try {
            api.registerSocketProtection(serviceOwner)
            api.setDns(dnsEndpoint)
        } catch (failure: Throwable) {
            runCatching(api::resetDns).onFailure(failure::addSuppressed)
            api.detachSocketProtection(serviceOwner)
            throw failure
        }
    }

    override fun close() {
        closeOnce.close {
            try {
                api.resetDns()
            } finally {
                api.detachSocketProtection(serviceOwner)
            }
        }
    }
}
