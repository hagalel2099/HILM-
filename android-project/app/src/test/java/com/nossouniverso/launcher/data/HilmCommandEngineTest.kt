package com.nossouniverso.launcher.data

import com.nossouniverso.launcher.i18n.HilmLanguageId
import com.nossouniverso.launcher.model.AppCategory
import com.nossouniverso.launcher.model.AppInfo
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.io.InputStream

class HilmCommandEngineTest {

    private val diskProvider = object : CommandPackStreamProvider {
        override fun openPackStream(language: HilmLanguageId): InputStream? {
            val relative = "commands/${language.assetPackDir}.json"
            val candidates = listOf(
                File("src/main/assets/$relative"),
                File("app/src/main/assets/$relative")
            )
            return candidates.firstOrNull { it.exists() && it.isFile }?.inputStream()
        }
    }

    private val sampleApps = listOf(
        AppInfo("com.whatsapp", null, "WhatsApp", null, AppCategory.COMMUNICATION),
        AppInfo("com.nu.production", null, "Nubank", null, AppCategory.PRODUCTIVITY),
        AppInfo("com.android.camera2", null, "Camera", null, AppCategory.MEDIA)
    )

    @Before
    fun setUp() {
        HilmCommandEngine.setPackProviderForTesting(diskProvider)
    }

    @After
    fun tearDown() {
        HilmCommandEngine.setPackProviderForTesting(null)
    }

    private fun eval(
        query: String,
        language: HilmLanguageId,
        ptFallback: Boolean = false
    ): HilmEvaluationResult {
        return HilmCommandEngine.evaluate(
            rawQuery = query,
            apps = sampleApps,
            recentPackages = emptyList(),
            userAliases = emptyMap(),
            learnedMatches = emptyMap(),
            timeScores = emptyMap(),
            timeBucket = "manha",
            language = language,
            ptFallbackEnabled = ptFallback
        )
    }

    @Test
    fun evaluatesNativeCommandsInEachLanguage() {
        val pt = eval("lanterna", HilmLanguageId.PT_BR)
        assertTrue(pt.quickActions.any { it.actionId == HilmCommandActionId.TORCH && it.title == "Alternar Lanterna" })

        val en = eval("flashlight", HilmLanguageId.EN_US)
        assertTrue(en.quickActions.any { it.actionId == HilmCommandActionId.TORCH && it.title == "Toggle Flashlight" })

        val es = eval("linterna", HilmLanguageId.ES)
        assertTrue(es.quickActions.any { it.actionId == HilmCommandActionId.TORCH && it.title == "Alternar Linterna" })
    }

    @Test
    fun optionalPtFallbackRemainsOffByDefaultAndWorksWhenEnabled() {
        val enWithoutFallback = eval("lanterna", HilmLanguageId.EN_US, ptFallback = false)
        assertTrue(enWithoutFallback.quickActions.none { it.actionId == HilmCommandActionId.TORCH })

        val enWithFallback = eval("lanterna", HilmLanguageId.EN_US, ptFallback = true)
        val torch = enWithFallback.quickActions.firstOrNull { it.actionId == HilmCommandActionId.TORCH }
        assertNotNull(torch)
        // UI title remains in the active EN_US language
        assertEquals("Toggle Flashlight", torch?.title)

        val esWithoutFallback = eval("despertador", HilmLanguageId.ES, ptFallback = false)
        assertTrue(esWithoutFallback.dynamicCommands.none { it.payload.startsWith("alarm:") })
    }

    @Test
    fun mathAndDynamicCommandsFollowActiveLanguage() {
        val enPct = eval("15% of 200", HilmLanguageId.EN_US)
        assertEquals("30", enPct.calcResult?.formattedResult)

        val enDec = eval("5/2", HilmLanguageId.EN_US)
        assertEquals("2.5", enDec.calcResult?.formattedResult)

        val ptDec = eval("5/2", HilmLanguageId.PT_BR)
        assertEquals("2,5", ptDec.calcResult?.formattedResult)

        val enTimer = eval("countdown 10m", HilmLanguageId.EN_US)
        assertTrue(enTimer.dynamicCommands.any { it.payload == "timer:600" && it.title.contains("Start timer") })

        val esAlarm = eval("alarma 07:30", HilmLanguageId.ES)
        assertTrue(esAlarm.dynamicCommands.any { it.payload == "alarm:07:30" && it.title.contains("Configurar alarma") })

        val enDial = eval("call 5551234", HilmLanguageId.EN_US)
        assertTrue(enDial.dynamicCommands.any { it.payload == "dial:5551234" && it.title.contains("Dial") })
    }

    @Test
    fun ptFallbackAppHintsHelpSearchOnlyWhenEnabled() {
        val enNoFallback = eval("banco", HilmLanguageId.EN_US, ptFallback = false)
        assertTrue(enNoFallback.appMatches.none { it.app.packageName == "com.nu.production" })

        val enWithFallback = eval("banco", HilmLanguageId.EN_US, ptFallback = true)
        assertTrue(enWithFallback.appMatches.any { it.app.packageName == "com.nu.production" })
    }
}
