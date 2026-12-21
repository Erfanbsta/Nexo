package com.nexo.nativeapp.domain
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
class ProfileReferenceTest {
    @Test fun validMetadataIsAccepted() {
        assertTrue(ProfileReference("p1", "Main", "secret-ref", 0).isValid())
    }
    @Test fun emptyFieldsAndNegativeOrderAreRejected() {
        assertFalse(ProfileReference("", "Main", "secret-ref").isValid())
        assertFalse(ProfileReference("p1", "", "secret-ref").isValid())
        assertFalse(ProfileReference("p1", "Main", "", 0).isValid())
        assertFalse(ProfileReference("p1", "Main", "secret-ref", -1).isValid())
    }
}
