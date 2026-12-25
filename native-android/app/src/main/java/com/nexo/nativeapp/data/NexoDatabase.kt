package com.nexo.nativeapp.data
import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
@Database(entities = [ProfileEntity::class, MigrationRecordEntity::class], version = 3, exportSchema = true)
abstract class NexoDatabase : RoomDatabase() {
    abstract fun profileDao(): ProfileDao
    companion object {
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(database: SupportSQLiteDatabase) {
                database.execSQL("CREATE TABLE IF NOT EXISTS migration_records (migrationId TEXT NOT NULL, snapshotSha256 TEXT NOT NULL, importedCount INTEGER NOT NULL, selectedProfileId TEXT, completedAtEpochMillis INTEGER NOT NULL, PRIMARY KEY(migrationId))")
            }
        }
        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(database: SupportSQLiteDatabase) {
                database.execSQL("ALTER TABLE profile_references ADD COLUMN protocol TEXT NOT NULL DEFAULT 'Local'")
                database.execSQL("ALTER TABLE profile_references ADD COLUMN subscriptionSourceId TEXT DEFAULT NULL")
            }
        }
    }
}
