package com.nexo.nativeapp.nativeengine

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NativeXraySocketPolicyTest {
    @Test
    fun acceptsPinnedTfoInt32AndReceiveOriginalDestinationAddress() {
        assertTrue(NativeXrayConfigCompatibilityValidator.isSupported(
            """{"outbounds":[{"protocol":"vless","streamSettings":{"sockopt":{"tfo":-1,"receiveOriginalDestAddress":true}}}]}"""
        ))
    }

    @Test
    fun rejectsNonSchemaTcpFastOpenAliasAndOutOfRangeTfo() {
        listOf(
            """{"outbounds":[{"protocol":"vless","streamSettings":{"sockopt":{"tcpFastOpen":true}}}]}""",
            """{"outbounds":[{"protocol":"vless","streamSettings":{"sockopt":{"tfo":2147483648}}}]}""",
            """{"outbounds":[{"protocol":"vless","streamSettings":{"sockopt":{"tfo":-2147483649}}}]}""",
        ).forEach { config ->
            assertFalse(NativeXrayConfigCompatibilityValidator.isSupported(config))
        }
    }

    @Test
    fun rejectsIncorrectReceiveOriginalDestinationAddressType() {
        assertFalse(NativeXrayConfigCompatibilityValidator.isSupported(
            """{"outbounds":[{"protocol":"vless","streamSettings":{"sockopt":{"receiveOriginalDestAddress":"true"}}}]}"""
        ))
    }
}
