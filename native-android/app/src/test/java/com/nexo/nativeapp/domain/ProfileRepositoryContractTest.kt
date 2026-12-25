package com.nexo.nativeapp.domain
import org.junit.Assert.assertTrue
import org.junit.Test
class ProfileRepositoryContractTest {
    @Test fun metadataRequiresAnOpaqueSecretReferenceNotTheSecretItself() {
        val reference = ProfileReference("profile-id", "My Server", "keystore-entry-key")
        assertTrue(reference.secretKey.startsWith("keystore-"))
        assertTrue(reference.isValid())
    }
}
