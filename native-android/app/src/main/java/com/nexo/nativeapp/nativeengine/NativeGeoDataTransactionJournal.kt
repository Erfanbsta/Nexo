package com.nexo.nativeapp.nativeengine

import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import org.json.JSONArray
import org.json.JSONObject

/**
 * Crash-recoverable publication for the fixed GeoIP/GeoSite filenames consumed by Xray.
 *
 * Backups are copies (not renamed symlinks), so recovery preserves the bytes behind
 * installer-created symlinks. A durable commit marker distinguishes rollback from
 * cleanup after a successful pair replacement.
 */
internal class NativeGeoDataTransactionJournal(
    private val directorySync: (File) -> Unit = ::syncGeoDataDirectory,
) {

    @Synchronized
    fun recover(directory: File) {
        val transaction = File(directory, TRANSACTION_DIR)
        val cleanup = File(directory, CLEANUP_DIR)
        if (cleanup.exists()) deleteTree(cleanup)
        if (!transaction.exists()) return

        if (File(transaction, COMMITTED).isFile) {
            readEntries(transaction).forEach { removeInstallerBacking(directory, it.backing) }
            finishCleanup(transaction, cleanup)
            return
        }

        val manifestFile = File(transaction, MANIFEST)
        if (!manifestFile.isFile) {
            // No target is touched until the complete manifest has been durably written.
            deleteTree(transaction)
            return
        }
        val entries = readEntries(transaction)

        entries.forEach { entry ->
            val target = File(directory, entry.target)
            val backup = File(transaction, entry.backup)
            if (entry.existed) {
                if (!backup.isFile) throw IOException("GeoData recovery backup is missing; active files were left untouched.")
                val restore = File.createTempFile(RESTORE_PREFIX, ".dat", directory)
                try {
                    copyAndSync(backup, restore)
                    Files.move(
                        restore.toPath(),
                        target.toPath(),
                        StandardCopyOption.ATOMIC_MOVE,
                        StandardCopyOption.REPLACE_EXISTING,
                    )
                } finally {
                    restore.delete()
                }
            } else if (target.exists() || Files.isSymbolicLink(target.toPath())) {
                Files.delete(target.toPath())
            }
            removeInstallerBacking(directory, entry.backing)
            syncDirectory(directory)
        }
        finishCleanup(transaction, cleanup)
    }

    @Synchronized
    fun publishPair(directory: File, stagedGeoIp: File, stagedGeoSite: File) {
        recover(directory)
        val transaction = File(directory, TRANSACTION_DIR)
        if (!transaction.mkdir()) throw IOException("Could not create GeoData transaction journal.")
        val targets = listOf(
            stagedGeoIp to NativeXrayAssetInstaller.GEOIP_ASSET,
            stagedGeoSite to NativeXrayAssetInstaller.GEOSITE_ASSET,
        )
        try {
            val entries = JSONArray()
            targets.forEachIndexed { index, (_, targetName) ->
                val target = File(directory, targetName)
                val existed = target.exists() || Files.isSymbolicLink(target.toPath())
                val backupName = "backup-$index"
                if (existed) copyAndSync(target, File(transaction, backupName))
                val backing = if (Files.isSymbolicLink(target.toPath())) {
                    Files.readSymbolicLink(target.toPath()).toString()
                        .takeIf { it.matches(Regex("\\.nexo-xray-geodata-[A-Za-z0-9]+\\.dat")) }
                } else null
                val entry = JSONObject()
                    .put("target", targetName)
                    .put("backup", backupName)
                    .put("existed", existed)
                if (backing != null) entry.put("backing", backing)
                entries.put(entry)
            }
            val manifestTemp = File(transaction, "$MANIFEST.tmp")
            writeSynced(manifestTemp, JSONObject().put("entries", entries).toString())
            Files.move(
                manifestTemp.toPath(),
                File(transaction, MANIFEST).toPath(),
                StandardCopyOption.ATOMIC_MOVE,
                StandardCopyOption.REPLACE_EXISTING,
            )
            syncDirectory(transaction)
            syncDirectory(directory)

            targets.forEach { (staged, targetName) ->
                Files.move(
                    staged.toPath(),
                    File(directory, targetName).toPath(),
                    StandardCopyOption.ATOMIC_MOVE,
                    StandardCopyOption.REPLACE_EXISTING,
                )
                syncDirectory(directory)
            }

            writeSynced(File(transaction, COMMITTED), "committed")
            syncDirectory(transaction)
            syncDirectory(directory)
            readEntries(transaction).forEach { removeInstallerBacking(directory, it.backing) }
            finishCleanup(transaction, File(directory, CLEANUP_DIR))
        } catch (failure: Throwable) {
            runCatching { recover(directory) }.onFailure(failure::addSuppressed)
            throw failure
        }
    }

    private fun readEntries(transaction: File): List<Entry> {
        val manifestFile = File(transaction, MANIFEST)
        return try {
            val array = JSONObject(manifestFile.readText(Charsets.UTF_8)).getJSONArray("entries")
            require(array.length() == 2)
            val entries = (0 until array.length()).map { index ->
                val item = array.getJSONObject(index)
                val target = item.getString("target")
                val backup = item.getString("backup")
                require(target == NativeXrayAssetInstaller.GEOIP_ASSET ||
                    target == NativeXrayAssetInstaller.GEOSITE_ASSET)
                require(backup.matches(Regex("backup-[01]")))
                val backing = item.optString("backing").takeIf {
                    it.matches(Regex("""\.nexo-xray-geodata-[A-Za-z0-9]+\.dat"""))
                }
                Entry(target, backup, item.getBoolean("existed"), backing)
            }
            require(entries.map { it.target }.toSet() == setOf(
                NativeXrayAssetInstaller.GEOIP_ASSET,
                NativeXrayAssetInstaller.GEOSITE_ASSET,
            ))
            require(entries.map { it.backup }.toSet().size == 2)
            entries
        } catch (failure: Exception) {
            throw IOException("GeoData recovery journal is invalid; active files were left untouched.", failure)
        }
    }

    private fun removeInstallerBacking(directory: File, name: String?) {
        if (name == null) return
        val backing = File(directory, name)
        if (backing.parentFile == directory && backing.exists() && !backing.delete()) {
            throw IOException("Could not clean an obsolete installer GeoData backing file.")
        }
    }

    private fun finishCleanup(transaction: File, cleanup: File) {
        if (cleanup.exists()) deleteTree(cleanup)
        if (transaction.exists() && !transaction.renameTo(cleanup)) {
            throw IOException("Could not finalize GeoData transaction journal.")
        }
        syncDirectory(cleanup.parentFile ?: throw IOException("GeoData directory is unavailable."))
        deleteTree(cleanup)
        syncDirectory(cleanup.parentFile ?: throw IOException("GeoData directory is unavailable."))
    }

    private fun writeSynced(file: File, content: String) {
        FileOutputStream(file).use {
            it.write(content.toByteArray(Charsets.UTF_8))
            it.fd.sync()
        }
    }

    private fun copyAndSync(source: File, destination: File) {
        FileInputStream(source).use { input ->
            FileOutputStream(destination).use { output ->
                input.copyTo(output)
                output.fd.sync()
            }
        }
    }

    private fun syncDirectory(directory: File) = directorySync(directory)

    companion object {
        private const val TRANSACTION_DIR = ".nexo-geodata-transaction"
        private const val CLEANUP_DIR = ".nexo-geodata-cleanup"
        private const val MANIFEST = "manifest.json"
        private const val COMMITTED = "COMMITTED"
        private const val RESTORE_PREFIX = ".nexo-geodata-restore-"

        val default = NativeGeoDataTransactionJournal()
    }

    private fun deleteTree(file: File) {
        if (Files.isSymbolicLink(file.toPath()) || !file.isDirectory) {
            if (file.exists() || Files.isSymbolicLink(file.toPath())) Files.delete(file.toPath())
            return
        }
        file.listFiles()?.forEach(::deleteTree)
        if (!file.delete()) throw IOException("Could not clean GeoData transaction files.")
    }

    private data class Entry(val target: String, val backup: String, val existed: Boolean, val backing: String?)
}

private fun syncGeoDataDirectory(directory: File) {
    val descriptor = android.system.Os.open(directory.absolutePath, android.system.OsConstants.O_RDONLY, 0)
    try {
        android.system.Os.fsync(descriptor)
    } finally {
        android.system.Os.close(descriptor)
    }
}
