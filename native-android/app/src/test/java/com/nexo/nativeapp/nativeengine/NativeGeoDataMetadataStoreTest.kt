package com.nexo.nativeapp.nativeengine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class NativeGeoDataMetadataStoreTest {
    @get:Rule val temporaryFolder = TemporaryFolder()

    @Test
    fun recordsAndReadsLastInstalledRelease() {
        val directory = temporaryFolder.newFolder("metadata")
        val store = NativeGeoDataMetadataStore(directory)

        store.record("20261229231814", 1_800_000_000_000L)

        val metadata = store.read()
        assertEquals("20261229231814", metadata?.releaseTag)
        assertEquals(1_800_000_000_000L, metadata?.installedAt)
    }

    @Test
    fun missingOrMalformedMetadataIsReportedAsUnknown() {
        val directory = temporaryFolder.newFolder("unknown")
        val store = NativeGeoDataMetadataStore(directory)

        assertNull(store.read())
        java.io.File(directory, "nexo-geodata-installed.json").writeText("{not-json")
        assertNull(store.read())
    }
}
