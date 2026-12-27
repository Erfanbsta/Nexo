package com.nexo.nativeapp.nativeengine

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NativeLibXraySocketProtectionTest {

    @Test
    fun missingServiceOwnerFailsClosed() {
        assertFalse(protectLibXraySocket(fd = 42, protect = null))
    }


    @Test
    fun standalonePingMayUseDirectSocketsOnlyWhenVpnIsDisconnected() {
        assertTrue(
            protectLibXraySocket(
                fd = 42,
                protect = null,
                allowUnprotectedWhenDisconnected = true,
            ),
        )
    }

    @Test
    fun activeVpnProtectionFailureNeverFallsBackToDirectSocket() {
        assertFalse(
            protectLibXraySocket(
                fd = 42,
                protect = { false },
                allowUnprotectedWhenDisconnected = true,
            ),
        )
    }

    @Test
    fun successfulVpnServiceProtectionIsPropagated() {
        var protectedFd = -1

        val result = protectLibXraySocket(fd = 42) { fd ->
            protectedFd = fd
            true
        }

        assertTrue(result)
        org.junit.Assert.assertEquals(42, protectedFd)
    }

    @Test
    fun failedVpnServiceProtectionIsPropagated() {
        assertFalse(protectLibXraySocket(fd = 42) { false })
    }

    @Test
    fun protectionCallbackExceptionFailsClosed() {
        assertFalse(protectLibXraySocket(fd = 42) {
            throw SecurityException("protection unavailable")
        })
    }
}
