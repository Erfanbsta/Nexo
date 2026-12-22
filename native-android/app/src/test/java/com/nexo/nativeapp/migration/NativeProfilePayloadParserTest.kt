package com.nexo.nativeapp.migration

import org.junit.Assert.assertEquals
import org.junit.Test

class NativeProfilePayloadParserTest {
    @Test fun acceptsVlessLinkAndPreservesOriginalPayload() {
        val link = "vless://123e4567-e89b-12d3-a456-426614174000@example.com:443?encryption=none&type=ws#node"
        val parsed = NativeProfilePayloadParser.parse(link)
        assertEquals("node", parsed.displayName)
        assertEquals(link, parsed.payload)
        assert(parsed is ParsedNativeProfilePayload.ShareLink)
    }

    @Test fun acceptsValidatedTrojanShareLink() {
        val link = "trojan://secret@example.com:443?security=tls#edge"
        val parsed = NativeProfilePayloadParser.parse(link)
        assertEquals("edge", parsed.displayName)
        assertEquals(link, parsed.payload)
        assert(parsed is ParsedNativeProfilePayload.GenericShareLink)
    }

    @Test fun acceptsSupportedNativeConverterProtocols() {
        val socks = NativeProfilePayloadParser.parse("socks5://proxy.example:1080")
        assertEquals("socks5", (socks as ParsedNativeProfilePayload.GenericShareLink).protocol)
        val ss = NativeProfilePayloadParser.parse("ss://" +
            java.util.Base64.getUrlEncoder().withoutPadding().encodeToString("aes-128-gcm:secret".toByteArray()) +
            "@server.example:8388")
        assertEquals("ss", (ss as ParsedNativeProfilePayload.GenericShareLink).protocol)
        val vmessJson = """{"add":"server.example","port":"443","id":"123e4567-e89b-12d3-a456-426614174000"}"""
        val vmess = "vmess://" + java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(vmessJson.toByteArray())
        assertEquals("vmess", (NativeProfilePayloadParser.parse(vmess) as ParsedNativeProfilePayload.GenericShareLink).protocol)
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsTrojanLinkWithoutCredential() {
        NativeProfilePayloadParser.parse("trojan://example.com:443#edge")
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
    fun rejectsUnknownOutboundProtocol() {
        NativeProfilePayloadParser.parse("""{"outbounds":[{"protocol":"made-up"}]}""")
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsOversizedPayload() {
        NativeProfilePayloadParser.parse(" ".repeat(NativeProfilePayloadParser.MAX_PAYLOAD_BYTES + 1))
    }
}
