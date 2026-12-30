package com.nexo.nativeapp

import org.junit.Assert.assertEquals
import org.junit.Test

class SignalQualityTest {
    @Test
    fun timeoutIsGrayAndCrossedOut() {
        assertEquals(SignalQuality(0, SignalTone.TIMEOUT), signalQuality(-1))
    }

    @Test
    fun delayMapsToBarsAndTone() {
        assertEquals(SignalQuality(4, SignalTone.GOOD), signalQuality(999))
        assertEquals(SignalQuality(3, SignalTone.GOOD), signalQuality(1_000))
        assertEquals(SignalQuality(2, SignalTone.SLOW), signalQuality(1_800))
        assertEquals(SignalQuality(1, SignalTone.SLOW), signalQuality(3_000))
    }
}
