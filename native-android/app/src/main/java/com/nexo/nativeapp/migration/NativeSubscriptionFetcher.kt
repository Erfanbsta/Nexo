package com.nexo.nativeapp.migration

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction
import java.nio.charset.StandardCharsets

/**
 * Fetches user-supplied subscription content over HTTPS only.
 *
 * Redirects are deliberately disabled to avoid silently forwarding subscription requests or
 * credentials to a different host. Call importContent only after the user reviews the result.
 * This class does not persist subscription URLs, log responses, or mutate profiles.
 */
class NativeSubscriptionFetcher(
    private val connectionFactory: (URL) -> HttpURLConnection = { it.openConnection() as HttpURLConnection },
) {
    suspend fun fetch(source: String, userAgent: String? = null): String {
        val content = withContext(Dispatchers.IO) {
            val url = validateSource(source)
            val requestUserAgent = validateUserAgent(userAgent)
            var connection: HttpURLConnection? = null
            val responseContent = try {
                currentCoroutineContext().ensureActive()
                val activeConnection = try {
                    connectionFactory(url)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    throw IOException("Subscription fetch failed. Check the source URL and network connection.")
                }
                connection = activeConnection
                activeConnection.requestMethod = "GET"
                activeConnection.connectTimeout = CONNECT_TIMEOUT_MS
                activeConnection.readTimeout = READ_TIMEOUT_MS
                activeConnection.instanceFollowRedirects = false
                activeConnection.useCaches = false
                activeConnection.setRequestProperty("Accept", "text/plain, application/octet-stream")
                activeConnection.setRequestProperty("User-Agent", requestUserAgent)

                val status = activeConnection.responseCode
                if (status != HttpURLConnection.HTTP_OK) {
                    throw SafeFetchFailure(
                        if (status in 300..399) {
                            "Subscription server redirected the request; redirects are not followed."
                        } else {
                            "Subscription fetch failed with HTTP status $status."
                        }
                    )
                }

                val declaredLength = activeConnection.contentLengthLong
                if (declaredLength > NativeSubscriptionContentParser.MAX_CONTENT_BYTES) {
                    throw SafeFetchFailure("Subscription response is too large (maximum 1 MB).")
                }

                val output = WipingByteArrayOutputStream()
                try {
                    activeConnection.inputStream.use { input ->
                        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                        try {
                            var total = 0
                            while (true) {
                                currentCoroutineContext().ensureActive()
                                val count = input.read(buffer)
                                if (count < 0) break
                                total += count
                                if (total > NativeSubscriptionContentParser.MAX_CONTENT_BYTES) {
                                    throw SafeFetchFailure("Subscription response is too large (maximum 1 MB).")
                                }
                                output.write(buffer, 0, count)
                            }
                        } finally {
                            buffer.fill(0)
                        }
                    }
                    val bytes = output.toByteArray()
                    if (bytes.isEmpty()) throw SafeFetchFailure("Subscription response is empty.")
                    try {
                        StandardCharsets.UTF_8.newDecoder()
                            .onMalformedInput(CodingErrorAction.REPORT)
                            .onUnmappableCharacter(CodingErrorAction.REPORT)
                            .decode(ByteBuffer.wrap(bytes))
                            .toString()
                    } catch (failure: Exception) {
                        throw SafeFetchFailure("Subscription response is not valid UTF-8.", failure)
                    } finally {
                        bytes.fill(0)
                    }
                } finally {
                    // The bounded stream's backing buffer contains subscription credentials.
                    output.wipe()
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (safeFailure: SafeFetchFailure) {
                throw safeFailure
            } catch (_: Exception) {
                // Platform/network exceptions may include the complete source URL, including
                // query tokens. Never expose or persist those exception messages.
                throw IOException("Subscription fetch failed. Check the source URL and network connection.")
            } finally {
                connection?.let { runCatching { it.disconnect() } }
            }
            responseContent
        }

        // Parser failures describe the content, not the transport URL. Keep them separate
        // from network exceptions so transport details can never leak query credentials.
        withContext(Dispatchers.Default) { NativeSubscriptionContentParser.parse(content) }
        return content
    }

    private class SafeFetchFailure(message: String, cause: Throwable? = null) :
        IllegalArgumentException(message, cause)

    companion object {
        const val CONNECT_TIMEOUT_MS = 10_000
        const val READ_TIMEOUT_MS = 15_000

        internal fun validateUserAgent(userAgent: String?): String {
            val value = userAgent?.trim()?.takeIf(String::isNotEmpty) ?: DEFAULT_USER_AGENT
            require(value.length <= MAX_USER_AGENT_LENGTH && value.none(Char::isISOControl)) {
                "Subscription User-Agent is invalid."
            }
            return value
        }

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
            require(url.port == -1 || url.port == 443) {
                "Only the standard HTTPS port is supported."
            }
            require(url.query != null || url.path.isNotBlank()) {
                "Subscription URL must identify a resource."
            }
            return url
        }

        private const val MAX_URL_LENGTH = 2048
        private const val MAX_USER_AGENT_LENGTH = 512
        private const val DEFAULT_USER_AGENT = "Nexo-Native-Subscription"
    }
}


/** ByteArrayOutputStream that can erase its internal credential-bearing buffer. */
private class WipingByteArrayOutputStream : ByteArrayOutputStream() {
    fun wipe() {
        buf.fill(0)
        reset()
    }
}
