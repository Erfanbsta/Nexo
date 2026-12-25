package com.nexo.nativeapp

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NativeActivitySessionLifecycleTest {
    @Test
    fun configurationChangeKeepsTheVpnSessionAlive() {
        assertFalse(shouldCloseNativeVpnSessionOnDestroy(isChangingConfigurations = true))
    }

    @Test
    fun finishingActivityClosesTheVpnSession() {
        assertTrue(shouldCloseNativeVpnSessionOnDestroy(isChangingConfigurations = false))
    }
}
