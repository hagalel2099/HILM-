package com.nossouniverso.launcher.voice

import com.nossouniverso.launcher.model.AppInfo
import com.nossouniverso.launcher.model.CoreSizeMode
import com.nossouniverso.launcher.model.CoreSkinCatalogEntry
import java.text.Normalizer
import java.util.Locale
import kotlin.math.abs
import kotlin.math.min

/**
 * Normalizes and routes pt-BR voice commands for the IRIUNAYA Core in strict priority order:
 * 1. Core size mode (explicit mode keywords so they are never shadowed by skin switching).
 * 2. Core skin / entity switch matched dynamically against [CoreSkinCatalogEntry].
 * 3. Quick launcher shortcuts (torch, wallpapers, settings, telemetry).
 * 4. Dynamic installed app launching with phonetic nicknames and lightweight Levenshtein matching.
 */
class IriunayaVoiceCommandRouter {

    sealed class VoiceAction(val feedback: String) {
        class SwitchSkin(val entry: CoreSkinCatalogEntry, feedback: String) : VoiceAction(feedback)
        class SetCoreSizeMode(val mode: CoreSizeMode, feedback: String) : VoiceAction(feedback)
        class SetTorch(val enabled: Boolean, feedback: String) : VoiceAction(feedback)
        class OpenWallpapers(feedback: String) : VoiceAction(feedback)
        class OpenSettings(feedback: String) : VoiceAction(feedback)
        class OpenTelemetry(feedback: String) : VoiceAction(feedback)
        class CheckUpdate(feedback: String) : VoiceAction(feedback)
        class LaunchApp(val app: AppInfo, feedback: String) : VoiceAction(feedback)
        class NotFound(feedback: String) : VoiceAction(feedback)
        class Unknown(feedback: String) : VoiceAction(feedback)
    }

    fun route(
        rawText: String,
        catalogEntries: List<CoreSkinCatalogEntry>,
        installedApps: List<AppInfo>
    ): VoiceAction {
        val normalized = normalizeText(rawText)
        if (normalized.isEmpty()) {
            return VoiceAction.Unknown("Não entendi o comando.")
        }

        // 1. Explicit core size modes (checked before generic "modo [skin]" so they aren't shadowed).
        matchCoreSizeMode(normalized)?.let { return it }

        // 2. Skin / Entity switch matched dynamically from CoreSkinManager catalog entries.
        matchSkinSwitch(normalized, catalogEntries)?.let { return it }

        // 3. Quick launcher shortcuts (torch, wallpapers, settings, telemetry).
        matchQuickShortcut(normalized)?.let { return it }

        // 4. Dynamic installed app launcher.
        return matchInstalledApp(normalized, installedApps)
    }

    fun normalizeText(raw: String): String {
        val decomposed = Normalizer.normalize(raw, Normalizer.Form.NFD)
        val withoutAccents = COMBINING_MARKS_REGEX.replace(decomposed, "")
        val lower = withoutAccents.lowercase(Locale.ROOT)
        val cleaned = NON_ALNUM_REGEX.replace(lower, " ")
        return MULTI_SPACE_REGEX.replace(cleaned, " ").trim()
    }

    private fun matchCoreSizeMode(normalized: String): VoiceAction.SetCoreSizeMode? {
        return when {
            normalized in IMMERSIVE_COMMANDS || normalized.contains("modo imersivo") ->
                VoiceAction.SetCoreSizeMode(CoreSizeMode.IMMERSIVE, "Ativando modo imersivo...")
            normalized in COMPACT_COMMANDS || normalized.contains("modo compacto") ->
                VoiceAction.SetCoreSizeMode(CoreSizeMode.COMPACT, "Ativando modo compacto...")
            normalized in EXPANDED_COMMANDS ||
                normalized.contains("modo expandido") ||
                normalized.contains("expandir nucleo") ->
                VoiceAction.SetCoreSizeMode(CoreSizeMode.EXPANDED, "Expandindo núcleo...")
            else -> null
        }
    }

    private fun matchSkinSwitch(
        normalized: String,
        catalogEntries: List<CoreSkinCatalogEntry>
    ): VoiceAction.SwitchSkin? {
        if (catalogEntries.isEmpty()) return null
        val prefix = SKIN_PREFIXES.firstOrNull { normalized.startsWith(it) } ?: return null
        val query = normalized.removePrefix(prefix).trim()
        if (query.length < 2) return null

        val match = findBestSkinMatch(query, catalogEntries) ?: return null
        return VoiceAction.SwitchSkin(match, "Ativando ${match.name}...")
    }

    private fun findBestSkinMatch(
        query: String,
        entries: List<CoreSkinCatalogEntry>
    ): CoreSkinCatalogEntry? {
        var bestEntry: CoreSkinCatalogEntry? = null
        var bestScore = Int.MAX_VALUE

        for (entry in entries) {
            val normName = normalizeText(entry.name)
            val normShortName = normalizeText(entry.name.substringBefore('('))
            val normId = normalizeText(entry.skinId.replace('_', ' '))
            val firstToken = normShortName.substringBefore(' ')

            val score = when {
                normName == query || normShortName == query || normId == query -> 0
                firstToken == query && firstToken.length >= 3 -> 1
                normShortName.startsWith(query) || normName.startsWith(query) ->
                    10 + abs(normShortName.length - query.length)
                normId.startsWith(query) -> 15 + abs(normId.length - query.length)
                query.length >= 3 && (normShortName.contains(query) || normName.contains(query)) ->
                    30 + abs(normShortName.length - query.length)
                query.length >= 4 && (firstToken.length >= 4 && levenshteinDistance(query, firstToken) <= 1) ->
                    50 + levenshteinDistance(query, firstToken)
                query.length >= 5 && levenshteinDistance(query, normShortName) <= 2 ->
                    60 + levenshteinDistance(query, normShortName)
                else -> Int.MAX_VALUE
            }

            if (score < bestScore) {
                bestScore = score
                bestEntry = entry
            }
        }
        return bestEntry
    }

    private fun matchQuickShortcut(normalized: String): VoiceAction? {
        return when {
            TORCH_ON_COMMANDS.any { normalized == it || normalized.contains(it) } ->
                VoiceAction.SetTorch(true, "Lanterna ativada.")
            TORCH_OFF_COMMANDS.any { normalized == it || normalized.contains(it) } ->
                VoiceAction.SetTorch(false, "Lanterna desligada.")
            WALLPAPER_COMMANDS.any { normalized == it || normalized.contains(it) } ->
                VoiceAction.OpenWallpapers("Abrindo papéis de parede...")
            SETTINGS_COMMANDS.any { normalized == it || normalized.contains(it) } ->
                VoiceAction.OpenSettings("Abrindo configurações...")
            TELEMETRY_COMMANDS.any { normalized == it || normalized.contains(it) } ->
                VoiceAction.OpenTelemetry("Exibindo telemetria...")
            UPDATE_COMMANDS.any { normalized == it || normalized.contains(it) } ->
                VoiceAction.CheckUpdate("Verificando atualizações...")
            else -> null
        }
    }

    private fun matchInstalledApp(
        normalized: String,
        installedApps: List<AppInfo>
    ): VoiceAction {
        val prefix = APP_PREFIXES.firstOrNull { normalized.startsWith(it) }
        val hasExplicitPrefix = prefix != null
        val rawQuery = (if (prefix != null) normalized.removePrefix(prefix) else normalized).trim()
        if (rawQuery.isEmpty()) {
            return VoiceAction.NotFound("Aplicativo não encontrado.")
        }

        val candidates = LinkedHashSet<String>(2)
        candidates.add(rawQuery)
        APP_NICKNAMES[rawQuery]?.let { candidates.add(it) }

        val match = findBestAppMatch(candidates, installedApps)
        if (match != null) {
            return VoiceAction.LaunchApp(match, "Abrindo ${match.label}...")
        }

        // Also retry nickname expansion for multi-word queries (e.g., "meu zap").
        if (rawQuery.contains(' ')) {
            val mappedWords = rawQuery.split(' ')
                .joinToString(" ") { APP_NICKNAMES[it] ?: it }
            if (mappedWords != rawQuery) {
                findBestAppMatch(setOf(mappedWords), installedApps)?.let {
                    return VoiceAction.LaunchApp(it, "Abrindo ${it.label}...")
                }
            }
        }

        return if (hasExplicitPrefix) {
            VoiceAction.NotFound("Aplicativo não encontrado.")
        } else {
            VoiceAction.Unknown("Comando não reconhecido.")
        }
    }

    private fun findBestAppMatch(
        queries: Set<String>,
        installedApps: List<AppInfo>
    ): AppInfo? {
        var bestApp: AppInfo? = null
        var bestScore = Int.MAX_VALUE

        for (app in installedApps) {
            val label = normalizeText(app.label)
            if (label.isEmpty()) continue
            val labelWords = label.split(' ')

            for (query in queries) {
                if (query.length < 2) continue
                val score = when {
                    label == query -> 0
                    labelWords.firstOrNull() == query -> 5 + label.length
                    label.startsWith(query) -> 15 + (label.length - query.length)
                    query.length >= 3 && label.contains(query) -> 30 + (label.length - query.length)
                    label.length >= 3 && query.contains(label) -> 45 + (query.length - label.length)
                    else -> {
                        val maxDist = if (query.length >= 6) 2 else if (query.length >= 4) 1 else 0
                        if (maxDist == 0) {
                            Int.MAX_VALUE
                        } else {
                            val fullDist = levenshteinDistance(query, label)
                            var bestTokenDist = fullDist
                            if (labelWords.size > 1) {
                                for (w in labelWords) {
                                    if (w.length >= 3) {
                                        val d = levenshteinDistance(query, w)
                                        if (d < bestTokenDist) bestTokenDist = d
                                    }
                                }
                            }
                            if (bestTokenDist <= maxDist) 60 + bestTokenDist * 10 + abs(label.length - query.length)
                            else Int.MAX_VALUE
                        }
                    }
                }

                if (score < bestScore) {
                    bestScore = score
                    bestApp = app
                }
            }
        }
        return bestApp
    }

    private fun levenshteinDistance(a: String, b: String): Int {
        if (a == b) return 0
        if (a.isEmpty()) return b.length
        if (b.isEmpty()) return a.length
        if (abs(a.length - b.length) > 3) return 4

        val prev = IntArray(b.length + 1) { it }
        val curr = IntArray(b.length + 1)
        for (i in 1..a.length) {
            curr[0] = i
            val ca = a[i - 1]
            for (j in 1..b.length) {
                val cost = if (ca == b[j - 1]) 0 else 1
                curr[j] = min(
                    min(curr[j - 1] + 1, prev[j] + 1),
                    prev[j - 1] + cost
                )
            }
            System.arraycopy(curr, 0, prev, 0, curr.size)
        }
        return prev[b.length]
    }

    companion object {
        private val COMBINING_MARKS_REGEX = Regex("\\p{InCombiningDiacriticalMarks}+")
        private val NON_ALNUM_REGEX = Regex("[^a-z0-9\\s]")
        private val MULTI_SPACE_REGEX = Regex("\\s+")

        private val SKIN_PREFIXES = listOf(
            "ativar skin ",
            "ativar ",
            "chamar ",
            "mudar para ",
            "trocar para ",
            "modo ",
            "skin "
        )

        private val APP_PREFIXES = listOf(
            "entrar no ",
            "entrar na ",
            "entrar em ",
            "abrir o ",
            "abrir a ",
            "abrir ",
            "iniciar o ",
            "iniciar a ",
            "iniciar ",
            "executar o ",
            "executar a ",
            "executar "
        )

        private val IMMERSIVE_COMMANDS = setOf(
            "modo imersivo",
            "imersivo",
            "nucleo imersivo",
            "ativar modo imersivo"
        )

        private val COMPACT_COMMANDS = setOf(
            "modo compacto",
            "compacto",
            "nucleo compacto",
            "reduzir nucleo",
            "ativar modo compacto"
        )

        private val EXPANDED_COMMANDS = setOf(
            "modo expandido",
            "expandido",
            "nucleo expandido",
            "expandir nucleo",
            "ativar modo expandido"
        )

        private val TORCH_ON_COMMANDS = listOf(
            "ligar lanterna",
            "ativar lanterna",
            "acender lanterna",
            "ligar flash",
            "acender flash"
        )

        private val TORCH_OFF_COMMANDS = listOf(
            "desligar lanterna",
            "apagar lanterna",
            "desativar lanterna",
            "desligar flash",
            "apagar flash"
        )

        private val WALLPAPER_COMMANDS = listOf(
            "papeis de parede",
            "papel de parede",
            "wallpapers",
            "wallpaper",
            "galeria de papeis",
            "trocar fundo",
            "mudar fundo"
        )

        private val SETTINGS_COMMANDS = listOf(
            "configuracoes",
            "configuracao",
            "ajustes",
            "abrir configuracoes",
            "abrir ajustes"
        )

        private val TELEMETRY_COMMANDS = listOf(
            "telemetria",
            "diagnostico",
            "painel de telemetria",
            "status do nucleo",
            "status do sistema"
        )

        private val UPDATE_COMMANDS = listOf(
            "verificar atualizacao",
            "verificar atualizacoes",
            "buscar atualizacao",
            "buscar atualizacoes",
            "checar atualizacao",
            "checar atualizacoes",
            "procurar atualizacao",
            "atualizar launcher",
            "atualizar sistema",
            "atualizar aplicativo",
            "atualizar app",
            "nova versao"
        )

        private val APP_NICKNAMES = mapOf(
            "zap" to "whatsapp",
            "zapzap" to "whatsapp",
            "whats" to "whatsapp",
            "whatsap" to "whatsapp",
            "wpp" to "whatsapp",
            "insta" to "instagram",
            "instagran" to "instagram",
            "face" to "facebook",
            "feice" to "facebook",
            "tube" to "youtube",
            "youtobe" to "youtube",
            "iutube" to "youtube",
            "spot" to "spotify",
            "tele" to "telegram",
            "cam" to "camera",
            "calc" to "calculadora",
            "gal" to "galeria",
            "config" to "configuracoes"
        )
    }
}
