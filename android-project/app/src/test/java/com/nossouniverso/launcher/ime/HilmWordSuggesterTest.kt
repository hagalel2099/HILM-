package com.nossouniverso.launcher.ime

import com.nossouniverso.launcher.i18n.HilmLanguageId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.io.InputStream

class HilmWordSuggesterTest {

    private class DiskPackAssetProvider : LexiconAssetProvider {
        fun requireAssetFile(relative: String): File {
            val candidates = listOf(
                File("src/main/assets/$relative"),
                File("app/src/main/assets/$relative")
            )
            val found = candidates.firstOrNull { it.exists() && it.isFile }
            assertNotNull("Expected asset pack file to exist: $relative", found)
            return found!!
        }

        override fun openWordsStream(language: HilmLanguageId): InputStream {
            return requireAssetFile("ime/packs/${language.assetPackDir}/words.txt").inputStream()
        }

        override fun openAbbreviationsStream(language: HilmLanguageId): InputStream {
            return requireAssetFile("ime/packs/${language.assetPackDir}/abbreviations.json").inputStream()
        }

        override fun openLayoutMetaStream(language: HilmLanguageId): InputStream {
            return requireAssetFile("ime/packs/${language.assetPackDir}/layout_meta.json").inputStream()
        }
    }

    @Test
    fun diskPacksExistAndLoadForAllThreeLanguages() {
        val provider = DiskPackAssetProvider()
        listOf(HilmLanguageId.PT_BR, HilmLanguageId.EN_US, HilmLanguageId.ES).forEach { lang ->
            val words = provider.requireAssetFile("ime/packs/${lang.assetPackDir}/words.txt").readLines()
                .count { it.isNotBlank() && !it.startsWith("#") }
            assertTrue("Dictionary too small for $lang: $words", words >= 1500)
            provider.requireAssetFile("ime/packs/${lang.assetPackDir}/abbreviations.json")
            provider.requireAssetFile("ime/packs/${lang.assetPackDir}/layout_meta.json")
        }
    }

    @Test
    fun ptBrRestoresAccentsExpandsAbbrevAndKeepsTypoCorrection() {
        val suggester = HilmWordSuggester.createForTesting(HilmLanguageId.PT_BR, DiskPackAssetProvider())

        assertEquals("não", suggester.autoCorrectionForCommit("nao"))
        assertEquals("você", suggester.autoCorrectionForCommit("vc"))
        assertEquals("VOCÊ", suggester.autoCorrectionForCommit("VC"))
        assertEquals("Você", suggester.autoCorrectionForCommit("Vc"))
        assertNull(suggester.autoCorrectionForCommit("não"))

        val suggestions = suggester.suggest("mensag", 3)
        assertTrue(suggestions.any { it.text.equals("mensagem", ignoreCase = true) })
    }

    @Test
    fun enUsSupportsContractionsAndCapitalizesStandaloneI() {
        val suggester = HilmWordSuggester.createForTesting(HilmLanguageId.EN_US, DiskPackAssetProvider())

        assertEquals("I", suggester.autoCorrectionForCommit("i"))
        val iSuggestions = suggester.suggest("i", 3)
        assertTrue(iSuggestions.isNotEmpty())
        assertEquals("I", iSuggestions.first().text)
        assertTrue(iSuggestions.first().isPrimaryCorrection)

        assertEquals("thanks", suggester.autoCorrectionForCommit("thx"))
        assertEquals("I don't know", suggester.autoCorrectionForCommit("idk"))
        assertEquals("I'm", suggester.autoCorrectionForCommit("im"))
        assertEquals("don't", suggester.autoCorrectionForCommit("dont"))

        val contractionSuggestions = suggester.suggest("don't", 3)
        assertTrue(contractionSuggestions.any { it.text == "don't" })

        val tokenCheck = HilmWordSuggester.sanitizeToken("don't!", HilmLanguageId.EN_US)
        assertEquals("don't", tokenCheck)
    }

    @Test
    fun esPreservesEnyeDistinctFromNAndRestoresAccents() {
        val foldedEnye = HilmWordSuggester.foldAccents("mañana", HilmLanguageId.ES)
        val foldedN = HilmWordSuggester.foldAccents("manana", HilmLanguageId.ES)
        assertFalse(foldedEnye == foldedN)
        assertTrue(foldedEnye.contains('ñ'))

        val suggester = HilmWordSuggester.createForTesting(HilmLanguageId.ES, DiskPackAssetProvider())
        assertEquals("también", suggester.autoCorrectionForCommit("tb"))
        assertEquals("por favor", suggester.autoCorrectionForCommit("porfa"))
        assertEquals("mañana", suggester.autoCorrectionForCommit("manana"))
        assertEquals("España", suggester.autoCorrectionForCommit("espana"))

        val esSuggestions = suggester.suggest("mañ", 3)
        assertTrue(esSuggestions.any { it.text.contains("mañana", ignoreCase = true) })
    }

    @Test
    fun learnedWordsAndDictionariesRemainIsolatedPerLanguage() {
        val suggester = HilmWordSuggester.createForTesting(HilmLanguageId.PT_BR, DiskPackAssetProvider())
        suggester.recordUserWord("xptopersonalpt")
        assertTrue(suggester.suggest("xptop", 3).any { it.text == "xptopersonalpt" })
        assertEquals("não", suggester.autoCorrectionForCommit("nao"))

        suggester.setLanguage(HilmLanguageId.EN_US, async = false)
        assertFalse(suggester.suggest("xptop", 3).any { it.text == "xptopersonalpt" })
        assertFalse(suggester.suggest("vc", 3).any { it.text.equals("você", ignoreCase = true) })
        assertNull(suggester.autoCorrectionForCommit("thanks"))

        suggester.recordUserWord("xptopersonalen")
        assertTrue(suggester.suggest("xptop", 3).any { it.text == "xptopersonalen" })

        suggester.setLanguage(HilmLanguageId.PT_BR, async = false)
        assertTrue(suggester.suggest("xptop", 3).any { it.text == "xptopersonalpt" })
        assertFalse(suggester.suggest("xptop", 3).any { it.text == "xptopersonalen" })
    }
}
