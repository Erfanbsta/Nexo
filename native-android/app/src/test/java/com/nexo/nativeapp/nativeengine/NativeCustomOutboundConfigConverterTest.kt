package com.nexo.nativeapp.nativeengine

import com.nexo.nativeapp.migration.NativeProfilePayloadParser
import com.nexo.nativeapp.migration.ParsedNativeProfilePayload
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.assertThrows
import org.junit.Test

class NativeCustomOutboundConfigConverterTest {
    @Test
    fun wrapsOneCustomOutboundAndPreservesItsSettings() {
        val raw = """{"tag":"my-node","protocol":"socks","settings":{"servers":[{"address":"proxy.example","port":1080}]}}"""
        val config = JSONObject(NativeCustomOutboundConfigConverter.convert(raw))
        val outbounds = config.getJSONArray("outbounds")
        assertEquals(2, outbounds.length())
        assertEquals("proxy", outbounds.getJSONObject(0).getString("tag"))
        assertEquals("socks", outbounds.getJSONObject(0).getString("protocol"))
        assertEquals("proxy.example", outbounds.getJSONObject(0).getJSONObject("settings")
            .getJSONArray("servers").getJSONObject(0).getString("address"))
        assertEquals("direct", outbounds.getJSONObject(1).getString("tag"))
    }

    @Test
    fun parserRetainsOriginalSingleOutboundPayloadForExportRoundTrip() {
        val raw = """{"tag":"edge-custom","protocol":"vless","settings":{"vnext":[]}}"""
        val parsed = NativeProfilePayloadParser.parse(raw)
        assertTrue(parsed is ParsedNativeProfilePayload.CustomOutbound)
        assertEquals(raw, parsed.payload)
        assertEquals("edge-custom", parsed.displayName)
    }

    @Test
    fun rejectsXdriveAndUnknownTopLevelFields() {
        val xdrive = """{"protocol":"vless","settings":{},"streamSettings":{"network":"xdrive"}}"""
        val unknown = """{"protocol":"socks","settings":{},"customRuntimeHook":true}"""
        assertThrows(IllegalArgumentException::class.java) {
            NativeCustomOutboundConfigConverter.convert(xdrive)
        }
        assertThrows(IllegalArgumentException::class.java) {
            NativeCustomOutboundConfigConverter.convert(unknown)
        }
    }

    @Test
    fun rejectsMissingSettingsAndMalformedJson() {
        assertThrows(IllegalArgumentException::class.java) {
            NativeCustomOutboundConfigConverter.convert("""{"protocol":"socks"}""")
        }
        assertThrows(IllegalArgumentException::class.java) {
            NativeCustomOutboundConfigConverter.convert("not-json")
        }
    }
}
