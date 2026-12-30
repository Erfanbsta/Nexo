package com.nexo.nativeapp.nativeengine

import java.io.File
import java.nio.file.Files
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class NativeGeoDataTransactionJournalTest {
    @get:Rule val temporaryFolder = TemporaryFolder()

    @Test
    fun recoversInterruptedPairAndRestoresBytesBehindInstallerSymlinks() {
        val directory = temporaryFolder.newFolder("recovery")
        val oldBacking = File(directory, ".nexo-xray-geodata-old123.dat").apply { writeText("previous-ip") }
        Files.createSymbolicLink(
            File(directory, NativeXrayAssetInstaller.GEOIP_ASSET).toPath(),
            oldBacking.toPath().fileName,
        )
        File(directory, NativeXrayAssetInstaller.GEOSITE_ASSET).writeText("previous-site")

        val transaction = File(directory, ".nexo-geodata-transaction").apply { mkdir() }
        File(transaction, "backup-0").writeText("previous-ip")
        File(transaction, "backup-1").writeText("previous-site")
        Files.delete(File(directory, NativeXrayAssetInstaller.GEOIP_ASSET).toPath())
        File(directory, NativeXrayAssetInstaller.GEOIP_ASSET).writeText("partially-published-ip")
        File(directory, NativeXrayAssetInstaller.GEOSITE_ASSET).writeText("previous-site")
        writeManifest(transaction, includeBacking = true)

        journal().recover(directory)

        assertEquals("previous-ip", File(directory, NativeXrayAssetInstaller.GEOIP_ASSET).readText())
        assertEquals("previous-site", File(directory, NativeXrayAssetInstaller.GEOSITE_ASSET).readText())
        assertFalse(Files.isSymbolicLink(File(directory, NativeXrayAssetInstaller.GEOIP_ASSET).toPath()))
        assertFalse(oldBacking.exists())
        assertFalse(transaction.exists())
    }

    @Test
    fun committedTransactionKeepsNewPairAndCleansOldSymlinkBacking() {
        val directory = temporaryFolder.newFolder("committed")
        val oldBacking = File(directory, ".nexo-xray-geodata-old456.dat").apply { writeText("old-ip") }
        File(directory, NativeXrayAssetInstaller.GEOIP_ASSET).writeText("new-ip")
        File(directory, NativeXrayAssetInstaller.GEOSITE_ASSET).writeText("new-site")
        val transaction = File(directory, ".nexo-geodata-transaction").apply { mkdir() }
        writeManifest(transaction, backingName = oldBacking.name, includeBacking = true)
        File(transaction, "COMMITTED").writeText("committed")

        journal().recover(directory)

        assertEquals("new-ip", File(directory, NativeXrayAssetInstaller.GEOIP_ASSET).readText())
        assertEquals("new-site", File(directory, NativeXrayAssetInstaller.GEOSITE_ASSET).readText())
        assertFalse(oldBacking.exists())
        assertFalse(transaction.exists())
    }

    @Test
    fun publishesBothStagedFilesAndRemovesTransactionDirectory() {
        val directory = temporaryFolder.newFolder("publish")
        File(directory, NativeXrayAssetInstaller.GEOIP_ASSET).writeText("old-ip")
        File(directory, NativeXrayAssetInstaller.GEOSITE_ASSET).writeText("old-site")
        val stagedIp = File(directory, "staged-ip").apply { writeText("new-ip") }
        val stagedSite = File(directory, "staged-site").apply { writeText("new-site") }

        journal().publishPair(directory, stagedIp, stagedSite)

        assertEquals("new-ip", File(directory, NativeXrayAssetInstaller.GEOIP_ASSET).readText())
        assertEquals("new-site", File(directory, NativeXrayAssetInstaller.GEOSITE_ASSET).readText())
        assertFalse(File(directory, ".nexo-geodata-transaction").exists())
    }

    private fun journal() = NativeGeoDataTransactionJournal(directorySync = {})

    private fun writeManifest(
        transaction: File,
        backingName: String = ".nexo-xray-geodata-old123.dat",
        includeBacking: Boolean,
    ) {
        val ip = JSONObject()
            .put("target", NativeXrayAssetInstaller.GEOIP_ASSET)
            .put("backup", "backup-0")
            .put("existed", true)
        if (includeBacking) ip.put("backing", backingName)
        val site = JSONObject()
            .put("target", NativeXrayAssetInstaller.GEOSITE_ASSET)
            .put("backup", "backup-1")
            .put("existed", true)
        File(transaction, "manifest.json").writeText(
            JSONObject().put("entries", JSONArray().put(ip).put(site)).toString(),
        )
    }
}
