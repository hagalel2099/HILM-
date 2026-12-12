package com.nossouniverso.launcher.ime

import com.nossouniverso.launcher.i18n.HilmLanguageId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HilmKeyboardLayoutTest {

    @Test
    fun ergonomicDefaultRow2HasNineKeysWithoutDedicatedCedilla() {
        listOf(HilmLanguageId.PT_BR, HilmLanguageId.EN_US, HilmLanguageId.SYSTEM).forEach { lang ->
            val rows = HilmKeyboardLayoutBuilder.buildRows(
                mode = KeyboardMode.ALPHA,
                shiftState = ShiftState.OFF,
                enterLabel = "↵",
                language = lang,
                spaceLabel = "ESPAÇO",
                showDedicatedCedilla = false
            )
            assertEquals(4, rows.size)
            val row2Labels = rows[1].map { it.label }
            assertEquals(listOf("a", "s", "d", "f", "g", "h", "j", "k", "l"), row2Labels)
            assertFalse(row2Labels.contains("ç"))
        }
    }

    @Test
    fun keyCAlwaysIncludesCedillaVariantsAndAltHintByDefault() {
        val lowerRows = HilmKeyboardLayoutBuilder.buildRows(
            mode = KeyboardMode.ALPHA,
            shiftState = ShiftState.OFF,
            enterLabel = "↵",
            language = HilmLanguageId.PT_BR,
            showDedicatedCedilla = false
        )
        val cLower = lowerRows[2].first { it.label == "c" }
        assertEquals("ç", cLower.altHint)
        assertEquals(listOf("ç", "Ç"), cLower.longPressVariants)

        val upperRows = HilmKeyboardLayoutBuilder.buildRows(
            mode = KeyboardMode.ALPHA,
            shiftState = ShiftState.SHIFTED,
            enterLabel = "↵",
            language = HilmLanguageId.PT_BR,
            showDedicatedCedilla = false
        )
        val cUpper = upperRows[2].first { it.label == "C" }
        assertEquals("Ç", cUpper.altHint)
        assertEquals(listOf("Ç", "ç"), cUpper.longPressVariants)
    }

    @Test
    fun dedicatedCedillaSettingRestoresTenthKeyOnRow2AndClearsCHint() {
        val rows = HilmKeyboardLayoutBuilder.buildRows(
            mode = KeyboardMode.ALPHA,
            shiftState = ShiftState.OFF,
            enterLabel = "↵",
            language = HilmLanguageId.PT_BR,
            showDedicatedCedilla = true
        )
        val row2Labels = rows[1].map { it.label }
        assertEquals(listOf("a", "s", "d", "f", "g", "h", "j", "k", "l", "ç"), row2Labels)

        val cKey = rows[2].first { it.label == "c" }
        assertNull(cKey.altHint)
        assertEquals(listOf("ç", "Ç"), cKey.longPressVariants)
    }

    @Test
    fun spanishLayoutKeepsEnyeOnRow2RegardlessOfCedillaSetting() {
        listOf(false, true).forEach { dedicatedCedilla ->
            val rows = HilmKeyboardLayoutBuilder.buildRows(
                mode = KeyboardMode.ALPHA,
                shiftState = ShiftState.OFF,
                enterLabel = "↵",
                language = HilmLanguageId.ES,
                showDedicatedCedilla = dedicatedCedilla
            )
            assertEquals(listOf("a", "s", "d", "f", "g", "h", "j", "k", "l", "ñ"), rows[1].map { it.label })
        }
    }

    @Test
    fun symbolsAndNumericModesRemainIntact() {
        val sym1 = HilmKeyboardLayoutBuilder.buildRows(
            mode = KeyboardMode.SYMBOLS_1,
            shiftState = ShiftState.OFF,
            enterLabel = "OK",
            language = HilmLanguageId.PT_BR
        )
        assertEquals(4, sym1.size)
        assertEquals(listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "0"), sym1[0].map { it.label })

        val sym2 = HilmKeyboardLayoutBuilder.buildRows(
            mode = KeyboardMode.SYMBOLS_2,
            shiftState = ShiftState.OFF,
            enterLabel = "OK",
            language = HilmLanguageId.PT_BR
        )
        assertEquals(4, sym2.size)

        val numeric = HilmKeyboardLayoutBuilder.buildRows(
            mode = KeyboardMode.NUMERIC,
            shiftState = ShiftState.OFF,
            enterLabel = "OK",
            language = HilmLanguageId.PT_BR
        )
        assertEquals(4, numeric.size)
        assertEquals(listOf("1", "2", "3", "-"), numeric[0].map { it.label })
    }

    @Test
    fun translatorCatalogProvidesRequestedPairsAndSwapping() {
        assertEquals(listOf("pt_en", "en_pt", "pt_es"), HilmTranslatorCatalog.primaryPairs.map { it.id })
        assertEquals("pt_en", HilmTranslatorCatalog.findById(null).id)
        assertEquals("pt_en", HilmTranslatorCatalog.findById("unknown").id)
        assertEquals("en_pt", HilmTranslatorCatalog.findById("EN_PT").id)

        val ptEn = HilmTranslatorCatalog.findById("pt_en")
        assertEquals("en_pt", HilmTranslatorCatalog.swapPair(ptEn).id)

        val ptEs = HilmTranslatorCatalog.findById("pt_es")
        assertEquals("es_pt", HilmTranslatorCatalog.swapPair(ptEs).id)

        val firstExtra = HilmTranslatorCatalog.nextExtraPair(ptEn)
        assertFalse(firstExtra.isPrimary)
        assertTrue(HilmTranslatorCatalog.extendedPairs.contains(firstExtra))
        val secondExtra = HilmTranslatorCatalog.nextExtraPair(firstExtra)
        assertFalse(secondExtra.id == firstExtra.id)
    }
}
