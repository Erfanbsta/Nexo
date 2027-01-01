package com.nexo.nativeapp.nativeengine
import java.io.Closeable
internal class NativeLibXrayStandaloneRuntimeResource(private val api: NativeLibXrayApi, private val configJson: String) : Closeable {
    private val lock = Any()
    private val closeOnce = NativeCloseOnce()
    @Volatile private var started = false
    val isAlive: Boolean get() = !closeOnce.isClosed && started && runCatching(api::isRunning).getOrDefault(false)
    fun start() = synchronized(lock) {
        check(!closeOnce.isClosed && !started)
        check(api.xrayVersion() == NativeLibXrayApi.EXPECTED_XRAY_VERSION)
        api.runXray(configJson)
        check(api.isRunning())
        started = true
    }
    override fun close() { closeOnce.close { synchronized(lock) { try { api.stopXray() } finally { started = false } } } }
}