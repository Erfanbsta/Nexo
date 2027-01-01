package com.nexo.nativeapp.nativeengine

import com.nexo.nativeapp.migration.VlessEncryptionValidator
import org.json.JSONArray
import org.json.JSONObject

/** Converts VLESS share URIs into a minimal Xray client config. */
object NativeVlessConfigConverter {
    const val MAX_LINK_LENGTH = NativeShareLink.MAX_LINK_LENGTH
    private val UUID = Regex("(?i)[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}|[0-9a-f]{32}")

    fun convert(link: String): String {
        val parsed = NativeShareLink.parse(link, "VLESS")
        require(parsed.scheme == "vless") { "Only VLESS share links are supported by this converter." }
        val uuid = NativeShareLink.decode(parsed.userInfo)
        require(uuid.matches(UUID)) { "VLESS UUID is malformed." }
        val params = parsed.params
        val rawEncryption = params["encryption"].orEmpty()
        val encryption = rawEncryption.ifEmpty { "none" }
        VlessEncryptionValidator.validate(encryption)
        val encrypted = encryption != "none"
        val flow = params["flow"].orEmpty()
        require(flow in setOf("", "none", "xtls-rprx-vision", "xtls-rprx-vision-udp443")) { "Unsupported VLESS flow." }
        val stream = NativeStreamSettings.build(params, parsed.host, "VLESS")
        val vision = flow.startsWith("xtls-")
        // Without VLESS Encryption, Vision only works directly on TCP with TLS or Reality.
        require(!vision || encrypted || (stream.getString("network") == "tcp" && stream.getString("security") != "none")) {
            "VLESS Vision flow requires TCP with TLS or Reality."
        }
        val user = JSONObject().put("id", uuid).put("encryption", encryption)
        if (vision) user.put("flow", flow)
        val settings = JSONObject().put("vnext", JSONArray().put(
            JSONObject().put("address", parsed.host).put("port", parsed.port).put("users", JSONArray().put(user))
        ))
        NativeXrayMultiplexPolicy.fromShareParams("vless", params)?.let { settings.put("multiplex", it) }
        return NativeStreamSettings.config("vless", settings, stream)
    }
}
