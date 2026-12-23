package com.nexo.nativeapp.data

/** Shared hard limits for the version-1 legacy snapshot and its encrypted on-disk form. */
object MigrationBackupLimits {
    const val MAX_SNAPSHOT_BYTES = 16 * 1024 * 1024
    // AES-GCM adds a 12-byte IV and 16-byte tag; Base64 expands by at most 4/3.
    const val MAX_ENCRYPTED_BACKUP_BYTES = ((MAX_SNAPSHOT_BYTES + 28 + 2) / 3) * 4
    const val MAX_BACKUP_ID_LENGTH = 36

    fun requireSnapshotSize(size: Int) {
        require(size in 1..MAX_SNAPSHOT_BYTES) { "Migration snapshot size is outside the supported limit." }
    }

    fun requireEncryptedBackupSize(size: Long) {
        require(size in 1..MAX_ENCRYPTED_BACKUP_BYTES.toLong()) {
            "Encrypted migration backup size is outside the supported limit."
        }
    }
}
