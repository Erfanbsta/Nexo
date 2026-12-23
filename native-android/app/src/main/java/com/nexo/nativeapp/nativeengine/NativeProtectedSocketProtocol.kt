package com.nexo.nativeapp.nativeengine

import java.io.DataInputStream
import java.io.IOException

/**
 * Source-matched wire constants and bounded framing helpers for the protected-socket
 * broker. This does not accept sockets or descriptors itself; the Android broker must
 * enforce peer UID, SCM_RIGHTS cardinality, VpnService.protect(), and deadlines before
 * using these helpers. DNS is intentionally not resolved here.
 */
internal object NativeProtectedSocketProtocol {
    const val COMMAND_HANDSHAKE: Int = 'H'.code
    const val COMMAND_PROTECT: Int = 'P'.code
    const val COMMAND_DNS: Int = 'D'.code
    const val ACK_PROTECTED: Int = '1'.code
    const val ACK_REJECTED: Int = '0'.code

    const val MIN_DNS_MESSAGE_BYTES = 12
    const val MAX_DNS_MESSAGE_BYTES = 4_096

    enum class Command {
        HANDSHAKE,
        PROTECT,
        DNS,
    }

    fun decodeCommand(value: Int): Command = when (value) {
        COMMAND_HANDSHAKE -> Command.HANDSHAKE
        COMMAND_PROTECT -> Command.PROTECT
        COMMAND_DNS -> Command.DNS
        else -> throw IOException("Unsupported protected-socket broker command.")
    }

    /**
     * Reads the unsigned big-endian DNS payload length and rejects malformed bounds
     * before any allocation. Caller must separately reject ancillary FDs for D.
     */
    fun readDnsPayload(input: DataInputStream): ByteArray {
        val length = input.readUnsignedShort()
        if (length !in MIN_DNS_MESSAGE_BYTES..MAX_DNS_MESSAGE_BYTES) {
            throw IOException("Protected-socket broker DNS frame length is invalid.")
        }
        return ByteArray(length).also(input::readFully)
    }

    fun encodeDnsLength(length: Int): ByteArray {
        require(length in MIN_DNS_MESSAGE_BYTES..MAX_DNS_MESSAGE_BYTES) {
            "Protected-socket broker DNS response length is invalid."
        }
        return byteArrayOf((length ushr 8).toByte(), length.toByte())
    }

    /**
     * Builds the exact upstream D response frame only after validating that the
     * resolver answer belongs to the request. The caller still owns resolver policy,
     * physical-Network selection, deadlines and socket writes.
     */
    fun encodeDnsResponse(query: ByteArray, response: ByteArray): ByteArray {
        NativeDnsWire.validateResponse(query, response)
        val length = encodeDnsLength(response.size)
        return length + response
    }

    /** Reads a resolver answer from a stream, bounds allocation, then correlates it. */
    fun readDnsResponse(query: ByteArray, input: DataInputStream): ByteArray {
        val length = input.readUnsignedShort()
        if (length !in MIN_DNS_MESSAGE_BYTES..MAX_DNS_MESSAGE_BYTES) {
            throw IOException("Protected-socket broker DNS response length is invalid.")
        }
        val response = ByteArray(length)
        input.readFully(response)
        NativeDnsWire.validateResponse(query, response)
        return response
    }

    fun acceptsDescriptorCount(command: Command, count: Int): Boolean = when (command) {
        Command.HANDSHAKE, Command.PROTECT -> count == 1
        Command.DNS -> count == 0
    }

    fun isPositiveProtectionAck(value: Int): Boolean = value == ACK_PROTECTED
}
