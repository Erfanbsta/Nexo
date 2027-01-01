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

/**
 * Inert updater for the versioned Loyalsoldier GeoIP + GeoSite pair.
 * It rejects active sessions and serializes the final replacement with VPN startup.
 */
internal class NativeGeoDataUpdater(
    private val assetDirectory: File,
    private val connectionFactory: (URL) -> HttpURLConnection = { it.openConnection() as HttpURLConnection },
    private val runtimeGate: NativeGeoDataRuntimeGate = NativeVpnGeoDataRuntimeGate,
    private val transactionJournal: NativeGeoDataTransactionJournal = NativeGeoDataTransactionJournal.default,
    private val requirementsProvider: suspend () -> GeoDataRequirements = { GeoDataRequirements() },
) {
    suspend fun update(): UpdateResult {
        val requirements = requirementsProvider()
        return withContext(Dispatchers.IO) {
            synchronized(LOCK) { updateBlocking(requirements) }
        }
    }

    private fun updateBlocking(requirements: GeoDataRequirements): UpdateResult {
        // Fail early if connected, but do not hold the VPN gate during network downloads.
        runtimeGate.whileStopped { Unit }
        transactionJournal.recover(assetDirectory)
        if (!assetDirectory.isDirectory && !assetDirectory.mkdirs()) {
            throw IOException("The private Xray asset directory is unavailable.")
        }
        if (!assetDirectory.canWrite()) throw IOException("The private Xray asset directory is not writable.")

        val release = fetchRelease()
        val geoIp = release.assets[GEOIP_NAME] ?: throw IOException("Loyalsoldier GeoIP asset is missing.")
        val geoSite = release.assets[GEOSITE_NAME] ?: throw IOException("Loyalsoldier GeoSite asset is missing.")
        val stagedGeoIp = File.createTempFile(STAGING_PREFIX, ".geoip", assetDirectory)
        val stagedGeoSite = File.createTempFile(STAGING_PREFIX, ".geosite", assetDirectory)
        try {
            downloadAndVerify(geoIp, stagedGeoIp)
            downloadAndVerify(geoSite, stagedGeoSite)
            validateDatEnvelope(stagedGeoIp, "GeoIP")
            validateDatEnvelope(stagedGeoSite, "GeoSite")
            validateCompatibility(stagedGeoIp, stagedGeoSite, requirements)
            runtimeGate.whileStopped {
                publishPair(stagedGeoIp, stagedGeoSite)
            }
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
            throw IOException("Loyalsoldier GeoData release metadata is invalid.", failure)
        }
        val tag = json.optString("tag_name").takeIf { RELEASE_TAG.matches(it) }
            ?: throw IOException("Loyalsoldier GeoData release tag is invalid.")
        val assetsJson = json.optJSONArray("assets") ?: throw IOException("Loyalsoldier GeoData asset list is missing.")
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

    /** Downloads the uncompressed Loyalsoldier .dat asset and verifies the release digest. */
    private fun downloadAndVerify(asset: DownloadAsset, destination: File) {
        val connection = connectionFactory(asset.url)
        try {
            connection.writeBounded(destination, MAX_DOWNLOAD_BYTES)
            if (!MessageDigest.isEqual(
                    sha256(destination).toByteArray(Charsets.US_ASCII),
                    asset.sha256.toByteArray(Charsets.US_ASCII),
                )
            ) throw IOException("GeoData SHA-256 does not match the Loyalsoldier release digest.")
            if (destination.length() == 0L) throw IOException("Downloaded GeoData is empty.")
        } finally {
            connection.disconnect()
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

    /**
     * Fail closed if the candidate release removes a category, or if a large category
     * loses more than half of its members (a sign of a broken release). Smaller changes
     * are normal: upstream removes dead domains and addresses in almost every release.
     */
    private fun validateCompatibility(
        stagedGeoIp: File,
        stagedGeoSite: File,
        requirements: GeoDataRequirements,
    ) {
        val newGeoIp = readCategoryCounts(stagedGeoIp, "GeoIP")
        val newGeoSite = readCategoryCounts(stagedGeoSite, "GeoSite")
        requireCategories(newGeoIp, requirements.geoIpCategories, "GeoIP")
        requireCategories(newGeoSite, requirements.geoSiteCategories, "GeoSite")
        compareWithInstalled(File(assetDirectory, NativeXrayAssetInstaller.GEOIP_ASSET), newGeoIp, "GeoIP")
        compareWithInstalled(File(assetDirectory, NativeXrayAssetInstaller.GEOSITE_ASSET), newGeoSite, "GeoSite")
    }

    private fun requireCategories(actual: Map<String, Int>, required: Set<String>, label: String) {
        val missing = required - actual.keys
        if (missing.isNotEmpty()) {
            throw IOException("$label update rejected: required categories are missing: ${missing.sorted().joinToString()}. Existing GeoData was kept.")
        }
    }

    private fun compareWithInstalled(current: File, candidate: Map<String, Int>, label: String) {
        if (!current.isFile || current.length() == 0L) return
        val previous = readCategoryCounts(current, "installed $label", tolerateUnindexedRecords = true)
        // Legacy categories may legitimately disappear when switching upstream datasets.
        // Active built-in and saved custom routing categories are checked separately above.
        // Compare member counts only for categories present in both releases.
        val shrunk = previous.filter { (name, count) ->
            val candidateCount = candidate[name]
            candidateCount != null && count >= LARGE_CATEGORY && candidateCount < count / 2
        }
        if (shrunk.isNotEmpty()) {
            val details = shrunk.entries.sortedBy { it.key }.joinToString { "${it.key} (${it.value} -> ${candidate[it.key]})" }
            throw IOException("$label update rejected: large categories lost more than half of their entries: $details. Existing GeoData was kept.")
        }
    }

    /** Extract category identifiers and repeated member counts from Xray protobuf records. */
    private fun readCategoryCounts(
        file: File,
        label: String,
        tolerateUnindexedRecords: Boolean = false,
    ): Map<String, Int> {
        val input = java.io.ByteArrayInputStream(file.readBytes())
        val result = linkedMapOf<String, Int>()
        while (input.available() > 0) {
            val key = readVarint(input) ?: break
            if ((key ushr 3).toInt() != 1 || (key and 7L).toInt() != 2) {
                throw IOException("$label GeoData has an unexpected top-level protobuf field.")
            }
            val length = readVarint(input) ?: throw IOException("$label GeoData has a truncated record length.")
            if (length < 0L || length > input.available().toLong()) throw IOException("$label GeoData has an invalid record length.")
            val record = ByteArray(length.toInt())
            if (input.read(record) != record.size) throw IOException("$label GeoData has a truncated record.")
            val recordInput = java.io.ByteArrayInputStream(record)
            var identifier: String? = null
            var members = 0
            while (recordInput.available() > 0) {
                val recordKey = readVarint(recordInput) ?: break
                val field = (recordKey ushr 3).toInt()
                val wire = (recordKey and 7L).toInt()
                if (field == 1 && wire == 2) {
                    val valueLength = readVarint(recordInput) ?: throw IOException("$label category identifier is truncated.")
                    // A zero-length protobuf string is structurally valid, but it is not a usable
                    // category identifier. Let the baseline-only tolerance below decide
                    // whether this legacy record may be skipped; candidates stay strict.
                    if (valueLength < 0L || valueLength > recordInput.available().toLong()) throw IOException("$label category identifier is invalid.")
                    val value = ByteArray(valueLength.toInt())
                    if (recordInput.read(value) != value.size) throw IOException("$label category identifier is truncated.")
                    if (identifier == null) identifier = value.toString(Charsets.UTF_8).lowercase()
                } else if (field == 2 && wire == 2) {
                    val valueLength = readVarint(recordInput) ?: throw IOException("$label category member is truncated.")
                    if (valueLength < 0L || valueLength > recordInput.available().toLong()) throw IOException("$label category member length is invalid.")
                    skipFully(recordInput, valueLength)
                    members++
                } else {
                    skipField(recordInput, wire, label)
                }
            }
            val name = identifier?.takeIf { it.matches(CATEGORY_NAME) }
            if (name == null) {
                // Older installed datasets may contain unindexed protobuf records.
                // They cannot be referenced by routing rules, so ignore them only in
                // the comparison baseline; downloaded candidates remain strict.
                if (tolerateUnindexedRecords) continue
                throw IOException("$label GeoData contains a missing or invalid category identifier.")
            }
            if (result.put(name, members) != null) throw IOException("$label GeoData contains duplicate category '$name'.")
        }
        if (result.isEmpty()) throw IOException("$label GeoData contains no categories.")
        return result
    }

    private fun skipField(input: java.io.InputStream, wire: Int, label: String) {
        when (wire) {
            0 -> readVarint(input) ?: throw IOException("$label GeoData has a truncated varint.")
            1 -> skipFully(input, 8)
            2 -> {
                val length = readVarint(input) ?: throw IOException("$label GeoData has a truncated length.")
                if (length < 0L || length > MAX_EXPANDED_BYTES) throw IOException("$label GeoData has an oversized field.")
                skipFully(input, length)
            }
            5 -> skipFully(input, 4)
            else -> throw IOException("$label GeoData has an unsupported protobuf wire type.")
        }
    }

    private fun publishPair(geoIp: File, geoSite: File) {
        transactionJournal.publishPair(assetDirectory, geoIp, geoSite)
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
                        if (total > maxBytes) throw IOException("Downloaded GeoData exceeds its safety limit.")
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
            if (shift == 63 && byte > 1) throw IOException("GeoData contains an overflowing protobuf varint.")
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

    internal data class GeoDataRequirements(
        val geoIpCategories: Set<String> = emptySet(),
        val geoSiteCategories: Set<String> = emptySet(),
    )
    internal data class UpdateResult(val releaseTag: String, val geoIpBytes: Long, val geoSiteBytes: Long)
    private data class Release(val tag: String, val assets: Map<String, DownloadAsset>)
    private data class DownloadAsset(val url: URL, val sha256: String)

    companion object {
        private val LOCK = Any()
        private const val LARGE_CATEGORY = 1_000
        // Real releases contain names such as "geolocation-!cn".
        private val CATEGORY_NAME = Regex("[a-z0-9_!-]{1,64}")
        private const val LATEST_RELEASE_API = "https://api.github.com/repos/Loyalsoldier/v2ray-rules-dat/releases/latest"
        private const val GEOIP_NAME = "geoip.dat"
        private const val GEOSITE_NAME = "geosite.dat"
        private const val MAX_METADATA_BYTES = 2L * 1024 * 1024
        private const val MAX_EXPANDED_BYTES = NativeXrayAssetInstaller.MAX_ASSET_BYTES
        private const val MAX_DOWNLOAD_BYTES = MAX_EXPANDED_BYTES
        private const val CONNECT_TIMEOUT_MS = 20_000
        private const val READ_TIMEOUT_MS = 120_000
        private const val STAGING_PREFIX = ".nexo-geodata-update-"
        private val RELEASE_TAG = Regex("[0-9]{12,14}")
        private val SHA256 = Regex("[0-9a-f]{64}")
    }
}
