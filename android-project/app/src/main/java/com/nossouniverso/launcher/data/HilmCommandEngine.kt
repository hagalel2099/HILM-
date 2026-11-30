package com.nossouniverso.launcher.data

import com.nossouniverso.launcher.model.AppInfo
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.text.Normalizer
import java.util.Locale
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

object HilmCommandEngine {

    private data class ActionSpec(
        val actionId: HilmCommandActionId,
        val title: String,
        val subtitle: String,
        val badge: String,
        val keywords: List<String>
    )

    private val ptLocale = Locale("pt", "BR")

    private val actionSpecs = listOf(
        ActionSpec(
            actionId = HilmCommandActionId.WIFI,
            title = "Configurar Wi-Fi",
            subtitle = "Abrir redes sem fio e internet",
            badge = "SISTEMA",
            keywords = listOf("wifi", "wi-fi", "internet", "rede", "wlan")
        ),
        ActionSpec(
            actionId = HilmCommandActionId.BLUETOOTH,
            title = "Bluetooth",
            subtitle = "Parear fones, caixas e dispositivos",
            badge = "SISTEMA",
            keywords = listOf("bluetooth", "bt", "fone", "parear", "audio sem fio")
        ),
        ActionSpec(
            actionId = HilmCommandActionId.DISPLAY,
            title = "Tela e Brilho",
            subtitle = "Ajustar brilho e tempo de tela",
            badge = "SISTEMA",
            keywords = listOf("brilho", "tela", "display", "luz", "escuro")
        ),
        ActionSpec(
            actionId = HilmCommandActionId.SOUND,
            title = "Som e Vibração",
            subtitle = "Volumes de mídia, toque e alertas",
            badge = "SISTEMA",
            keywords = listOf("som", "volume", "mudo", "vibracao", "toque")
        ),
        ActionSpec(
            actionId = HilmCommandActionId.BATTERY,
            title = "Energia e Bateria",
            subtitle = "Consumo e economia de bateria",
            badge = "SISTEMA",
            keywords = listOf("bateria", "energia", "carga", "economia")
        ),
        ActionSpec(
            actionId = HilmCommandActionId.LAUNCHER_SETTINGS,
            title = "Configurações HILM",
            subtitle = "Painel completo do Nosso Universo",
            badge = "HILM",
            keywords = listOf("config", "configuracoes", "ajustes", "settings", "hilm")
        ),
        ActionSpec(
            actionId = HilmCommandActionId.LAUNCHER_THEMES,
            title = "Temas e Visual",
            subtitle = "Padrão HUD, Luna ou Maya",
            badge = "HILM",
            keywords = listOf("tema", "temas", "luna", "maya", "visual", "estilo")
        ),
        ActionSpec(
            actionId = HilmCommandActionId.LAUNCHER_KEYBOARD,
            title = "Teclado HILM",
            subtitle = "Estilos, formas 3D e resposta tátil",
            badge = "HILM",
            keywords = listOf("teclado", "ime", "digitar", "teclas")
        ),
        ActionSpec(
            actionId = HilmCommandActionId.ICON_PACKS,
            title = "Pacotes de Ícones",
            subtitle = "Gerenciar ou importar pacotes .ZIP",
            badge = "HILM",
            keywords = listOf("icones", "icone", "pacote", "pack", "zip")
        ),
        ActionSpec(
            actionId = HilmCommandActionId.EDIT_MODE,
            title = "Reorganizar Tela Inicial",
            subtitle = "Ativar modo de edição dos 19 atalhos",
            badge = "AÇÃO",
            keywords = listOf("editar", "organizar", "atalhos", "mover", "reorganizar")
        ),
        ActionSpec(
            actionId = HilmCommandActionId.TORCH,
            title = "Alternar Lanterna",
            subtitle = "Ligar ou desligar o flash traseiro",
            badge = "HARDWARE",
            keywords = listOf("lanterna", "flash", "luz", "tocha", "torch")
        ),
        ActionSpec(
            actionId = HilmCommandActionId.LOCK_SCREEN,
            title = "Bloquear Tela",
            subtitle = "Desligar a tela com segurança pelo HILM",
            badge = "SISTEMA",
            keywords = listOf("bloquear", "trancar", "lock", "desligar tela", "suspender")
        ),
        ActionSpec(
            actionId = HilmCommandActionId.NOTIFICATIONS_SHADE,
            title = "Painel de Notificações",
            subtitle = "Expandir a central de notificações do Android",
            badge = "SISTEMA",
            keywords = listOf("notificacoes", "notificacao", "avisos", "barra")
        ),
        ActionSpec(
            actionId = HilmCommandActionId.HIDDEN_APPS,
            title = "Aplicativos Ocultos",
            subtitle = "Visualizar ou restaurar apps escondidos da gaveta",
            badge = "PRIVACIDADE",
            keywords = listOf("ocultos", "escondidos", "privado", "ocultar")
        )
    )

    private val builtInAppHints: List<Pair<List<String>, List<String>>> = listOf(
        listOf("zap", "zapp", "wpp", "whats", "mensagem") to listOf("whatsapp"),
        listOf("banco", "pix", "conta", "cartao", "grana") to listOf("nubank", "inter", "itau", "bradesco", "santander", "bb", "caixa", "c6", "picpay", "mercadopago", "bank"),
        listOf("cam", "foto", "selfie", "video") to listOf("camera", "cam"),
        listOf("galeria", "fotos", "imagens") to listOf("gallery", "photos", "fotos", "galeria"),
        listOf("nav", "web", "navegador", "site") to listOf("chrome", "firefox", "brave", "opera", "edge", "browser"),
        listOf("musica", "som", "tocar") to listOf("spotify", "music", "youtube.music", "deezer", "tidal"),
        listOf("mapa", "gps", "rota") to listOf("maps", "waze", "uber"),
        listOf("nota", "anotar", "texto") to listOf("keep", "notes", "notas", "notion", "obsidian"),
        listOf("relogio", "alarme", "despertador", "timer") to listOf("deskclock", "clock", "relogio"),
        listOf("tel", "ligar", "chamada", "discador") to listOf("dialer", "phone", "telefone"),
        listOf("email", "correio", "mail") to listOf("gmail", "outlook", "mail"),
        listOf("loja", "baixar", "play") to listOf("vending", "play", "store", "fdroid", "aurora"),
        listOf("calc", "conta") to listOf("calculator", "calculadora"),
        listOf("arq", "arquivos", "pasta") to listOf("files", "documentsui", "arquivos")
    )

    fun evaluate(
        rawQuery: String,
        apps: List<AppInfo>,
        recentPackages: List<String>,
        userAliases: Map<String, List<String>>,
        learnedMatches: Map<String, String>,
        timeScores: Map<String, Int>,
        timeBucket: String
    ): HilmEvaluationResult {
        val trimmed = rawQuery.trim()
        val normalized = normalize(trimmed)

        if (normalized.isEmpty()) {
            val emptyChips = buildIdleKeyboardChips(apps, recentPackages, timeScores, timeBucket)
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

        val calc = tryEvaluateMath(trimmed)
        val dynamics = tryParseDynamicCommands(trimmed, normalized)
        val actions = matchQuickActions(normalized)
        val appMatches = rankApps(
            normalizedQuery = normalized,
            apps = apps,
            recentPackages = recentPackages,
            userAliases = userAliases,
            learnedMatches = learnedMatches,
            timeScores = timeScores,
            timeBucket = timeBucket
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

    private fun tryParseDynamicCommands(
        trimmedQuery: String,
        normalizedQuery: String
    ): List<HilmCommandEntry.DynamicCommand> {
        val list = ArrayList<HilmCommandEntry.DynamicCommand>(2)

        // 1. Timer: "timer 5m", "timer 30s", "temporizador 10", "timer 2h"
        val timerMatch = Regex("""^(?:timer|temporizador|cronometro)\s+(\d+)\s*(s|seg|segundos?|m|min|minutos?|h|hr|horas?)?$""")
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
                        badge = "TIMER",
                        title = "Iniciar timer · $unitLabel",
                        subtitle = "Criar contagem regressiva no Relógio do sistema",
                        payload = "timer:$seconds",
                        score = 1140
                    )
                )
            }
        }

        // 2. Alarm: "alarme 07:30", "despertador 7 15", "alarme 8h30"
        val alarmMatch = Regex("""^(?:alarme|despertador|acordar)\s+(\d{1,2})(?:[:h\s](\d{2}))?$""")
            .matchEntire(normalizedQuery)
        if (alarmMatch != null) {
            val hour = alarmMatch.groupValues[1].toIntOrNull()
            val minute = alarmMatch.groupValues[2].toIntOrNull() ?: 0
            if (hour != null && hour in 0..23 && minute in 0..59) {
                val hh = hour.toString().padStart(2, '0')
                val mm = minute.toString().padStart(2, '0')
                list.add(
                    HilmCommandEntry.DynamicCommand(
                        id = "alarm:$hh:$mm",
                        badge = "ALARME",
                        title = "Definir alarme · $hh:$mm",
                        subtitle = "Programar despertador no Relógio do sistema",
                        payload = "alarm:$hh:$mm",
                        score = 1140
                    )
                )
            }
        }

        // 3. Phone dialer: "ligar 11999998888", "discar *123#"
        val dialMatch = Regex("""^(?:ligar|discar|chamar|tel)\s+([+\d*#\s()-]{3,20})$""", RegexOption.IGNORE_CASE)
            .matchEntire(trimmedQuery)
        if (dialMatch != null) {
            val number = dialMatch.groupValues[1].trim()
            if (number.any { it.isDigit() }) {
                list.add(
                    HilmCommandEntry.DynamicCommand(
                        id = "dial:$number",
                        badge = "DISCAGEM",
                        title = "Discar $number",
                        subtitle = "Abrir discador pronto para ligar",
                        payload = "dial:$number",
                        score = 1130
                    )
                )
            }
        }

        // 4. Explicit web search: "web ...", "google ...", "buscar ...", "? ..."
        val webPrefix = Regex("""^(?:web\s+|google\s+|buscar\s+|\?\s*)(.+)$""", RegexOption.IGNORE_CASE)
            .matchEntire(trimmedQuery)
        if (webPrefix != null) {
            val term = webPrefix.groupValues[1].trim()
            if (term.isNotEmpty()) {
                list.add(
                    HilmCommandEntry.DynamicCommand(
                        id = "web:$term",
                        badge = "WEB",
                        title = "Buscar \"$term\"",
                        subtitle = "Pesquisar na internet pelo navegador",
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
        timeBucket: String
    ): List<KeyboardTargetChip> {
        val byPkg = apps.associateBy { it.packageName }
        val chosen = ArrayList<KeyboardTargetChip>(3)
        val seenPkg = HashSet<String>()

        // Surface top time-of-day or recent apps as 1-tap keyboard chips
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
                    "⚡ Config"
                )
            )
        }
        return chosen.take(3)
    }

    private fun matchQuickActions(normalizedQuery: String): List<HilmCommandEntry.QuickAction> {
        val results = ArrayList<HilmCommandEntry.QuickAction>()
        for (spec in actionSpecs) {
            var bestScore = 0
            for (kw in spec.keywords) {
                if (kw == normalizedQuery) {
                    bestScore = maxOf(bestScore, 960)
                } else if (kw.startsWith(normalizedQuery) && normalizedQuery.length >= 2) {
                    bestScore = maxOf(bestScore, 820 - (kw.length - normalizedQuery.length) * 6)
                } else if (normalizedQuery.length >= 3 && kw.contains(normalizedQuery)) {
                    bestScore = maxOf(bestScore, 700)
                } else if (normalizedQuery.length >= 4 && damerauLevenshtein(normalizedQuery, kw) <= 1) {
                    bestScore = maxOf(bestScore, 640)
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

    private fun rankApps(
        normalizedQuery: String,
        apps: List<AppInfo>,
        recentPackages: List<String>,
        userAliases: Map<String, List<String>>,
        learnedMatches: Map<String, String>,
        timeScores: Map<String, Int>,
        timeBucket: String
    ): List<HilmCommandEntry.AppMatch> {
        val learnedPkg = learnedMatches[normalizedQuery]
        val matches = ArrayList<HilmCommandEntry.AppMatch>()

        for (app in apps) {
            val labelNorm = normalize(app.label)
            val pkgNorm = app.packageName.lowercase(ptLocale)
            val words = labelNorm.split(' ').filter { it.isNotEmpty() }
            val acronym = if (words.size >= 2) words.joinToString("") { it.first().toString() } else ""

            var baseScore = 0
            var matchedHint: String? = null
            var isLearned = false

            // 1. Personal learned typo memory
            if (learnedPkg == app.packageName) {
                baseScore = maxOf(baseScore, 950)
                matchedHint = "Aprendido"
                isLearned = true
            }

            // 2. Direct user custom aliases
            val customAliases = userAliases[app.packageName].orEmpty()
            for (alias in customAliases) {
                val aliasNorm = normalize(alias)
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

            // 3. Built-in Portuguese semantic hints
            for ((triggers, pkgTokens) in builtInAppHints) {
                val queryMatchesTrigger = triggers.any {
                    it == normalizedQuery || (normalizedQuery.length >= 2 && it.startsWith(normalizedQuery))
                }
                if (queryMatchesTrigger && pkgTokens.any { token ->
                        pkgNorm.contains(token) || labelNorm.contains(token)
                    }
                ) {
                    val triggerScore = if (triggers.any { it == normalizedQuery }) 840 else 720
                    if (triggerScore > baseScore) {
                        baseScore = triggerScore
                        if (matchedHint == null) matchedHint = "Atalho"
                    }
                }
            }

            // 4. Label / word / acronym / package matching
            when {
                labelNorm == normalizedQuery -> baseScore = maxOf(baseScore, 1000)
                labelNorm.startsWith(normalizedQuery) -> baseScore = maxOf(baseScore, 900 - min(40, labelNorm.length))
                words.any { it.startsWith(normalizedQuery) } -> baseScore = maxOf(baseScore, 830)
                acronym.isNotEmpty() && acronym.startsWith(normalizedQuery) -> {
                    baseScore = maxOf(baseScore, 790)
                    if (matchedHint == null) matchedHint = acronym.uppercase(ptLocale)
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
                        if (matchedHint == null) matchedHint = "Aprox."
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

    fun normalize(input: String): String {
        val decomposed = Normalizer.normalize(input.trim().lowercase(ptLocale), Normalizer.Form.NFD)
        val sb = StringBuilder(decomposed.length)
        for (ch in decomposed) {
            if (Character.getType(ch) != Character.NON_SPACING_MARK.toInt()) {
                sb.append(ch)
            }
        }
        return sb.toString().replace(Regex("\\s+"), " ").trim()
    }

    fun tryEvaluateMath(rawInput: String): HilmCommandEntry.CalcResult? {
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty()) return null

        // Pattern: "15% de 240" or "12,5 % de 1000"
        val pctOfMatch = Regex("""^([+-]?\d+(?:[.,]\d+)?)\s*%\s*de\s*([+-]?\d+(?:[.,]\d+)?)$""", RegexOption.IGNORE_CASE)
            .matchEntire(trimmed)
        if (pctOfMatch != null) {
            val pct = pctOfMatch.groupValues[1].replace(',', '.').toDoubleOrNull() ?: return null
            val base = pctOfMatch.groupValues[2].replace(',', '.').toDoubleOrNull() ?: return null
            val value = (pct / 100.0) * base
            if (!value.isFinite()) return null
            val formatted = formatNumber(value)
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

        val formatted = formatNumber(result)
        return HilmCommandEntry.CalcResult(
            expression = trimmed,
            formattedResult = formatted,
            copyValue = formatted,
            score = 1200
        )
    }

    private fun formatNumber(value: Double): String {
        val clean = if (abs(value - value.toLong()) < 1e-9) {
            return value.toLong().toString()
        } else {
            value
        }
        val symbols = DecimalFormatSymbols(ptLocale).apply {
            decimalSeparator = ','
        }
        return DecimalFormat("#.######", symbols).format(clean)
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
