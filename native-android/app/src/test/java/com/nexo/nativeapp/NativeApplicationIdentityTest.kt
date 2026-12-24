package com.nexo.nativeapp

import org.junit.Assert.assertEquals
import org.junit.Test

class NativeApplicationIdentityTest {
    @Test
    fun debugBuildUsesIndependentNativeApplicationId() {
        assertEquals("com.nexo.nexo_vpn.native", BuildConfig.APPLICATION_ID)
    }
}
