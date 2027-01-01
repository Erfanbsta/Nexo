package com.nexo.nativeapp.nativeengine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.assertThrows
import org.junit.Test

class NativeMasterDnsTest {
    private val profile = NativeMasterDnsProfile(
        "Test", listOf("v.example.com"), "fake-key", 1, listOf("192.0.2.1", "192.0.2.2:5353", "[2001:db8::1]:53"),
    )

    @Test
    fun linkRoundTripKeepsEveryField() {
        val decoded = NativeMasterDnsLink.decode(NativeMasterDnsLink.encode(profile))
        assertEquals(profile.name, decoded.name)
        assertEquals(profile.domains, decoded.domains)
        assertEquals(profile.encryptionKey, decoded.encryptionKey)
        assertEquals(profile.encryptionMethod, decoded.encryptionMethod)
        assertEquals(profile.resolvers, decoded.resolvers)
    }

    @Test
    fun rejectsInvalidInput() {
        assertThrows(IllegalArgumentException::class.java) { NativeMasterDnsLink.decode("masterdns://%%%") }
        assertThrows(IllegalArgumentException::class.java) {
            NativeMasterDnsProfile("x", listOf("v.example.com"), "k", 9, listOf("192.0.2.1"))
        }
        assertThrows(IllegalArgumentException::class.java) {
            NativeMasterDnsProfile("x", listOf("v.example.com"), "k", 1, listOf("dns.example.com"))
        }
    }

    @Test
    fun generatedXrayConfigIsAcceptedByTheSessionPolicy() {
        val session = NativeMasterDnsSession(profile, 18000, "user", "pass")
        val assembled = NativeXrayConfigAssembler().assemble(session.xrayConfig())
        assertTrue(NativeXrayConfigCompatibilityValidator.isSupported(assembled.xrayTestJson()))
        assertFalse(session.toString().contains("fake-key"))
        assertTrue(session.clientToml("name").contains("FD_CONTROL_UNIX_SOCKET = \"@name\""))
    }

    @Test
    fun convertersWithoutStreamSettingsPassTheAccessLogPolicy() {
        NativeXrayConfigAssembler().assemble(NativeSocksConfigConverter.convert("socks://192.0.2.1:1080"))
        NativeXrayConfigAssembler().assemble(NativeHttpConfigConverter.convert("http://192.0.2.1:8080"))
    }
}
