package com.nexo.nativeapp.data

import android.content.Context
import com.nexo.nativeapp.security.ProfilePayloadCipher
import java.io.File
import java.security.MessageDigest
import java.util.UUID

/** Keystore-encrypted, integrity-checked snapshot stored inside app-private files. */
class MigrationBackupStore(context: Context, private val cipher: ProfilePayloadCipher) : MigrationBackupVerifier {
    private val directory = File(context.filesDir, "profile_migration_backups").apply {
        if (!exists() && !mkdirs()) error("Could not create migration backup directory.")
    }

    suspend fun createVerifiedBackup(snapshotBytes: ByteArray, expectedSha256: String): String {
        require(snapshotBytes.isNotEmpty()) { "Migration snapshot is empty." }
        require(sha256Hex(snapshotBytes).equals(expectedSha256, ignoreCase = true)) { "Snapshot hash mismatch." }
        val id = UUID.randomUUID().toString()
        val target = backupFile(id)
        val temporary = File(directory, "$id.tmp")
        try {
            temporary.writeBytes(cipher.encrypt(snapshotBytes).toByteArray(Charsets.UTF_8))
            check(temporary.renameTo(target)) { "Could not atomically save encrypted migration backup." }
            check(isVerifiedAndRestorable(id, expectedSha256)) { "Backup failed integrity/restore verification." }
            return id
        } catch (failure: Exception) {
            target.delete()
            throw failure
        } finally {
            temporary.delete()
        }
    }

    override suspend fun isVerifiedAndRestorable(backupId: String, snapshotSha256: String): Boolean =
        runCatching {
            val restored = cipher.decrypt(backupFile(backupId).readText(Charsets.UTF_8))
            restored.isNotEmpty() && sha256Hex(restored).equals(snapshotSha256, ignoreCase = true)
        }.getOrDefault(false)

    suspend fun restore(backupId: String, expectedSha256: String): ByteArray {
        val restored = cipher.decrypt(backupFile(backupId).readText(Charsets.UTF_8))
        require(sha256Hex(restored).equals(expectedSha256, ignoreCase = true)) { "Backup integrity verification failed." }
        return restored
    }

    private fun sha256Hex(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    private fun backupFile(id: String): File {
        require(id.matches(Regex("[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}"))) { "Invalid migration backup ID." }
        return File(directory, "$id.enc")
    }
}
