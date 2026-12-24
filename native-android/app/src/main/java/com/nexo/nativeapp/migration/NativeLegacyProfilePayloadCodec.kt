package com.nexo.nativeapp.migration

import org.json.JSONObject

/**
 * Recognizes the exact ServerModel.toJson() envelope emitted by the Flutter migration
 * exporter. The envelope remains encrypted at rest so legacy metadata is preserved;
 * only its URI is handed to the Native Xray config converters.
 */
data class NativeLegacyProfilePayload(
    val id: String,
    val displayName: String,
    val groupName: String?,
    val uri: String,
    val protocol: String,
)

object NativeLegacyProfilePayloadCodec {
    fun decodeOrNull(raw: String): NativeLegacyProfilePayload? {
        if (!raw.trimStart().startsWith("{")) return null
        val root = try {
            JSONObject(raw)
        } catch (_: Exception) {
            return null
        }
        // These fields distinguish the Flutter ServerModel envelope from Xray JSON.
        if (!root.has("id") || !root.has("name") || !root.has("uri") ||
            !root.has("protocol") || !root.has("createdAt")
        ) return null

        val id = root.optString("id").takeIf { it.isNotBlank() } ?: return null
        val name = root.optString("name").takeIf { it.isNotBlank() } ?: return null
        val uri = root.optString("uri").takeIf { it.isNotBlank() } ?: return null
        val protocol = root.optString("protocol").takeIf { it.isNotBlank() } ?: return null
        val group = if (root.isNull("groupName")) null else root.optString("groupName")
        return NativeLegacyProfilePayload(id, name, group, uri, protocol)
    }

    /** Update the Flutter envelope's display/group fields without discarding provider or subscription metadata. */
    fun replaceMetadata(raw: String, displayName: String, groupName: String?): String {
        val name = displayName.trim()
        val group = groupName?.trim()?.takeIf(String::isNotEmpty)
        require(name.isNotEmpty() && name.length <= 120) {
            "Profile name must contain 1–120 characters."
        }
        require(group == null || group.length <= 120) {
            "Profile group must be at most 120 characters."
        }
        val root = JSONObject(raw)
        require(decodeOrNull(raw) != null) { "Stored legacy profile metadata is invalid." }
        val previousName = root.optString("name")
        root.put("name", name)
        if (previousName != name) {
            // Flutter's copyWith(name: ...) persists a user rename as customName too.
            root.put("customName", name)
        }
        root.put("groupName", group ?: JSONObject.NULL)
        return root.toString()
    }

    /** Update only the connection URI/protocol, preserving all other legacy metadata. */
    fun replaceUri(raw: String, updatedUri: String): String {
        require(updatedUri.isNotBlank()) { "Updated profile URI must not be empty." }
        val root = JSONObject(raw)
        require(decodeOrNull(raw) != null) { "Stored legacy profile metadata is invalid." }
        val protocol = updatedUri.substringBefore("://", "").takeIf { it.isNotBlank() }
            ?: throw IllegalArgumentException("Updated profile URI has no protocol scheme.")
        root.put("uri", updatedUri)
        root.put("protocol", protocol.uppercase())
        return root.toString()
    }
}
