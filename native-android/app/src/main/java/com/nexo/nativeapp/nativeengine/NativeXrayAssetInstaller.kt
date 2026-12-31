package com.nexo.nativeapp.nativeengine

import android.content.Context
import android.system.ErrnoException
import android.system.Os
import android.system.OsConstants
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.FileInputStream
import java.security.MessageDigest

/**
 * Installs the Xray GeoIP/GeoSite assets into app-private storage without overwriting
 * caller/Core-managed data. The runtime process must receive both asset environment keys.
 */
class NativeXrayAssetInstaller(
    private val privateDirectory: File,
    private val assetSource: AssetSource,
    private val publisher: AtomicPublisher = AndroidSymlinkPublisher,
    private val maxAssetBytes: Long = MAX_ASSET_BYTES,
) {
    constructor(
        context: Context,
        privateDirectory: File = context.filesDir,
    ) : this(privateDirectory, AssetSource { context.assets.open(it) })

    init {
        require(maxAssetBytes in 1..MAX_ASSET_BYTES)
    }

    fun ensureInstalled(): File {
        if (!privateDirectory.isDirectory && !privateDirectory.mkdirs()) {
            throw IOException("Private Xray asset directory is unavailable.")
        }
        if (!privateDirectory.canWrite()) {
            throw IOException("Private Xray asset directory is not writable.")
        }
        // Recover a process-interrupted updater transaction before Xray assets are read.
        NativeGeoDataTransactionJournal.default.recover(privateDirectory)
        migrateKnownIncompatibleXtlsPair()
        REQUIRED_ASSETS.forEach(::installIfMissing)
        return privateDirectory
    }

    fun configureEnvironment(environment: MutableMap<String, String>): File {
        val directory = ensureInstalled()
        // Xray checks the dotted name before its uppercase alias; bind both to the
        // same app-private directory and never inherit an arbitrary parent value.
        environment[XRAY_ASSET_ENV] = directory.absolutePath
        environment[XRAY_ASSET_ENV_ALIAS] = directory.absolutePath
        return directory
    }

    /**
     * One-time recovery for the exact XTLS Lite + Standard pair previously shipped
     * by Nexo's updater. Only replace when both complete files match known SHA-256
     * fingerprints; arbitrary caller-managed GeoData is never overwritten.
     */
    private fun migrateKnownIncompatibleXtlsPair() {
        val geoIp = File(privateDirectory, GEOIP_ASSET)
        val geoSite = File(privateDirectory, GEOSITE_ASSET)
        if (!geoIp.isFile || !geoSite.isFile) return
        if (sha256(geoIp) != LEGACY_XTLS_GEOIP_SHA256 ||
            sha256(geoSite) != LEGACY_XTLS_GEOSITE_SHA256
        ) return
        // Do not mutate assets underneath an active in-process Xray session.
        if (NativeVpnGeoDataRuntimeGate.isActive()) return

        val stagedGeoIp = File.createTempFile(".nexo-geodata-restore-", ".geoip", privateDirectory)
        val stagedGeoSite = File.createTempFile(".nexo-geodata-restore-", ".geosite", privateDirectory)
        try {
            copyBundledAsset(GEOIP_ASSET, stagedGeoIp)
            copyBundledAsset(GEOSITE_ASSET, stagedGeoSite)
            NativeVpnGeoDataRuntimeGate.whileStopped {
                NativeGeoDataTransactionJournal.default.publishPair(privateDirectory, stagedGeoIp, stagedGeoSite)
            }
            runCatching { NativeGeoDataMetadataStore(privateDirectory).record(PINNED_LOYAL_TAG) }
        } finally {
            stagedGeoIp.delete()
            stagedGeoSite.delete()
        }
    }

    private fun copyBundledAsset(name: String, destination: File) {
        assetSource.open(name).use { input ->
            FileOutputStream(destination).use { output ->
                copyBounded(input, output)
                output.fd.sync()
            }
        }
    }

    private fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        FileInputStream(file).use { input ->
            val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                digest.update(buffer, 0, count)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    private fun installIfMissing(name: String) {
        val target = File(privateDirectory, name)
        if (target.exists()) {
            requireUsableTarget(target)
            return
        }

        val staged = File.createTempFile(STAGING_PREFIX, STAGING_SUFFIX, privateDirectory)
        var published = false
        try {
            assetSource.open(name).use { input ->
                FileOutputStream(staged).use { output ->
                    copyBounded(input, output)
                    output.fd.sync()
                }
            }
            if (!staged.setReadable(false, false) ||
                !staged.setWritable(false, false) ||
                !staged.setReadable(true, true) ||
                !staged.setWritable(true, true)
            ) {
                throw IOException("Could not restrict private Xray asset permissions.")
            }

            val didPublish = publisher.publish(staged, target)
            if (didPublish) {
                try {
                    requireUsableTarget(target)
                    published = true
                } catch (failure: Throwable) {
                    // We created this link, but no asset owner can safely retain it
                    // if validation fails. Unlink only while it still resolves to
                    // our unique staged file; never remove a competing publisher's target.
                    val stillOurLink = runCatching {
                        java.nio.file.Files.readSymbolicLink(target.toPath()).fileName.toString() == staged.name
                    }.getOrDefault(false)
                    if (stillOurLink && !target.delete()) {
                        failure.addSuppressed(IOException("Could not remove invalid published Xray asset link."))
                    }
                    throw failure
                }
            } else {
                // A competing publisher won; preserve it only if it is usable.
                requireUsableTarget(target)
            }
        } finally {
            if (!published && staged.exists() && !staged.delete()) {
                throw IOException("Could not clean staged Xray asset.")
            }
        }
    }

    private fun copyBounded(input: InputStream, output: FileOutputStream) {
        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
        var total = 0L
        while (true) {
            val count = input.read(buffer)
            if (count < 0) break
            total += count
            if (total > maxAssetBytes) {
                throw IOException("Bundled Xray asset exceeds the size limit.")
            }
            output.write(buffer, 0, count)
        }
        if (total == 0L) throw IOException("Bundled Xray asset is empty.")
    }

    private fun requireUsableTarget(target: File) {
        if (!target.isFile || !target.canRead() || target.length() == 0L) {
            throw IOException("Existing Xray asset is not a readable file.")
        }
    }

    fun interface AssetSource {
        fun open(name: String): InputStream
    }

    fun interface AtomicPublisher {
        /** Returns true when this staged file was published; false when target already exists. */
        fun publish(staged: File, target: File): Boolean
    }

    private object AndroidSymlinkPublisher : AtomicPublisher {
        override fun publish(staged: File, target: File): Boolean {
            return try {
                // Same-directory relative symlink is atomic and create-only. The staged
                // backing file remains app-owned so the link stays valid after install.
                Os.symlink(staged.name, target.absolutePath)
                true
            } catch (failure: ErrnoException) {
                if (failure.errno == OsConstants.EEXIST) false
                else throw IOException("Could not publish bundled Xray asset.", failure)
            }
        }
    }

    companion object {
        const val MAX_ASSET_BYTES = 128L * 1024 * 1024
        const val GEOIP_ASSET = "geoip.dat"
        const val GEOSITE_ASSET = "geosite.dat"
        const val XRAY_ASSET_ENV = "xray.location.asset"
        const val XRAY_ASSET_ENV_ALIAS = "XRAY_LOCATION_ASSET"
        private const val PINNED_LOYAL_TAG = "202610162206"
        private const val LEGACY_XTLS_GEOIP_SHA256 = "5d79e6d5243745581f8fe240e0b0a07f903a860a702c323815562843186c6692"
        private const val LEGACY_XTLS_GEOSITE_SHA256 = "8da4cc014a3b38413fc72739e6a80e28a0812d795c45010a00c72167f5fffb69"
        private const val STAGING_PREFIX = ".nexo-xray-geodata-"
        private const val STAGING_SUFFIX = ".dat"
        private val REQUIRED_ASSETS = listOf(GEOIP_ASSET, GEOSITE_ASSET)
    }
}
