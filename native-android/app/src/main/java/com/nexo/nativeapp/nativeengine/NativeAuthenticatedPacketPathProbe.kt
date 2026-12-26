package com.nexo.nativeapp.nativeengine

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException
import javax.net.ssl.HttpsURLConnection
import java.net.Proxy
import java.net.URL
import java.net.SocketTimeoutException

/**
 * Verifies that ordinary app traffic can complete an authenticated HTTPS request
 * while the Native TUN is active. The request is deliberately NOT passed through
 * VpnService.protect(): it must traverse Android TUN -> in-process libXray outbound.
 *
 * This probe is only a readiness signal when called after transport startup and
 * before the coordinator reports Connected. A process/FD check is not sufficient.
 */
class NativeAuthenticatedPacketPathProbe(
    private val connectTimeoutMillis: Int = DEFAULT_TIMEOUT_MILLIS,
    private val readTimeoutMillis: Int = DEFAULT_TIMEOUT_MILLIS,
    private val request: ((URL) -> Int)? = null,
) {
    init {
        require(connectTimeoutMillis in 1..MAX_TIMEOUT_MILLIS)
        require(readTimeoutMillis in 1..MAX_TIMEOUT_MILLIS)
    }

    suspend fun verify(): Result = withContext(Dispatchers.IO) {
        try {
            val statusCode = request?.invoke(PROBE_URL) ?: executeHttps204Request(PROBE_URL)
            if (statusCode == EXPECTED_STATUS_CODE) {
                Result.AuthenticatedPacketPathReady
            } else {
                Result.UnverifiedHttpResponse(statusCode)
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: SocketTimeoutException) {
            Result.TimedOut
        } catch (_: IOException) {
            Result.Unavailable
        } catch (_: SecurityException) {
            Result.Unavailable
        } catch (_: Exception) {
            Result.Unavailable
        }
    }

    /**
     * Adapts probe output to the coordinator's strict engine contract.
     * Every non-success outcome remains unready; the coordinator will stop the
     * partially started engine instead of exposing a Connected state.
     */
    suspend fun verifyEngineReadiness(): NativeVpnEngine.StartResult =
        when (verify()) {
            Result.AuthenticatedPacketPathReady ->
                NativeVpnEngine.StartResult.AuthenticatedPacketPathReady
            is Result.UnverifiedHttpResponse,
            Result.TimedOut,
            Result.Unavailable ->
                NativeVpnEngine.StartResult.AwaitingPacketPathProbe
        }

    private fun executeHttps204Request(url: URL): Int {
        require(url.protocol == "https" && url.host == PROBE_HOST) {
            "Packet probe endpoint must use the pinned HTTPS host."
        }
        val connection = url.openConnection(Proxy.NO_PROXY) as? HttpsURLConnection
            ?: throw IOException("HTTPS connection is unavailable.")
        try {
            connection.requestMethod = "GET"
            connection.connectTimeout = connectTimeoutMillis
            connection.readTimeout = readTimeoutMillis
            connection.instanceFollowRedirects = false
            connection.useCaches = false
            connection.setRequestProperty("Accept", "*/*")
            connection.setRequestProperty("Cache-Control", "no-cache")
            return connection.responseCode
        } finally {
            connection.disconnect()
        }
    }

    sealed interface Result {
        data object AuthenticatedPacketPathReady : Result
        data class UnverifiedHttpResponse(val statusCode: Int) : Result
        data object TimedOut : Result
        data object Unavailable : Result
    }

    companion object {
        const val DEFAULT_TIMEOUT_MILLIS = 5_000
        const val MAX_TIMEOUT_MILLIS = 15_000
        const val EXPECTED_STATUS_CODE = 204
        const val PROBE_HOST = "connectivitycheck.gstatic.com"
        val PROBE_URL: URL = URL("https://connectivitycheck.gstatic.com/generate_204")
    }
}
