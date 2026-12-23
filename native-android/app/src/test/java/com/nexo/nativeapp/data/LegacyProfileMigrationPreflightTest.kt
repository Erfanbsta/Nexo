package com.nexo.nativeapp.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class LegacyProfileMigrationPreflightTest {
    private fun record(id: String = "p-1") = LegacyProfileImportRecord(
        id = id, displayName = "Sample", groupName = "Personal",
        payloadJson = """{"id":"$id","uri":"vless://secret@example.test"}""",
    )

    @Test fun validSnapshotPreservesOrderAndSelectedProfile() {
        val snapshot = LegacyProfileExportSnapshot(1, "p-2", listOf(record("p-1"), record("p-2")))
        val plan = LegacyProfileMigrationPreflight.prepare(snapshot)
        assertEquals(listOf("p-1", "p-2"), plan.profiles.map { it.id })
        assertEquals("p-2", plan.selectedProfileId)
    }

    @Test fun rejectsUnsupportedSchema() { assertThrows(IllegalArgumentException::class.java) {
        LegacyProfileMigrationPreflight.prepare(LegacyProfileExportSnapshot(99, null, listOf(record())))
    } }

    @Test fun rejectsDuplicateSourceIds() { assertThrows(IllegalArgumentException::class.java) {
        LegacyProfileMigrationPreflight.prepare(LegacyProfileExportSnapshot(1, null, listOf(record(), record())))
    } }

    @Test fun rejectsExistingNativeIdConflict() { assertThrows(IllegalArgumentException::class.java) {
        LegacyProfileMigrationPreflight.prepare(
            LegacyProfileExportSnapshot(1, "p-1", listOf(record())), setOf("p-1"),
        )
    } }

    @Test fun rejectsMissingSelectedId() { assertThrows(IllegalArgumentException::class.java) {
        LegacyProfileMigrationPreflight.prepare(LegacyProfileExportSnapshot(1, "missing", listOf(record())))
    } }

    @Test fun rejectsOversizedProfileIdentifiersAndDisplayNames() {
        assertThrows(IllegalArgumentException::class.java) {
            LegacyProfileMigrationPreflight.prepare(
                LegacyProfileExportSnapshot(1, null, listOf(record(id = "x".repeat(LegacyProfileMigrationPreflight.MAX_PROFILE_ID_LENGTH + 1)))),
            )
        }
        assertThrows(IllegalArgumentException::class.java) {
            LegacyProfileMigrationPreflight.prepare(
                LegacyProfileExportSnapshot(1, null, listOf(record().copy(displayName = "x".repeat(LegacyProfileMigrationPreflight.MAX_DISPLAY_NAME_LENGTH + 1)))),
            )
        }
    }

    @Test fun rejectsOversizedGroupNames() {
        assertThrows(IllegalArgumentException::class.java) {
            LegacyProfileMigrationPreflight.prepare(
                LegacyProfileExportSnapshot(1, null, listOf(record().copy(
                    groupName = "x".repeat(LegacyProfileMigrationPreflight.MAX_GROUP_NAME_LENGTH + 1),
                ))),
            )
        }
    }

    @Test fun rejectsEmptyPayload() { assertThrows(IllegalArgumentException::class.java) {
        LegacyProfileMigrationPreflight.prepare(
            LegacyProfileExportSnapshot(1, null, listOf(record().copy(payloadJson = " "))),
        )
    } }
}
