package com.nexo.nativeapp.data

import android.content.Context
import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.UUID

/** Exercises the real Android SQLite engine and Room schema validation for 1 -> 3. */
class NexoDatabaseMigrationTest {
    @Test
    fun migrationPreservesProfilesAndCreatesDurableMigrationRecordsTable() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val name = "nexo-migration-${UUID.randomUUID()}.db"
        val legacy = context.openOrCreateDatabase(name, Context.MODE_PRIVATE, null)
        try {
            legacy.execSQL(
                """
                CREATE TABLE IF NOT EXISTS profile_references (
                    id TEXT NOT NULL,
                    displayName TEXT NOT NULL,
                    secretKey TEXT NOT NULL,
                    sortOrder INTEGER NOT NULL,
                    groupName TEXT,
                    PRIMARY KEY(id)
                )
                """.trimIndent(),
            )
            legacy.execSQL(
                "INSERT INTO profile_references (id, displayName, secretKey, sortOrder, groupName) VALUES (?, ?, ?, ?, ?)",
                arrayOf<Any>("legacy-1", "Legacy profile", "encrypted-payload", 7, "Favorites"),
            )
            legacy.version = 1
        } finally {
            legacy.close()
        }

        val database = Room.databaseBuilder(context, NexoDatabase::class.java, name)
            .addMigrations(NexoDatabase.MIGRATION_1_2, NexoDatabase.MIGRATION_2_3)
            .build()
        try {
            val migrated = database.profileDao().observeAll().first().single()
            assertEquals("legacy-1", migrated.id)
            assertEquals("Legacy profile", migrated.displayName)
            assertEquals("encrypted-payload", migrated.secretKey)
            assertEquals(7, migrated.sortOrder)
            assertEquals("Favorites", migrated.groupName)
            assertEquals("Local", migrated.protocol)
            assertEquals(null, migrated.subscriptionSourceId)

            val record = MigrationRecordEntity(
                migrationId = "migration-test",
                snapshotSha256 = "a".repeat(64),
                importedCount = 1,
                selectedProfileId = "legacy-1",
                completedAtEpochMillis = 1L,
            )
            database.profileDao().insertMigrationRecord(record)
            assertEquals(record, database.profileDao().getMigrationRecord("migration-test"))
            assertEquals(3, database.openHelper.writableDatabase.version)
        } finally {
            database.close()
            context.deleteDatabase(name)
        }
    }
}
