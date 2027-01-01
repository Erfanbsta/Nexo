package com.nexo.nativeapp.nativeengine

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NativeFinalMaskEditorTest {
    @Test
    fun enablingFragmentPreservesExistingUdpAndQuicSettings() {
        val original = """{"udp":[{"type":"noise","settings":{"reset":"1"}}],"quicParams":{"congestion":"bbr"}}"""
        val updated = JSONObject(NativeFinalMaskEditor.setFragmentEnabled(original, true))
        assertEquals("noise", updated.getJSONArray("udp").getJSONObject(0).getString("type"))
        assertEquals("bbr", updated.getJSONObject("quicParams").getString("congestion"))
        val fragment = updated.getJSONArray("tcp").getJSONObject(0)
        assertEquals("fragment", fragment.getString("type"))
        assertEquals("tlshello", fragment.getJSONObject("settings").getString("packets"))
    }

    @Test
    fun disablingFragmentRemovesOnlyFragmentAndPreservesOtherMasks() {
        val original = """{"tcp":[{"type":"fragment","settings":{"packets":"tlshello"}},{"type":"filter","settings":{"domain":["example.com"]}}],"udp":[{"type":"noise","settings":{"reset":"1"}}],"quicParams":{"congestion":"bbr"}}"""
        val updated = JSONObject(NativeFinalMaskEditor.setFragmentEnabled(original, false))
        val tcp = updated.getJSONArray("tcp")
        assertEquals(1, tcp.length())
        assertEquals("filter", tcp.getJSONObject(0).getString("type"))
        assertEquals("noise", updated.getJSONArray("udp").getJSONObject(0).getString("type"))
        assertEquals("bbr", updated.getJSONObject("quicParams").getString("congestion"))
    }

    @Test
    fun disablingOnlyFragmentReturnsEmptyFinalMask() {
        val original = """{"tcp":[{"type":"fragment","settings":{"packets":"tlshello"}}]}"""
        assertEquals("", NativeFinalMaskEditor.setFragmentEnabled(original, false))
    }

    @Test
    fun editingFragmentFieldPreservesUnrelatedMaskSettings() {
        val original = """{"tcp":[{"type":"fragment","settings":{"packets":"tlshello","length":"100-200","delay":"10-20"}},{"type":"filter","settings":{"domain":["example.com"]}}],"udp":[{"type":"noise"}]}"""
        val updated = JSONObject(NativeFinalMaskEditor.updateFragmentField(original, "length", "200-300"))
        assertEquals("200-300", NativeFinalMaskEditor.fragmentField(updated.toString(), "length"))
        assertEquals("filter", updated.getJSONArray("tcp").getJSONObject(1).getString("type"))
        assertEquals("noise", updated.getJSONArray("udp").getJSONObject(0).getString("type"))
    }

    @Test
    fun canonicalizesExistingCaseInsensitiveFieldsWhenEditing() {
        val original = """{"TCP":[{"TYPE":"fragment","SETTINGS":{"PACKETS":"tlshello","LENGTH":"100-200"}},{"type":"filter"}]}"""
        val edited = NativeFinalMaskEditor.updateFragmentField(original, "length", "200-300")
        val root = JSONObject(edited)
        assertTrue(root.has("tcp"))
        assertFalse(root.has("TCP"))
        assertEquals("200-300", NativeFinalMaskEditor.fragmentField(edited, "length"))
        val disabled = JSONObject(NativeFinalMaskEditor.setFragmentEnabled(edited, false))
        assertEquals("filter", disabled.getJSONArray("tcp").getJSONObject(0).getString("type"))
    }

    @Test
    fun rejectsMalformedFinalMaskContainersWithoutEnablingTypedEditor() {
        listOf(
            """{"tcp":{}}""",
            """{"udp":"invalid"}""",
            """{"quicParams":[]}""",
            """{"tcp":[null]}""",
            """{"tcp":[],"TCP":[]}""",
        ).forEach { raw ->
            assertFalse(NativeFinalMaskEditor.isValid(raw))
            assertFalse(NativeFinalMaskEditor.hasTcpFragment(raw))
        }
        assertTrue(NativeFinalMaskEditor.isValid(""))
    }
}
