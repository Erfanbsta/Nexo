package com.nexo.nativeapp.nativeengine

import java.util.Locale

/** Turns cumulative byte counters into a short "down / up" rate label. */
internal class NativeTrafficRateMeter {
    private var lastReceived = 0L
    private var lastSent = 0L
    private var lastMillis = -1L

    fun reset() {
        lastMillis = -1L
    }

    /** Returns null when the device does not report counters (negative values). */
    fun sample(receivedBytes: Long, sentBytes: Long, nowMillis: Long): String? {
        if (receivedBytes < 0 || sentBytes < 0) return null
        val elapsed = nowMillis - lastMillis
        val hasBaseline = lastMillis >= 0 && elapsed > 0
        val down = if (hasBaseline) (receivedBytes - lastReceived).coerceAtLeast(0) * 1_000 / elapsed else 0L
        val up = if (hasBaseline) (sentBytes - lastSent).coerceAtLeast(0) * 1_000 / elapsed else 0L
        lastReceived = receivedBytes
        lastSent = sentBytes
        lastMillis = nowMillis
        return "↓ ${format(down)}  ↑ ${format(up)}"
    }

    private fun format(bytesPerSecond: Long): String = when {
        bytesPerSecond < 1_024 -> "$bytesPerSecond B/s"
        bytesPerSecond < 1_024 * 1_024 -> "${bytesPerSecond / 1_024} KB/s"
        else -> String.format(Locale.US, "%.1f MB/s", bytesPerSecond / (1_024.0 * 1_024.0))
    }
}
