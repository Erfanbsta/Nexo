package com.nexo.nativeapp.domain
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
class ProfileReferenceTest {
    @Test fun validMetadataIsAccepted() {
        assertTrue(ProfileReference("p1", "Main", "secret-ref", 0).isValid())
    }
    @Test fun oversizedMetadataIsRejected() {
        assertFalse(ProfileReference("p1", "n".repeat(121), "secret-ref").isValid())
        assertFalse(ProfileReference("p1", "Main", "secret-ref", 0, "g".repeat(121)).isValid())
        assertFalse(ProfileReference("p".repeat(129), "Main", "secret-ref").isValid())
        assertFalse(ProfileReference("p1", "Main", "s".repeat(ProfileReference.MAX_ENCRYPTED_PAYLOAD_CHARS + 1)).isValid())
    }
    @Test fun encryptedPayloadCapacityMatchesNativeImportLimit() {
        assertTrue(
            ProfileReference("p1", "Main", "s".repeat(ProfileReference.MAX_ENCRYPTED_PAYLOAD_CHARS)).isValid(),
        )
    }

    @Test fun emptyFieldsAndNegativeOrderAreRejected() {
        assertFalse(ProfileReference("", "Main", "secret-ref").isValid())
        assertFalse(ProfileReference("p1", "", "secret-ref").isValid())
        assertFalse(ProfileReference("p1", "Main", "", 0).isValid())
        assertFalse(ProfileReference("p1", "Main", "secret-ref", -1).isValid())
    }

    @Test fun profileSearchMatchesNamesAndGroupsCaseInsensitively() {
        val profiles = listOf(
            ProfileReference("p1", "Alpha Node", "secret-1", 0, "Work"),
            ProfileReference("p2", "Beta Node", "secret-2", 1, "Personal"),
            ProfileReference("p3", "Gamma", "secret-3", 2, null),
        )
        assertTrue(filterAndSortProfiles(profiles, "alpha", false).map { it.id } == listOf("p1"))
        assertTrue(filterAndSortProfiles(profiles, "PERSONAL", false).map { it.id } == listOf("p2"))
        assertTrue(filterAndSortProfiles(profiles, "  ", false).map { it.id } == listOf("p1", "p2", "p3"))
        assertTrue(filterAndSortProfiles(profiles, "missing", false).isEmpty())
    }

    @Test fun profilePresentationSortDoesNotMutateSavedOrder() {
        val profiles = listOf(
            ProfileReference("p2", "Zulu", "secret-2", 0),
            ProfileReference("p1", "Alpha", "secret-1", 1),
        )
        assertTrue(filterAndSortProfiles(profiles, "", true).map { it.id } == listOf("p1", "p2"))
        assertTrue(filterAndSortProfiles(profiles, "", false).map { it.id } == listOf("p2", "p1"))
        assertTrue(profiles.map { it.id } == listOf("p2", "p1"))
    }

}
