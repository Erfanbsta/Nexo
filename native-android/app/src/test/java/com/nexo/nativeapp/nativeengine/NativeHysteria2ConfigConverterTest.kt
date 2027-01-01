package com.nexo.nativeapp.nativeengine

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Test

class NativeHysteria2ConfigConverterTest {
    @Test
    fun convertsBasicHy2UriIntoXrayHysteriaV2Outbound() {
        val config = JSONObject(NativeHysteria2ConfigConverter.convert(
            "hy2://secret%2Bpass@example.com:443?sni=front.example#Fast%20Node"
        ))
        val outbound = config.getJSONArray("outbounds").getJSONObject(0)
        assertEquals("hysteria", outbound.getString("protocol"))
        val server = outbound.getJSONObject("settings")
        assertEquals(2, server.getInt("version"))
        assertEquals("example.com", server.getString("address"))
        assertEquals(443, server.getInt("port"))
        val stream = outbound.getJSONObject("streamSettings")
        assertEquals("hysteria", stream.getString("method"))
        assertEquals("tls", stream.getString("security"))
        assertEquals("secret+pass", stream.getJSONObject("hysteriaSettings").getString("auth"))
        assertEquals("front.example", stream.getJSONObject("tlsSettings").getString("serverName"))
        assertEquals("h3", stream.getJSONObject("tlsSettings").getJSONArray("alpn").getString(0))
    }

    @Test
    fun defaultsMissingPortTo443AndUsesHostAsSni() {
        val config = JSONObject(NativeHysteria2ConfigConverter.convert("hy2://secret@example.com"))
        val outbound = config.getJSONArray("outbounds").getJSONObject(0)
        assertEquals(443, outbound.getJSONObject("settings").getInt("port"))
        assertEquals("example.com", outbound.getJSONObject("streamSettings")
            .getJSONObject("tlsSettings").getString("serverName"))
    }

    @Test
    fun acceptsLegacyInsecureFlagWithoutEmittingRemovedXrayField() {
        val config = JSONObject(NativeHysteria2ConfigConverter.convert(
            "hysteria2://secret@example.com:8443?sni=front.example&obfs=salamander&obfs-password=cloak&insecure=1&alpn=h3"
        ))
        val stream = config.getJSONArray("outbounds").getJSONObject(0).getJSONObject("streamSettings")
        assertFalse(stream.getJSONObject("tlsSettings").has("allowInsecure"))
        val mask = stream.getJSONObject("finalmask").getJSONArray("udp").getJSONObject(0)
        assertEquals("salamander", mask.getString("type"))
        assertEquals("cloak", mask.getJSONObject("settings").getString("password"))
    }

    @Test
    fun mapsBandwidthAndMportPortHoppingIntoXrayFinalMask() {
        val config = JSONObject(NativeHysteria2ConfigConverter.convert(
            "hy2://secret@example.com:443?mport=20000-30000&hop-interval=15&upmbps=50&downmbps=120"
        ))
        val stream = config.getJSONArray("outbounds").getJSONObject(0).getJSONObject("streamSettings")
        val finalMask = stream.getJSONObject("finalmask")
        val hop = finalMask.getJSONArray("udp").getJSONObject(0)
        assertEquals("udphop", hop.getString("type"))
        assertEquals("intervalRemote", hop.getJSONObject("settings").getString("mode"))
        assertEquals("20000-30000", hop.getJSONObject("settings").getString("remotePorts"))
        assertEquals(15, hop.getJSONObject("settings").getInt("interval"))
        val quic = finalMask.getJSONObject("quicParams")
        assertFalse(quic.has("udpHop"))
        assertEquals("force-brutal", quic.getString("congestion"))
        assertEquals("50 mbps", quic.getString("brutalUp"))
        assertEquals("120 mbps", quic.getString("brutalDown"))
    }


    @Test
    fun preservesSalamanderAlongsideUdpHopMask() {
        val stream = JSONObject(NativeHysteria2ConfigConverter.convert(
            "hy2://secret@example.com?obfs=salamander&obfs-password=cloak&mport=20000-20010"
        )).getJSONArray("outbounds").getJSONObject(0).getJSONObject("streamSettings")
        val finalMask = stream.getJSONObject("finalmask")
        val masks = finalMask.getJSONArray("udp")
        assertFalse(finalMask.has("quicParams"))
        assertEquals(2, masks.length())
        assertEquals("salamander", masks.getJSONObject(0).getString("type"))
        assertEquals("udphop", masks.getJSONObject(1).getString("type"))
    }

    @Test
    fun requiresPositiveUploadBandwidthForForceBrutalDownloadLimit() {
        assertRejected("hy2://secret@example.com?down=80")
        assertRejected("hy2://secret@example.com?up=0&down=80")
        val stream = JSONObject(NativeHysteria2ConfigConverter.convert(
            "hy2://secret@example.com?up=30"
        )).getJSONArray("outbounds").getJSONObject(0).getJSONObject("streamSettings")
        val quic = stream.getJSONObject("finalmask").getJSONObject("quicParams")
        assertEquals("force-brutal", quic.getString("congestion"))
        assertEquals("30 mbps", quic.getString("brutalUp"))
    }

    @Test
    fun acceptsAlternativeBandwidthQueryNames() {
        val stream = JSONObject(NativeHysteria2ConfigConverter.convert(
            "hy2://secret@example.com?up=30&down=80&mportHopInt=20&mport=1000,2000-3000"
        )).getJSONArray("outbounds").getJSONObject(0).getJSONObject("streamSettings")
        val finalMask = stream.getJSONObject("finalmask")
        val quic = finalMask.getJSONObject("quicParams")
        assertEquals("30 mbps", quic.getString("brutalUp"))
        assertEquals("80 mbps", quic.getString("brutalDown"))
        val hop = finalMask.getJSONArray("udp").getJSONObject(0).getJSONObject("settings")
        assertEquals(20, hop.getInt("interval"))
        assertEquals("1000,2000-3000", hop.getString("remotePorts"))
    }

    @Test
    fun zeroBandwidthDoesNotEnableForceBrutalByItself() {
        val stream = JSONObject(NativeHysteria2ConfigConverter.convert(
            "hy2://secret@example.com?upmbps=0&downmbps=0"
        )).getJSONArray("outbounds").getJSONObject(0).getJSONObject("streamSettings")
        assertFalse(stream.has("finalmask"))
    }

    @Test
    fun mapsExplicitQuicCongestionAndBbrProfileIntoFinalMask() {
        val bbr = JSONObject(NativeHysteria2ConfigConverter.convert(
            "hy2://secret@example.com?nexo-quic-congestion=bbr&nexo-quic-bbr-profile=aggressive"
        )).getJSONArray("outbounds").getJSONObject(0).getJSONObject("streamSettings")
            .getJSONObject("finalmask").getJSONObject("quicParams")
        assertEquals("bbr", bbr.getString("congestion"))
        assertEquals("aggressive", bbr.getString("bbrProfile"))

        val reno = JSONObject(NativeHysteria2ConfigConverter.convert(
            "hy2://secret@example.com?nexo-quic-congestion=reno"
        )).getJSONArray("outbounds").getJSONObject(0).getJSONObject("streamSettings")
            .getJSONObject("finalmask").getJSONObject("quicParams")
        assertEquals("reno", reno.getString("congestion"))

        val bbrWithoutActiveRates = JSONObject(NativeHysteria2ConfigConverter.convert(
            "hy2://secret@example.com?nexo-quic-congestion=bbr&upmbps=0&downmbps=0"
        )).getJSONArray("outbounds").getJSONObject(0).getJSONObject("streamSettings")
            .getJSONObject("finalmask").getJSONObject("quicParams")
        assertEquals("bbr", bbrWithoutActiveRates.getString("congestion"))
        assertFalse(bbrWithoutActiveRates.has("brutalUp"))
        assertFalse(bbrWithoutActiveRates.has("brutalDown"))
    }

    @Test
    fun rejectsIncompatibleQuicCongestionAndBandwidthCombinations() {
        assertRejected("hy2://secret@example.com?nexo-quic-congestion=unknown")
        assertRejected("hy2://secret@example.com?nexo-quic-congestion=bbr&upmbps=30")
        assertRejected("hy2://secret@example.com?nexo-quic-bbr-profile=aggressive")
        assertRejected("hy2://secret@example.com?nexo-quic-congestion=force-brutal")
        assertRejected("hy2://secret@example.com?nexo-quic-congestion=force-brutal&downmbps=50")
        assertRejected("hy2://secret@example.com?nexo-quic-congestion=reno&downmbps=50")
    }

    @Test
    fun rejectsConflictingAliasFormsInsteadOfSilentlyChoosingOne() {
        assertRejected("hy2://secret@example.com?upmbps=30&up=40")
        assertRejected("hy2://secret@example.com?downmbps=30&down=40")
        assertRejected("hy2://secret@example.com?hop-interval=15&mportHopInt=20")
    }

    @Test
    fun rejectsInvalidPortHoppingAndBandwidthValues() {
        assertRejected("hy2://secret@example.com?mport=70000")
        assertRejected("hy2://secret@example.com?mport=3000-2000")
        assertRejected("hy2://secret@example.com?hop-interval=4")
        assertRejected("hy2://secret@example.com?upmbps=-1")
        assertRejected("hy2://secret@example.com?upmbps=not-a-number")
        assertRejected("hy2://secret@example.com?down=not-a-number")
        assertRejected("hy2://secret@example.com?mport=1000-2000&hop-interval=not-a-number")
        assertRejected("hy2://secret@example.com?mport=1000-2000&hop-interval=")
        assertRejected("hy2://secret@example.com?hop-interval=15")
        assertRejected("hy2://secret@example.com?upmbps=")
        assertRejected("hy2://secret@example.com?mport=")
        assertRejected("hy2://secret@example.com?insecure=")
        assertRejected("hy2://secret@example.com?obfs=")
    }

    @Test
    fun rejectsUnsupportedOptionsInsteadOfSilentlyDroppingThem() {
        assertRejected("hy2://secret@example.com:443?obfs=gecko&obfs-password=cloak")
        assertRejected("hy2://secret@example.com:443?pinSHA256=abcdef")
        assertRejected("hy2://secret@example.com:443?obfs-password=cloak")
        assertRejected("hy2://secret@example.com:443?obfs=salamander")
        assertRejected("hy2://secret@example.com:443?insecure=maybe")
    }

    @Test
    fun rejectsMissingCredentialsInvalidPortsAndDuplicateOptions() {
        assertRejected("hy2://example.com:443")
        assertRejected("hy2://secret@example.com:0")
        assertRejected("hy2://secret@example.com:443?sni=a&sni=b")
    }

    private fun assertRejected(link: String) {
        assertThrows(IllegalArgumentException::class.java) {
            NativeHysteria2ConfigConverter.convert(link)
        }
    }
}
