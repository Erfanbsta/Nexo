package com.nexo.nativeapp.data

import androidx.sqlite.db.SupportSQLiteDatabase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.lang.reflect.Proxy

class NexoDatabaseMigrationTest {
    @Test
    fun migration1To2CreatesDurableMigrationRecordTable() {
        val statements = mutableListOf<String>()
        val database = Proxy.newProxyInstance(
            SupportSQLiteDatabase::class.java.classLoader,
            arrayOf(SupportSQLiteDatabase::class.java),
        ) { _, method, args ->
            when (method.name) {
                "execSQL" -> {
                    statements += args?.get(0) as String
                    null
                }
                "toString" -> "RecordingSupportSQLiteDatabase"
                "hashCode" -> System.identityHashCode(statements)
                "equals" -> false
                else -> defaultValue(method.returnType)
            }
        } as SupportSQLiteDatabase

        val migration = NexoDatabase.MIGRATION_1_2
        migration.migrate(database)

        assertEquals(1, migration.startVersion)
        assertEquals(2, migration.endVersion)
        assertEquals(1, statements.size)

        val sql = statements.single().replace(Regex("\\s+"), " ").trim()
        assertTrue(sql.startsWith("CREATE TABLE IF NOT EXISTS migration_records "))
        listOf(
            "migrationId TEXT NOT NULL",
            "snapshotSha256 TEXT NOT NULL",
            "importedCount INTEGER NOT NULL",
            "selectedProfileId TEXT",
            "completedAtEpochMillis INTEGER NOT NULL",
            "PRIMARY KEY(migrationId)",
        ).forEach { column ->
            assertTrue("Missing migration column/constraint: $column", sql.contains(column))
        }
    }

    private fun defaultValue(type: Class<*>): Any? = when (type) {
        java.lang.Boolean.TYPE -> false
        java.lang.Byte.TYPE -> 0.toByte()
        java.lang.Short.TYPE -> 0.toShort()
        java.lang.Integer.TYPE -> 0
        java.lang.Long.TYPE -> 0L
        java.lang.Float.TYPE -> 0f
        java.lang.Double.TYPE -> 0.0
        java.lang.Character.TYPE -> '\u0000'
        else -> null
    }
}
