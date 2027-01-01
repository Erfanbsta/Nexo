package com.nexo.nativeapp.nativeengine

import org.json.JSONArray
import org.json.JSONObject

/** Lossless typed editor helpers for the TCP Fragment entry in Xray streamSettings.finalmask. */
internal object NativeFinalMaskEditor {
    private val fragmentFields = setOf("packets", "length", "delay", "maxsplit")

    fun isValid(raw: String): Boolean = runCatching { validateContainers(parse(raw)) }.isSuccess

    fun hasTcpFragment(raw: String): Boolean = runCatching {
        findFragment(parse(raw)) != null
    }.getOrDefault(false)

    fun fragmentField(raw: String, field: String): String? {
        require(field in fragmentFields) { "Unsupported Fragment editor field." }
        val settings = findFragment(parse(raw))?.optJSONObject("settings") ?: return null
        val value = settings.opt(field) ?: return null
        return if (value === JSONObject.NULL) null else value.toString()
    }

    fun setFragmentEnabled(raw: String, enabled: Boolean): String {
        val root = parse(raw)
        validateContainers(root)
        val tcp = field(root, "tcp") as? JSONArray
        if (enabled) {
            if (findFragment(root) != null) return root.toString()
            val masks = tcp ?: JSONArray().also { root.put("tcp", it) }
            masks.put(defaultFragment())
        } else if (tcp != null) {
            val retained = JSONArray()
            for (index in 0 until tcp.length()) {
                val mask = tcp.getJSONObject(index)
                if (!mask.optString("type").equals("fragment", ignoreCase = true)) retained.put(mask)
            }
            if (retained.length() == 0) root.remove("tcp") else root.put("tcp", retained)
        }
        return if (root.length() == 0) "" else root.toString()
    }

    fun updateFragmentField(raw: String, field: String, value: String): String {
        require(field in fragmentFields) { "Unsupported Fragment editor field." }
        val root = parse(raw)
        validateContainers(root)
        val tcp = field(root, "tcp") as? JSONArray ?: JSONArray().also { root.put("tcp", it) }
        var fragment = findFragment(root)
        if (fragment == null) {
            fragment = defaultFragment()
            tcp.put(fragment)
        }
        val settings = fragment.optJSONObject("settings") ?: JSONObject().also { fragment.put("settings", it) }
        if (value.isBlank()) settings.remove(field) else settings.put(field, value)
        if (settings.length() == 0) fragment.remove("settings")
        return root.toString()
    }

    private fun parse(raw: String): JSONObject = if (raw.isBlank()) JSONObject() else JSONObject(raw)

    private fun validateContainers(root: JSONObject) {
        val tcp = field(root, "tcp")
        val udp = field(root, "udp")
        val quic = field(root, "quicParams")
        require(tcp == null || tcp is JSONArray) { "FinalMask tcp must be an array." }
        require(udp == null || udp is JSONArray) { "FinalMask udp must be an array." }
        require(quic == null || quic is JSONObject) { "FinalMask quicParams must be an object." }
        for (array in listOfNotNull(tcp as? JSONArray, udp as? JSONArray)) {
            for (index in 0 until array.length()) {
                val mask = array.opt(index) as? JSONObject
                    ?: throw IllegalArgumentException("FinalMask entries must be objects.")
                require(mask.opt("type") is String) { "FinalMask entries require a type." }
                val settings = mask.opt("settings")
                require(settings == null || settings === JSONObject.NULL || settings is JSONObject) {
                    "FinalMask settings must be an object."
                }
            }
        }
    }

    private fun findFragment(root: JSONObject): JSONObject? {
        val tcp = field(root, "tcp") as? JSONArray ?: return null
        return (0 until tcp.length()).mapNotNull { tcp.optJSONObject(it) }
            .firstOrNull { it.optString("type").equals("fragment", ignoreCase = true) }
    }

    private fun field(root: JSONObject, name: String): Any? {
        val matches = root.keys().asSequence().filter { it.equals(name, ignoreCase = true) }.toList()
        require(matches.size <= 1) { "Conflicting FinalMask field aliases." }
        return matches.firstOrNull()?.let(root::opt)?.takeUnless { it === JSONObject.NULL }
    }

    private fun defaultFragment(): JSONObject = JSONObject()
        .put("type", "fragment")
        .put("settings", JSONObject().put("packets", "tlshello").put("length", "100-200").put("delay", "10-20"))
}
