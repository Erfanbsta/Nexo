package com.nexo.nativeapp.migration

import kotlinx.coroutines.runBlocking
import java.io.ByteArrayInputStream
import java.io.InputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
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
            NativeSubscriptionFetcher.validateUserAgent("agent\\nInjected: yes")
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
    fun acceptsHttpsSourceWithOptionalPort443() {
        assertEquals("https", NativeSubscriptionFetcher.validateSource("https://example.com/sub.txt").protocol)
        assertEquals(443, NativeSubscriptionFetcher.validateSource("https://example.com:443/sub.txt").port)
    }

    @Test
    fun rejectsHttpAndUnsupportedPorts() {
        assertThrows(IllegalArgumentException::class.java) {
            NativeSubscriptionFetcher.validateSource("http://example.com/sub.txt")
        }
        assertThrows(IllegalArgumentException::class.java) {
            NativeSubscriptionFetcher.validateSource("https://example.com:8443/sub.txt")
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
