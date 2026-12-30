package com.nexo.nativeapp.migration

import com.nexo.nativeapp.WipingByteArrayOutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction
import java.nio.charset.StandardCharsets

/**
 * Fetches user-supplied subscription content over HTTPS only.
 *
 * Follows at most three redirects, HTTPS only. No credentials are persisted or logged.
 * This class does not persist subscription URLs, log responses, or mutate profiles.
 */
class NativeSubscriptionFetcher(
    private val connectionFactory: (URL) -> HttpURLConnection = { it.openConnection() as HttpURLConnection },
) {
    suspend fun fetch(source: String, userAgent: String? = null): String {
        val content = download(source, userAgent)
        val problem = parseProblem(content) ?: return content
        // Many panels choose the format by client name and send unknown apps something unusable.
        if (userAgent.isNullOrBlank()) {
            val retried = try { download(source, COMPATIBLE_USER_AGENT) }
                catch (cancelled: CancellationException) { throw cancelled }
                catch (_: Exception) { null }
            if (retried != null && parseProblem(retried) == null) return retried
        }
        throw problem
    }

    private suspend fun parseProblem(content: String): IllegalArgumentException? =
        withContext(Dispatchers.Default) {
            try {
                NativeSubscriptionContentParser.parse(content)
                null
            } catch (failure: IllegalArgumentException) {
                failure
            }
        }

    private suspend fun download(source: String, userAgent: String?): String {
        return withContext(Dispatchers.IO) {
            var currentUrl = validateSource(source)
            val requestUserAgent = validateUserAgent(userAgent)
            var redirects = 0
            while (true) {
                currentCoroutineContext().ensureActive()
                var connection: HttpURLConnection? = null
                try {
                    val active = try { connectionFactory(currentUrl) }
                    catch (cancelled: CancellationException) { throw cancelled }
                    catch (_: Exception) { throw IOException("Subscription fetch failed. Check the source URL and network connection.") }
                    connection = active
                    active.requestMethod = "GET"
                    active.connectTimeout = CONNECT_TIMEOUT_MS
                    active.readTimeout = READ_TIMEOUT_MS
                    active.instanceFollowRedirects = false
                    active.useCaches = false
                    active.setRequestProperty("Accept", "*/*")
                    active.setRequestProperty("User-Agent", requestUserAgent)
                    val status = active.responseCode
                    if (status in REDIRECT_STATUS_CODES) {
                        if (redirects >= MAX_REDIRECTS) throw SafeFetchFailure("Subscription redirected too many times.")
                        val location = active.getHeaderField("Location")
                            ?: throw SafeFetchFailure("Subscription redirect did not include a destination.")
                        val destination = try { validateSource(URL(currentUrl, location).toExternalForm()) }
                            catch (_: Exception) { throw SafeFetchFailure("Subscription redirect destination is invalid or not HTTPS.") }
                        // Keep redirects on the original host (ports may change, e.g. 2096 -> 443).
                        // This prevents a subscription endpoint from turning the fetcher into an
                        // arbitrary HTTPS client for another host or an internal service.
                        if (!destination.host.equals(currentUrl.host, ignoreCase = true)) {
                            throw SafeFetchFailure("Subscription redirect must stay on the same host.")
                        }
                        // The destination's own Location is followed; source query tokens and
                        // headers are never copied to the redirected request.
                        currentUrl = destination
                        redirects++
                        continue
                    }
                    if (status != HttpURLConnection.HTTP_OK) {
                        throw SafeFetchFailure("Subscription fetch failed with HTTP status $status.")
                    }
                    val declaredLength = active.contentLengthLong
                    if (declaredLength > NativeSubscriptionContentParser.MAX_CONTENT_BYTES) {
                        throw SafeFetchFailure("Subscription response is too large (maximum 5 MB).")
                    }
                    val output = WipingByteArrayOutputStream()
                    try {
                        active.inputStream.use { input ->
                            val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                            try {
                                var total = 0
                                while (true) {
                                    currentCoroutineContext().ensureActive()
                                    val count = input.read(buffer)
                                    if (count < 0) break
                                    total += count
                                    if (total > NativeSubscriptionContentParser.MAX_CONTENT_BYTES) {
                                        throw SafeFetchFailure("Subscription response is too large (maximum 5 MB).")
                                    }
                                    output.write(buffer, 0, count)
                                }
                            } finally { buffer.fill(0) }
                        }
                        val bytes = output.toByteArray()
                        if (bytes.isEmpty()) throw SafeFetchFailure("Subscription response is empty.")
                        try {
                            return@withContext StandardCharsets.UTF_8.newDecoder()
                                .onMalformedInput(CodingErrorAction.REPORT)
                                .onUnmappableCharacter(CodingErrorAction.REPORT)
                                .decode(ByteBuffer.wrap(bytes)).toString()
                        } catch (failure: Exception) {
                            throw SafeFetchFailure("Subscription response is not valid UTF-8.", failure)
                        } finally { bytes.fill(0) }
                    } finally { output.wipe() }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (safeFailure: SafeFetchFailure) {
                    throw safeFailure
                } catch (_: Exception) {
                    throw IOException("Subscription fetch failed. Check the source URL and network connection.")
                } finally {
                    connection?.let { runCatching { it.disconnect() } }
                }
            }
            error("Unreachable subscription redirect loop.")
        }
    }

    private class SafeFetchFailure(message: String, cause: Throwable? = null) :
        IllegalArgumentException(message, cause)

    companion object {
        const val CONNECT_TIMEOUT_MS = 10_000
        const val READ_TIMEOUT_MS = 15_000
        const val MAX_REDIRECTS = 3
        private val REDIRECT_STATUS_CODES = setOf(301, 302, 303, 307, 308)

        internal fun validateUserAgent(userAgent: String?): String {
            val value = userAgent?.trim()?.takeIf(String::isNotEmpty) ?: DEFAULT_USER_AGENT
            require(value.length <= MAX_USER_AGENT_LENGTH && value.none(Char::isISOControl)) {
                "Subscription User-Agent is invalid."
            }
            return value
        }

        fun isHttpsSubscriptionUrl(source: String): Boolean =
            runCatching { validateSource(source) }.isSuccess

        fun validateSource(source: String): URL {
            val normalizedSource = source.trim()
            require(normalizedSource.length <= MAX_URL_LENGTH) { "Subscription URL is too long." }
            require(normalizedSource.none { it.isWhitespace() || it.isISOControl() }) {
                "Subscription URL cannot contain whitespace or control characters."
            }
            val url = runCatching { URL(normalizedSource) }
                .getOrElse { throw IllegalArgumentException("Subscription URL is invalid.") }
            require(url.protocol.equals("https", ignoreCase = true)) {
                "Only HTTPS subscription URLs are supported."
            }
            require(url.host.isNotBlank() && url.userInfo == null && url.host.none { it.isWhitespace() || it.isISOControl() }) {
                "Subscription URL must have a valid host and cannot contain embedded credentials."
            }
            val uri = runCatching { url.toURI() }
                .getOrElse { throw IllegalArgumentException("Subscription URL is invalid.") }
            require(uri.rawFragment == null) { "Subscription URL cannot contain a fragment." }
            require(url.port == -1 || url.port in 1..65_535) {
                "HTTPS subscription URL has an invalid port."
            }
            require(url.query != null || url.path.isNotBlank()) {
                "Subscription URL must identify a resource."
            }
            return url
        }

        private const val MAX_URL_LENGTH = 2048
        private const val MAX_USER_AGENT_LENGTH = 512
        private const val DEFAULT_USER_AGENT = "Nexo-Native-Subscription"
        private const val COMPATIBLE_USER_AGENT = "v2rayNG/1.10.0"
    }
}
