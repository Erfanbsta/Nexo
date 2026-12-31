package com.nexo.nativeapp.data

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.assertEquals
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
    @Test
    fun completeRefreshRemovesOnlyMissingSourceProfilesExceptSelectedProfile() {
        assertEquals(
            setOf("removed-a", "removed-b"),
            subscriptionProfileIdsToRemove(
                previous = setOf("kept-selected", "still-present", "removed-a", "removed-b"),
                refreshed = setOf("still-present", "new-profile"),
                keepProfileId = "kept-selected",
                removeMissing = true,
            ),
        )
    }

    @Test
    fun partialRefreshNeverRemovesProfiles() {
        assertTrue(
            subscriptionProfileIdsToRemove(
                previous = setOf("old-a", "old-b"),
                refreshed = setOf("new-a"),
                keepProfileId = null,
                removeMissing = false,
            ).isEmpty(),
        )
    }

    @Test
    fun completeRefreshWithoutSelectedProfileRemovesEveryMissingLink() {
        assertEquals(
            setOf("old-a"),
            subscriptionProfileIdsToRemove(
                previous = setOf("old-a", "still-here"),
                refreshed = setOf("still-here"),
                keepProfileId = null,
                removeMissing = true,
            ),
        )
    }
}
