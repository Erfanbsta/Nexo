package com.nexo.nativeapp.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CountryFlagTest {
    private val germany = "\uD83C\uDDE9\uD83C\uDDEA"

    @Test fun readsEmojiOrLeadingCountryCode() {
        assertEquals(germany, countryFlagFromName("$germany Frankfurt"))
        assertEquals(germany, countryFlagFromName("DE-Frankfurt"))
    }

    @Test fun doesNotGuess() {
        assertNull(countryFlagFromName("Reality-Khodam"))
        assertNull(countryFlagFromName("de-lowercase"))
        assertNull(countryFlagFromName("ZZ-unknown"))
    }
}
