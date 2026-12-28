package com.nexo.nativeapp.nativeengine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class NativeTrafficRateMeterTest {
    @Test
    fun reportsRatePerSecondAfterABaseline() {
        val meter = NativeTrafficRateMeter()
        assertEquals("↓ 0 B/s  ↑ 0 B/s", meter.sample(10_000, 5_000, 1_000))
        assertEquals("↓ 1.0 MB/s  ↑ 2 KB/s", meter.sample(10_000 + 2_097_152, 5_000 + 4_096, 3_000))
    }

    @Test
    fun resetAndUnsupportedCounters() {
        val meter = NativeTrafficRateMeter()
        meter.sample(0, 0, 0)
        meter.reset()
        assertEquals("↓ 0 B/s  ↑ 0 B/s", meter.sample(5_000, 5_000, 1_000))
        assertNull(meter.sample(-1, 0, 2_000))
    }
}
