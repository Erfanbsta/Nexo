package com.nexo.nativeapp.data

import android.content.Context
import android.system.Os
import android.system.OsConstants
import com.nexo.nativeapp.security.ProfilePayloadCipher
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.UUID

/** Keystore-encrypted, integrity-checked snapshot stored inside app-private files. */
class MigrationBackupStore(context: Context, private val cipher: ProfilePayloadCipher) : MigrationBackupVerifier {
    private val directory = File(context.filesDir, "profile_migration_backups").apply {
        if (!exists() && !mkdirs()) error("Could not create migration backup directory.")
        Os.chmod(absolutePath, DIRECTORY_MODE)
    }

    suspend fun createVerifiedBackup(snapshotBytes: ByteArray, expectedSha256: String): String {
        MigrationBackupLimits.requireSnapshotSize(snapshotBytes.size)
        require(expectedSha256.matches(SHA256_PATTERN)) { "Snapshot hash is invalid." }
        require(sha256Hex(snapshotBytes).equals(expectedSha256, ignoreCase = true)) { "Snapshot hash mismatch." }
        val id = UUID.randomUUID().toString()
        val target = backupFile(id)
        val temporary = File(directory, "$id.tmp")
        var published = false
        try {
            check(temporary.createNewFile()) { "Could not create temporary migration backup." }
            Os.chmod(temporary.absolutePath, PRIVATE_FILE_MODE)
            val encrypted = cipher.encrypt(snapshotBytes).toByteArray(Charsets.UTF_8)
            try {
                MigrationBackupLimits.requireEncryptedBackupSize(encrypted.size.toLong())
                FileOutputStream(temporary, false).use { output ->
                    output.write(encrypted)
                    output.fd.sync()
                }
            } finally {
                encrypted.fill(0)
            }
            check(!target.exists() && temporary.renameTo(target)) {
                "Could not atomically publish encrypted migration backup."
            }
            published = true
            check(isVerifiedAndRestorable(id, expectedSha256)) { "Backup failed integrity/restore verification." }
            return id
        } catch (failure: Exception) {
            if (published) target.delete()
            throw failure
        } finally {
            temporary.delete()
        }
    }

    override suspend fun isVerifiedAndRestorable(backupId: String, snapshotSha256: String): Boolean =
        runCatching {
            require(snapshotSha256.matches(SHA256_PATTERN))
            val file = backupFile(backupId)
            MigrationBackupLimits.requireEncryptedBackupSize(file.length())
            val restored = cipher.decrypt(file.readText(Charsets.UTF_8))
            try {
                MigrationBackupLimits.requireSnapshotSize(restored.size)
                sha256Hex(restored).equals(snapshotSha256, ignoreCase = true)
            } finally {
                restored.fill(0)
            }
        }.getOrDefault(false)

    /** Lists only validated backup IDs; callers never receive filesystem paths. */
    fun listBackupIds(): List<String> =
        directory.listFiles { file ->
            file.isFile && file.name.endsWith(".enc") &&
                file.name.removeSuffix(".enc").matches(UUID_PATTERN)
        }.orEmpty()
            .sortedByDescending(File::lastModified)
            .map { it.name.removeSuffix(".enc") }

    /** Restores and verifies a backup without mutating profiles or deleting the encrypted copy. */
    suspend fun restoreVerified(backupId: String): Pair<ByteArray, String> {
        val file = backupFile(backupId)
        MigrationBackupLimits.requireEncryptedBackupSize(file.length())
        val restored = cipher.decrypt(file.readText(Charsets.UTF_8))
        try {
            MigrationBackupLimits.requireSnapshotSize(restored.size)
            val hash = sha256Hex(restored)
            return restored to hash
        } catch (failure: Exception) {
            restored.fill(0)
            throw failure
        }
    }

    suspend fun restore(backupId: String, expectedSha256: String): ByteArray {
        require(expectedSha256.matches(SHA256_PATTERN)) { "Snapshot hash is invalid." }
        val (restored, actualHash) = restoreVerified(backupId)
        if (!actualHash.equals(expectedSha256, ignoreCase = true)) {
            restored.fill(0)
            throw IllegalArgumentException("Backup integrity verification failed.")
        }
        return restored
    }

    private fun sha256Hex(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    private fun backupFile(id: String): File {
        require(id.length == MigrationBackupLimits.MAX_BACKUP_ID_LENGTH && id.matches(UUID_PATTERN)) {
            "Invalid migration backup ID."
        }
        return File(directory, "$id.enc")
    }

    private companion object {
        val DIRECTORY_MODE = OsConstants.S_IRWXU
        val PRIVATE_FILE_MODE = OsConstants.S_IRUSR or OsConstants.S_IWUSR
        val SHA256_PATTERN = Regex("[a-fA-F0-9]{64}")
        val UUID_PATTERN = Regex("[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}")
    }
}
