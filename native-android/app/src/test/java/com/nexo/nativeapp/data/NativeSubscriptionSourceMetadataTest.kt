package com.nexo.nativeapp.data

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NativeSubscriptionSourceMetadataTest {
    @Test
    fun endpointChangeInvalidatesPreviousFetchMetadata() {
        assertTrue(
            subscriptionFetchMetadataIsStale(
                "https://example.com/old-subscription",
                "https://example.com/new-subscription",
            ),
        )
    }

    @Test
    fun unchangedEndpointPreservesFetchMetadataWhenOnlyNameChanges() {
        assertFalse(
            subscriptionFetchMetadataIsStale(
                "https://example.com/subscription",
                "https://example.com/subscription",
            ),
        )
    }
}
