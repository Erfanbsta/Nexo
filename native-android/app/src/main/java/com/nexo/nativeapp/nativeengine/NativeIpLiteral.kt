package com.nexo.nativeapp.nativeengine

import java.net.InetAddress

/** Numeric-only IP validation; never resolves hostnames or invokes DNS. */
internal object NativeIpLiteral {
    private val IPV4 = Regex("(0|[1-9][0-9]{0,2})\\.(0|[1-9][0-9]{0,2})\\.(0|[1-9][0-9]{0,2})\\.(0|[1-9][0-9]{0,2})")
    private val IPV6_CHARS = Regex("[0-9a-fA-F:.]+")

    fun isValid(value: String): Boolean {
        if (IPV4.matches(value)) {
            return value.split('.').all { it.toIntOrNull()?.let { octet -> octet in 0..255 } == true }
        }
        if (':' !in value || !IPV6_CHARS.matches(value)) return false
        return runCatching { InetAddress.getByName(value).address.size == 16 }.getOrDefault(false)
    }
}
