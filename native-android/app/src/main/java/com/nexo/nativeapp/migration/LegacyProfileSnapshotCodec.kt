package com.nexo.nativeapp.migration

import com.nexo.nativeapp.data.LegacyProfileExportSnapshot
import com.nexo.nativeapp.data.LegacyProfileImportRecord
import com.nexo.nativeapp.data.LegacyAppSettings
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
        val settings = if (root.has("settings") && !root.isNull("settings")) {
            val raw = root.getJSONObject("settings")
            val blocked = if (!raw.has("blockedApplications") || raw.isNull("blockedApplications")) {
                null
            } else {
                raw.getJSONArray("blockedApplications")
            }
            val blockedApps = if (blocked == null) emptyList() else
                (0 until blocked.length()).map { index -> blocked.getString(index) }
            val engineOptions = if (!raw.has("engineOptions") || raw.isNull("engineOptions")) {
                null
            } else {
                raw.getJSONObject("engineOptions").toString()
            }
            LegacyAppSettings(
                dnsMode = raw.optStringOrNull("dnsMode"),
                routingRules = raw.optStringOrNull("routingRules"),
                blockedApplications = blockedApps,
                subscriptionUserAgent = raw.optStringOrNull("subscriptionUserAgent"),
                customDnsEndpoint = raw.optStringOrNull("customDnsEndpoint"),
                customDnsBootstrap = raw.optStringOrNull("customDnsBootstrap"),
                engineOptionsJson = engineOptions,
                theme = raw.optStringOrNull("theme"),
                hapticsEnabled = raw.optBooleanOrNull("hapticsEnabled"),
                reduceMotion = raw.optBooleanOrNull("reduceMotion"),
                textScale = raw.optDoubleOrNull("textScale")?.toFloat(),
            )
        } else null
        return LegacyProfileExportSnapshot(schemaVersion, selected, profiles, settings)
    }

    private fun JSONObject.optStringOrNull(key: String): String? =
        if (!has(key) || isNull(key)) null else getString(key)

    private fun JSONObject.optBooleanOrNull(key: String): Boolean? =
        if (!has(key) || isNull(key)) null else getBoolean(key)

    private fun JSONObject.optDoubleOrNull(key: String): Double? =
        if (!has(key) || isNull(key)) null else getDouble(key)
}
