package com.nexo.nativeapp.nativeengine

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.zip.GZIPOutputStream
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class NativeGeoDataUpdaterTest {
    @get:Rule val temporaryFolder = TemporaryFolder()

    @Test
    fun downloadsVerifiesAndReplacesBothGeoDataFilesAsOneOperation() = runBlocking {
        val directory = temporaryFolder.newFolder("geodata")
        val oldGeoIp = File(directory, NativeXrayAssetInstaller.GEOIP_ASSET).apply { writeText("old-ip") }
        val oldGeoSite = File(directory, NativeXrayAssetInstaller.GEOSITE_ASSET).apply { writeText("old-site") }
        val geoIpBytes = validDat()
        val geoSiteBytes = validDat()
        val updater = updater(directory, geoIpBytes, geoSiteBytes)

        val result = updater.update()

        assertEquals("20261229231814", result.releaseTag)
        assertArrayEquals(geoIpBytes, oldGeoIp.readBytes())
        assertArrayEquals(geoSiteBytes, oldGeoSite.readBytes())
        assertEquals(geoIpBytes.size.toLong(), result.geoIpBytes)
        assertEquals(geoSiteBytes.size.toLong(), result.geoSiteBytes)
    }

    @Test
    fun checksumFailureLeavesBothPreviouslyInstalledFilesUntouched() = runBlocking {
        val directory = temporaryFolder.newFolder("checksum-failure")
        val geoIp = File(directory, NativeXrayAssetInstaller.GEOIP_ASSET).apply { writeText("known-good-ip") }
        val geoSite = File(directory, NativeXrayAssetInstaller.GEOSITE_ASSET).apply { writeText("known-good-site") }
        val updater = updater(directory, validDat(), validDat(), corruptGeoSiteDigest = true)

        val failure = runCatching { updater.update() }.exceptionOrNull()

        assertTrue(failure is java.io.IOException)
        assertEquals("known-good-ip", geoIp.readText())
        assertEquals("known-good-site", geoSite.readText())
    }

    @Test
    fun rejectsInvalidDatEnvelopeWithoutReplacingExistingPair() = runBlocking {
        val directory = temporaryFolder.newFolder("invalid-dat")
        val geoIp = File(directory, NativeXrayAssetInstaller.GEOIP_ASSET).apply { writeText("known-good-ip") }
        val geoSite = File(directory, NativeXrayAssetInstaller.GEOSITE_ASSET).apply { writeText("known-good-site") }
        val updater = updater(directory, byteArrayOf(0x00), validDat())

        val failure = runCatching { updater.update() }.exceptionOrNull()

        assertTrue(failure is java.io.IOException)
        assertEquals("known-good-ip", geoIp.readText())
        assertEquals("known-good-site", geoSite.readText())
    }


    @Test
    fun refusesPublicationIfVpnStartsDuringDownload() = runBlocking {
        val directory = temporaryFolder.newFolder("runtime-starts-during-download")
        val oldGeoIp = File(directory, NativeXrayAssetInstaller.GEOIP_ASSET).apply { writeText("old-ip") }
        val oldGeoSite = File(directory, NativeXrayAssetInstaller.GEOSITE_ASSET).apply { writeText("old-site") }
        val compressedIp = gzip(validDat())
        val compressedSite = gzip(validDat())
        val metadata = JSONObject()
            .put("tag_name", "20261229231814")
            .put(
                "assets",
                JSONArray()
                    .put(asset("geoip-lite.dat.gz", sha256(compressedIp)))
                    .put(asset("geosite.dat.gz", sha256(compressedSite))),
            )
            .toString()
            .toByteArray()
        var active = false
        val updater = NativeGeoDataUpdater(
            directory,
            connectionFactory = { url ->
                val bytes = when {
                    url.path.endsWith("/releases/latest") -> metadata
                    url.path.endsWith("geoip-lite.dat.gz") -> compressedIp
                    url.path.endsWith("geosite.dat.gz") -> compressedSite
                    else -> error("Unexpected URL: $url")
                }
                if (url.path.endsWith("geosite.dat.gz")) active = true
                TestConnection(url, bytes)
            },
            runtimeGate = object : NativeGeoDataRuntimeGate {
                override fun <T> whileStopped(block: () -> T): T {
                    check(!active) { "VPN runtime became active during download." }
                    return block()
                }
            },
            transactionJournal = NativeGeoDataTransactionJournal(directorySync = {}),
        )

        val failure = runCatching { updater.update() }.exceptionOrNull()

        assertTrue(failure is IllegalStateException)
        assertEquals("old-ip", oldGeoIp.readText())
        assertEquals("old-site", oldGeoSite.readText())
    }

    @Test
    fun refusesToReplaceGeoDataWhileRuntimeIsActive() = runBlocking {
        val directory = temporaryFolder.newFolder("runtime-active")
        val updater = NativeGeoDataUpdater(
            directory,
            connectionFactory = { error("Network must not be touched") },
            runtimeGate = object : NativeGeoDataRuntimeGate {
                override fun <T> whileStopped(block: () -> T): T =
                    throw IllegalStateException("VPN runtime is active.")
            },
        )

        val failure = runCatching { updater.update() }.exceptionOrNull()

        assertTrue(failure is IllegalStateException)
        assertEquals(0, requireNotNull(directory.listFiles()).size)
    }

    private fun updater(
        directory: File,
        geoIp: ByteArray,
        geoSite: ByteArray,
        corruptGeoSiteDigest: Boolean = false,
    ): NativeGeoDataUpdater {
        val compressedIp = gzip(geoIp)
        val compressedSite = gzip(geoSite)
        val ipDigest = sha256(compressedIp)
        val siteDigest = if (corruptGeoSiteDigest) "0".repeat(64) else sha256(compressedSite)
        val metadata = JSONObject()
            .put("tag_name", "20261229231814")
            .put(
                "assets",
                JSONArray()
                    .put(asset("geoip-lite.dat.gz", ipDigest))
                    .put(asset("geosite.dat.gz", siteDigest)),
            )
            .toString()
            .toByteArray()
        return NativeGeoDataUpdater(
            directory,
            connectionFactory = { url ->
                val bytes = when {
                    url.path.endsWith("/releases/latest") -> metadata
                    url.path.endsWith("geoip-lite.dat.gz") -> compressedIp
                    url.path.endsWith("geosite.dat.gz") -> compressedSite
                    else -> error("Unexpected URL: $url")
                }
                TestConnection(url, bytes)
            },
            runtimeGate = object : NativeGeoDataRuntimeGate {
                override fun <T> whileStopped(block: () -> T): T = block()
            },
            transactionJournal = NativeGeoDataTransactionJournal(directorySync = {}),
        )
    }

    private fun asset(name: String, digest: String) = JSONObject()
        .put("name", name)
        .put("browser_download_url", "https://github.com/XTLS/Xray-rules-dat/releases/download/test/$name")
        .put("digest", "sha256:$digest")

    private fun validDat() = byteArrayOf(0x0a, 0x02, 0x0a, 0x00)

    private fun gzip(bytes: ByteArray): ByteArray {
        val output = ByteArrayOutputStream()
        GZIPOutputStream(output).use { it.write(bytes) }
        return output.toByteArray()
    }

    private fun sha256(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    private class TestConnection(url: URL, private val bytes: ByteArray) : HttpURLConnection(url) {
        override fun connect() = Unit
        override fun disconnect() = Unit
        override fun usingProxy() = false
        override fun getResponseCode() = HTTP_OK
        override fun getInputStream() = ByteArrayInputStream(bytes)
    }
}
