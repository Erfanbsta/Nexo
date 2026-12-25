package com.nexo.nativeapp.nativeengine

import java.io.ByteArrayOutputStream

/**
 * Small bounded Base64 decoder shared by Native VMess and Shadowsocks validation/conversion.
 * Avoids Android framework stubs in JVM tests and stays compatible with minSdk 23.
 */
internal object NativeStrictBase64Decoder {
    fun decode(input: String): ByteArray {
        val paddingIndex = input.indexOf('=')
        val data = if (paddingIndex >= 0) input.substring(0, paddingIndex) else input
        val padding = if (paddingIndex >= 0) input.substring(paddingIndex) else ""
        val expectedPadding = when (data.length % 4) { 0 -> 0; 2 -> 2; 3 -> 1; else -> -1 }
        require(
            padding.length <= 2 &&
                padding.all { it == '=' } &&
                data.length % 4 != 1 &&
                (padding.isEmpty() || (input.length % 4 == 0 && padding.length == expectedPadding))
        ) { "Base64 encoding has invalid padding." }

        val output = WipingBase64OutputStream((data.length * 3) / 4)
        try {
            var accumulator = 0
            var bits = 0
            data.forEach { char ->
                val value = when (char) {
                    in 'A'..'Z' -> char.code - 'A'.code
                    in 'a'..'z' -> char.code - 'a'.code + 26
                    in '0'..'9' -> char.code - '0'.code + 52
                    '-', '+' -> 62
                    '_', '/' -> 63
                    else -> throw IllegalArgumentException("Base64 encoding contains an invalid character.")
                }
                accumulator = (accumulator shl 6) or value
                bits += 6
                if (bits >= 8) {
                    bits -= 8
                    output.write((accumulator shr bits) and 0xff)
                    accumulator = accumulator and ((1 shl bits) - 1)
                }
            }
            require(bits < 6 && accumulator == 0) { "Base64 encoding has non-canonical trailing bits." }
            return output.toByteArray()
        } finally {
            output.wipe()
        }
    }
}

/** ByteArrayOutputStream whose internal credential-bearing buffer can be erased. */
private class WipingBase64OutputStream(initialSize: Int) : ByteArrayOutputStream(initialSize) {
    fun wipe() {
        buf.fill(0)
        reset()
    }
}
