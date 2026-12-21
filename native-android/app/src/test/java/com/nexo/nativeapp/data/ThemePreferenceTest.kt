package com.nexo.nativeapp.data
import org.junit.Assert.assertEquals
import org.junit.Test
class ThemePreferenceTest {
    @Test fun preferencesSupportSystemLightAndDarkModes() {
        assertEquals(3, ThemePreference.entries.size)
        assertEquals(ThemePreference.SYSTEM, ThemePreference.valueOf("SYSTEM"))
        assertEquals(ThemePreference.LIGHT, ThemePreference.valueOf("LIGHT"))
        assertEquals(ThemePreference.DARK, ThemePreference.valueOf("DARK"))
    }
}
