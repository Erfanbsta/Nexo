package com.nexo.nativeapp.migration

import kotlinx.coroutines.runBlocking
import java.io.ByteArrayInputStream
import java.io.InputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class NativeSubscriptionFetcherTest {
    @Test
    fun redactsNetworkExceptionsThatMayContainSubscriptionUrlTokens(): Unit = runBlocking {
        val fetcher = NativeSubscriptionFetcher { url ->
            throw IOException("Connection failed for $url?token=private")
        }

        val failure = assertThrows(IOException::class.java) {
            runBlocking { fetcher.fetch("https://example.com/sub.txt?token=private") }
        }

        assertEquals(
            "Subscription fetch failed. Check the source URL and network connection.",
            failure.message,
        )
    }

    @Test
    fun rejectsMalformedUtf8FromSubscriptionServer(): Unit = runBlocking {
        val fetcher = NativeSubscriptionFetcher { url ->
            object : HttpURLConnection(url) {
                override fun connect() = Unit
                override fun disconnect() = Unit
                override fun usingProxy(): Boolean = false
                override fun getResponseCode(): Int = HttpURLConnection.HTTP_OK
                override fun getInputStream(): InputStream =
                    ByteArrayInputStream(byteArrayOf(0xC3.toByte(), 0x28))
            }
        }

        val failure = assertThrows(IllegalArgumentException::class.java) {
            runBlocking { fetcher.fetch("https://example.com/sub.txt") }
        }

        assertEquals("Subscription response is not valid UTF-8.", failure.message)
    }

    @Test
    fun validatesAndNormalizesSubscriptionUserAgent() {
        assertEquals("Nexo/Custom", NativeSubscriptionFetcher.validateUserAgent("  Nexo/Custom  "))
        assertEquals("Nexo-Native-Subscription", NativeSubscriptionFetcher.validateUserAgent(null))
        assertThrows(IllegalArgumentException::class.java) {
            NativeSubscriptionFetcher.validateUserAgent("agent\nInjected: yes")
        }
        assertThrows(IllegalArgumentException::class.java) {
            NativeSubscriptionFetcher.validateUserAgent("x".repeat(513))
        }
    }

    @Test
    fun sendsConfiguredUserAgentWithHttpsRequest(): Unit = runBlocking {
        var capturedUserAgent: String? = null
        val content = "vless://123e4567-e89b-12d3-a456-426614174000@example.com:443#Test"
        val fetcher = NativeSubscriptionFetcher { url ->
            object : HttpURLConnection(url) {
                override fun connect() = Unit
                override fun disconnect() = Unit
                override fun usingProxy(): Boolean = false
                override fun getResponseCode(): Int = HttpURLConnection.HTTP_OK
                override fun setRequestProperty(key: String?, value: String?) {
                    if (key.equals("User-Agent", ignoreCase = true)) capturedUserAgent = value
                }
                override fun getInputStream(): InputStream = ByteArrayInputStream(content.toByteArray())
            }
        }

        fetcher.fetch("https://example.com/sub.txt", "Nexo/Custom")

        assertEquals("Nexo/Custom", capturedUserAgent)
    }

    @Test
    fun identifiesOnlyValidHttpsSubscriptionUrlsForClipboardRouting() {
        assertTrue(NativeSubscriptionFetcher.isHttpsSubscriptionUrl("https://example.com/sub.txt?token=abc"))
        assertTrue(NativeSubscriptionFetcher.isHttpsSubscriptionUrl("https://example.com:8443/sub.txt"))
        assertEquals(false, NativeSubscriptionFetcher.isHttpsSubscriptionUrl("http://example.com/sub.txt"))
        assertEquals(false, NativeSubscriptionFetcher.isHttpsSubscriptionUrl("vless://id@example.com:443"))
        assertEquals(false, NativeSubscriptionFetcher.isHttpsSubscriptionUrl("https://example.com/sub path"))
    }

    @Test
    fun acceptsHttpsSourcesOnStandardAndCustomPorts() {
        assertEquals("https", NativeSubscriptionFetcher.validateSource("https://example.com/sub.txt").protocol)
        assertEquals(443, NativeSubscriptionFetcher.validateSource("https://example.com:443/sub.txt").port)
        assertEquals(8443, NativeSubscriptionFetcher.validateSource("https://example.com:8443/sub.txt").port)
        assertEquals(2053, NativeSubscriptionFetcher.validateSource("https://example.com:2053/sub.txt").port)
    }

    @Test
    fun rejectsHttpAndInvalidPorts() {
        assertThrows(IllegalArgumentException::class.java) {
            NativeSubscriptionFetcher.validateSource("http://example.com/sub.txt")
        }
        assertThrows(IllegalArgumentException::class.java) {
            NativeSubscriptionFetcher.validateSource("https://example.com:65536/sub.txt")
        }
    }

    @Test
    fun rejectsEmbeddedCredentialsAndOversizedUrl() {
        assertThrows(IllegalArgumentException::class.java) {
            NativeSubscriptionFetcher.validateSource("https://user:pass@example.com/sub.txt")
        }
        assertThrows(IllegalArgumentException::class.java) {
            NativeSubscriptionFetcher.validateSource("https://example.com/" + "x".repeat(2048))
        }
    }

    @Test
    fun followsLimitedSameOriginHttpsRedirects() = runBlocking {
        val requested = mutableListOf<String>()
        val fetcher = NativeSubscriptionFetcher { url ->
            requested += url.toExternalForm()
            object : HttpURLConnection(url) {
                override fun connect() = Unit
                override fun disconnect() = Unit
                override fun usingProxy(): Boolean = false
                override fun getResponseCode(): Int = if (url.path == "/sub.txt") HTTP_MOVED_TEMP else HTTP_OK
                override fun getHeaderField(name: String?): String? = if (name.equals("Location", true)) "/next.txt" else null
                override fun getInputStream(): InputStream = ByteArrayInputStream(
                    "vless://123e4567-e89b-12d3-a456-426614174000@example.com:443#Test".toByteArray()
                )
            }
        }
        val content = fetcher.fetch("https://example.com/sub.txt?token=secret")
        assertEquals(2, requested.size)
        assertEquals("https://example.com/next.txt", requested.last())
        assertTrue(content.startsWith("vless://"))
    }

    @Test
    fun followsSameHostHttpsRedirectWhenDestinationUsesAnotherPort() = runBlocking {
        val requested = mutableListOf<String>()
        val fetcher = NativeSubscriptionFetcher { url ->
            requested += url.toExternalForm()
            object : HttpURLConnection(url) {
                override fun connect() = Unit
                override fun disconnect() = Unit
                override fun usingProxy(): Boolean = false
                override fun getResponseCode(): Int =
                    if (url.port == 2096) HTTP_MOVED_TEMP else HTTP_OK
                override fun getHeaderField(name: String?): String? =
                    if (name.equals("Location", true)) "https://${url.host}/next.txt" else null
                override fun getInputStream(): InputStream = ByteArrayInputStream(
                    "vless://123e4567-e89b-12d3-a456-426614174000@example.com:443#Test".toByteArray()
                )
            }
        }

        val content = fetcher.fetch("https://example.com:2096/sub.txt?token=secret")

        assertEquals(2, requested.size)
        assertEquals("https://example.com:2096/sub.txt?token=secret", requested.first())
        assertEquals("https://example.com/next.txt", requested.last())
        assertTrue(content.startsWith("vless://"))
    }

    @Test
    fun rejectsCrossHostHttpsRedirectsBeforeRequestingTheDestination() = runBlocking {
        val requested = mutableListOf<String>()
        val fetcher = NativeSubscriptionFetcher { url ->
            requested += url.toExternalForm()
            object : HttpURLConnection(url) {
                override fun connect() = Unit
                override fun disconnect() = Unit
                override fun usingProxy(): Boolean = false
                override fun getResponseCode(): Int = HTTP_MOVED_TEMP
                override fun getHeaderField(name: String?): String? =
                    if (name.equals("Location", true)) "https://other.example/sub.txt" else null
                override fun getInputStream() = ByteArrayInputStream(byteArrayOf())
            }
        }

        val failure = assertThrows(IllegalArgumentException::class.java) {
            runBlocking { fetcher.fetch("https://example.com/sub.txt?token=private") }
        }

        assertEquals("Subscription redirect must stay on the same host.", failure.message)
        assertEquals(listOf("https://example.com/sub.txt?token=private"), requested)
    }

    @Test
    fun rejectsOversizedDeclaredSubscriptionResponseBeforeReadingBody() = runBlocking {
        var bodyOpened = false
        val fetcher = NativeSubscriptionFetcher { url ->
            object : HttpURLConnection(url) {
                override fun connect() = Unit
                override fun disconnect() = Unit
                override fun usingProxy(): Boolean = false
                override fun getResponseCode(): Int = HttpURLConnection.HTTP_OK
                override fun getContentLengthLong(): Long =
                    NativeSubscriptionContentParser.MAX_CONTENT_BYTES.toLong() + 1
                override fun getInputStream(): InputStream {
                    bodyOpened = true
                    return ByteArrayInputStream(byteArrayOf(1))
                }
            }
        }

        val failure = assertThrows(IllegalArgumentException::class.java) {
            runBlocking { fetcher.fetch("https://example.com/sub.txt") }
        }

        assertEquals(false, bodyOpened)
        assertEquals("Subscription response is too large (maximum 5 MB).", failure.message)
    }

    @Test
    fun rejectsMalformedSource() {
        assertThrows(IllegalArgumentException::class.java) {
            NativeSubscriptionFetcher.validateSource("not a url")
        }
        assertThrows(IllegalArgumentException::class.java) {
            NativeSubscriptionFetcher.validateSource("https:///missing-host")
        }
        assertThrows(IllegalArgumentException::class.java) {
            NativeSubscriptionFetcher.validateSource("https://example.com/sub.txt#fragment")
        }
        assertThrows(IllegalArgumentException::class.java) {
            NativeSubscriptionFetcher.validateSource("https://example.com/sub path")
        }
        assertThrows(IllegalArgumentException::class.java) {
            NativeSubscriptionFetcher.validateSource("https://example.com/%ZZ")
        }
    }
}
