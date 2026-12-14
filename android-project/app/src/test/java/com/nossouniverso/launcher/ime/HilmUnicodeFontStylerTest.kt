package com.nossouniverso.launcher.ime

import com.nossouniverso.launcher.i18n.HilmLanguageId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.text.Normalizer

class HilmUnicodeFontStylerTest {

    @Test
    fun preservesAccentsSpecialPunctuationAndEmojisAcrossAllStyles() {
        val sample = "Não corazón ¿¡ ÁÉÓÇ ✦ 😊"
        val decomposed = Normalizer.normalize("não coração", Normalizer.Form.NFD)

        for (font in HilmUnicodeFont.values()) {
            if (font == HilmUnicodeFont.NORMAL) continue
            val styled = HilmUnicodeFontStyler.styleText(sample, font)
            assertTrue("Missing ã in ${font.id}", styled.contains("ã"))
            assertTrue("Missing ó in ${font.id}", styled.contains("ó"))
            assertTrue("Missing ¿ in ${font.id}", styled.contains("¿"))
            assertTrue("Missing ¡ in ${font.id}", styled.contains("¡"))
            assertTrue("Missing ÁÉÓÇ in ${font.id}", styled.contains("ÁÉÓÇ"))
            assertTrue("Missing emoji in ${font.id}", styled.contains("😊"))
            assertEquals(sample, HilmUnicodeFontStyler.toPlainText(styled))

            assertEquals(
                HilmUnicodeFontStyler.styleText("não coração", font),
                HilmUnicodeFontStyler.styleText(decomposed, font)
            )
        }
    }

    @Test
    fun preventsDoubleConversionAndRestoresPlainTokensForSuggester() {
        val boldWord = HilmUnicodeFontStyler.styleText("Universo", HilmUnicodeFont.BOLD)
        assertTrue(HilmUnicodeFontStyler.containsStyledUnicode(boldWord))

        for (otherFont in HilmUnicodeFont.values()) {
            assertEquals(boldWord, HilmUnicodeFontStyler.styleText(boldWord, otherFont))
        }

        val mixed = HilmUnicodeFontStyler.styleText("coração", HilmUnicodeFont.SCRIPT)
        assertEquals("coração", HilmWordSuggester.sanitizeToken(mixed, HilmLanguageId.PT_BR))
        assertFalse(HilmUnicodeFontStyler.containsStyledUnicode("coração"))
    }
}
