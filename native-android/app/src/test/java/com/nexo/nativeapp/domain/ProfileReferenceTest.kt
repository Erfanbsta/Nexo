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
}
