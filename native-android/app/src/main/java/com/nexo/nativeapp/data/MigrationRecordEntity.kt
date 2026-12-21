package com.nexo.nativeapp.data

import androidx.room.Entity
import androidx.room.PrimaryKey

/** Durable completion marker committed atomically with the imported profile batch. */
@Entity(tableName = "migration_records")
data class MigrationRecordEntity(
    @PrimaryKey val migrationId: String,
    val snapshotSha256: String,
    val importedCount: Int,
    val selectedProfileId: String?,
    val completedAtEpochMillis: Long,
)
