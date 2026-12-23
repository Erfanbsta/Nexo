package com.nexo.nativeapp.migration

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LegacyProfileSnapshotCodecTest {
    @Test fun decodesFlutterExporterSchemaAndNullableGroupAndSelection() {
        val json = """{"schemaVersion":1,"selectedProfileId":"p1","profiles":[{"id":"p1","displayName":"Node One","groupName":null,"payloadJson":"{\\"protocol\\":\\"vless\\"}"}]}"""
        val snapshot = LegacyProfileSnapshotCodec.decode(json)
        assertEquals(1, snapshot.schemaVersion)
        assertEquals("p1", snapshot.selectedProfileId)
        assertEquals(1, snapshot.profiles.size)
        assertEquals("Node One", snapshot.profiles.single().displayName)
        assertNull(snapshot.profiles.single().groupName)
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsOversizedSnapshotBeforeJsonParsing() {
        LegacyProfileSnapshotCodec.decode(" ".repeat(LegacyProfileSnapshotCodec.MAX_SNAPSHOT_BYTES + 1))
    }

    @Test(expected = org.json.JSONException::class)
    fun rejectsMalformedJson() {
        LegacyProfileSnapshotCodec.decode("{not-json")
    }

    @Test(expected = java.nio.charset.CharacterCodingException::class)
    fun rejectsMalformedUtf8InsteadOfReplacingInvalidBytes() {
        LegacyProfileSnapshotCodec.decode(byteArrayOf(0x7b, 0x22, 0x78, 0x22, 0x3a, 0xc3.toByte(), 0x28, 0x7d))
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsEmptySnapshotBytes() {
        LegacyProfileSnapshotCodec.decode(byteArrayOf())
    }
}
