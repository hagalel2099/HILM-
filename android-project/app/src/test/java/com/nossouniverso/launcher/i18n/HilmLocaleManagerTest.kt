package com.nossouniverso.launcher.i18n

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import java.util.Locale

class HilmLocaleManagerTest {

    @Test
    fun systemFallbackMapsSupportedAndUnsupportedOsLocalesDeterministically() {
        assertEquals(
            HilmLanguageId.PT_BR,
            HilmLocaleManager.resolveEffectiveLanguage(HilmLanguageId.SYSTEM, Locale("pt", "BR"))
        )
        assertEquals(
            HilmLanguageId.PT_BR,
            HilmLocaleManager.resolveEffectiveLanguage(HilmLanguageId.SYSTEM, Locale("pt", "PT"))
        )
        assertEquals(
            HilmLanguageId.ES,
            HilmLocaleManager.resolveEffectiveLanguage(HilmLanguageId.SYSTEM, Locale("es", "MX"))
        )
        assertEquals(
            HilmLanguageId.EN_US,
            HilmLocaleManager.resolveEffectiveLanguage(HilmLanguageId.SYSTEM, Locale("en", "GB"))
        )
        // Unsupported 4th OS languages must fall back deterministically to EN_US, never empty
        assertEquals(
            HilmLanguageId.EN_US,
            HilmLocaleManager.resolveEffectiveLanguage(HilmLanguageId.SYSTEM, Locale.FRENCH)
        )
        assertEquals(
            HilmLanguageId.EN_US,
            HilmLocaleManager.resolveEffectiveLanguage(HilmLanguageId.SYSTEM, Locale.JAPANESE)
        )
    }

    @Test
    fun explicitSelectionOverridesOsLocaleAndProducesNonEmptyTag() {
        val esTarget = HilmLocaleManager.resolveEffectiveLanguage(HilmLanguageId.ES, Locale("pt", "BR"))
        assertEquals(HilmLanguageId.ES, esTarget)
        assertFalse(esTarget.bcp47Tag.isBlank())

        val ptTarget = HilmLocaleManager.resolveEffectiveLanguage(HilmLanguageId.PT_BR, Locale.US)
        assertEquals(HilmLanguageId.PT_BR, ptTarget)
        assertEquals("pt-BR", ptTarget.bcp47Tag)

        val enLocale = HilmLocaleManager.resolveTargetLocale(HilmLanguageId.EN_US, Locale("pt", "BR"))
        assertEquals("en", enLocale.language)
    }

    @Test
    fun prefParserHandlesLegacyAndPartialTagsSafely() {
        assertEquals(HilmLanguageId.SYSTEM, HilmLanguageId.fromPrefValue(null))
        assertEquals(HilmLanguageId.SYSTEM, HilmLanguageId.fromPrefValue("system"))
        assertEquals(HilmLanguageId.PT_BR, HilmLanguageId.fromPrefValue("pt-BR"))
        assertEquals(HilmLanguageId.PT_BR, HilmLanguageId.fromPrefValue("pt"))
        assertEquals(HilmLanguageId.EN_US, HilmLanguageId.fromPrefValue("en-US"))
        assertEquals(HilmLanguageId.ES, HilmLanguageId.fromPrefValue("es-ES"))
    }
}
