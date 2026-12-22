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
    fun malformedJsonIsLeftForXrayEngineToReject() {
        assertTrue(NativeXrayConfigCompatibilityValidator.isSupported("{"))
    }
}
