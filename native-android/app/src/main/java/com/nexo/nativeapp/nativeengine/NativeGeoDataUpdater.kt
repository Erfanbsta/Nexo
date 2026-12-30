package com.nexo.nativeapp.nativeengine

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.zip.GZIPInputStream

/**
 * Inert updater for the official XTLS GeoIP Lite + GeoSite Standard pair.
 * Call only while the VPN runtime is stopped; the files are shared with libXray.
 */
internal class NativeGeoDataUpdater(
    private val assetDirectory: File,
    private val connectionFactory: (URL) -> HttpURLConnection = { it.openConnection() as HttpURLConnection },
) {
    suspend fun update(runtimeStopped: Boolean): UpdateResult {
        require(runtimeStopped) { "GeoData can only be replaced while the VPN runtime is stopped." }
        return withContext(Dispatchers.IO) {
            synchronized(LOCK) { updateBlocking() }
        }
    }

    private fun updateBlocking(): UpdateResult {
        if (!assetDirectory.isDirectory && !assetDirectory.mkdirs()) {
            throw IOException("The private Xray asset directory is unavailable.")
        }
        if (!assetDirectory.canWrite()) throw IOException("The private Xray asset directory is not writable.")

        val release = fetchRelease()
        val geoIp = release.assets[GEOIP_NAME] ?: throw IOException("Official GeoIP Lite asset is missing.")
        val geoSite = release.assets[GEOSITE_NAME] ?: throw IOException("Official GeoSite Standard asset is missing.")
        val stagedGeoIp = File.createTempFile(STAGING_PREFIX, ".geoip", assetDirectory)
        val stagedGeoSite = File.createTempFile(STAGING_PREFIX, ".geosite", assetDirectory)
        try {
            downloadAndVerify(geoIp, stagedGeoIp)
            downloadAndVerify(geoSite, stagedGeoSite)
            validateDatEnvelope(stagedGeoIp, "GeoIP")
            validateDatEnvelope(stagedGeoSite, "GeoSite")
            publishPair(stagedGeoIp, stagedGeoSite)
            return UpdateResult(
                release.tag,
                File(assetDirectory, NativeXrayAssetInstaller.GEOIP_ASSET).length(),
                File(assetDirectory, NativeXrayAssetInstaller.GEOSITE_ASSET).length(),
            )
        } finally {
            stagedGeoIp.delete()
            stagedGeoSite.delete()
        }
    }

    private fun fetchRelease(): Release {
        val connection = connectionFactory(URL(LATEST_RELEASE_API))
        val bytes = connection.readBounded(MAX_METADATA_BYTES)
        val json = try {
            JSONObject(bytes.toString(Charsets.UTF_8))
        } catch (failure: Exception) {
            throw IOException("Official GeoData release metadata is invalid.", failure)
        }
        val tag = json.optString("tag_name").takeIf { RELEASE_TAG.matches(it) }
            ?: throw IOException("Official GeoData release tag is invalid.")
        val assetsJson = json.optJSONArray("assets") ?: throw IOException("Official GeoData asset list is missing.")
        val assets = mutableMapOf<String, DownloadAsset>()
        for (index in 0 until assetsJson.length()) {
            val item = assetsJson.optJSONObject(index) ?: continue
            val name = item.optString("name")
            if (name != GEOIP_NAME && name != GEOSITE_NAME) continue
            val url = runCatching { URL(item.optString("browser_download_url")) }.getOrNull() ?: continue
            if (url.protocol != "https" || url.host != "github.com") continue
            val digest = item.optString("digest").removePrefix("sha256:").lowercase()
            if (SHA256.matches(digest)) assets[name] = DownloadAsset(url, digest)
        }
        return Release(tag, assets)
    }

    private fun downloadAndVerify(asset: DownloadAsset, destination: File) {
        val compressed = File.createTempFile(STAGING_PREFIX, ".gz", assetDirectory)
        val connection = connectionFactory(asset.url)
        try {
            connection.writeBounded(compressed, MAX_COMPRESSED_BYTES)
            if (!MessageDigest.isEqual(
                    sha256(compressed).toByteArray(Charsets.US_ASCII),
                    asset.sha256.toByteArray(Charsets.US_ASCII),
                )
            ) throw IOException("GeoData SHA-256 does not match the official GitHub release digest.")

            GZIPInputStream(FileInputStream(compressed).buffered()).use { input ->
                FileOutputStream(destination).use { output ->
                    val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                    var total = 0L
                    while (true) {
                        val count = input.read(buffer)
                        if (count < 0) break
                        total += count
                        if (total > MAX_EXPANDED_BYTES) throw IOException("Expanded GeoData exceeds the 128 MiB safety limit.")
                        output.write(buffer, 0, count)
                    }
                    if (total == 0L) throw IOException("Downloaded GeoData is empty.")
                    output.fd.sync()
                }
            }
        } finally {
            connection.disconnect()
            compressed.delete()
        }
    }

    /** Validates protobuf wire framing and the Xray GeoIPList/GeoSiteList repeated-record envelope. */
    private fun validateDatEnvelope(file: File, label: String) {
        FileInputStream(file).buffered().use { input ->
            var records = 0
            while (true) {
                val key = readVarint(input, allowEof = true) ?: break
                if (key < 0L || key > 0xffffffffL) throw IOException("$label GeoData contains an invalid protobuf key.")
                val field = (key ushr 3).toInt()
                val wire = (key and 7L).toInt()
                if (field == 0) throw IOException("$label GeoData has an invalid protobuf field.")
                when (wire) {
                    0 -> readVarint(input) ?: throw IOException("GeoData contains a truncated protobuf varint.")
                    1 -> skipFully(input, 8)
                    2 -> {
                        val length = readVarint(input) ?: throw IOException("GeoData contains a truncated protobuf length.")
                        if (length < 0L || length > MAX_EXPANDED_BYTES) throw IOException("$label GeoData has an oversized protobuf record.")
                        skipFully(input, length)
                        if (field == 1) {
                            if (length == 0L) throw IOException("$label GeoData contains an empty record.")
                            records++
                        }
                    }
                    5 -> skipFully(input, 4)
                    else -> throw IOException("$label GeoData uses an unsupported protobuf wire type.")
                }
            }
            if (records == 0) throw IOException("$label GeoData contains no Xray records.")
        }
    }

    private fun publishPair(geoIp: File, geoSite: File) {
        val pairs = listOf(
            geoIp to File(assetDirectory, NativeXrayAssetInstaller.GEOIP_ASSET),
            geoSite to File(assetDirectory, NativeXrayAssetInstaller.GEOSITE_ASSET),
        )
        val backups = mutableListOf<File?>()
        try {
            pairs.forEach { (_, target) ->
                val exists = target.exists() || java.nio.file.Files.isSymbolicLink(target.toPath())
                val backup = if (exists) File.createTempFile(STAGING_PREFIX, ".backup", assetDirectory).also {
                    if (!it.delete() || !target.renameTo(it)) throw IOException("Could not stage existing GeoData for replacement.")
                } else null
                backups += backup
            }
            var published = 0
            try {
                pairs.forEach { (staged, target) ->
                    if (!staged.renameTo(target)) throw IOException("Could not publish verified GeoData.")
                    published++
                }
            } catch (failure: Exception) {
                pairs.forEachIndexed { index, (_, target) ->
                    if (index < published && target.exists() && !target.delete()) {
                        failure.addSuppressed(IOException("Could not remove partially published GeoData."))
                    }
                    backups[index]?.let { backup ->
                        if (backup.exists() && !backup.renameTo(target)) {
                            failure.addSuppressed(IOException("Could not restore previous GeoData."))
                        }
                    }
                }
                throw failure
            }
        } catch (failure: Exception) {
            // Restore any old target moved aside before a later backup failed.
            pairs.forEachIndexed { index, (_, target) ->
                backups.getOrNull(index)?.let { backup ->
                    if (backup.exists() && !target.exists() && !backup.renameTo(target)) {
                        failure.addSuppressed(IOException("Could not restore previous GeoData."))
                    }
                }
            }
            throw failure
        }
        backups.filterNotNull().forEach { it.delete() }
    }

    private fun HttpURLConnection.readBounded(maxBytes: Long): ByteArray {
        configure()
        try {
            if (responseCode !in 200..299) throw IOException("GeoData metadata request failed (HTTP $responseCode).")
            inputStream.use { input ->
                val output = ByteArrayOutputStream()
                val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                var total = 0L
                while (true) {
                    val count = input.read(buffer)
                    if (count < 0) break
                    total += count
                    if (total > maxBytes) throw IOException("GeoData metadata exceeds its safety limit.")
                    output.write(buffer, 0, count)
                }
                return output.toByteArray()
            }
        } finally {
            disconnect()
        }
    }

    private fun HttpURLConnection.writeBounded(destination: File, maxBytes: Long) {
        configure()
        try {
            if (responseCode !in 200..299) throw IOException("GeoData download failed (HTTP $responseCode).")
            inputStream.use { input ->
                FileOutputStream(destination).use { output ->
                    val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                    var total = 0L
                    while (true) {
                        val count = input.read(buffer)
                        if (count < 0) break
                        total += count
                        if (total > maxBytes) throw IOException("Compressed GeoData exceeds its safety limit.")
                        output.write(buffer, 0, count)
                    }
                    output.fd.sync()
                }
            }
        } finally {
            disconnect()
        }
    }

    private fun HttpURLConnection.configure() {
        connectTimeout = CONNECT_TIMEOUT_MS
        readTimeout = READ_TIMEOUT_MS
        instanceFollowRedirects = true
        setRequestProperty("User-Agent", "Nexo-Android")
        setRequestProperty("Accept-Encoding", "identity")
        connect()
        if (url.protocol != "https") {
            disconnect()
            throw IOException("GeoData downloads must use HTTPS.")
        }
    }

    private fun readVarint(input: java.io.InputStream, allowEof: Boolean = false): Long? {
        var result = 0L
        var shift = 0
        var first = true
        while (shift < 64) {
            val byte = input.read()
            if (byte < 0) {
                if (allowEof && first) return null
                throw IOException("GeoData contains a truncated protobuf varint.")
            }
            first = false
            if (shift == 63 && byte != 0) throw IOException("GeoData contains an overflowing protobuf varint.")
            result = result or ((byte and 0x7f).toLong() shl shift)
            if (byte and 0x80 == 0) return result
            shift += 7
        }
        throw IOException("GeoData contains an invalid protobuf varint.")
    }

    private fun skipFully(input: java.io.InputStream, length: Long) {
        var remaining = length
        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
        while (remaining > 0) {
            val skipped = input.read(buffer, 0, minOf(buffer.size.toLong(), remaining).toInt())
            if (skipped < 0) throw IOException("GeoData contains a truncated protobuf field.")
            remaining -= skipped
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

    internal data class UpdateResult(val releaseTag: String, val geoIpBytes: Long, val geoSiteBytes: Long)
    private data class Release(val tag: String, val assets: Map<String, DownloadAsset>)
    private data class DownloadAsset(val url: URL, val sha256: String)

    companion object {
        private val LOCK = Any()
        private const val LATEST_RELEASE_API = "https://api.github.com/repos/XTLS/Xray-rules-dat/releases/latest"
        private const val GEOIP_NAME = "geoip-lite.dat.gz"
        private const val GEOSITE_NAME = "geosite.dat.gz"
        private const val MAX_METADATA_BYTES = 2L * 1024 * 1024
        private const val MAX_COMPRESSED_BYTES = 40L * 1024 * 1024
        private const val MAX_EXPANDED_BYTES = NativeXrayAssetInstaller.MAX_ASSET_BYTES
        private const val CONNECT_TIMEOUT_MS = 20_000
        private const val READ_TIMEOUT_MS = 120_000
        private const val STAGING_PREFIX = ".nexo-geodata-update-"
        private val RELEASE_TAG = Regex("[0-9]{14}")
        private val SHA256 = Regex("[0-9a-f]{64}")
    }
}
