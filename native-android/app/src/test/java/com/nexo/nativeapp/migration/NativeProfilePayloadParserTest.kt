package com.nexo.nativeapp.migration

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NativeProfilePayloadParserTest {
    @Test fun acceptsVlessLinkAndPreservesOriginalPayload() {
        val link = "vless://123e4567-e89b-12d3-a456-426614174000@example.com:443?encryption=none&type=ws#node"
        val parsed = NativeProfilePayloadParser.parse(link)
        assertEquals("node", parsed.displayName)
        assertEquals(link, parsed.payload)
        assert(parsed is ParsedNativeProfilePayload.ShareLink)
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsVlessLinkWithNonUuidIdDuringImport() {
        NativeProfilePayloadParser.parse("vless://not-a-uuid@example.com:443?type=tcp#bad")
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsVlessLinkWithUnknownTransportDuringImport() {
        NativeProfilePayloadParser.parse("vless://123e4567-e89b-12d3-a456-426614174000@example.com:443?type=made-up#bad")
    }

    @Test fun acceptsValidatedTrojanShareLink() {
        val link = "trojan://secret@example.com:443?security=tls#edge"
        val parsed = NativeProfilePayloadParser.parse(link)
        assertEquals("edge", parsed.displayName)
        assertEquals(link, parsed.payload)
        assert(parsed is ParsedNativeProfilePayload.GenericShareLink)
    }

    @Test fun acceptsCommonLinksWithRawSpacesInDisplayName() {
        val trojan = NativeProfilePayloadParser.parse("trojan://secret@example.com:443?security=tls#Fast Node")
        assertEquals("Fast Node", trojan.displayName)
        val hysteria = NativeProfilePayloadParser.parse("hy2://secret@example.com:443?insecure=1#Game Server")
        assertEquals("Game Server", hysteria.displayName)
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsSocks4BecauseXrayOutboundOnlySupportsSocks5() {
        NativeProfilePayloadParser.parse("socks4://alice@proxy.example:1080")
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsSocks4aBecauseXrayOutboundOnlySupportsSocks5() {
        NativeProfilePayloadParser.parse("socks4a://proxy.example:1080")
    }

    @Test fun acceptsSupportedNativeConverterProtocols() {
        val socks = NativeProfilePayloadParser.parse("socks5://proxy.example:1080")
        assertEquals("socks5", (socks as ParsedNativeProfilePayload.GenericShareLink).protocol)
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsLegacyShadowsocksImportWithInvalidPadding() {
        NativeProfilePayloadParser.parse("ss://YWVzLTEyOC1nY206cGFzcw===@server.example:8388")
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsShadowsocksImportWithInvalidBase64Credentials() {
        NativeProfilePayloadParser.parse("ss://%%%invalid%%%@server.example:8388")
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsShadowsocksImportWithMalformedUtf8Credentials() {
        val credential = java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(
            byteArrayOf(0x61, 0x65, 0x73, 0x2d, 0x31, 0x32, 0x38, 0x2d, 0x67, 0x63, 0x6d, 0x3a, 0x80.toByte()),
        )
        NativeProfilePayloadParser.parse("ss://$credential@server.example:8388")
    }

    @Test fun acceptsValidSip002ShadowsocksCredentialWithJvmSafeDecoder() {
        val credential = java.util.Base64.getUrlEncoder().withoutPadding()
            .encodeToString("aes-128-gcm:password".toByteArray())
        val link = "ss://$credential@server.example:8388"
        assertEquals("ss", (NativeProfilePayloadParser.parse(link) as ParsedNativeProfilePayload.GenericShareLink).protocol)
    }

    @Test fun acceptsValidLegacyShadowsocksCredentialWithJvmSafeDecoder() {
        val credential = java.util.Base64.getEncoder().withoutPadding()
            .encodeToString("aes-128-gcm:password@server.example:8388".toByteArray())
        val link = "ss://$credential"
        assertEquals("ss", (NativeProfilePayloadParser.parse(link) as ParsedNativeProfilePayload.GenericShareLink).protocol)
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsTrojanShareLinkThatRuntimeConverterCannotRepresent() {
        NativeProfilePayloadParser.parse("trojan://secret@example.com:443?security=none#edge")
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsVmessShareLinkWithUnsupportedCipherDuringImport() {
        val profile = """{"add":"node.example","port":"443","id":"123e4567-e89b-12d3-a456-426614174000","scy":"unsupported"}"""
        val encoded = java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(profile.toByteArray())
        NativeProfilePayloadParser.parse("vmess://$encoded")
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsLegacyShadowsocksShareLinkWithUnsupportedCipherDuringImport() {
        val credential = java.util.Base64.getEncoder().withoutPadding()
            .encodeToString("unsupported:password@server.example:8388".toByteArray())
        NativeProfilePayloadParser.parse("ss://$credential")
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsSocksShareLinkWithUnsupportedQueryDuringImport() {
        NativeProfilePayloadParser.parse("socks5://proxy.example:1080?udp=true")
    }

    @Test
    fun acceptsHysteria2ShareLinksThroughXrayConverter() {
        val parsed = NativeProfilePayloadParser.parse("hysteria2://password@example.com:443")
        assertEquals("hysteria2", (parsed as ParsedNativeProfilePayload.GenericShareLink).protocol)
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsTrojanLinkWithoutCredential() {
        NativeProfilePayloadParser.parse("trojan://example.com:443#edge")
    }

    @Test
    fun acceptsAuthenticatedAndUnauthenticatedHttpProxyShareLinks() {
        val authenticated = NativeProfilePayloadParser.parse("http://user:pass@proxy.example:8080")
        assertEquals("http", (authenticated as ParsedNativeProfilePayload.GenericShareLink).protocol)
        val unauthenticated = NativeProfilePayloadParser.parse("http://proxy.example:3128")
        assertEquals("http", (unauthenticated as ParsedNativeProfilePayload.GenericShareLink).protocol)
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsHttpProxyShareLinkWithUnsupportedQueryOptions() {
        NativeProfilePayloadParser.parse("http://proxy.example:8080?udp=true")
    }

    @Test
    fun acceptsHttpsProxyShareLinkWithTlsConversion() {
        assertEquals("https", (NativeProfilePayloadParser.parse("https://proxy.example:443") as ParsedNativeProfilePayload.GenericShareLink).protocol)
    }

    @Test
    fun acceptsMasqueShareLinkThroughPinnedConverter() {
        val parsed = NativeProfilePayloadParser.parse("masque://host.example:443?type=masque&alpn=h3#warp")
        assertEquals("warp", parsed.displayName)
        assertEquals("masque", (parsed as ParsedNativeProfilePayload.GenericShareLink).protocol)
    }

    @Test
    fun acceptsUpstreamV2rayNgMasqueWarpShareUriShape() {
        val link = "masque://my-secret-key@masque.example.com:443/?publickey=my-public-key" +
            "&address=172.16.0.2%2F32&dns=1.1.1.1&alpn=h3&host=masque.example.com" +
            "&path=%2Fmasque-path&headers=%7B%22HeaderKey%22%3A%22HeaderVal%22%7D#Test%20Masque"
        val parsed = NativeProfilePayloadParser.parse(link)
        assertEquals("Test Masque", parsed.displayName)
        assertEquals(link, parsed.payload)
        assertEquals("masque", (parsed as ParsedNativeProfilePayload.GenericShareLink).protocol)
    }

    @Test
    fun acceptsStandaloneCustomOutboundJsonAndKeepsOriginalPayload() {
        val raw = """{"tag":"custom-edge","protocol":"socks","settings":{"servers":[{"address":"proxy.example","port":1080}]}}"""
        val parsed = NativeProfilePayloadParser.parse(raw)
        assertTrue(parsed is ParsedNativeProfilePayload.CustomOutbound)
        assertEquals(raw, parsed.payload)
        assertEquals("custom-edge", parsed.displayName)
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsStandaloneCustomOutboundUsingXdriveTransport() {
        NativeProfilePayloadParser.parse("""{"protocol":"vless","settings":{},"streamSettings":{"network":"xdrive"}}""")
    }

    @Test fun acceptsRawXrayJsonWithProxyOutbound() {
        val json = """{"outbounds":[{"protocol":"vless","settings":{"vnext":[]}}],"remarks":"Imported"}"""
        val parsed = NativeProfilePayloadParser.parse(json)
        assertEquals("Imported", parsed.displayName)
        assertEquals(json, parsed.payload)
        assert(parsed is ParsedNativeProfilePayload.XrayJson)
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsJsonWithoutOutbounds() {
        NativeProfilePayloadParser.parse("""{"log":{"loglevel":"warning"}}""")
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsConfigWithoutProxyOutbound() {
        NativeProfilePayloadParser.parse("""{"outbounds":[{"protocol":"freedom"}]}""")
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsHysteriaOutboundNotSupportedByXray() {
        NativeProfilePayloadParser.parse("""{"outbounds":[{"protocol":"hysteria2"}]}""")
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsUnknownOutboundProtocol() {
        NativeProfilePayloadParser.parse("""{"outbounds":[{"protocol":"made-up"}]}""")
    }

    @Test
    fun acceptsValidVmessShareLinkUsingJvmSafeBase64Decoder() {
        val json = """{"add":"node.example","port":"443","id":"123e4567-e89b-12d3-a456-426614174000","ps":"edge"}"""
        val encoded = java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(json.toByteArray())
        val parsed = NativeProfilePayloadParser.parse("vmess://$encoded")
        assertEquals("edge", parsed.displayName)
        assertEquals("vmess", (parsed as ParsedNativeProfilePayload.GenericShareLink).protocol)
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsVmessImportPayloadBeyondConverterLimit() {
        NativeProfilePayloadParser.parse("vmess://" + "A".repeat(16_385))
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsVmessImportWithInvalidBase64Padding() {
        NativeProfilePayloadParser.parse("vmess://eyJhZGQiOiJzZXJ2ZXIifQ===")
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsVmessImportWithNonCanonicalBase64TrailingBits() {
        NativeProfilePayloadParser.parse("vmess://YR")
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsVmessImportWithNonCanonicalThreeCharacterBase64Tail() {
        NativeProfilePayloadParser.parse("vmess://YWJ")
    }

    @Test
    fun rejectsVmessImportBeyondConverterEncodedSizeLimit() {
        // 12 KiB + 1 bytes encodes beyond the converter's 16 KiB full-link cap.
        val bytes = ByteArray(12 * 1024 + 1) { 0x41 }
        val encoded = java.util.Base64.getEncoder().withoutPadding().encodeToString(bytes)
        val failure = runCatching { NativeProfilePayloadParser.parse("vmess://$encoded") }.exceptionOrNull()
        assertTrue("Oversized VMess payload must be an import-validation error, got $failure", failure is IllegalArgumentException)
        assertTrue(failure?.message.orEmpty().contains("oversized encoded payload"))
    }

    @Test
    fun rejectsVmessPayloadWithMalformedJsonAsImportValidationError() {
        val encoded = java.util.Base64.getEncoder().withoutPadding().encodeToString("{broken".toByteArray())
        val failure = runCatching { NativeProfilePayloadParser.parse("vmess://$encoded") }.exceptionOrNull()
        assertTrue("Malformed VMess JSON must be an import-validation error, got $failure", failure is IllegalArgumentException)
        assertTrue(failure?.message.orEmpty().contains("not valid JSON"))
    }

    @Test
    fun rejectsVmessPayloadWithMalformedUtf8() {
        val bytes = byteArrayOf(0x7b, 0x22, 0x61, 0x64, 0x64, 0x22, 0x3a, 0x22, 0xc3.toByte(), 0x28, 0x22, 0x7d)
        val encoded = java.util.Base64.getEncoder().withoutPadding().encodeToString(bytes)
        val failure = runCatching { NativeProfilePayloadParser.parse("vmess://$encoded") }.exceptionOrNull()
        assertTrue("Malformed VMess UTF-8 must be an import-validation error, got $failure", failure is IllegalArgumentException)
        assertTrue(failure?.message.orEmpty().contains("not valid UTF-8"))
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsOversizedPayload() {
        NativeProfilePayloadParser.parse(" ".repeat(NativeProfilePayloadParser.MAX_PAYLOAD_BYTES + 1))
    }
}
