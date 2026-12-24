package com.nexo.nativeapp.tunnel

/**
 * JNI surface of hev-socks5-tunnel. The class and method names are part of the
 * native contract (see scripts/prepare_native_engine.sh).
 */
@Suppress("FunctionName")
object HevTunnel {
    fun load() = System.loadLibrary("hev-socks5-tunnel")

    @JvmStatic external fun TProxyStartService(configPath: String, fd: Int): Boolean
    @JvmStatic external fun TProxyStopService(): Boolean
    @JvmStatic external fun TProxyIsRunning(): Boolean
    @JvmStatic external fun TProxyGetStats(): LongArray?
}
