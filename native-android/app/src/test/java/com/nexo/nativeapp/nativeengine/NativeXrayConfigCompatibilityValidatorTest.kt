package com.nexo.nativeapp.nativeengine

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NativeXrayConfigCompatibilityValidatorTest {
    @Test
    fun allowsStandardTcpAndGrpcTransports() {
        assertTrue(NativeXrayConfigCompatibilityValidator.isSupported(
            """{"outbounds":[{"protocol":"vless","streamSettings":{"network":"tcp"}}]}"""
        ))
        assertTrue(NativeXrayConfigCompatibilityValidator.isSupported(
            """{"inbounds":[{"protocol":"socks","streamSettings":{"network":"grpc"}}]}"""
        ))
    }

    @Test
    fun acceptsPinnedVlessVmessMultiplexFieldsAndRejectsIgnoredLegacyMux() {
        assertTrue(NativeXrayConfigCompatibilityValidator.isSupported(
            """{"outbounds":[{"protocol":"vless","settings":{"multiplex":{"maxInnerConns":8,"xudpMaxInnerConns":16,"maxReuseTimes":32,"xudpMaxReuseTimes":64,"xudpProxyUDP443":"allow"}}}]}"""
        ))
        assertTrue(NativeXrayConfigCompatibilityValidator.isSupported(
            """{"outbounds":[{"protocol":"vmess","settings":{"multiplex":{"maxInnerConns":0,"xudpMaxInnerConns":0}}}]}"""
        ))
        assertFalse(NativeXrayConfigCompatibilityValidator.isSupported(
            """{"outbounds":[{"protocol":"vless","mux":{"enabled":true}}]}"""
        ))
        assertFalse(NativeXrayConfigCompatibilityValidator.isSupported(
            """{"outbounds":[{"protocol":"vmess","settings":{"multiplex":{"maxInnerConns":32768}}}]}"""
        ))
    }


    @Test
    fun acceptsPinnedFinalMaskTcpAndUdpRegistries() {
        assertTrue(NativeXrayConfigCompatibilityValidator.isSupported(
            """{"outbounds":[{"protocol":"vless","streamSettings":{"finalmask":{"tcp":[{"type":"fragment","settings":{}}],"udp":[{"type":"noise","settings":{}},{"type":"salamander","settings":{"password":"synthetic"}}]}}}]}"""
        ))
        assertTrue(NativeXrayConfigCompatibilityValidator.isSupported(
            """{"outbounds":[{"protocol":"vless","streamSettings":{"finalmask":{"tcp":[{"type":"xmc"}],"udp":[{"type":"turn"}]}}}]}"""
        ))
    }

    @Test
    fun rejectsFinalMaskTypesInWrongRegistryAndUnknownTypes() {
        assertFalse(NativeXrayConfigCompatibilityValidator.isSupported(
            """{"outbounds":[{"protocol":"vless","streamSettings":{"finalmask":{"tcp":[{"type":"noise"}]}}}]}"""
        ))
        assertFalse(NativeXrayConfigCompatibilityValidator.isSupported(
            """{"outbounds":[{"protocol":"vless","streamSettings":{"finalmask":{"udp":[{"type":"proxy-protocol"}]}}}]}"""
        ))
        assertFalse(NativeXrayConfigCompatibilityValidator.isSupported(
            """{"outbounds":[{"protocol":"vless","streamSettings":{"finalmask":{"udp":[{"type":"made-up"}]}}}]}"""
        ))
    }

    @Test
    fun rejectsMalformedFinalMaskContainersAndEntries() {
        assertFalse(NativeXrayConfigCompatibilityValidator.isSupported(
            """{"outbounds":[{"protocol":"vless","streamSettings":{"finalmask":{"tcp":{}}}}]}"""
        ))
        assertFalse(NativeXrayConfigCompatibilityValidator.isSupported(
            """{"outbounds":[{"protocol":"vless","streamSettings":{"finalmask":{"udp":[{"type":"noise","settings":[]}]}}}]}"""
        ))
        assertFalse(NativeXrayConfigCompatibilityValidator.isSupported(
            """{"outbounds":[{"protocol":"vless","streamSettings":{"finalmask":{"unexpected":true}}}]}"""
        ))
    }

    @Test
    fun acceptsValidQuicParameterBoundsAndEnums() {
        assertTrue(NativeXrayConfigCompatibilityValidator.isSupported(
            """{"outbounds":[{"protocol":"hysteria","streamSettings":{"finalmask":{"quicParams":{"congestion":"force-brutal","brutalUp":"30 mbps","brutalDown":"20 mbps","bbrProfile":"aggressive","maxIdleTimeout":30,"keepAlivePeriod":10,"maxIncomingStreams":8,"initStreamReceiveWindow":16384,"maxConnectionReceiveWindow":16384,"udpHop":{"ports":"20000-20010","interval":5}}}}}]}"""
        ))
        assertTrue(NativeXrayConfigCompatibilityValidator.isSupported(
            """{"outbounds":[{"protocol":"hysteria","streamSettings":{"finalmask":{"quicParams":{"congestion":"reno","maxIdleTimeout":0,"keepAlivePeriod":0,"maxIncomingStreams":0}}}}]}"""
        ))
    }

    @Test
    fun rejectsInvalidQuicEnumsAndBounds() {
        val invalidConfigs = listOf(
            """{"outbounds":[{"protocol":"hysteria","streamSettings":{"finalmask":{"quicParams":{"congestion":"cubic"}}}}]}""",
            """{"outbounds":[{"protocol":"hysteria","streamSettings":{"finalmask":{"quicParams":{"bbrProfile":"fast"}}}}]}""",
            """{"outbounds":[{"protocol":"hysteria","streamSettings":{"finalmask":{"quicParams":{"maxIdleTimeout":3}}}}]}""",
            """{"outbounds":[{"protocol":"hysteria","streamSettings":{"finalmask":{"quicParams":{"maxIdleTimeout":121}}}}]}""",
            """{"outbounds":[{"protocol":"hysteria","streamSettings":{"finalmask":{"quicParams":{"keepAlivePeriod":1}}}}]}""",
            """{"outbounds":[{"protocol":"hysteria","streamSettings":{"finalmask":{"quicParams":{"keepAlivePeriod":61}}}}]}""",
            """{"outbounds":[{"protocol":"hysteria","streamSettings":{"finalmask":{"quicParams":{"maxIncomingStreams":7}}}}]}""",
            """{"outbounds":[{"protocol":"hysteria","streamSettings":{"finalmask":{"quicParams":{"initStreamReceiveWindow":16383}}}}]}""",
            """{"outbounds":[{"protocol":"hysteria","streamSettings":{"finalmask":{"quicParams":{"udpHop":{"ports":"20000-20010","interval":4}}}}}]}""",
            """{"outbounds":[{"protocol":"hysteria","streamSettings":{"finalmask":{"quicParams":{"unknownFutureField":true}}}}]}"""
        )
        invalidConfigs.forEach { assertFalse(NativeXrayConfigCompatibilityValidator.isSupported(it)) }
    }

    @Test
    fun rejectsWrongQuicFieldTypesAndNonCanonicalEnumValues() {
        val invalidConfigs = listOf(
            """{"outbounds":[{"protocol":"hysteria","streamSettings":{"finalmask":{"quicParams":{"debug":"true"}}}}]}""",
            """{"outbounds":[{"protocol":"hysteria","streamSettings":{"finalmask":{"quicParams":{"brutalUp":0}}}}]}""",
            """{"outbounds":[{"protocol":"hysteria","streamSettings":{"finalmask":{"quicParams":{"congestion":"BBR"}}}}]}""",
            """{"outbounds":[{"protocol":"hysteria","streamSettings":{"finalmask":{"quicParams":{"bbrProfile":"Standard"}}}}]}""",
            """{"outbounds":[{"protocol":"hysteria","streamSettings":{"finalmask":{"quicParams":{"congestion":"force-brutal"}}}}]}"""
        )
        invalidConfigs.forEach { assertFalse(NativeXrayConfigCompatibilityValidator.isSupported(it)) }
    }

    @Test
    fun validatesFinalMaskOnInboundAndFreedomOutboundStreams() {
        assertFalse(NativeXrayConfigCompatibilityValidator.isSupported(
            """{"inbounds":[{"protocol":"socks","streamSettings":{"finalmask":{"tcp":[{"type":"noise"}]}}}]}"""
        ))
        assertFalse(NativeXrayConfigCompatibilityValidator.isSupported(
            """{"outbounds":[{"protocol":"freedom","streamSettings":{"finalmask":{"udp":[{"type":"proxy-protocol"}]}}}]}"""
        ))
    }

    @Test
    fun rejectsRemovedNonZeroVmessAlterIdButAllowsZero() {
        assertFalse(NativeXrayConfigCompatibilityValidator.isSupported(
            """{"outbounds":[{"protocol":"vmess","settings":{"alterId":1}}]}"""
        ))
        assertTrue(NativeXrayConfigCompatibilityValidator.isSupported(
            """{"outbounds":[{"protocol":"vmess","settings":{"alterId":0}}]}"""
        ))
        assertFalse(NativeXrayConfigCompatibilityValidator.isSupported(
            """{"outbounds":[{"protocol":"vmess","settings":{"alterId":"1"}}]}"""
        ))
    }

    @Test
    fun rejectsXdriveManagedTransportOnInboundAndOutbound() {
        assertFalse(NativeXrayConfigCompatibilityValidator.isSupported(
            """{"outbounds":[{"protocol":"vless","streamSettings":{"network":"xdrive"}}]}"""
        ))
        assertFalse(NativeXrayConfigCompatibilityValidator.isSupported(
            """{"inbounds":[{"protocol":"dokodemo-door","streamSettings":{"method":"XDRIVE"}}]}"""
        ))
    }

    @Test
    fun normalizesCaseAndUnicodeCompatibilityAliases() {
        assertFalse(NativeXrayConfigCompatibilityValidator.isSupported(
            """{"OUTBOUNDS":[{"protocol":"vless","STREAMSETTINGS":{"NETWORK":"xdrive"}}]}"""
        ))
    }

    @Test
    fun ignoresDormantXdriveTransportOnSkippedOutboundProtocols() {
        assertTrue(NativeXrayConfigCompatibilityValidator.isSupported(
            """{"outbounds":[{"protocol":"freedom","streamSettings":{"network":"xdrive"}}]}"""
        ))
    }

    @Test
    fun rejectsScheduledGeodataUpdaterUntilNativeLifecycleSupportsIt() {
        assertFalse(NativeXrayConfigCompatibilityValidator.isSupported(
            """{"geodata":{"cron":"0 0 * * *"}}"""
        ))
        assertTrue(NativeXrayConfigCompatibilityValidator.isSupported(
            """{"geodata":{"cron":""}}"""
        ))
    }

    @Test
    fun rejectsFakeDnsPoolsThatOverlapNativeReservedAddressRanges() {
        assertFalse(NativeXrayConfigCompatibilityValidator.isSupported(
            """{"fakedns":{"ipPool":"10.0.85.0/24","poolSize":16}}"""
        ))
        assertTrue(NativeXrayConfigCompatibilityValidator.isSupported(
            """{"fakedns":{"ipPool":"198.18.0.0/15","poolSize":65536}}"""
        ))
    }

    @Test
    fun malformedJsonIsLeftForXrayEngineToReject() {
        assertTrue(NativeXrayConfigCompatibilityValidator.isSupported("{"))
    }
}
