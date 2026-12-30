package com.nexo.nativeapp.migration

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class ProfileLinkParserTest {
    @Test
    fun parsesValidVlessLinkAndPreservesPayload() {
        val link = "vless://123e4567-e89b-12d3-a456-426614174000@example.com:443?type=tcp#Office"

        val parsed = ProfileLinkParser.parse(link)

        assertEquals("Office", parsed.displayName)
        assertEquals(link, parsed.payload)
        assertEquals("example.com", parsed.serverHost)
        assertEquals(443, parsed.serverPort)
        assertEquals("123e4567-e89b-12d3-a456-426614174000", parsed.userId)
        assertEquals("tcp", parsed.network)
        assertEquals("none", parsed.encryption)
        assertEquals("none", parsed.security)
    }

    @Test
    fun acceptsPinnedXrayVlessMlkemEncryptionWithoutNormalizingKeyCase() {
        val encryption = "mlkem768x25519plus.xorpub.0rtt.AAECAwQFBgcICQoLDA0ODxAREhMUFRYXGBkaGxwdHh8"
        val parsed = ProfileLinkParser.parse(
            "vless://id@example.com:443?encryption=$encryption"
        )
        assertEquals(encryption, parsed.encryption)
    }

    @Test
    fun normalizesQueryKeyCaseAndRejectsCaseVariantDuplicates() {
        val encryption = "mlkem768x25519plus.native.1rtt.AAECAwQFBgcICQoLDA0ODxAREhMUFRYXGBkaGxwdHh8"
        val parsed = ProfileLinkParser.parse(
            "vless://id@example.com:443?ENCRYPTION=$encryption&TYPE=grpc&SERVICENAME=edge"
        )
        assertEquals(encryption, parsed.encryption)
        assertEquals("grpc", parsed.network)
        assertEquals("edge", parsed.serviceName)

        assertThrows(IllegalArgumentException::class.java) {
            ProfileLinkParser.parse("vless://id@example.com:443?type=ws&TYPE=tcp")
        }
    }

    @Test
    fun rejectsUnsupportedOrMalformedVlessEncryption() {
        assertThrows(IllegalArgumentException::class.java) {
            ProfileLinkParser.parse("vless://id@example.com:443?encryption=aes-128-gcm")
        }
        assertThrows(IllegalArgumentException::class.java) {
            ProfileLinkParser.parse("vless://id@example.com:443?encryption=mlkem768x25519plus.bad.1rtt.AAECAwQFBgcICQoLDA0ODxAREhMUFRYXGBkaGxwdHh8")
        }
    }

    @Test
    fun explicitNameOverridesLinkFragment() {
        val parsed = ProfileLinkParser.parse(
            "vless://id@example.com:443#LinkName",
            "My profile",
        )

        assertEquals("My profile", parsed.displayName)
    }

    @Test
    fun preservesPlusInEncodedNameFragment() {
        val parsed = ProfileLinkParser.parse("vless://id@example.com:443#A+B%20C")
        assertEquals("A+B C", parsed.displayName)
    }

    @Test
    fun acceptsRawSpacesInDisplayNameFragmentAndPreservesOriginalLink() {
        val link = "vless://id@example.com:443#Office Node 2"
        val parsed = ProfileLinkParser.parse(link)
        assertEquals("Office Node 2", parsed.displayName)
        assertEquals(link, parsed.payload)
    }

    @Test
    fun rejectsOversizedAuthorityId() {
        assertThrows(IllegalArgumentException::class.java) {
            ProfileLinkParser.parse("vless://" + "x".repeat(300) + "@example.com:443")
        }
    }

    @Test
    fun rejectsOversizedNameFragment() {
        assertThrows(IllegalArgumentException::class.java) {
            ProfileLinkParser.parse("vless://id@example.com:443#" + "n".repeat(400))
        }
    }

    @Test
    fun rejectsUnsupportedSchemes() {
        assertThrows(IllegalArgumentException::class.java) {
            ProfileLinkParser.parse("vmess://example")
        }
    }

    @Test
    fun rejectsMissingPort() {
        assertThrows(IllegalArgumentException::class.java) {
            ProfileLinkParser.parse("vless://id@example.com")
        }
    }

    @Test
    fun rejectsBlankInput() {
        assertThrows(IllegalArgumentException::class.java) {
            ProfileLinkParser.parse("  ")
        }
    }

    @Test
    fun rejectsOversizedInput() {
        assertThrows(IllegalArgumentException::class.java) {
            ProfileLinkParser.parse("vless://" + "x".repeat(16 * 1024))
        }
    }
}
