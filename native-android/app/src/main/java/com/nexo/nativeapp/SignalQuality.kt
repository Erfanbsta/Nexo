package com.nexo.nativeapp

internal enum class SignalTone { GOOD, SLOW, WEAK, FAILED, TIMEOUT }

internal data class SignalQuality(val bars: Int, val tone: SignalTone)

/**
 * The tester measures a full request through the server, so delays above a second are
 * normal. A negative value means the request failed or timed out.
 */
internal fun signalQuality(latencyMillis: Long): SignalQuality = when {
    latencyMillis < 0 -> SignalQuality(0, SignalTone.TIMEOUT)
    latencyMillis < 1_000 -> SignalQuality(4, SignalTone.GOOD)
    latencyMillis < 1_800 -> SignalQuality(3, SignalTone.SLOW)
    latencyMillis < 3_000 -> SignalQuality(2, SignalTone.WEAK)
    else -> SignalQuality(1, SignalTone.WEAK)
}
