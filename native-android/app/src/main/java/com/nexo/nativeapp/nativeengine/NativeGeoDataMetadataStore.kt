package com.nexo.nativeapp.nativeengine

import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.io.IOException

/** Records the last successfully published official GeoData pair. */
internal class NativeGeoDataMetadataStore(private val directory: File) {
    fun read(): InstalledMetadata? {
        val file = File(directory, FILE_NAME)
        if (!file.isFile) return null
        return runCatching {
            val json = JSONObject(file.readText(Charsets.UTF_8))
            val tag = json.getString("releaseTag")
            val installedAt = json.getLong("installedAt")
            require(TAG.matches(tag) && installedAt > 0L)
            InstalledMetadata(tag, installedAt)
        }.getOrNull()
    }

    @Synchronized
    fun record(releaseTag: String, installedAt: Long = System.currentTimeMillis()) {
        require(TAG.matches(releaseTag))
        require(installedAt > 0L)
        if (!directory.isDirectory && !directory.mkdirs()) {
            throw IOException("GeoData metadata directory is unavailable.")
        }
        val target = File(directory, FILE_NAME)
        val staged = File.createTempFile(".nexo-geodata-meta-", ".tmp", directory)
        try {
            FileOutputStream(staged).use { output ->
                output.write(
                    JSONObject().put("releaseTag", releaseTag).put("installedAt", installedAt)
                        .toString().toByteArray(Charsets.UTF_8),
                )
                output.fd.sync()
            }
            if (target.exists() && !target.delete()) throw IOException("Could not replace installed GeoData metadata.")
            if (!staged.renameTo(target)) throw IOException("Could not publish installed GeoData metadata.")
        } finally {
            if (staged.exists()) staged.delete()
        }
    }

    internal data class InstalledMetadata(val releaseTag: String, val installedAt: Long)

    private companion object {
        const val FILE_NAME = "nexo-geodata-installed.json"
        val TAG = Regex("[0-9]{14}")
    }
}
