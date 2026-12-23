package com.nexo.nativeapp.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import org.json.JSONObject

class LegacyProfileMigrationPreflightTest {
    private fun record(id: String = "p-1") = LegacyProfileImportRecord(
        id = id, displayName = "Sample", groupName = "Personal",
        payloadJson = JSONObject().apply {
            put("id", id)
            put("name", "Sample")
            put("providerName", "Sample")
            put("customName", JSONObject.NULL)
            put("uri", "vless://123e4567-e89b-12d3-a456-426614174000@example.test:443?type=tcp&security=tls&sni=example.test")
            put("protocol", "VLESS")
            put("createdAt", "2026-12-24T00:00:00.000Z")
            put("subscriptionUrl", JSONObject.NULL)
            put("subscriptionUserAgent", JSONObject.NULL)
            put("groupName", "Personal")
            put("rawInput", JSONObject.NULL)
            put("isFavorite", false)
            put("allowInsecureHttp", false)
            put("allowInsecureCertificate", false)
        }.toString(),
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

    @Test fun rejectsPayloadMetadataThatDoesNotMatchTheOuterRecord() {
        val mismatched = record().copy(
            payloadJson = JSONObject(record().payloadJson).put("id", "different-id").toString(),
        )
        assertThrows(IllegalArgumentException::class.java) {
            LegacyProfileMigrationPreflight.prepare(
                LegacyProfileExportSnapshot(1, null, listOf(mismatched)),
            )
        }
    }

    @Test fun rejectsProtocolMetadataThatDoesNotMatchTheConnectionUri() {
        val mismatched = record().copy(
            payloadJson = JSONObject(record().payloadJson).put("protocol", "TROJAN").toString(),
        )
        assertThrows(IllegalArgumentException::class.java) {
            LegacyProfileMigrationPreflight.prepare(
                LegacyProfileExportSnapshot(1, null, listOf(mismatched)),
            )
        }
    }

    @Test fun rejectsLegacyProfilesWhoseProtocolIsNotSupportedByNative() {
        val unsupported = record().copy(
            payloadJson = JSONObject(record().payloadJson)
                .put("uri", "hysteria2://secret@example.test:443")
                .put("protocol", "HYSTERIA2")
                .toString(),
        )
        assertThrows(IllegalArgumentException::class.java) {
            LegacyProfileMigrationPreflight.prepare(
                LegacyProfileExportSnapshot(1, null, listOf(unsupported)),
            )
        }
    }

    @Test fun rejectsEmptyPayload() { assertThrows(IllegalArgumentException::class.java) {
        LegacyProfileMigrationPreflight.prepare(
            LegacyProfileExportSnapshot(1, null, listOf(record().copy(payloadJson = " "))),
        )
    } }
}
