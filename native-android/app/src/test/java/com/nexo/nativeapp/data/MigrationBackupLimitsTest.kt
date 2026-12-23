package com.nexo.nativeapp.data

import org.junit.Assert.assertThrows
import org.junit.Test

class MigrationBackupLimitsTest {
    @Test fun acceptsNonEmptySnapshotAtMaximumSize() {
        MigrationBackupLimits.requireSnapshotSize(MigrationBackupLimits.MAX_SNAPSHOT_BYTES)
    }

    @Test fun rejectsEmptyAndOversizedSnapshots() {
        assertThrows(IllegalArgumentException::class.java) { MigrationBackupLimits.requireSnapshotSize(0) }
        assertThrows(IllegalArgumentException::class.java) {
            MigrationBackupLimits.requireSnapshotSize(MigrationBackupLimits.MAX_SNAPSHOT_BYTES + 1)
        }
    }

    @Test fun rejectsEmptyAndOversizedEncryptedBackups() {
        assertThrows(IllegalArgumentException::class.java) { MigrationBackupLimits.requireEncryptedBackupSize(0) }
        assertThrows(IllegalArgumentException::class.java) {
            MigrationBackupLimits.requireEncryptedBackupSize(MigrationBackupLimits.MAX_ENCRYPTED_BACKUP_BYTES.toLong() + 1)
        }
    }
}
