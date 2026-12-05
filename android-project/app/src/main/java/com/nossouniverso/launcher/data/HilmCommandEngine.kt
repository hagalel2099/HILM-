package com.nossouniverso.launcher.data

import android.content.Context
import com.nossouniverso.launcher.i18n.HilmLanguageId
import com.nossouniverso.launcher.i18n.HilmLocaleManager
import com.nossouniverso.launcher.model.AppInfo
import org.json.JSONArray
import org.json.JSONObject
import java.io.InputStream
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.text.Normalizer
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs
import kotlin.math.min

enum class HilmCommandActionId(val id: String) {
    WIFI("cmd_wifi"),
    BLUETOOTH("cmd_bluetooth"),
    DISPLAY("cmd_display"),
    SOUND("cmd_sound"),
    BATTERY("cmd_battery"),
    LAUNCHER_SETTINGS("cmd_settings"),
    LAUNCHER_THEMES("cmd_themes"),
    LAUNCHER_KEYBOARD("cmd_keyboard"),
    ICON_PACKS("cmd_icons"),
    EDIT_MODE("cmd_edit"),
    TORCH("cmd_torch"),
    LOCK_SCREEN("cmd_lock_screen"),
    NOTIFICATIONS_SHADE("cmd_notifications"),
    HIDDEN_APPS("cmd_hidden_apps");

    companion object {
        fun fromId(id: String): HilmCommandActionId? = values().firstOrNull { it.id == id }
    }
}

sealed class HilmCommandEntry {
    abstract val id: String
    abstract val kind: String
    abstract val score: Int

    data class CalcResult(
        override val id: String = "calc_result",
        val expression: String,
        val formattedResult: String,
        val copyValue: String,
        override val score: Int = 1200
    ) : HilmCommandEntry() {
        override val kind: String = HilmCommandContract.KIND_CALC
    }

    data class DynamicCommand(
        override val id: String,
        val badge: String,
        val title: String,
        val subtitle: String,
        val payload: String,
        override val score: Int = 1120
    ) : HilmCommandEntry() {
        override val kind: String = HilmCommandContract.KIND_DYNAMIC
    }

    data class QuickAction(
        val actionId: HilmCommandActionId,
        val title: String,
        val subtitle: String,
        val badge: String,
        override val score: Int
    ) : HilmCommandEntry() {
        override val id: String = actionId.id
        override val kind: String = HilmCommandContract.KIND_ACTION
    }

    data class AppMatch(
        val app: AppInfo,
        val matchedHint: String? = null,
        val isLearnedMatch: Boolean = false,
        override val score: Int
    ) : HilmCommandEntry() {
        override val id: String = app.packageName
        override val kind: String = HilmCommandContract.KIND_APP
    }
}

data class KeyboardTargetChip(
    val id: String,
    val kind: String,
    val chipLabel: String
)

data class HilmEvaluationResult(
    val query: String,
    val calcResult: HilmCommandEntry.CalcResult?,
    val dynamicCommands: List<HilmCommandEntry.DynamicCommand>,
    val quickActions: List<HilmCommandEntry.QuickAction>,
    val rankedApps: List<AppInfo>,
    val appMatches: List<HilmCommandEntry.AppMatch>,
    val lockedTarget: HilmCommandEntry?,
    val topKeyboardTargets: List<KeyboardTargetChip>
)

interface CommandPackStreamProvider {
    fun openPackStream(language: HilmLanguageId): InputStream?
}

object HilmCommandEngine {

    private data class ActionSpec(
        val actionId: HilmCommandActionId,
        val title: String,
        val subtitle: String,
        val badge: String,
        val keywords: List<String>
    )

    private data class AppHintRule(
        val triggers: List<String>,
        val pkgTokens: List<String>
    )

    private data class PackLabels(
        val learnedHint: String,
        val shortcutHint: String,
        val approxHint: String,
        val idleSettingsChip: String,
        val mathOfKeyword: String,
        val decimalSeparator: Char
    )

    private data class DynamicConfig(
        val timerKeywords: List<String>,
        val alarmKeywords: List<String>,
        val dialKeywords: List<String>,
        val webKeywords: List<String>,
        val timerBadge: String,
        val timerTitleTemplate: String,
        val timerSubtitle: String,
        val alarmBadge: String,
        val alarmTitleTemplate: String,
        val alarmSubtitle: String,
        val dialBadge: String,
        val dialTitleTemplate: String,
        val dialSubtitle: String,
        val webBadge: String,
        val webTitleTemplate: String,
        val webSubtitle: String
    )

    private data class CommandPack(
        val language: HilmLanguageId,
        val actions: List<ActionSpec>,
        val actionsById: Map<HilmCommandActionId, ActionSpec>,
        val builtInAppHints: List<AppHintRule>,
        val labels: PackLabels,
        val dynamic: DynamicConfig
    )

    private val cachedPacks = ConcurrentHashMap<HilmLanguageId, CommandPack>()

    @Volatile
    private var customPackProvider: CommandPackStreamProvider? = null

    fun setPackProviderForTesting(provider: CommandPackStreamProvider?) {
        customPackProvider = provider
        cachedPacks.clear()
    }

    fun evaluate(
        rawQuery: String,
        apps: List<AppInfo>,
        recentPackages: List<String>,
        userAliases: Map<String, List<String>>,
        learnedMatches: Map<String, String>,
        timeScores: Map<String, Int>,
        timeBucket: String,
        language: HilmLanguageId = HilmLanguageId.PT_BR,
        ptFallbackEnabled: Boolean = false,
        context: Context? = null
    ): HilmEvaluationResult {
        val effectiveLanguage = normalizeEffective(language)
        val pack = getCommandPack(effectiveLanguage, context)
        val fallbackPack = if (ptFallbackEnabled && effectiveLanguage != HilmLanguageId.PT_BR) {
            getCommandPack(HilmLanguageId.PT_BR, context)
        } else {
            null
        }

        val trimmed = rawQuery.trim()
        val normalized = normalize(trimmed, effectiveLanguage.locale)

        if (normalized.isEmpty()) {
            val emptyChips = buildIdleKeyboardChips(
                apps = apps,
                recentPackages = recentPackages,
                timeScores = timeScores,
                timeBucket = timeBucket,
                idleSettingsChip = pack.labels.idleSettingsChip
            )
            return HilmEvaluationResult(
                query = rawQuery,
                calcResult = null,
                dynamicCommands = emptyList(),
                quickActions = emptyList(),
                rankedApps = apps,
                appMatches = emptyList(),
                lockedTarget = null,
                topKeyboardTargets = emptyChips
            )
        }

        val calc = tryEvaluateMath(trimmed, effectiveLanguage, context)
        val dynamics = tryParseDynamicCommands(trimmed, normalized, pack, effectiveLanguage)
        val actions = matchQuickActions(normalized, pack, fallbackPack)
        val appMatches = rankApps(
            normalizedQuery = normalized,
            apps = apps,
            recentPackages = recentPackages,
            userAliases = userAliases,
            learnedMatches = learnedMatches,
            timeScores = timeScores,
            timeBucket = timeBucket,
            pack = pack,
            fallbackPack = fallbackPack,
            locale = effectiveLanguage.locale
        )

        val candidates = ArrayList<HilmCommandEntry>(actions.size + appMatches.size + dynamics.size + 1)
        if (calc != null) candidates.add(calc)
        candidates.addAll(dynamics)
        candidates.addAll(actions)
        candidates.addAll(appMatches)
        candidates.sortByDescending { it.score }

        val locked = candidates.firstOrNull()
        val chips = candidates.take(3).map { entry ->
            when (entry) {
                is HilmCommandEntry.CalcResult -> KeyboardTargetChip(
                    id = entry.id,
                    kind = entry.kind,
                    chipLabel = "= ${entry.formattedResult}"
                )
                is HilmCommandEntry.DynamicCommand -> KeyboardTargetChip(
                    id = entry.payload,
                    kind = entry.kind,
                    chipLabel = "⚡ ${entry.title}"
                )
                is HilmCommandEntry.QuickAction -> KeyboardTargetChip(
                    id = entry.id,
                    kind = entry.kind,
                    chipLabel = "⚡ ${entry.title}"
                )
                is HilmCommandEntry.AppMatch -> KeyboardTargetChip(
                    id = entry.id,
                    kind = entry.kind,
                    chipLabel = entry.app.label
                )
            }
        }

        return HilmEvaluationResult(
            query = rawQuery,
            calcResult = calc,
            dynamicCommands = dynamics,
            quickActions = actions,
            rankedApps = appMatches.map { it.app },
            appMatches = appMatches,
            lockedTarget = locked,
            topKeyboardTargets = chips
        )
    }

    private fun normalizeEffective(language: HilmLanguageId): HilmLanguageId {
        return if (language == HilmLanguageId.SYSTEM) {
            HilmLocaleManager.resolveEffectiveLanguage(HilmLanguageId.SYSTEM)
        } else {
            language
        }
    }

    private fun getCommandPack(language: HilmLanguageId, context: Context?): CommandPack {
        val eff = normalizeEffective(language)
        cachedPacks[eff]?.let { return it }

        val stream = customPackProvider?.openPackStream(eff)
            ?: context?.let { openAssetOrNull(it, "commands/${eff.assetPackDir}.json") }

        val loaded = if (stream != null) {
            try {
                val raw = stream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                parseCommandPack(eff, JSONObject(raw))
            } catch (_: Exception) {
                null
            }
        } else {
            null
        } ?: defaultCommandPack(eff)

        cachedPacks[eff] = loaded
        return loaded
    }

    private fun openAssetOrNull(context: Context, path: String): InputStream? {
        return try {
            context.applicationContext.assets.open(path)
        } catch (_: Exception) {
            null
        }
    }

    private fun parseCommandPack(language: HilmLanguageId, root: JSONObject): CommandPack? {
        val actionsArr = root.optJSONArray("actions") ?: return null
        val actions = ArrayList<ActionSpec>(actionsArr.length())
        for (i in 0 until actionsArr.length()) {
            val obj = actionsArr.optJSONObject(i) ?: continue
            val actionId = HilmCommandActionId.fromId(obj.optString("id")) ?: continue
            val title = obj.optString("title").trim()
            val subtitle = obj.optString("subtitle").trim()
            val badge = obj.optString("badge").trim()
            val keywords = jsonArrayToStringList(obj.optJSONArray("keywords"))
                .map { normalize(it, language.locale) }
                .filter { it.isNotEmpty() }
            if (title.isNotEmpty() && keywords.isNotEmpty()) {
                actions.add(
                    ActionSpec(
                        actionId = actionId,
                        title = title,
                        subtitle = subtitle,
                        badge = badge,
                        keywords = keywords
                    )
                )
            }
        }
        if (actions.isEmpty()) return null

        val hintsArr = root.optJSONArray("builtInAppHints")
        val appHints = ArrayList<AppHintRule>()
        if (hintsArr != null) {
            for (i in 0 until hintsArr.length()) {
                val obj = hintsArr.optJSONObject(i) ?: continue
                val triggers = jsonArrayToStringList(obj.optJSONArray("triggers"))
                    .map { normalize(it, language.locale) }
                    .filter { it.isNotEmpty() }
                val tokens = jsonArrayToStringList(obj.optJSONArray("tokens"))
                    .map { it.trim().lowercase(language.locale) }
                    .filter { it.isNotEmpty() }
                if (triggers.isNotEmpty() && tokens.isNotEmpty()) {
                    appHints.add(AppHintRule(triggers, tokens))
                }
            }
        }

        val labelsObj = root.optJSONObject("labels")
        val labels = PackLabels(
            learnedHint = labelsObj?.optString("learnedHint").orEmpty().ifBlank { "Aprendido" },
            shortcutHint = labelsObj?.optString("shortcutHint").orEmpty().ifBlank { "Atalho" },
            approxHint = labelsObj?.optString("approxHint").orEmpty().ifBlank { "Aprox." },
            idleSettingsChip = labelsObj?.optString("idleSettingsChip").orEmpty().ifBlank { "⚡ Config" },
            mathOfKeyword = labelsObj?.optString("mathOfKeyword").orEmpty().ifBlank { "de" },
            decimalSeparator = labelsObj?.optString("decimalSeparator")?.firstOrNull() ?: ','
        )

        val dynObj = root.optJSONObject("dynamic")
        val dynamic = DynamicConfig(
            timerKeywords = jsonArrayToStringList(dynObj?.optJSONArray("timerKeywords")).ifEmpty { listOf("timer") },
            alarmKeywords = jsonArrayToStringList(dynObj?.optJSONArray("alarmKeywords")).ifEmpty { listOf("alarm") },
            dialKeywords = jsonArrayToStringList(dynObj?.optJSONArray("dialKeywords")).ifEmpty { listOf("dial") },
            webKeywords = jsonArrayToStringList(dynObj?.optJSONArray("webKeywords")).ifEmpty { listOf("web", "google") },
            timerBadge = dynObj?.optString("timerBadge").orEmpty().ifBlank { "TIMER" },
            timerTitleTemplate = dynObj?.optString("timerTitleTemplate").orEmpty().ifBlank { "Timer · %s" },
            timerSubtitle = dynObj?.optString("timerSubtitle").orEmpty().ifBlank { "" },
            alarmBadge = dynObj?.optString("alarmBadge").orEmpty().ifBlank { "ALARM" },
            alarmTitleTemplate = dynObj?.optString("alarmTitleTemplate").orEmpty().ifBlank { "Alarm · %s" },
            alarmSubtitle = dynObj?.optString("alarmSubtitle").orEmpty().ifBlank { "" },
            dialBadge = dynObj?.optString("dialBadge").orEmpty().ifBlank { "DIALER" },
            dialTitleTemplate = dynObj?.optString("dialTitleTemplate").orEmpty().ifBlank { "%s" },
            dialSubtitle = dynObj?.optString("dialSubtitle").orEmpty().ifBlank { "" },
            webBadge = dynObj?.optString("webBadge").orEmpty().ifBlank { "WEB" },
            webTitleTemplate = dynObj?.optString("webTitleTemplate").orEmpty().ifBlank { "\"%s\"" },
            webSubtitle = dynObj?.optString("webSubtitle").orEmpty().ifBlank { "" }
        )

        return CommandPack(
            language = language,
            actions = actions,
            actionsById = actions.associateBy { it.actionId },
            builtInAppHints = appHints,
            labels = labels,
            dynamic = dynamic
        )
    }

    private fun jsonArrayToStringList(arr: JSONArray?): List<String> {
        if (arr == null) return emptyList()
        val out = ArrayList<String>(arr.length())
        for (i in 0 until arr.length()) {
            val item = arr.optString(i).trim()
            if (item.isNotEmpty()) out.add(item)
        }
        return out
    }

    private fun tryParseDynamicCommands(
        trimmedQuery: String,
        normalizedQuery: String,
        pack: CommandPack,
        language: HilmLanguageId
    ): List<HilmCommandEntry.DynamicCommand> {
        val list = ArrayList<HilmCommandEntry.DynamicCommand>(2)
        val dyn = pack.dynamic

        // 1. Timer: "<timerKw> 5m", "<timerKw> 30s", "<timerKw> 10", "<timerKw> 2h"
        val timerAlternation = dyn.timerKeywords.joinToString("|") { Regex.escape(it) }
        val timerMatch = Regex("""^(?:$timerAlternation)\s+(\d+)\s*(s|seg|sec|secs|segundos?|seconds?|m|min|mins|minutos?|minutes?|h|hr|hrs|horas?|hours?)?$""")
            .matchEntire(normalizedQuery)
        if (timerMatch != null) {
            val amount = timerMatch.groupValues[1].toIntOrNull()?.coerceIn(1, 86400)
            val unitRaw = timerMatch.groupValues[2]
            if (amount != null) {
                val seconds = when {
                    unitRaw.startsWith("h") -> amount * 3600
                    unitRaw.startsWith("s") -> amount
                    else -> amount * 60
                }
                val unitLabel = when {
                    unitRaw.startsWith("h") -> "${amount}h"
                    unitRaw.startsWith("s") -> "${amount}s"
                    else -> "${amount} min"
                }
                list.add(
                    HilmCommandEntry.DynamicCommand(
                        id = "timer:$seconds",
                        badge = dyn.timerBadge,
                        title = String.format(language.locale, dyn.timerTitleTemplate, unitLabel),
                        subtitle = dyn.timerSubtitle,
                        payload = "timer:$seconds",
                        score = 1140
                    )
                )
            }
        }

        // 2. Alarm: "<alarmKw> 07:30", "<alarmKw> 7 15", "<alarmKw> 8h30"
        val alarmAlternation = dyn.alarmKeywords.joinToString("|") { Regex.escape(it) }
        val alarmMatch = Regex("""^(?:$alarmAlternation)\s+(\d{1,2})(?:[:h\s](\d{2}))?$""")
            .matchEntire(normalizedQuery)
        if (alarmMatch != null) {
            val hour = alarmMatch.groupValues[1].toIntOrNull()
            val minute = alarmMatch.groupValues[2].toIntOrNull() ?: 0
            if (hour != null && hour in 0..23 && minute in 0..59) {
                val hh = hour.toString().padStart(2, '0')
                val mm = minute.toString().padStart(2, '0')
                val timeArg = "$hh:$mm"
                list.add(
                    HilmCommandEntry.DynamicCommand(
                        id = "alarm:$hh:$mm",
                        badge = dyn.alarmBadge,
                        title = String.format(language.locale, dyn.alarmTitleTemplate, timeArg),
                        subtitle = dyn.alarmSubtitle,
                        payload = "alarm:$hh:$mm",
                        score = 1140
                    )
                )
            }
        }

        // 3. Phone dialer: "<dialKw> 11999998888", "<dialKw> *123#"
        val dialAlternation = dyn.dialKeywords.joinToString("|") { Regex.escape(it) }
        val dialMatch = Regex("""^(?:$dialAlternation)\s+([+\d*#\s()-]{3,20})$""", RegexOption.IGNORE_CASE)
            .matchEntire(trimmedQuery)
        if (dialMatch != null) {
            val number = dialMatch.groupValues[1].trim()
            if (number.any { it.isDigit() }) {
                list.add(
                    HilmCommandEntry.DynamicCommand(
                        id = "dial:$number",
                        badge = dyn.dialBadge,
                        title = String.format(language.locale, dyn.dialTitleTemplate, number),
                        subtitle = dyn.dialSubtitle,
                        payload = "dial:$number",
                        score = 1130
                    )
                )
            }
        }

        // 4. Explicit web search: "<webKw> ...", "? ..."
        val webAlternation = dyn.webKeywords.joinToString("|") { Regex.escape(it) }
        val webPrefix = Regex("""^(?:(?:$webAlternation)\s+|\?\s*)(.+)$""", RegexOption.IGNORE_CASE)
            .matchEntire(trimmedQuery)
        if (webPrefix != null) {
            val term = webPrefix.groupValues[1].trim()
            if (term.isNotEmpty()) {
                list.add(
                    HilmCommandEntry.DynamicCommand(
                        id = "web:$term",
                        badge = dyn.webBadge,
                        title = String.format(language.locale, dyn.webTitleTemplate, term),
                        subtitle = dyn.webSubtitle,
                        payload = "web:$term",
                        score = 1125
                    )
                )
            }
        }

        return list
    }

    private fun buildIdleKeyboardChips(
        apps: List<AppInfo>,
        recentPackages: List<String>,
        timeScores: Map<String, Int>,
        timeBucket: String,
        idleSettingsChip: String
    ): List<KeyboardTargetChip> {
        val byPkg = apps.associateBy { it.packageName }
        val chosen = ArrayList<KeyboardTargetChip>(3)
        val seenPkg = HashSet<String>()

        val scoredPkgs = apps.map { app ->
            val timeFreq = timeScores["$timeBucket|${app.packageName}"] ?: 0
            val recentIdx = recentPackages.indexOf(app.packageName)
            val recentBonus = if (recentIdx >= 0) (20 - recentIdx * 2) else 0
            app to (timeFreq * 12 + recentBonus)
        }.filter { it.second > 0 }.sortedByDescending { it.second }

        for ((app, _) in scoredPkgs) {
            if (chosen.size >= 2) break
            if (seenPkg.add(app.packageName)) {
                chosen.add(KeyboardTargetChip(app.packageName, HilmCommandContract.KIND_APP, app.label))
            }
        }
        if (chosen.isEmpty()) {
            for (pkg in recentPackages) {
                val app = byPkg[pkg] ?: continue
                if (seenPkg.add(pkg)) {
                    chosen.add(KeyboardTargetChip(pkg, HilmCommandContract.KIND_APP, app.label))
                }
                if (chosen.size >= 2) break
            }
        }
        if (chosen.size < 3) {
            chosen.add(
                KeyboardTargetChip(
                    HilmCommandActionId.LAUNCHER_SETTINGS.id,
                    HilmCommandContract.KIND_ACTION,
                    idleSettingsChip
                )
            )
        }
        return chosen.take(3)
    }

    private fun matchQuickActions(
        normalizedQuery: String,
        pack: CommandPack,
        fallbackPack: CommandPack?
    ): List<HilmCommandEntry.QuickAction> {
        val results = ArrayList<HilmCommandEntry.QuickAction>()
        for (spec in pack.actions) {
            var bestScore = scoreKeywords(normalizedQuery, spec.keywords, penalty = 0)
            if (fallbackPack != null) {
                val ptKeywords = fallbackPack.actionsById[spec.actionId]?.keywords.orEmpty()
                if (ptKeywords.isNotEmpty()) {
                    bestScore = maxOf(bestScore, scoreKeywords(normalizedQuery, ptKeywords, penalty = 60))
                }
            }
            if (bestScore > 0) {
                results.add(
                    HilmCommandEntry.QuickAction(
                        actionId = spec.actionId,
                        title = spec.title,
                        subtitle = spec.subtitle,
                        badge = spec.badge,
                        score = bestScore
                    )
                )
            }
        }
        results.sortByDescending { it.score }
        return results.take(3)
    }

    private fun scoreKeywords(
        normalizedQuery: String,
        keywords: List<String>,
        penalty: Int
    ): Int {
        var bestScore = 0
        for (kw in keywords) {
            val raw = when {
                kw == normalizedQuery -> 960
                kw.startsWith(normalizedQuery) && normalizedQuery.length >= 2 ->
                    820 - (kw.length - normalizedQuery.length) * 6
                normalizedQuery.length >= 3 && kw.contains(normalizedQuery) -> 700
                normalizedQuery.length >= 4 && damerauLevenshtein(normalizedQuery, kw) <= 1 -> 640
                else -> 0
            }
            if (raw > 0) {
                bestScore = maxOf(bestScore, (raw - penalty).coerceAtLeast(1))
            }
        }
        return bestScore
    }

    private fun rankApps(
        normalizedQuery: String,
        apps: List<AppInfo>,
        recentPackages: List<String>,
        userAliases: Map<String, List<String>>,
        learnedMatches: Map<String, String>,
        timeScores: Map<String, Int>,
        timeBucket: String,
        pack: CommandPack,
        fallbackPack: CommandPack?,
        locale: Locale
    ): List<HilmCommandEntry.AppMatch> {
        val learnedPkg = learnedMatches[normalizedQuery]
        val matches = ArrayList<HilmCommandEntry.AppMatch>()

        for (app in apps) {
            val labelNorm = normalize(app.label, locale)
            val pkgNorm = app.packageName.lowercase(locale)
            val words = labelNorm.split(' ').filter { it.isNotEmpty() }
            val acronym = if (words.size >= 2) words.joinToString("") { it.first().toString() } else ""

            var baseScore = 0
            var matchedHint: String? = null
            var isLearned = false

            // 1. Personal learned typo memory
            if (learnedPkg == app.packageName) {
                baseScore = maxOf(baseScore, 950)
                matchedHint = pack.labels.learnedHint
                isLearned = true
            }

            // 2. Direct user custom aliases
            val customAliases = userAliases[app.packageName].orEmpty()
            for (alias in customAliases) {
                val aliasNorm = normalize(alias, locale)
                if (aliasNorm.isEmpty()) continue
                when {
                    aliasNorm == normalizedQuery -> {
                        baseScore = maxOf(baseScore, 980)
                        matchedHint = "#$alias"
                    }
                    aliasNorm.startsWith(normalizedQuery) -> {
                        baseScore = maxOf(baseScore, 860)
                        if (matchedHint == null) matchedHint = "#$alias"
                    }
                    aliasNorm.contains(normalizedQuery) -> {
                        baseScore = maxOf(baseScore, 740)
                        if (matchedHint == null) matchedHint = "#$alias"
                    }
                }
            }

            // 3. Built-in semantic hints (active language first, optional PT-BR fallback at lower priority)
            val hintScore = scoreBuiltInHints(normalizedQuery, pkgNorm, labelNorm, pack.builtInAppHints, penalty = 0)
            if (hintScore > baseScore) {
                baseScore = hintScore
                if (matchedHint == null) matchedHint = pack.labels.shortcutHint
            }
            if (fallbackPack != null) {
                val ptHintScore = scoreBuiltInHints(
                    normalizedQuery,
                    pkgNorm,
                    labelNorm,
                    fallbackPack.builtInAppHints,
                    penalty = 60
                )
                if (ptHintScore > baseScore) {
                    baseScore = ptHintScore
                    if (matchedHint == null) matchedHint = pack.labels.shortcutHint
                }
            }

            // 4. Label / word / acronym / package matching
            when {
                labelNorm == normalizedQuery -> baseScore = maxOf(baseScore, 1000)
                labelNorm.startsWith(normalizedQuery) -> baseScore = maxOf(baseScore, 900 - min(40, labelNorm.length))
                words.any { it.startsWith(normalizedQuery) } -> baseScore = maxOf(baseScore, 830)
                acronym.isNotEmpty() && acronym.startsWith(normalizedQuery) -> {
                    baseScore = maxOf(baseScore, 790)
                    if (matchedHint == null) matchedHint = acronym.uppercase(locale)
                }
                labelNorm.contains(normalizedQuery) -> baseScore = maxOf(baseScore, 730)
                normalizedQuery.length >= 3 && pkgNorm.contains(normalizedQuery) -> baseScore = maxOf(baseScore, 620)
                normalizedQuery.length >= 3 -> {
                    val maxDist = if (normalizedQuery.length >= 6) 2 else 1
                    val labelDist = damerauLevenshtein(normalizedQuery, labelNorm.take(normalizedQuery.length + 2))
                    val wordDist = words.minOfOrNull { w ->
                        damerauLevenshtein(normalizedQuery, w.take(normalizedQuery.length + 2))
                    } ?: Int.MAX_VALUE
                    val bestDist = min(labelDist, wordDist)
                    if (bestDist <= maxDist) {
                        baseScore = maxOf(baseScore, if (bestDist == 1) 660 else 560)
                        if (matchedHint == null) matchedHint = pack.labels.approxHint
                    }
                }
            }

            if (baseScore > 0) {
                val recentIdx = recentPackages.indexOf(app.packageName)
                val recentBonus = if (recentIdx >= 0) (28 - recentIdx * 3).coerceAtLeast(4) else 0
                val timeFreq = timeScores["$timeBucket|${app.packageName}"] ?: 0
                val timeBonus = min(40, timeFreq * 8)
                matches.add(
                    HilmCommandEntry.AppMatch(
                        app = app,
                        matchedHint = matchedHint,
                        isLearnedMatch = isLearned,
                        score = baseScore + recentBonus + timeBonus
                    )
                )
            }
        }

        matches.sortWith(compareByDescending<HilmCommandEntry.AppMatch> { it.score }.thenBy { it.app.label })
        return matches
    }

    private fun scoreBuiltInHints(
        normalizedQuery: String,
        pkgNorm: String,
        labelNorm: String,
        hints: List<AppHintRule>,
        penalty: Int
    ): Int {
        var best = 0
        for (rule in hints) {
            val queryMatchesTrigger = rule.triggers.any {
                it == normalizedQuery || (normalizedQuery.length >= 2 && it.startsWith(normalizedQuery))
            }
            if (queryMatchesTrigger && rule.pkgTokens.any { token ->
                    pkgNorm.contains(token) || labelNorm.contains(token)
                }
            ) {
                val raw = if (rule.triggers.any { it == normalizedQuery }) 840 else 720
                best = maxOf(best, (raw - penalty).coerceAtLeast(1))
            }
        }
        return best
    }

    fun normalize(input: String, locale: Locale = Locale("pt", "BR")): String {
        val decomposed = Normalizer.normalize(input.trim().lowercase(locale), Normalizer.Form.NFD)
        val sb = StringBuilder(decomposed.length)
        for (ch in decomposed) {
            if (Character.getType(ch) != Character.NON_SPACING_MARK.toInt()) {
                sb.append(ch)
            }
        }
        return sb.toString().replace(Regex("\\s+"), " ").trim()
    }

    fun tryEvaluateMath(
        rawInput: String,
        language: HilmLanguageId = HilmLanguageId.PT_BR,
        context: Context? = null
    ): HilmCommandEntry.CalcResult? {
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty()) return null
        val eff = normalizeEffective(language)
        val pack = getCommandPack(eff, context)
        val ofKeyword = Regex.escape(pack.labels.mathOfKeyword)

        // Pattern: "15% de 240", "15% of 240", or "12,5 % de 1000"
        val pctOfMatch = Regex("""^([+-]?\d+(?:[.,]\d+)?)\s*%\s*$ofKeyword\s*([+-]?\d+(?:[.,]\d+)?)$""", RegexOption.IGNORE_CASE)
            .matchEntire(trimmed)
        if (pctOfMatch != null) {
            val pct = pctOfMatch.groupValues[1].replace(',', '.').toDoubleOrNull() ?: return null
            val base = pctOfMatch.groupValues[2].replace(',', '.').toDoubleOrNull() ?: return null
            val value = (pct / 100.0) * base
            if (!value.isFinite()) return null
            val formatted = formatNumber(value, eff.locale, pack.labels.decimalSeparator)
            return HilmCommandEntry.CalcResult(
                expression = trimmed,
                formattedResult = formatted,
                copyValue = formatted,
                score = 1200
            )
        }

        val normalizedExpr = trimmed
            .replace('×', '*')
            .replace('x', '*')
            .replace('X', '*')
            .replace('÷', '/')
            .replace(',', '.')

        // Must contain at least one arithmetic operator or percentage so plain numbers don't hijack app search
        val hasOperator = normalizedExpr.any { it == '+' || it == '-' || it == '*' || it == '/' || it == '%' }
        if (!hasOperator) return null
        if (!normalizedExpr.all { it.isDigit() || it in "+-*/().% " }) return null

        val parser = MathParser(normalizedExpr)
        val result = parser.parse() ?: return null
        if (!result.isFinite()) return null

        val formatted = formatNumber(result, eff.locale, pack.labels.decimalSeparator)
        return HilmCommandEntry.CalcResult(
            expression = trimmed,
            formattedResult = formatted,
            copyValue = formatted,
            score = 1200
        )
    }

    private fun formatNumber(value: Double, locale: Locale, decimalSep: Char): String {
        val clean = if (abs(value - value.toLong()) < 1e-9) {
            return value.toLong().toString()
        } else {
            value
        }
        val symbols = DecimalFormatSymbols(locale).apply {
            decimalSeparator = decimalSep
        }
        return DecimalFormat("#.######", symbols).format(clean)
    }

    private fun defaultCommandPack(language: HilmLanguageId): CommandPack {
        return when (normalizeEffective(language)) {
            HilmLanguageId.EN_US -> CommandPack(
                language = HilmLanguageId.EN_US,
                actions = listOf(
                    ActionSpec(HilmCommandActionId.WIFI, "Wi-Fi Settings", "Open wireless networks and internet", "SYSTEM", listOf("wifi", "wi-fi", "internet", "network")),
                    ActionSpec(HilmCommandActionId.BLUETOOTH, "Bluetooth", "Pair headphones, speakers, and devices", "SYSTEM", listOf("bluetooth", "bt", "headphones")),
                    ActionSpec(HilmCommandActionId.DISPLAY, "Display & Brightness", "Adjust screen brightness and timeout", "SYSTEM", listOf("brightness", "screen", "display")),
                    ActionSpec(HilmCommandActionId.SOUND, "Sound & Vibration", "Media, ringtone, and alert volumes", "SYSTEM", listOf("sound", "volume", "mute", "vibration")),
                    ActionSpec(HilmCommandActionId.BATTERY, "Battery & Power", "Battery usage and power saving", "SYSTEM", listOf("battery", "power", "saver")),
                    ActionSpec(HilmCommandActionId.LAUNCHER_SETTINGS, "IRIUNAYA Settings", "Full IRIUNAYA control panel", "IRIUNAYA", listOf("settings", "config", "language", "iriunaya", "hilm")),
                    ActionSpec(HilmCommandActionId.LAUNCHER_THEMES, "Themes & Visuals", "HUD Default, Luna, Maya, or Iris", "IRIUNAYA", listOf("theme", "themes", "luna", "maya", "iris")),
                    ActionSpec(HilmCommandActionId.LAUNCHER_KEYBOARD, "IRIUNAYA Keyboard", "Styles, 3D key shapes, and tactile feedback", "IRIUNAYA", listOf("keyboard", "ime")),
                    ActionSpec(HilmCommandActionId.ICON_PACKS, "Icon Packs", "Manage or import .ZIP icon packs", "IRIUNAYA", listOf("icons", "icon", "pack", "zip")),
                    ActionSpec(HilmCommandActionId.EDIT_MODE, "Reorganize Home Screen", "Enable edit mode for the 19 shortcuts", "ACTION", listOf("edit", "organize", "shortcuts")),
                    ActionSpec(HilmCommandActionId.TORCH, "Toggle Flashlight", "Turn the rear camera flash on or off", "HARDWARE", listOf("flashlight", "torch", "flash")),
                    ActionSpec(HilmCommandActionId.LOCK_SCREEN, "Lock Screen", "Safely turn off the screen with IRIUNAYA", "SYSTEM", listOf("lock", "sleep")),
                    ActionSpec(HilmCommandActionId.NOTIFICATIONS_SHADE, "Notification Shade", "Expand the Android notification center", "SYSTEM", listOf("notifications", "notification")),
                    ActionSpec(HilmCommandActionId.HIDDEN_APPS, "Hidden Apps", "View or restore apps hidden from the drawer", "PRIVACY", listOf("hidden", "hide", "private"))
                ),
                actionsById = emptyMap(),
                builtInAppHints = listOf(
                    AppHintRule(listOf("message", "chat"), listOf("whatsapp", "messages")),
                    AppHintRule(listOf("bank", "money"), listOf("bank", "wallet", "nubank")),
                    AppHintRule(listOf("camera", "photo"), listOf("camera", "cam"))
                ),
                labels = PackLabels("Learned", "Shortcut", "Approx.", "⚡ Settings", "of", '.'),
                dynamic = DynamicConfig(
                    timerKeywords = listOf("timer", "countdown", "stopwatch"),
                    alarmKeywords = listOf("alarm", "wakeup", "wake"),
                    dialKeywords = listOf("call", "dial", "phone", "ring"),
                    webKeywords = listOf("web", "google", "search", "find"),
                    timerBadge = "TIMER",
                    timerTitleTemplate = "Start timer · %s",
                    timerSubtitle = "Create a countdown in the system Clock app",
                    alarmBadge = "ALARM",
                    alarmTitleTemplate = "Set alarm · %s",
                    alarmSubtitle = "Schedule an alarm in the system Clock app",
                    dialBadge = "DIALER",
                    dialTitleTemplate = "Dial %s",
                    dialSubtitle = "Open the dialer ready to call",
                    webBadge = "WEB",
                    webTitleTemplate = "Search \"%s\"",
                    webSubtitle = "Search the web using your browser"
                )
            ).let { it.copy(actionsById = it.actions.associateBy { a -> a.actionId }) }

            HilmLanguageId.ES -> CommandPack(
                language = HilmLanguageId.ES,
                actions = listOf(
                    ActionSpec(HilmCommandActionId.WIFI, "Configurar Wi-Fi", "Abrir redes inalámbricas e internet", "SISTEMA", listOf("wifi", "wi-fi", "internet", "red")),
                    ActionSpec(HilmCommandActionId.BLUETOOTH, "Bluetooth", "Vincular auriculares, altavoces y dispositivos", "SISTEMA", listOf("bluetooth", "bt", "auriculares")),
                    ActionSpec(HilmCommandActionId.DISPLAY, "Pantalla y Brillo", "Ajustar brillo y tiempo de pantalla", "SISTEMA", listOf("brillo", "pantalla", "luz")),
                    ActionSpec(HilmCommandActionId.SOUND, "Sonido y Vibración", "Volúmenes de multimedia, tono y alertas", "SISTEMA", listOf("sonido", "volumen", "silencio", "vibracion")),
                    ActionSpec(HilmCommandActionId.BATTERY, "Energía y Batería", "Consumo y ahorro de batería", "SISTEMA", listOf("bateria", "energia", "ahorro")),
                    ActionSpec(HilmCommandActionId.LAUNCHER_SETTINGS, "Ajustes de IRIUNAYA", "Panel completo de IRIUNAYA", "IRIUNAYA", listOf("ajustes", "configuracion", "idioma", "iriunaya", "hilm")),
                    ActionSpec(HilmCommandActionId.LAUNCHER_THEMES, "Temas y Estilo", "HUD Predeterminado, Luna, Maya o Iris", "IRIUNAYA", listOf("tema", "temas", "luna", "maya", "iris")),
                    ActionSpec(HilmCommandActionId.LAUNCHER_KEYBOARD, "Teclado IRIUNAYA", "Estilos, formas 3D y respuesta háptica", "IRIUNAYA", listOf("teclado", "ime")),
                    ActionSpec(HilmCommandActionId.ICON_PACKS, "Paquetes de Iconos", "Gestionar o importar paquetes .ZIP", "IRIUNAYA", listOf("iconos", "icono", "paquete", "zip")),
                    ActionSpec(HilmCommandActionId.EDIT_MODE, "Reorganizar Pantalla de Inicio", "Activar modo de edición de los 19 accesos", "ACCIÓN", listOf("editar", "organizar", "accesos")),
                    ActionSpec(HilmCommandActionId.TORCH, "Alternar Linterna", "Encender o apagar el flash trasero", "HARDWARE", listOf("linterna", "flash", "luz")),
                    ActionSpec(HilmCommandActionId.LOCK_SCREEN, "Bloquear Pantalla", "Apagar la pantalla con seguridad desde IRIUNAYA", "SISTEMA", listOf("bloquear", "apagar pantalla")),
                    ActionSpec(HilmCommandActionId.NOTIFICATIONS_SHADE, "Panel de Notificaciones", "Expandir el centro de notificaciones de Android", "SISTEMA", listOf("notificaciones", "notificacion")),
                    ActionSpec(HilmCommandActionId.HIDDEN_APPS, "Aplicaciones Ocultas", "Ver o restaurar apps ocultas del cajón", "PRIVACIDAD", listOf("ocultas", "ocultos", "escondidas"))
                ),
                actionsById = emptyMap(),
                builtInAppHints = listOf(
                    AppHintRule(listOf("mensaje", "chat"), listOf("whatsapp", "messages")),
                    AppHintRule(listOf("banco", "dinero"), listOf("bank", "banco", "mercadopago")),
                    AppHintRule(listOf("camara", "foto"), listOf("camera", "cam"))
                ),
                labels = PackLabels("Aprendido", "Acceso", "Aprox.", "⚡ Ajustes", "de", ','),
                dynamic = DynamicConfig(
                    timerKeywords = listOf("timer", "temporizador", "cronometro"),
                    alarmKeywords = listOf("alarma", "despertador", "despertar"),
                    dialKeywords = listOf("llamar", "marcar", "tel", "telefono"),
                    webKeywords = listOf("web", "google", "buscar", "investigar"),
                    timerBadge = "TIMER",
                    timerTitleTemplate = "Iniciar temporizador · %s",
                    timerSubtitle = "Crear cuenta regresiva en el Reloj del sistema",
                    alarmBadge = "ALARMA",
                    alarmTitleTemplate = "Configurar alarma · %s",
                    alarmSubtitle = "Programar alarma en el Reloj del sistema",
                    dialBadge = "MARCADOR",
                    dialTitleTemplate = "Marcar %s",
                    dialSubtitle = "Abrir el marcador listo para llamar",
                    webBadge = "WEB",
                    webTitleTemplate = "Buscar \"%s\"",
                    webSubtitle = "Buscar en internet con tu navegador"
                )
            ).let { it.copy(actionsById = it.actions.associateBy { a -> a.actionId }) }

            else -> CommandPack(
                language = HilmLanguageId.PT_BR,
                actions = listOf(
                    ActionSpec(HilmCommandActionId.WIFI, "Configurar Wi-Fi", "Abrir redes sem fio e internet", "SISTEMA", listOf("wifi", "wi-fi", "internet", "rede", "wlan")),
                    ActionSpec(HilmCommandActionId.BLUETOOTH, "Bluetooth", "Parear fones, caixas e dispositivos", "SISTEMA", listOf("bluetooth", "bt", "fone", "parear")),
                    ActionSpec(HilmCommandActionId.DISPLAY, "Tela e Brilho", "Ajustar brilho e tempo de tela", "SISTEMA", listOf("brilho", "tela", "display", "luz")),
                    ActionSpec(HilmCommandActionId.SOUND, "Som e Vibração", "Volumes de mídia, toque e alertas", "SISTEMA", listOf("som", "volume", "mudo", "vibracao", "toque")),
                    ActionSpec(HilmCommandActionId.BATTERY, "Energia e Bateria", "Consumo e economia de bateria", "SISTEMA", listOf("bateria", "energia", "carga", "economia")),
                    ActionSpec(HilmCommandActionId.LAUNCHER_SETTINGS, "Configurações IRIUNAYA", "Painel completo do IRIUNAYA", "IRIUNAYA", listOf("config", "configuracoes", "ajustes", "idioma", "iriunaya", "hilm")),
                    ActionSpec(HilmCommandActionId.LAUNCHER_THEMES, "Temas e Visual", "Padrão HUD, Luna, Maya ou Íris", "IRIUNAYA", listOf("tema", "temas", "luna", "maya", "iris", "visual")),
                    ActionSpec(HilmCommandActionId.LAUNCHER_KEYBOARD, "Teclado IRIUNAYA", "Estilos, formas 3D e resposta tátil", "IRIUNAYA", listOf("teclado", "ime", "digitar")),
                    ActionSpec(HilmCommandActionId.ICON_PACKS, "Pacotes de Ícones", "Gerenciar ou importar pacotes .ZIP", "IRIUNAYA", listOf("icones", "icone", "pacote", "pack", "zip")),
                    ActionSpec(HilmCommandActionId.EDIT_MODE, "Reorganizar Tela Inicial", "Ativar modo de edição dos 19 atalhos", "AÇÃO", listOf("editar", "organizar", "atalhos")),
                    ActionSpec(HilmCommandActionId.TORCH, "Alternar Lanterna", "Ligar ou desligar o flash traseiro", "HARDWARE", listOf("lanterna", "flash", "luz")),
                    ActionSpec(HilmCommandActionId.LOCK_SCREEN, "Bloquear Tela", "Desligar a tela com segurança pelo IRIUNAYA", "SISTEMA", listOf("bloquear", "trancar", "desligar tela")),
                    ActionSpec(HilmCommandActionId.NOTIFICATIONS_SHADE, "Painel de Notificações", "Expandir a central de notificações do Android", "SISTEMA", listOf("notificacoes", "notificacao", "avisos")),
                    ActionSpec(HilmCommandActionId.HIDDEN_APPS, "Aplicativos Ocultos", "Visualizar ou restaurar apps escondidos da gaveta", "PRIVACIDADE", listOf("ocultos", "escondidos", "privado"))
                ),
                actionsById = emptyMap(),
                builtInAppHints = listOf(
                    AppHintRule(listOf("zap", "zapp", "wpp", "whats", "mensagem"), listOf("whatsapp")),
                    AppHintRule(listOf("banco", "pix", "conta"), listOf("nubank", "inter", "itau", "bank")),
                    AppHintRule(listOf("cam", "foto"), listOf("camera", "cam"))
                ),
                labels = PackLabels("Aprendido", "Atalho", "Aprox.", "⚡ Config", "de", ','),
                dynamic = DynamicConfig(
                    timerKeywords = listOf("timer", "temporizador", "cronometro"),
                    alarmKeywords = listOf("alarme", "despertador", "acordar"),
                    dialKeywords = listOf("ligar", "discar", "chamar", "tel"),
                    webKeywords = listOf("web", "google", "buscar", "pesquisar"),
                    timerBadge = "TIMER",
                    timerTitleTemplate = "Iniciar timer · %s",
                    timerSubtitle = "Criar contagem regressiva no Relógio do sistema",
                    alarmBadge = "ALARME",
                    alarmTitleTemplate = "Definir alarme · %s",
                    alarmSubtitle = "Programar despertador no Relógio do sistema",
                    dialBadge = "DISCAGEM",
                    dialTitleTemplate = "Discar %s",
                    dialSubtitle = "Abrir discador pronto para ligar",
                    webBadge = "WEB",
                    webTitleTemplate = "Buscar \"%s\"",
                    webSubtitle = "Pesquisar na internet pelo navegador"
                )
            ).let { it.copy(actionsById = it.actions.associateBy { a -> a.actionId }) }
        }
    }

    private class MathParser(private val src: String) {
        private var pos = 0

        fun parse(): Double? {
            return try {
                val value = parseExpression()
                skipSpaces()
                if (pos == src.length) value else null
            } catch (_: Exception) {
                null
            }
        }

        private fun skipSpaces() {
            while (pos < src.length && src[pos] == ' ') pos++
        }

        private fun parseExpression(): Double {
            var left = parseTerm()
            while (true) {
                skipSpaces()
                if (pos >= src.length) break
                when (src[pos]) {
                    '+' -> {
                        pos++
                        left += parseTerm()
                    }
                    '-' -> {
                        pos++
                        left -= parseTerm()
                    }
                    else -> return left
                }
            }
            return left
        }

        private fun parseTerm(): Double {
            var left = parseFactor()
            while (true) {
                skipSpaces()
                if (pos >= src.length) break
                when (src[pos]) {
                    '*' -> {
                        pos++
                        left *= parseFactor()
                    }
                    '/' -> {
                        pos++
                        val divisor = parseFactor()
                        if (abs(divisor) < 1e-12) throw IllegalArgumentException("Division by zero")
                        left /= divisor
                    }
                    else -> return left
                }
            }
            return left
        }

        private fun parseFactor(): Double {
            skipSpaces()
            if (pos >= src.length) throw IllegalArgumentException("Unexpected end")

            var value = when {
                src[pos] == '+' -> {
                    pos++
                    parseFactor()
                }
                src[pos] == '-' -> {
                    pos++
                    -parseFactor()
                }
                src[pos] == '(' -> {
                    pos++
                    val inner = parseExpression()
                    skipSpaces()
                    if (pos >= src.length || src[pos] != ')') throw IllegalArgumentException("Missing )")
                    pos++
                    inner
                }
                else -> {
                    val start = pos
                    var dots = 0
                    while (pos < src.length && (src[pos].isDigit() || src[pos] == '.')) {
                        if (src[pos] == '.') dots++
                        pos++
                    }
                    if (pos == start || dots > 1) throw IllegalArgumentException("Invalid number")
                    src.substring(start, pos).toDouble()
                }
            }

            skipSpaces()
            if (pos < src.length && src[pos] == '%') {
                pos++
                value /= 100.0
            }
            return value
        }
    }

    private fun damerauLevenshtein(a: String, b: String): Int {
        if (a == b) return 0
        if (a.isEmpty()) return b.length
        if (b.isEmpty()) return a.length
        if (abs(a.length - b.length) > 3) return 4

        val dp = Array(a.length + 1) { IntArray(b.length + 1) }
        for (i in 0..a.length) dp[i][0] = i
        for (j in 0..b.length) dp[0][j] = j

        for (i in 1..a.length) {
            for (j in 1..b.length) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                var best = min(
                    min(dp[i - 1][j] + 1, dp[i][j - 1] + 1),
                    dp[i - 1][j - 1] + cost
                )
                if (i > 1 && j > 1 && a[i - 1] == b[j - 2] && a[i - 2] == b[j - 1]) {
                    best = min(best, dp[i - 2][j - 2] + 1)
                }
                dp[i][j] = best
            }
        }
        return dp[a.length][b.length]
    }
}
