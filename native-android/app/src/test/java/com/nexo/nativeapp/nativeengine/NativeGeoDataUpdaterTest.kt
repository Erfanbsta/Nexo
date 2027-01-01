package com.nexo.nativeapp.nativeengine

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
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
        // Uppercase identifiers normalize to the same category, but produce distinct bytes.
        // This proves publication actually replaces the installed pair instead of passing
        // merely because the old and downloaded fixtures happen to be identical.
        val oldGeoIp = File(directory, NativeXrayAssetInstaller.GEOIP_ASSET).apply { writeBytes(validDat(category = "TEST")) }
        val oldGeoSite = File(directory, NativeXrayAssetInstaller.GEOSITE_ASSET).apply { writeBytes(validDat(category = "TEST")) }
        val geoIpBytes = validDat(category = "test")
        val geoSiteBytes = validDat(category = "test")
        val updater = updater(directory, geoIpBytes, geoSiteBytes)

        val result = updater.update()

        assertEquals("20261229231814", result.releaseTag)
        assertArrayEquals(geoIpBytes, oldGeoIp.readBytes())
        assertArrayEquals(geoSiteBytes, oldGeoSite.readBytes())
        assertEquals(geoIpBytes.size.toLong(), result.geoIpBytes)
        assertEquals(geoSiteBytes.size.toLong(), result.geoSiteBytes)
    }

    @Test
    fun ignoresUnindexedRecordsOnlyInTheInstalledComparisonBaseline() = runBlocking {
        val directory = temporaryFolder.newFolder("legacy-unindexed-category")
        val oldGeoIpBytes = validDat(category = "") + validDat(category = "bad.name") + validDat(category = "test")
        val oldGeoSiteBytes = validDat(category = "") + validDat(category = "bad.name") + validDat(category = "test")
        val oldGeoIp = File(directory, NativeXrayAssetInstaller.GEOIP_ASSET).apply { writeBytes(oldGeoIpBytes) }
        val oldGeoSite = File(directory, NativeXrayAssetInstaller.GEOSITE_ASSET).apply { writeBytes(oldGeoSiteBytes) }
        val newGeoIpBytes = validDat(category = "test")
        val newGeoSiteBytes = validDat(category = "test")

        updater(directory, newGeoIpBytes, newGeoSiteBytes).update()

        assertArrayEquals(newGeoIpBytes, oldGeoIp.readBytes())
        assertArrayEquals(newGeoSiteBytes, oldGeoSite.readBytes())
    }

    @Test
    fun rejectsCandidatesWithMissingCategoryIdentifiers() = runBlocking {
        val directory = temporaryFolder.newFolder("candidate-missing-category")
        val oldGeoIpBytes = validDat(category = "test")
        val oldGeoSiteBytes = validDat(category = "test")
        val oldGeoIp = File(directory, NativeXrayAssetInstaller.GEOIP_ASSET).apply { writeBytes(oldGeoIpBytes) }
        val oldGeoSite = File(directory, NativeXrayAssetInstaller.GEOSITE_ASSET).apply { writeBytes(oldGeoSiteBytes) }

        val failure = runCatching {
            updater(directory, validDat(category = ""), validDat(category = "test")).update()
        }.exceptionOrNull()

        assertTrue(failure is java.io.IOException)
        assertArrayEquals(oldGeoIpBytes, oldGeoIp.readBytes())
        assertArrayEquals(oldGeoSiteBytes, oldGeoSite.readBytes())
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
    fun allowsUnusedLegacyCategoriesToDisappearDuringUpstreamMigration() = runBlocking {
        val directory = temporaryFolder.newFolder("legacy-category-migration")
        val legacyCategories = listOf("blacklist-ir", "blacklist-ru", "doh", "in-cn", "in-ir", "in-ru")
        val oldGeoIpBytes = legacyCategories.fold(validDat(category = "test")) { bytes, category ->
            bytes + validDat(category = category, memberCount = 1_200)
        }
        val oldGeoSiteBytes = validDat(category = "test", memberCount = 1_200)
        val oldGeoIp = File(directory, NativeXrayAssetInstaller.GEOIP_ASSET).apply { writeBytes(oldGeoIpBytes) }
        val oldGeoSite = File(directory, NativeXrayAssetInstaller.GEOSITE_ASSET).apply { writeBytes(oldGeoSiteBytes) }
        val candidate = validDat(category = "test", memberCount = 1_100)

        updater(directory, candidate, candidate).update()

        assertArrayEquals(candidate, oldGeoIp.readBytes())
        assertArrayEquals(candidate, oldGeoSite.readBytes())
    }

    @Test
    fun rejectsMigrationWhenADisappearingLegacyCategoryIsStillRequiredByRouting() = runBlocking {
        val directory = temporaryFolder.newFolder("required-legacy-category")
        val oldGeoIpBytes = validDat(category = "in-ir")
        val oldGeoSiteBytes = validDat(category = "test")
        val oldGeoIp = File(directory, NativeXrayAssetInstaller.GEOIP_ASSET).apply { writeBytes(oldGeoIpBytes) }
        val oldGeoSite = File(directory, NativeXrayAssetInstaller.GEOSITE_ASSET).apply { writeBytes(oldGeoSiteBytes) }
        val candidate = validDat(category = "test")
        val updater = updater(
            directory,
            candidate,
            candidate,
            requirements = NativeGeoDataUpdater.GeoDataRequirements(geoIpCategories = setOf("in-ir")),
        )

        val failure = runCatching { updater.update() }.exceptionOrNull()

        assertTrue(failure is java.io.IOException)
        assertArrayEquals(oldGeoIpBytes, oldGeoIp.readBytes())
        assertArrayEquals(oldGeoSiteBytes, oldGeoSite.readBytes())
    }

    @Test
    fun rejectsReleaseMissingSavedRoutingCategories() = runBlocking {
        val directory = temporaryFolder.newFolder("missing-required-categories")
        val oldGeoIpBytes = validDat()
        val oldGeoSiteBytes = validDat()
        val oldGeoIp = File(directory, NativeXrayAssetInstaller.GEOIP_ASSET).apply { writeBytes(oldGeoIpBytes) }
        val oldGeoSite = File(directory, NativeXrayAssetInstaller.GEOSITE_ASSET).apply { writeBytes(oldGeoSiteBytes) }
        val updater = updater(
            directory,
            validDat(),
            validDat(),
            requirements = NativeGeoDataUpdater.GeoDataRequirements(
                geoIpCategories = setOf("us"),
                geoSiteCategories = setOf("gfw"),
            ),
        )

        val failure = runCatching { updater.update() }.exceptionOrNull()

        assertTrue(failure is java.io.IOException)
        assertArrayEquals(oldGeoIpBytes, oldGeoIp.readBytes())
        assertArrayEquals(oldGeoSiteBytes, oldGeoSite.readBytes())
    }

    @Test
    fun rejectsALargeCategoryLosingMostEntriesAndKeepsTheInstalledPair() = runBlocking {
        val directory = temporaryFolder.newFolder("category-shrink")
        val oldGeoIpBytes = validDat(memberCount = 2_000)
        val oldGeoSiteBytes = validDat(memberCount = 2_000)
        val oldGeoIp = File(directory, NativeXrayAssetInstaller.GEOIP_ASSET).apply { writeBytes(oldGeoIpBytes) }
        val oldGeoSite = File(directory, NativeXrayAssetInstaller.GEOSITE_ASSET).apply { writeBytes(oldGeoSiteBytes) }
        val updater = updater(directory, validDat(memberCount = 1), validDat(memberCount = 1))

        val failure = runCatching { updater.update() }.exceptionOrNull()

        assertTrue(failure is java.io.IOException)
        assertArrayEquals(oldGeoIpBytes, oldGeoIp.readBytes())
        assertArrayEquals(oldGeoSiteBytes, oldGeoSite.readBytes())
    }

    @Test
    fun acceptsOrdinaryShrinkAndCategoryNamesWithAnExclamationMark() = runBlocking {
        val directory = temporaryFolder.newFolder("ordinary-shrink")
        val name = "geolocation-!cn"
        val geoIp = File(directory, NativeXrayAssetInstaller.GEOIP_ASSET)
        val geoSite = File(directory, NativeXrayAssetInstaller.GEOSITE_ASSET)
        geoIp.writeBytes(validDat(category = name, memberCount = 2_000))
        geoSite.writeBytes(validDat(category = name, memberCount = 2_000))
        val newBytes = validDat(category = name, memberCount = 1_900)

        updater(directory, newBytes, newBytes).update()

        assertArrayEquals(newBytes, geoIp.readBytes())
        assertArrayEquals(newBytes, geoSite.readBytes())
    }

    @Test
    fun refusesPublicationIfVpnStartsDuringDownload() = runBlocking {
        val directory = temporaryFolder.newFolder("runtime-starts-during-download")
        val oldGeoIpBytes = validDat(category = "TEST")
        val oldGeoSiteBytes = validDat(category = "TEST")
        val oldGeoIp = File(directory, NativeXrayAssetInstaller.GEOIP_ASSET).apply { writeBytes(oldGeoIpBytes) }
        val oldGeoSite = File(directory, NativeXrayAssetInstaller.GEOSITE_ASSET).apply { writeBytes(oldGeoSiteBytes) }
        val compressedIp = validDat(category = "test")
        val compressedSite = validDat(category = "test")
        val metadata = JSONObject()
            .put("tag_name", "20261229231814")
            .put(
                "assets",
                JSONArray()
                    .put(asset("geoip.dat", sha256(compressedIp)))
                    .put(asset("geosite.dat", sha256(compressedSite))),
            )
            .toString()
            .toByteArray()
        var active = false
        val updater = NativeGeoDataUpdater(
            directory,
            connectionFactory = { url ->
                val bytes = when {
                    url.path.endsWith("/releases/latest") -> metadata
                    url.path.endsWith("geoip.dat") -> compressedIp
                    url.path.endsWith("geosite.dat") -> compressedSite
                    else -> error("Unexpected URL: $url")
                }
                if (url.path.endsWith("geosite.dat")) active = true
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
        assertArrayEquals(oldGeoIpBytes, oldGeoIp.readBytes())
        assertArrayEquals(oldGeoSiteBytes, oldGeoSite.readBytes())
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
        requirements: NativeGeoDataUpdater.GeoDataRequirements = NativeGeoDataUpdater.GeoDataRequirements(),
    ): NativeGeoDataUpdater {
        val ipDigest = sha256(geoIp)
        val siteDigest = if (corruptGeoSiteDigest) "0".repeat(64) else sha256(geoSite)
        val metadata = JSONObject()
            .put("tag_name", "20261229231814")
            .put(
                "assets",
                JSONArray()
                    .put(asset("geoip.dat", ipDigest))
                    .put(asset("geosite.dat", siteDigest)),
            )
            .toString()
            .toByteArray()
        return NativeGeoDataUpdater(
            directory,
            connectionFactory = { url ->
                val bytes = when {
                    url.path.endsWith("/releases/latest") -> metadata
                    url.path.endsWith("geoip.dat") -> geoIp
                    url.path.endsWith("geosite.dat") -> geoSite
                    else -> error("Unexpected URL: $url")
                }
                TestConnection(url, bytes)
            },
            runtimeGate = object : NativeGeoDataRuntimeGate {
                override fun <T> whileStopped(block: () -> T): T = block()
            },
            transactionJournal = NativeGeoDataTransactionJournal(directorySync = {}),
            requirementsProvider = { requirements },
        )
    }

    private fun asset(name: String, digest: String) = JSONObject()
        .put("name", name)
        .put("browser_download_url", "https://github.com/Loyalsoldier/v2ray-rules-dat/releases/download/test/$name")
        .put("digest", "sha256:$digest")

    private fun validDat(category: String = "test", memberCount: Int = 1): ByteArray {
        val category = category.toByteArray()
        val record = ByteArrayOutputStream().apply {
            write(0x0a)
            write(category.size)
            write(category)
            repeat(memberCount) {
                write(0x12)
                write(0x00)
            }
        }.toByteArray()
        return ByteArrayOutputStream().apply {
            write(0x0a)
            var length = record.size
            while (length >= 0x80) {
                write((length and 0x7f) or 0x80)
                length = length ushr 7
            }
            write(length)
            write(record)
        }.toByteArray()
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
