package com.nexo.nativeapp.data
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import com.nexo.nativeapp.takeUtf8Bytes
class ThemePreferenceTest {
    @Test fun textScaleSupportsUiRangeAndRejectsOutOfRangeValues() {
        assertEquals(0.8f, AppPreferencesRepository.validateTextScaleFactor(0.8f))
        assertEquals(1.0f, AppPreferencesRepository.validateTextScaleFactor(1.0f))
        assertEquals(1.4f, AppPreferencesRepository.validateTextScaleFactor(1.4f))
        listOf(0.79f, 1.41f, Float.NaN, Float.POSITIVE_INFINITY).forEach { value ->
            assertThrows(IllegalArgumentException::class.java) {
                AppPreferencesRepository.validateTextScaleFactor(value)
            }
        }
    }

    @Test fun preferencesSupportSystemLightAndDarkModes() {
        assertEquals(3, ThemePreference.entries.size)
        assertEquals(ThemePreference.SYSTEM, ThemePreference.valueOf("SYSTEM"))
        assertEquals(ThemePreference.LIGHT, ThemePreference.valueOf("LIGHT"))
        assertEquals(ThemePreference.DARK, ThemePreference.valueOf("DARK"))
    }
    @Test fun nativeDnsModeAcceptsOnlyLegacySupportedValues() {
        assertEquals("profile", AppPreferencesRepository.validateDnsMode("profile"))
        assertEquals("cloudflare", AppPreferencesRepository.validateDnsMode("cloudflare"))
        assertEquals("google", AppPreferencesRepository.validateDnsMode("google"))
        assertEquals("quad9", AppPreferencesRepository.validateDnsMode("quad9"))
        assertEquals("custom", AppPreferencesRepository.validateDnsMode("custom"))
        assertEquals(null, AppPreferencesRepository.validateDnsMode(null))
        assertThrows(IllegalArgumentException::class.java) {
            AppPreferencesRepository.validateDnsMode("unknown-dns")
        }
    }

    @Test fun customDnsRequiresHttpsAndNumericBootstrap() {
        AppPreferencesRepository.validateCustomDns("https://dns.example/dns-query", "1.1.1.1", true)
        AppPreferencesRepository.validateCustomDns("https://dns.example:65535/dns-query", "1.1.1.1", true)
        AppPreferencesRepository.validateCustomDns("https://dns.example/dns-query", "2001:4860:4860::8888", true)
        assertThrows(IllegalArgumentException::class.java) {
            AppPreferencesRepository.validateCustomDns("http://dns.example/dns-query", "1.1.1.1", true)
        }
        assertThrows(IllegalArgumentException::class.java) {
            AppPreferencesRepository.validateCustomDns("https://user:pass@dns.example/dns-query", "1.1.1.1", true)
        }
        assertThrows(IllegalArgumentException::class.java) {
            AppPreferencesRepository.validateCustomDns("https://dns.example/dns-query", "bootstrap.example", true)
        }
        assertThrows(IllegalArgumentException::class.java) {
            AppPreferencesRepository.validateCustomDns("https://dns.example/dns-query", "001.1.1.1", true)
        }
        assertThrows(IllegalArgumentException::class.java) {
            AppPreferencesRepository.validateCustomDns("https://dns.example/dns-query", null, true)
        }
        assertThrows(IllegalArgumentException::class.java) {
            AppPreferencesRepository.validateCustomDns("https://" + "d".repeat(510), "1.1.1.1", true)
        }
        assertThrows(IllegalArgumentException::class.java) {
            AppPreferencesRepository.validateCustomDns("https://dns.example/dns-query", "1.1.1.1\u0000", true)
        }
    }

    @Test fun nativeRoutingRulesAreOptionalAndBounded() {
        assertEquals(null, AppPreferencesRepository.validateRoutingRules(null))
        assertEquals(null, AppPreferencesRepository.validateRoutingRules("  "))
        assertEquals("domain:example.com", AppPreferencesRepository.validateRoutingRules("domain:example.com"))
        assertThrows(IllegalArgumentException::class.java) {
            AppPreferencesRepository.validateRoutingRules("x".repeat(64 * 1024 + 1))
        }
    }

    @Test fun nativeRoutingRulesRejectUnsafeControlCharactersButAllowLineFormatting() {
        assertEquals("domain:example.com\ngeoip:private", AppPreferencesRepository.validateRoutingRules("domain:example.com\ngeoip:private"))
        assertEquals("domain:example.com\t# note", AppPreferencesRepository.validateRoutingRules("domain:example.com\t# note"))
        listOf('\u0000', '\u0001', '\u0007', '\u001b').forEach { control ->
            assertThrows(IllegalArgumentException::class.java) {
                AppPreferencesRepository.validateRoutingRules("domain:example.com${control}")
            }
        }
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
                (0..2048).map { "com.example.app$it" },
            )
        }
    }
}


class NativeNetworkInputLimitTest {
    @Test fun profileEditorLimitCountsUtf8BytesRatherThanUtf16Characters() {
        val maxBytes = com.nexo.nativeapp.migration.NativeProfilePayloadParser.MAX_PAYLOAD_BYTES
        val multibyte = "é".repeat(maxBytes / 2 + 8)
        val limited = multibyte.takeUtf8Bytes(maxBytes)
        assertEquals(maxBytes, limited.toByteArray(Charsets.UTF_8).size)
        assertEquals("é".repeat(maxBytes / 2), limited)
    }

    @Test fun routingEditorLimitCountsUtf8BytesRatherThanUtf16Characters() {
        val ascii = "a".repeat(64 * 1024)
        assertEquals(ascii, ascii.takeUtf8Bytes(64 * 1024))
        assertEquals("é".repeat(32 * 1024), "é".repeat(32 * 1024).takeUtf8Bytes(64 * 1024))
        assertEquals("é".repeat(32 * 1024 - 1), "é".repeat(32 * 1024).takeUtf8Bytes(64 * 1024 - 1))
    }

    @Test fun inputLimitNeverSplitsSupplementaryUnicodeCharacters() {
        val text = "x😀y"
        assertEquals("x", text.takeUtf8Bytes(2))
        assertEquals("x😀", text.takeUtf8Bytes(5))
        assertEquals(text, text.takeUtf8Bytes(6))
    }

    @Test fun inputLimitRejectsNegativeCapacity() {
        assertThrows(IllegalArgumentException::class.java) {
            "test".takeUtf8Bytes(-1)
        }
    }
}


class SplitTunnelSelectionTest {
    @Test fun selectingAndRemovingPackagesProducesSortedUniqueLines() {
        assertEquals(
            "com.alpha.app\norg.beta.app",
            com.nexo.nativeapp.updateExcludedPackageNames("org.beta.app", "com.alpha.app", true),
        )
        assertEquals(
            "org.beta.app",
            com.nexo.nativeapp.updateExcludedPackageNames("org.beta.app\ncom.alpha.app", "com.alpha.app", false),
        )
    }

    @Test fun selectionLimitDoesNotDropExistingEntries() {
        assertEquals(
            "com.one.app",
            com.nexo.nativeapp.updateExcludedPackageNames("com.one.app", "com.two.app", true, maxCount = 1),
        )
    }
}
