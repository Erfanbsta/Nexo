package com.nexo.nativeapp.migration

import com.nexo.nativeapp.data.LegacyProfileExportSnapshot
import com.nexo.nativeapp.data.LegacyProfileImportRecord
import org.json.JSONObject
import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction

/** Strict decoder for the versioned JSON produced by the existing Flutter migration exporter. */
object LegacyProfileSnapshotCodec {
    const val MAX_SNAPSHOT_BYTES = 16 * 1024 * 1024

    fun decode(json: String): LegacyProfileExportSnapshot {
        val bytes = json.toByteArray(Charsets.UTF_8)
        return try {
            decode(bytes)
        } finally {
            bytes.fill(0)
        }
    }

    /** Decode the original file bytes strictly; malformed UTF-8 must never be silently replaced. */
    fun decode(bytes: ByteArray): LegacyProfileExportSnapshot {
        require(bytes.size in 1..MAX_SNAPSHOT_BYTES) {
            "Migration snapshot size is outside the supported limit."
        }
        val json = Charsets.UTF_8.newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
            .decode(ByteBuffer.wrap(bytes))
            .toString()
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
