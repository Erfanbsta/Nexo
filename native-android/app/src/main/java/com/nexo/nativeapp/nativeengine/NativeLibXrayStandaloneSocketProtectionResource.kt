package com.nexo.nativeapp.nativeengine
import java.io.Closeable
internal class NativeLibXrayStandaloneSocketProtectionResource(private val api: NativeLibXrayApi) : Closeable {
    private val closeOnce = NativeCloseOnce()
    init { api.registerStandaloneSocketProtection() }
    override fun close() { closeOnce.close { api.detachStandaloneSocketProtection() } }
}