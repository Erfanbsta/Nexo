package com.nexo.nativeapp.nativeengine

import kotlinx.coroutines.CancellationException
import java.io.IOException
import java.net.SocketTimeoutException

/**
 * Safe, stage-specific startup failure. The cause is retained for debugger-level
 * diagnosis only; UI and ordinary state never expose its message or stack text.
 */
internal class NativeVpnStartupFailure(
    val stage: Stage,
    val reason: Reason,
    cause: Throwable? = null,
) : Exception("Native VPN startup failed (stage=${stage.name}, reason=${reason.name}).", cause) {

    val safeMessage: String
        get() = when (stage) {
            Stage.FOREGROUND -> "Android could not prepare the VPN foreground service."
            Stage.PHYSICAL_NETWORK -> "No validated physical internet connection is available for the VPN."
            Stage.DNS_PROXY -> "The VPN DNS bridge could not be initialized."
            Stage.SOCKET_PROTECTION -> "Xray socket protection could not be initialized."
            Stage.RUNTIME_VERSION -> "The installed Xray runtime does not match the required version."
            Stage.ASSETS -> "Required Xray routing assets are unavailable."
            Stage.MASTERDNS -> "MasterDNS could not connect. Check the domain, key, encryption method and DNS resolvers. It needs an ARM device."
            Stage.TUN -> "Android could not establish the VPN tunnel interface."
            Stage.LIBXRAY_START -> "The Xray runtime could not start on the VPN interface."
            Stage.RUNTIME_COMMIT -> "The Xray runtime did not retain ownership of the VPN session."
            Stage.PACKET_PATH_PROBE -> when (reason) {
                Reason.TIMEOUT -> "The VPN started, but the authenticated traffic check timed out."
                Reason.REJECTED_RESPONSE -> "The VPN started, but the authenticated traffic check was rejected."
                else -> "The VPN started, but traffic could not be verified through the tunnel."
            }
        }

    enum class Stage {
        FOREGROUND,
        PHYSICAL_NETWORK,
        DNS_PROXY,
        SOCKET_PROTECTION,
        RUNTIME_VERSION,
        ASSETS,
        MASTERDNS,
        TUN,
        LIBXRAY_START,
        RUNTIME_COMMIT,
        PACKET_PATH_PROBE,
    }

    enum class Reason {
        TIMEOUT,
        REJECTED_RESPONSE,
        UNAVAILABLE,
        SECURITY,
        UNKNOWN,
    }

    companion object {
        fun from(stage: Stage, failure: Throwable): NativeVpnStartupFailure {
            if (failure is NativeVpnStartupFailure) return failure
            val reason = when (failure) {
                is CancellationException -> throw failure
                is SocketTimeoutException -> Reason.TIMEOUT
                is SecurityException -> Reason.SECURITY
                is IOException -> Reason.UNAVAILABLE
                else -> Reason.UNKNOWN
            }
            return NativeVpnStartupFailure(stage, reason, failure)
        }
    }
}
