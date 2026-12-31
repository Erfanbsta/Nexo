package com.nexo.nativeapp.nativeengine

import org.json.JSONObject
import java.util.Locale

/**
 * Applies the pinned Xray stream-security compatibility rules before config-test/runtime.
 *
 * This is deliberately narrow: transport-specific settings remain owned by Xray's parser.
 */
internal object NativeXrayTransportSecurityPolicy {
    fun validate(stream: JSONObject) {
        val security = field(stream, "security") as? String ?: "none"
        val normalizedSecurity = security.lowercase(Locale.ROOT)
        require(normalizedSecurity in SUPPORTED_SECURITY) {
            if (normalizedSecurity == "xtls") {
                "Legacy XTLS security was removed by the pinned Xray core; use TLS or REALITY."
            } else {
                "Unsupported Xray stream security."
            }
        }

        if (normalizedSecurity != "reality") return

        val rawNetwork = (field(stream, "method") ?: field(stream, "network")) as? String ?: "raw"
        val network = when (rawNetwork.trim().lowercase(Locale.ROOT)) {
            "", "tcp", "raw" -> "raw"
            "xhttp", "splithttp" -> "xhttp"
            "grpc", "gun" -> "grpc"
            else -> rawNetwork.trim().lowercase(Locale.ROOT)
        }
        require(network in REALITY_TRANSPORTS) {
            "Pinned Xray REALITY security requires RAW/TCP, XHTTP or gRPC transport."
        }
    }

    private fun field(value: JSONObject, name: String): Any? {
        val matches = value.keys().asSequence()
            .filter { it.equals(name, ignoreCase = true) }
            .toList()
        require(matches.size <= 1) { "Conflicting Xray stream security field aliases." }
        return matches.singleOrNull()?.let(value::opt)?.takeUnless { it === JSONObject.NULL }
    }

    private val SUPPORTED_SECURITY = setOf("none", "tls", "reality")
    private val REALITY_TRANSPORTS = setOf("raw", "xhttp", "grpc")
}
