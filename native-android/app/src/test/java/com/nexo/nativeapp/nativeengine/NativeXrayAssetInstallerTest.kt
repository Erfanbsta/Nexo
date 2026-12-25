package com.nexo.nativeapp.nativeengine

import java.io.ByteArrayInputStream
import java.io.File
import java.io.IOException
import java.nio.file.FileAlreadyExistsException
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class NativeXrayAssetInstallerTest {
    @get:Rule val temporaryFolder = TemporaryFolder()

    @Test
    fun installsBothBundledAssetsAndConfiguresBothXrayEnvironmentKeys() {
        val directory = temporaryFolder.newFolder("assets")
        val installer = installer(directory)

        val environment = mutableMapOf("xray.location.asset" to "untrusted", "XRAY_LOCATION_ASSET" to "untrusted")
        val result = installer.configureEnvironment(environment)

        assertEquals(directory.absolutePath, result.absolutePath)
        assertEquals(directory.absolutePath, environment[NativeXrayAssetInstaller.XRAY_ASSET_ENV])
        assertEquals(directory.absolutePath, environment[NativeXrayAssetInstaller.XRAY_ASSET_ENV_ALIAS])
        assertEquals("geoip-data", File(directory, NativeXrayAssetInstaller.GEOIP_ASSET).readText())
        assertEquals("geosite-data", File(directory, NativeXrayAssetInstaller.GEOSITE_ASSET).readText())
    }

    @Test
    fun preservesExistingCallerManagedAssetsWithoutOpeningBundledCopies() {
        val directory = temporaryFolder.newFolder("existing-assets")
        File(directory, NativeXrayAssetInstaller.GEOIP_ASSET).writeText("caller-geoip")
        File(directory, NativeXrayAssetInstaller.GEOSITE_ASSET).writeText("caller-geosite")
        val installer = NativeXrayAssetInstaller(
            directory,
            NativeXrayAssetInstaller.AssetSource { throw AssertionError("Existing assets must not be overwritten") },
            symlinkPublisher(),
        )

        installer.ensureInstalled()

        assertEquals("caller-geoip", File(directory, NativeXrayAssetInstaller.GEOIP_ASSET).readText())
        assertEquals("caller-geosite", File(directory, NativeXrayAssetInstaller.GEOSITE_ASSET).readText())
    }

    @Test
    fun rejectsOversizedAssetAndRemovesPartialStagingFile() {
        val directory = temporaryFolder.newFolder("oversized-assets")
        val installer = NativeXrayAssetInstaller(
            directory,
            NativeXrayAssetInstaller.AssetSource { ByteArrayInputStream("12345".toByteArray()) },
            symlinkPublisher(),
            maxAssetBytes = 4,
        )

        val failure = runCatching { installer.ensureInstalled() }.exceptionOrNull()

        assertTrue(failure is IOException)
        assertFalse(File(directory, NativeXrayAssetInstaller.GEOIP_ASSET).exists())
        assertEquals(0, requireNotNull(directory.listFiles()).size)
    }

    @Test
    fun rejectsEmptyAssetWithoutPublishing() {
        val directory = temporaryFolder.newFolder("empty-assets")
        val installer = NativeXrayAssetInstaller(
            directory,
            NativeXrayAssetInstaller.AssetSource { ByteArrayInputStream(ByteArray(0)) },
            symlinkPublisher(),
        )

        val failure = runCatching { installer.ensureInstalled() }.exceptionOrNull()

        assertTrue(failure is IOException)
        assertFalse(File(directory, NativeXrayAssetInstaller.GEOIP_ASSET).exists())
    }

    @Test
    fun removesItsDanglingPublishedSymlinkWhenTargetVerificationFails() {
        val directory = temporaryFolder.newFolder("invalid-published-link")
        val installer = NativeXrayAssetInstaller(
            directory,
            NativeXrayAssetInstaller.AssetSource { ByteArrayInputStream("bundled".toByteArray()) },
            NativeXrayAssetInstaller.AtomicPublisher { staged, target ->
                Files.createSymbolicLink(target.toPath(), staged.toPath().fileName)
                assertTrue(staged.delete())
                true
            },
        )

        val failure = runCatching { installer.ensureInstalled() }.exceptionOrNull()

        assertTrue(failure is IOException)
        assertFalse(Files.isSymbolicLink(File(directory, NativeXrayAssetInstaller.GEOIP_ASSET).toPath()))
        assertEquals(0, requireNotNull(directory.listFiles()).size)
    }

    @Test
    fun concurrentPublicationPreservesExistingFileAndDeletesStagedCopy() {
        val directory = temporaryFolder.newFolder("racing-assets")
        val publisher = NativeXrayAssetInstaller.AtomicPublisher { _, target ->
            target.writeText("published-by-other-owner")
            false
        }
        val installer = NativeXrayAssetInstaller(
            directory,
            NativeXrayAssetInstaller.AssetSource { ByteArrayInputStream("bundled".toByteArray()) },
            publisher,
        )

        installer.ensureInstalled()

        assertEquals("published-by-other-owner", File(directory, NativeXrayAssetInstaller.GEOIP_ASSET).readText())
        assertEquals("published-by-other-owner", File(directory, NativeXrayAssetInstaller.GEOSITE_ASSET).readText())
        assertEquals(2, requireNotNull(directory.listFiles()).size)
    }

    @Test
    fun publisherFailureCleansStagedFile() {
        val directory = temporaryFolder.newFolder("publisher-failure")
        val installer = NativeXrayAssetInstaller(
            directory,
            NativeXrayAssetInstaller.AssetSource { ByteArrayInputStream("bundled".toByteArray()) },
            NativeXrayAssetInstaller.AtomicPublisher { _, _ -> throw IOException("publish failed") },
        )

        val failure = runCatching { installer.ensureInstalled() }.exceptionOrNull()

        assertTrue(failure is IOException)
        assertEquals(0, requireNotNull(directory.listFiles()).size)
    }

    private fun installer(directory: File) = NativeXrayAssetInstaller(
        directory,
        NativeXrayAssetInstaller.AssetSource { name ->
            ByteArrayInputStream(
                when (name) {
                    NativeXrayAssetInstaller.GEOIP_ASSET -> "geoip-data".toByteArray()
                    NativeXrayAssetInstaller.GEOSITE_ASSET -> "geosite-data".toByteArray()
                    else -> error("Unexpected asset name")
                }
            )
        },
        symlinkPublisher(),
    )

    private fun symlinkPublisher() = NativeXrayAssetInstaller.AtomicPublisher { staged, target ->
        try {
            Files.createSymbolicLink(target.toPath(), staged.toPath().fileName)
            true
        } catch (_: FileAlreadyExistsException) {
            false
        }
    }
}
