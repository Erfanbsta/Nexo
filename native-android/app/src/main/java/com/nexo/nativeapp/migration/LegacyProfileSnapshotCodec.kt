package com.nexo.nativeapp.migration

import com.nexo.nativeapp.data.LegacyProfileExportSnapshot
import com.nexo.nativeapp.data.LegacyProfileImportRecord
import org.json.JSONObject

/** Strict decoder for the versioned JSON produced by the existing Flutter migration exporter. */
object LegacyProfileSnapshotCodec {
    const val MAX_SNAPSHOT_BYTES = 16 * 1024 * 1024

    fun decode(json: String): LegacyProfileExportSnapshot {
        require(json.toByteArray(Charsets.UTF_8).size <= MAX_SNAPSHOT_BYTES) {
            "Migration snapshot exceeds 16 MB."
        }
        val root = JSONObject(json)
        require(root.has("schemaVersion") && root.has("profiles")) {
            "Snapshot is missing required schemaVersion or profiles."
        }
        val schemaVersion = root.getInt("schemaVersion")
        val selected = if (root.isNull("selectedProfileId")) null else root.getString("selectedProfileId")
        val rawProfiles = root.getJSONArray("profiles")
        require(rawProfiles.length() <= 500) { "Snapshot contains more than 500 profiles." }
        val profiles = (0 until rawProfiles.length()).map { index ->
            val item = rawProfiles.getJSONObject(index)
            LegacyProfileImportRecord(
                id = item.getString("id"),
                displayName = item.getString("displayName"),
                groupName = if (item.isNull("groupName")) null else item.getString("groupName"),
                payloadJson = item.getString("payloadJson"),
            )
        }
        return LegacyProfileExportSnapshot(schemaVersion, selected, profiles)
    }
}
