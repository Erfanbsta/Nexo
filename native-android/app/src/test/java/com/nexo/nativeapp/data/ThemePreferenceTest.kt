package com.nexo.nativeapp.data
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
class ThemePreferenceTest {
    @Test fun preferencesSupportSystemLightAndDarkModes() {
        assertEquals(3, ThemePreference.entries.size)
        assertEquals(ThemePreference.SYSTEM, ThemePreference.valueOf("SYSTEM"))
        assertEquals(ThemePreference.LIGHT, ThemePreference.valueOf("LIGHT"))
        assertEquals(ThemePreference.DARK, ThemePreference.valueOf("DARK"))
    }
    @Test fun blockedApplicationsAreValidatedAndSorted() {
        assertEquals(
            listOf("com.example.alpha", "org.example.beta"),
            AppPreferencesRepository.validateBlockedApplications(
                listOf("org.example.beta", "com.example.alpha"),
            ),
        )
    }

    @Test fun blockedApplicationsRejectDuplicatesAndMalformedPackageNames() {
        assertThrows(IllegalArgumentException::class.java) {
            AppPreferencesRepository.validateBlockedApplications(
                listOf("com.example.app", "com.example.app"),
            )
        }
        assertThrows(IllegalArgumentException::class.java) {
            AppPreferencesRepository.validateBlockedApplications(listOf("com..example"))
        }
    }

    @Test fun blockedApplicationsCannotExcludeNexoOrExceedTheLimit() {
        assertThrows(IllegalArgumentException::class.java) {
            AppPreferencesRepository.validateBlockedApplications(listOf("com.nexo.nexo_vpn"))
        }
        assertThrows(IllegalArgumentException::class.java) {
            AppPreferencesRepository.validateBlockedApplications(
                (0..256).map { "com.example.app$it" },
            )
        }
    }
}
