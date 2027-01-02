package com.nexo.nativeapp.nativeengine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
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
        assertThrows(IllegalArgumentException::class.java) {
            NativeMasterDnsProfile("x", listOf("v.example.com"), "k", 1, listOf("192.0.2.0/16"))
        }
        assertThrows(IllegalArgumentException::class.java) {
            NativeMasterDnsProfile("x", listOf("v.example.com"), "k", 1, listOf("192.0.2.0/21"))
        }
        assertThrows(IllegalArgumentException::class.java) {
            NativeMasterDnsProfile(
                "Too many MTU probes",
                (1..16).map { "d$it.example.com" },
                "k",
                1,
                (1..65).map { "192.0.2.$it" },
            )
        }
    }

    @Test
    fun acceptsOneThousandExplicitResolversAndAThousandAddressRange() {
        val resolvers = (0 until 1000).map { index -> "198.51.${index / 256}.${index % 256}" }
        val profile = NativeMasterDnsProfile("Large resolver set", listOf("v.example.com"), "key", 1, resolvers)
        assertEquals(1000, profile.resolvers.size)
        assertEquals(1000, NativeMasterDnsLink.decode(NativeMasterDnsLink.encode(profile)).resolvers.size)
        NativeMasterDnsProfile("Large CIDR", listOf("v.example.com"), "key", 1, listOf("198.51.100.0/22"))
    }

    @Test
    fun rejectsResolverListsAboveThe1024EntryLimit() {
        val resolvers = (0 until 1025).map { index -> "198.51.${index / 256}.${index % 256}" }
        assertThrows(IllegalArgumentException::class.java) {
            NativeMasterDnsProfile("Too many resolvers", listOf("v.example.com"), "key", 1, resolvers)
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

    @Test
    fun supportsUpstreamResolverRangesAndCommentLines() {
        val resolvers = NativeMasterDnsProfile.splitList(
            "# preferred resolvers\n192.0.2.0/26:5353\n2001:db8::/126\n8.8.8.8 # fallback",
        )
        assertEquals(listOf("192.0.2.0/26:5353", "2001:db8::/126", "8.8.8.8"), resolvers)
        NativeMasterDnsProfile("Ranges", listOf("v.example.com"), "key", 1, resolvers)
    }

    @Test
    fun tuningSettingsRoundTripAndReachTheUpstreamToml() {
        val tuned = NativeMasterDnsProfile(
            "Tuned", listOf("v.example.com"), "fake-key", 1, listOf("192.0.2.1"),
            tuning = NativeMasterDnsTuning(
                minUploadMtu = 42, minDownloadMtu = 120, maxUploadMtu = 180,
                maxDownloadMtu = 1800, mtuTestRetries = 3, mtuTestTimeoutSeconds = 1.5,
                mtuTestParallelism = 6, baseEncodeData = true,
                packetDuplicationCount = 5, setupPacketDuplicationCount = 6,
            ),
        )
        val decoded = NativeMasterDnsLink.decode(NativeMasterDnsLink.encode(tuned))
        assertEquals(tuned.tuning, decoded.tuning)
        val toml = NativeMasterDnsSession(tuned, 18000, "user", "pass").clientToml("protect")
        assertTrue(toml.contains("MIN_UPLOAD_MTU = 42"))
        assertTrue(toml.contains("MAX_DOWNLOAD_MTU = 1800"))
        assertTrue(toml.contains("MTU_TEST_PARALLELISM = 6"))
        assertTrue(toml.contains("BASE_ENCODE_DATA = true"))
        assertTrue(toml.contains("PACKET_DUPLICATION_COUNT = 5"))
        assertTrue(toml.contains("SETUP_PACKET_DUPLICATION_COUNT = 6"))
        assertEquals(1, toml.lineSequence().count { it.startsWith("PACKET_DUPLICATION_COUNT =") })
        assertEquals(1, toml.lineSequence().count { it.startsWith("SETUP_PACKET_DUPLICATION_COUNT =") })
    }

    @Test
    fun importsWhiteDnsMasterDnsProfileLinks() {
        val root = org.json.JSONObject()
            .put("schema", "whitedns.profile")
            .put("version", 1)
            .put("profile", org.json.JSONObject()
                .put("name", "WhiteDNS")
                .put("server", org.json.JSONObject()
                    .put("domain", "v.example.com")
                    .put("encryption_key", "white-key")
                    .put("encryption_method", 5)))
        val payload = java.util.Base64.getUrlEncoder().withoutPadding()
            .encodeToString(root.toString().toByteArray(Charsets.UTF_8))
        val decoded = NativeMasterDnsLink.decode("masterdns://$payload")
        assertEquals("WhiteDNS", decoded.name)
        assertEquals("white-key", decoded.encryptionKey)
        assertEquals("whitedns.profile", decoded.linkSchema)
        assertEquals(NativeMasterDnsProfile.DEFAULT_RESOLVERS, decoded.resolvers)
        assertEquals("whitedns.profile", NativeMasterDnsLink.decode(NativeMasterDnsLink.encode(decoded)).linkSchema)
    }

    @Test
    fun acceptsZeroMtuBoundsAsUpstreamNoBoundValues() {
        NativeMasterDnsTuning(minUploadMtu = 0, maxUploadMtu = 0, minDownloadMtu = 0, maxDownloadMtu = 0)
    }

    @Test
    fun rejectsUnsafeMtuTuning() {
        assertThrows(IllegalArgumentException::class.java) {
            NativeMasterDnsTuning(minUploadMtu = 200, maxUploadMtu = 100)
        }
        assertThrows(IllegalArgumentException::class.java) {
            NativeMasterDnsTuning(mtuTestParallelism = 17)
        }
        // Match the pinned upstream client limits.
        NativeMasterDnsTuning(packetDuplicationCount = 10, setupPacketDuplicationCount = 12)
        assertThrows(IllegalArgumentException::class.java) { NativeMasterDnsTuning(packetDuplicationCount = 11) }
        assertThrows(IllegalArgumentException::class.java) { NativeMasterDnsTuning(setupPacketDuplicationCount = 13) }
    }

    @Test
    fun encryptionMethodNoneDoesNotRequireAKey() {
        val noEncryption = NativeMasterDnsProfile("No encryption", listOf("v.example.com"), "", 0, listOf("192.0.2.1"))
        val decoded = NativeMasterDnsLink.decode(NativeMasterDnsLink.encode(noEncryption))
        assertEquals(0, decoded.encryptionMethod)
        assertEquals("", decoded.encryptionKey)
        assertThrows(IllegalArgumentException::class.java) {
            NativeMasterDnsProfile("Missing key", listOf("v.example.com"), "", 1, listOf("192.0.2.1"))
        }
    }

    @Test
    fun generatedClientConfigUsesCurrentUpstreamResolverDefaults() {
        val session = NativeMasterDnsSession(profile, 18000, "user", "pass")
        val config = session.clientToml("name")
        assertTrue(config.contains("RESOLVER_BALANCING_STRATEGY = 3"))
        assertTrue(config.contains("UPLOAD_COMPRESSION_TYPE = 2"))
        assertTrue(config.contains("DOWNLOAD_COMPRESSION_TYPE = 2"))
        assertTrue(config.contains("PACKET_DUPLICATION_COUNT = 5"))
        assertTrue(config.contains("SETUP_PACKET_DUPLICATION_COUNT = 5"))
        assertTrue(config.contains("AUTO_SAVE_RANKED_RESOLVERS = true"))
        assertTrue(config.contains("MIN_UPLOAD_MTU = 20"))
        assertTrue(config.contains("MIN_DOWNLOAD_MTU = 100"))
        assertTrue(config.contains("MAX_UPLOAD_MTU = 50"))
        assertTrue(config.contains("MAX_DOWNLOAD_MTU = 500"))
        assertTrue(config.contains("MTU_TEST_RETRIES = 3"))
        assertTrue(config.contains("MTU_TEST_TIMEOUT = 2.5"))
        assertTrue(config.contains("MTU_TEST_PARALLELISM = 16"))
        assertTrue(config.contains("RX_TX_WORKERS = 6"))
        assertTrue(config.contains("TUNNEL_PROCESS_WORKERS = 6"))
        assertTrue(config.contains("RX_CHANNEL_SIZE = 2048"))
        assertTrue(config.contains("SESSION_INIT_RETRY_MAX_SECONDS = 60.0"))
        val same = NativeMasterDnsSession(profile, 18001, "different-user", "different-pass")
        assertEquals(session.resolverCacheFileName(), same.resolverCacheFileName())
        val other = NativeMasterDnsSession(
            NativeMasterDnsProfile("Test", listOf("v.example.com"), "different-key", 1, profile.resolvers),
            18001,
            "other-user",
            "other-pass",
        )
        assertNotEquals(session.resolverCacheFileName(), other.resolverCacheFileName())
    }

}
