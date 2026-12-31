package com.nexo.nativeapp.nativeengine

import org.json.JSONArray
import org.json.JSONObject
import java.math.BigDecimal
import java.util.Locale

/**
 * Applies the pinned Xray v26.12.22 FinalMask registries and QUIC parameter bounds.
 *
 * This is intentionally a schema gate, not a claim that every mask settings object or
 * transport pairing is supported by Nexo. Those require separate source/runtime evidence.
 */
internal object NativeXrayFinalMaskPolicy {
    private val tcpMasks = setOf(
        "filter", "header-custom", "proxy-protocol", "fragment", "sudoku", "xmc",
    )
    private val udpMasks = setOf(
        "filter", "header-custom", "mkcp-legacy", "noise", "salamander",
        "sudoku", "xdns", "xicmp", "realm", "udphop", "turn",
    )
    private val finalMaskFields = setOf("tcp", "udp", "quicparams")
    private val quicFields = setOf(
        "congestion", "bbrprofile", "debug", "brutalup", "brutaldown",
        "brutaldisablelosscompensation", "initstreamreceivewindow",
        "maxstreamreceivewindow", "initconnectionreceivewindow",
        "maxconnectionreceivewindow", "initconnreceivewindow", "maxconnreceivewindow",
        "maxidletimeout", "keepaliveperiod", "disablepathmtudiscovery",
        "disablechromeparrot", "disablegso", "maxincomingstreams",
        "disablestatelessreset", "udphop",
    )
    private val congestionValues = setOf("reno", "bbr", "brutal", "force-brutal")
    private val bbrProfiles = setOf("conservative", "standard", "aggressive")
    private val windowFields = setOf(
        "initstreamreceivewindow", "maxstreamreceivewindow",
        "initconnectionreceivewindow", "maxconnectionreceivewindow",
        "initconnreceivewindow", "maxconnreceivewindow",
    )

    fun validate(config: JSONObject) {
        for (collection in listOf("inbounds", "outbounds")) {
            val entries = field(config, collection) as? JSONArray ?: continue
            for (index in 0 until entries.length()) {
                val entry = entries.opt(index) as? JSONObject ?: continue
                val stream = field(entry, "streamSettings") as? JSONObject ?: continue
                val finalMaskValue = field(stream, "finalmask") ?: continue
                val finalMask = finalMaskValue as? JSONObject
                    ?: throw IllegalArgumentException("Xray streamSettings.finalmask must be an object.")
                for (key in finalMask.keys()) {
                    require(normalize(key) in finalMaskFields) { "Unsupported Xray FinalMask field." }
                }
                validateMasks(field(finalMask, "tcp"), tcpMasks, "TCP")
                validateMasks(field(finalMask, "udp"), udpMasks, "UDP")
                val quicValue = field(finalMask, "quicparams")
                if (quicValue != null) {
                    val quic = quicValue as? JSONObject
                        ?: throw IllegalArgumentException("Xray FinalMask quicParams must be an object.")
                    validateQuic(quic)
                }
            }
        }
    }

    private fun validateMasks(value: Any?, allowed: Set<String>, label: String) {
        if (value == null) return
        val masks = value as? JSONArray
            ?: throw IllegalArgumentException("Xray FinalMask $label masks must be an array.")
        for (index in 0 until masks.length()) {
            val mask = masks.opt(index) as? JSONObject
                ?: throw IllegalArgumentException("Xray FinalMask $label entry must be an object.")
            val type = field(mask, "type") as? String
                ?: throw IllegalArgumentException("Xray FinalMask $label entry requires a type.")
            require(type in allowed) {
                "Unsupported Xray FinalMask $label mask type."
            }
            val settings = field(mask, "settings")
            require(settings == null || settings is JSONObject) {
                "Xray FinalMask mask settings must be an object."
            }
            for (key in mask.keys()) {
                require(normalize(key) in setOf("type", "settings")) {
                    "Unsupported Xray FinalMask mask-entry field."
                }
            }
        }
    }

    private fun validateQuic(quic: JSONObject) {
        for (key in quic.keys()) {
            require(normalize(key) in quicFields) { "Unsupported Xray QUIC parameter field." }
        }
        val congestion = field(quic, "congestion")
        if (congestion != null) {
            require(congestion is String && congestion in congestionValues) {
                "Xray QUIC congestion must be reno, bbr, brutal or force-brutal."
            }
        }
        val bbrProfile = field(quic, "bbrprofile")
        if (bbrProfile != null) {
            require(bbrProfile is String && bbrProfile in bbrProfiles) {
                "Xray QUIC BBR profile is invalid."
            }
        }
        for (key in windowFields) {
            val value = field(quic, key) ?: continue
            val number = exactLong(value) ?: throw IllegalArgumentException("Xray QUIC receive window must be an integer.")
            require(number == 0L || number >= MIN_QUIC_WINDOW) {
                "Xray QUIC receive windows must be zero or at least 16384."
            }
        }
        val idle = optionalLong(quic, "maxidletimeout")
        require(idle == null || idle == 0L || idle in 4L..120L) {
            "Xray QUIC maxIdleTimeout must be zero or 4..120 seconds."
        }
        val keepAlive = optionalLong(quic, "keepaliveperiod")
        require(keepAlive == null || keepAlive == 0L || keepAlive in 2L..60L) {
            "Xray QUIC keepAlivePeriod must be zero or 2..60 seconds."
        }
        val incoming = optionalLong(quic, "maxincomingstreams")
        require(incoming == null || incoming == 0L || incoming >= 8L) {
            "Xray QUIC maxIncomingStreams must be zero or at least 8."
        }
        for (key in setOf("debug", "brutaldisablelosscompensation", "disablepathmtudiscovery",
            "disablechromeparrot", "disablegso", "disablestatelessreset")) {
            val value = field(quic, key) ?: continue
            require(value is Boolean) { "Xray QUIC $key must be a boolean." }
        }
        for (key in setOf("brutalup", "brutaldown")) {
            val value = field(quic, key) ?: continue
            require(value is String && value.isNotBlank()) { "Xray QUIC $key must be a non-empty rate string." }
        }
        val brutalUp = field(quic, "brutalup")
        if (congestion == "force-brutal") {
            require(brutalUp is String && brutalUp.isNotBlank()) {
                "Xray force-brutal congestion requires brutalUp."
            }
        }
        val udpHopValue = field(quic, "udphop")
        if (udpHopValue != null) {
            val udpHop = udpHopValue as? JSONObject
                ?: throw IllegalArgumentException("Xray QUIC udpHop must be an object.")
            val ports = field(udpHop, "ports")
            require(ports is String && ports.isNotBlank()) {
                "Xray QUIC udpHop requires a non-empty ports string."
            }
            val interval = optionalLong(udpHop, "interval")
            require(interval == null || interval >= 5L) {
                "Xray QUIC udpHop interval must be at least 5 seconds."
            }
            for (key in udpHop.keys()) {
                require(normalize(key) in setOf("ports", "interval")) {
                    "Unsupported Xray QUIC udpHop field."
                }
            }
        }
    }

    private fun optionalLong(value: JSONObject, key: String): Long? =
        field(value, key)?.let { exactLong(it) ?: throw IllegalArgumentException("Xray QUIC $key must be an integer.") }

    private fun exactLong(value: Any): Long? =
        (value as? Number)?.let { runCatching { BigDecimal(it.toString()).longValueExact() }.getOrNull() }

    private fun field(value: JSONObject, name: String): Any? {
        val matches = value.keys().asSequence().filter { normalize(it) == normalize(name) }.toList()
        require(matches.size <= 1) { "Conflicting Xray FinalMask field aliases." }
        return matches.singleOrNull()?.let(value::opt)?.takeUnless { it === JSONObject.NULL }
    }

    private fun normalize(value: String): String =
        value.replace('ſ', 's').replace('K', 'k').lowercase(Locale.ROOT)

    private const val MIN_QUIC_WINDOW = 16_384L
}
