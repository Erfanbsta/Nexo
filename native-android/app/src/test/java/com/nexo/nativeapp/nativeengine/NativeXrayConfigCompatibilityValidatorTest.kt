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
