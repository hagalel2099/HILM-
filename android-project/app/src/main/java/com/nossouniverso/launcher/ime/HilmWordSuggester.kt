package com.nossouniverso.launcher.ime

import android.content.Context
import com.nossouniverso.launcher.i18n.HilmLanguageId
import com.nossouniverso.launcher.i18n.HilmLocaleManager
import org.json.JSONObject
import java.io.InputStream
import java.text.Normalizer
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.abs
import kotlin.math.min

data class WordSuggestion(
    val text: String,
    val isPrimaryCorrection: Boolean = false
)

interface LexiconAssetProvider {
    fun openWordsStream(language: HilmLanguageId): InputStream?
    fun openAbbreviationsStream(language: HilmLanguageId): InputStream?
    fun openLayoutMetaStream(language: HilmLanguageId): InputStream?
}

interface UserWordStore {
    fun loadWords(language: HilmLanguageId): Map<String, Int>
    fun saveWords(language: HilmLanguageId, words: Map<String, Int>)
}

class HilmWordSuggester private constructor(
    initialLanguage: HilmLanguageId,
    private val assetProvider: LexiconAssetProvider,
    private val userWordStore: UserWordStore,
    asyncLoad: Boolean
) {

    constructor(
        context: Context,
        initialLanguage: HilmLanguageId = HilmLanguageId.PT_BR
    ) : this(
        initialLanguage = HilmLocaleManager.resolveEffectiveLanguage(initialLanguage),
        assetProvider = AndroidLexiconAssetProvider(context.applicationContext),
        userWordStore = SharedPrefsUserWordStore(context.applicationContext),
        asyncLoad = true
    )

    private data class WordEntry(
        val word: String,
        val folded: String,
        val frequency: Int
    )

    private data class LanguageLexiconIndex(
        val language: HilmLanguageId,
        val exactSet: HashSet<String>,
        val foldedMap: HashMap<String, MutableList<WordEntry>>,
        val prefixBuckets: HashMap<String, MutableList<WordEntry>>,
        val lengthBuckets: HashMap<Int, MutableList<WordEntry>>,
        val abbreviations: Map<String, String>,
        val keyNeighbors: Map<Char, String>
    )

    private val loaderExecutor = if (asyncLoad) Executors.newSingleThreadExecutor() else null
    private val lock = Any()
    private val dpLock = Any()
    private val loadGeneration = AtomicInteger(0)

    @Volatile
    private var activeLanguage: HilmLanguageId = normalizeEffectiveLanguage(initialLanguage)

    @Volatile
    private var activeIndex: LanguageLexiconIndex? = null

    private val userWords = LinkedHashMap<String, Int>(128)

    // Pre-allocated DP scratch buffers to avoid allocations during Damerau-Levenshtein loops
    private var dpPrevPrevRow = IntArray(64)
    private var dpPrevRow = IntArray(64)
    private var dpCurrRow = IntArray(64)

    init {
        if (asyncLoad) {
            loadLanguageAsync(activeLanguage)
        } else {
            loadLanguageSync(activeLanguage)
        }
    }

    fun getActiveLanguage(): HilmLanguageId = activeLanguage

    fun setLanguage(language: HilmLanguageId, async: Boolean = true) {
        val target = normalizeEffectiveLanguage(language)
        if (target == activeLanguage && activeIndex?.language == target) {
            return
        }
        activeLanguage = target
        if (async && loaderExecutor != null) {
            loadLanguageAsync(target)
        } else {
            loadLanguageSync(target)
        }
    }

    private fun loadLanguageAsync(language: HilmLanguageId) {
        val gen = loadGeneration.incrementAndGet()
        loaderExecutor?.execute {
            val loadedIndex = buildLexiconIndex(language)
            val loadedUserWords = userWordStore.loadWords(language)
            synchronized(lock) {
                if (gen != loadGeneration.get()) return@execute
                activeIndex = loadedIndex
                userWords.clear()
                userWords.putAll(loadedUserWords)
            }
        }
    }

    private fun loadLanguageSync(language: HilmLanguageId) {
        val gen = loadGeneration.incrementAndGet()
        val loadedIndex = buildLexiconIndex(language)
        val loadedUserWords = userWordStore.loadWords(language)
        synchronized(lock) {
            if (gen != loadGeneration.get()) return
            activeIndex = loadedIndex
            userWords.clear()
            userWords.putAll(loadedUserWords)
        }
    }

    fun shutdown() {
        loadGeneration.incrementAndGet()
        loaderExecutor?.shutdownNow()
    }

    fun suggest(rawWord: String, maxResults: Int = 3): List<WordSuggestion> {
        val clean = sanitizeToken(rawWord, activeLanguage)
        if (clean.isEmpty()) return emptyList()

        val lang = activeLanguage
        val lower = clean.lowercase(lang.locale)
        val folded = foldAccents(lower, lang)
        val index = activeIndex

        // 1. Abbreviation / slang expansion
        val abbrev = (index?.abbreviations ?: fallbackAbbreviations(lang))[folded]
        val results = ArrayList<WordSuggestion>(maxResults)
        val seen = HashSet<String>(maxResults * 2)

        if (abbrev != null && lower.length <= 5) {
            val formatted = applyInputCasing(abbrev, rawWord, lang)
            if (seen.add(formatted.lowercase(lang.locale))) {
                results.add(WordSuggestion(formatted, isPrimaryCorrection = true))
            }
        }

        val candidates = ArrayList<Pair<String, Double>>(24)

        // 2. Personal learned words first
        synchronized(lock) {
            userWords.forEach { (word, hits) ->
                val f = foldAccents(word, lang)
                if (f.startsWith(folded)) {
                    val exactPenalty = if (f == folded) 120.0 else 45.0
                    candidates.add(word to (exactPenalty + hits * 8.0))
                } else if (folded.length >= 3 && abs(f.length - folded.length) <= 1) {
                    val dist = damerauLevenshtein(folded, f)
                    if (dist == 1) {
                        candidates.add(word to (70.0 + hits * 6.0))
                    }
                }
            }
        }

        // 3. Dictionary completion & accent restoration
        if (index != null) {
            val prefixKey = folded.take(2)
            val prefixList = index.prefixBuckets[prefixKey].orEmpty()
            for (entry in prefixList) {
                if (entry.folded.startsWith(folded)) {
                    val lenDiff = entry.word.length - folded.length
                    val exactBoost = if (entry.folded == folded) 95.0 else 0.0
                    val accentRestoreBoost = if (entry.folded == folded && entry.word != lower) 28.0 else 0.0
                    val freqScore = (entry.frequency / 220.0).coerceAtMost(42.0)
                    val score = exactBoost + accentRestoreBoost + freqScore - lenDiff * 2.2
                    candidates.add(entry.word to score)
                }
            }

            // 4. Fuzzy typo matching (adjacent keyboard keys + transposition / deletion / insertion)
            if (folded.length >= 2 && candidates.size < 6) {
                val maxDist = if (folded.length >= 6) 2 else 1
                val neighbors = index.keyNeighbors
                val minLen = (folded.length - 1).coerceAtLeast(2)
                val maxLen = folded.length + 1
                for (len in minLen..maxLen) {
                    val bucket = index.lengthBuckets[len] ?: continue
                    for (entry in bucket) {
                        if (entry.folded == folded) continue
                        if (folded.length >= 4 && entry.folded.firstOrNull() != folded.firstOrNull()) {
                            val firstMatch = neighbors[folded[0]]?.contains(entry.folded[0]) == true
                            if (!firstMatch) continue
                        }
                        val dist = damerauLevenshtein(folded, entry.folded)
                        if (dist <= maxDist) {
                            val keyCost = weightedEditDistance(folded, entry.folded, neighbors)
                            val freqScore = (entry.frequency / 260.0).coerceAtMost(30.0)
                            val score = 62.0 - keyCost * 22.0 + freqScore
                            if (score > 8.0) {
                                candidates.add(entry.word to score)
                            }
                        }
                    }
                }
            }
        }

        candidates.sortByDescending { it.second }
        for ((word, _) in candidates) {
            if (results.size >= maxResults) break
            val formatted = applyInputCasing(word, rawWord, lang)
            val key = formatted.lowercase(lang.locale)
            if (seen.add(key)) {
                val isStandaloneEnI = lang == HilmLanguageId.EN_US &&
                    rawWord.trim() == "i" &&
                    formatted == "I"
                val isCorrection = results.isEmpty() && (
                    isStandaloneEnI || (
                        formatted.lowercase(lang.locale) != lower &&
                            (abbrev != null || hasAccentedVariant(lower, formatted, lang) || (index?.exactSet?.contains(lower) != true))
                        )
                    )
                results.add(WordSuggestion(formatted, isPrimaryCorrection = isCorrection))
            }
        }

        return results
    }

    fun autoCorrectionForCommit(rawWord: String): String? {
        val lang = activeLanguage
        if (lang == HilmLanguageId.EN_US && rawWord.trim() == "i") {
            return "I"
        }
        val clean = sanitizeToken(rawWord, lang)
        if (clean.length < 2) return null
        val lower = clean.lowercase(lang.locale)
        val index = activeIndex

        // Never override a word the user explicitly typed cleanly in dictionary or learned history
        if (index?.exactSet?.contains(lower) == true) return null
        synchronized(lock) {
            if (userWords.containsKey(lower)) return null
        }

        val folded = foldAccents(lower, lang)
        val abbrev = (index?.abbreviations ?: fallbackAbbreviations(lang))[folded]
        if (abbrev != null && abbrev.lowercase(lang.locale) != lower) {
            return applyInputCasing(abbrev, rawWord, lang)
        }

        // Exact folded match -> restore diacritics (ex: nao -> não, esta -> está, manana -> mañana)
        if (index != null) {
            val accentMatch = index.foldedMap[folded]?.maxByOrNull { it.frequency }
            if (accentMatch != null && accentMatch.word != lower) {
                return applyInputCasing(accentMatch.word, rawWord, lang)
            }
        }

        // Conservative 1-edit auto-correction for obvious typos on length >= 4
        if (lower.length >= 4 && index != null) {
            val neighbors = index.keyNeighbors
            var bestWord: String? = null
            var bestCost = 1.65
            var bestFreq = 0
            val minLen = lower.length - 1
            val maxLen = lower.length + 1
            for (len in minLen..maxLen) {
                val bucket = index.lengthBuckets[len] ?: continue
                for (entry in bucket) {
                    if (entry.folded.firstOrNull() != folded.firstOrNull()) continue
                    val dist = damerauLevenshtein(folded, entry.folded)
                    if (dist == 1) {
                        val cost = weightedEditDistance(folded, entry.folded, neighbors)
                        if (cost < bestCost || (abs(cost - bestCost) < 0.05 && entry.frequency > bestFreq)) {
                            bestCost = cost
                            bestFreq = entry.frequency
                            bestWord = entry.word
                        }
                    }
                }
            }
            if (bestWord != null && bestFreq >= 120) {
                return applyInputCasing(bestWord, rawWord, lang)
            }
        }
        return null
    }

    fun recordUserWord(rawWord: String) {
        val lang = activeLanguage
        val clean = sanitizeToken(rawWord, lang).lowercase(lang.locale)
        if (clean.length < 3 || !isValidTokenString(clean, lang)) return
        if (activeIndex?.exactSet?.contains(clean) == true) return
        val snapshot = synchronized(lock) {
            val next = (userWords[clean] ?: 0) + 1
            userWords[clean] = next
            if (userWords.size > 400) {
                val weakest = userWords.minByOrNull { it.value }?.key
                if (weakest != null) userWords.remove(weakest)
            }
            LinkedHashMap(userWords)
        }
        userWordStore.saveWords(lang, snapshot)
    }

    private fun buildLexiconIndex(language: HilmLanguageId): LanguageLexiconIndex {
        val exactSet = HashSet<String>(6000)
        val foldedMap = HashMap<String, MutableList<WordEntry>>(6000)
        val prefixBuckets = HashMap<String, MutableList<WordEntry>>(900)
        val lengthBuckets = HashMap<Int, MutableList<WordEntry>>(24)

        val stream = assetProvider.openWordsStream(language)
        if (stream != null) {
            try {
                stream.bufferedReader(Charsets.UTF_8).useLines { lines ->
                    var rank = 0
                    lines.forEach { rawLine ->
                        val w = rawLine.trim().lowercase(language.locale)
                        if (w.isNotEmpty() && !w.startsWith("#")) {
                            rank++
                            val freq = (10000 - rank * 2).coerceAtLeast(100)
                            val folded = foldAccents(w, language)
                            val entry = WordEntry(w, folded, freq)
                            exactSet.add(w)
                            foldedMap.getOrPut(folded) { ArrayList(2) }.add(entry)
                            if (folded.length >= 2) {
                                prefixBuckets.getOrPut(folded.take(2)) { ArrayList(8) }.add(entry)
                            } else {
                                prefixBuckets.getOrPut(folded) { ArrayList(8) }.add(entry)
                            }
                            lengthBuckets.getOrPut(folded.length) { ArrayList(32) }.add(entry)
                        }
                    }
                }
            } catch (_: Exception) {
                // Keep partial or empty lexicon safely
            }
        }

        val abbreviations = loadAbbreviations(language)
        val neighbors = loadKeyNeighbors(language)

        return LanguageLexiconIndex(
            language = language,
            exactSet = exactSet,
            foldedMap = foldedMap,
            prefixBuckets = prefixBuckets,
            lengthBuckets = lengthBuckets,
            abbreviations = abbreviations,
            keyNeighbors = neighbors
        )
    }

    private fun loadAbbreviations(language: HilmLanguageId): Map<String, String> {
        val stream = assetProvider.openAbbreviationsStream(language)
        if (stream != null) {
            try {
                val raw = stream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                val json = JSONObject(raw)
                val map = LinkedHashMap<String, String>(json.length())
                val keys = json.keys()
                while (keys.hasNext()) {
                    val k = keys.next().trim().lowercase(language.locale)
                    val v = json.optString(k).trim()
                    if (k.isNotEmpty() && v.isNotEmpty()) {
                        map[foldAccents(k, language)] = v
                    }
                }
                if (map.isNotEmpty()) return map
            } catch (_: Exception) {
                // Fall through to built-in map
            }
        }
        return fallbackAbbreviations(language)
    }

    private fun loadKeyNeighbors(language: HilmLanguageId): Map<Char, String> {
        val stream = assetProvider.openLayoutMetaStream(language)
        if (stream != null) {
            try {
                val raw = stream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                val json = JSONObject(raw)
                val obj = json.optJSONObject("keyNeighbors")
                if (obj != null && obj.length() > 0) {
                    val map = HashMap<Char, String>(obj.length())
                    val keys = obj.keys()
                    while (keys.hasNext()) {
                        val k = keys.next()
                        val v = obj.optString(k)
                        if (k.length == 1 && v.isNotEmpty()) {
                            map[k[0]] = v
                        }
                    }
                    if (map.isNotEmpty()) return map
                }
            } catch (_: Exception) {
                // Fall through to built-in neighbor map
            }
        }
        return fallbackNeighbors(language)
    }

    private fun applyInputCasing(suggestion: String, rawTyped: String, language: HilmLanguageId): String {
        if (suggestion.isEmpty()) return suggestion
        val cleanRaw = rawTyped.trim()
        if (cleanRaw.isEmpty()) return suggestion

        if (cleanRaw.length > 1 && cleanRaw.all { !it.isLetter() || it.isUpperCase() }) {
            return suggestion.uppercase(language.locale)
        }
        if (language == HilmLanguageId.EN_US) {
            if (suggestion.equals("i", ignoreCase = true) && cleanRaw == "i") {
                return "I"
            }
            if (suggestion.startsWith("i'", ignoreCase = true) && cleanRaw.startsWith("i")) {
                return "I'" + suggestion.substring(2)
            }
        }
        if (cleanRaw.firstOrNull()?.isUpperCase() == true) {
            return suggestion.replaceFirstChar { ch ->
                if (ch.isLowerCase()) ch.titlecase(language.locale) else ch.toString()
            }
        }
        return suggestion
    }

    private fun hasAccentedVariant(lowerTyped: String, candidate: String, language: HilmLanguageId): Boolean {
        val lowerCand = candidate.lowercase(language.locale)
        return lowerCand != lowerTyped && foldAccents(lowerCand, language) == foldAccents(lowerTyped, language)
    }

    private fun damerauLevenshtein(a: String, b: String): Int {
        if (a == b) return 0
        if (a.isEmpty()) return b.length
        if (b.isEmpty()) return a.length
        val n = a.length
        val m = b.length
        if (abs(n - m) > 2) return 3

        synchronized(dpLock) {
            val needed = m + 1
            if (dpPrevRow.size < needed) {
                val cap = maxOf(needed, 64)
                dpPrevPrevRow = IntArray(cap)
                dpPrevRow = IntArray(cap)
                dpCurrRow = IntArray(cap)
            }

            for (j in 0..m) {
                dpPrevRow[j] = j
            }

            for (i in 1..n) {
                dpCurrRow[0] = i
                val ai = a[i - 1]
                for (j in 1..m) {
                    val bj = b[j - 1]
                    val cost = if (ai == bj) 0 else 1
                    var best = min(
                        min(dpPrevRow[j] + 1, dpCurrRow[j - 1] + 1),
                        dpPrevRow[j - 1] + cost
                    )
                    if (i > 1 && j > 1 && ai == b[j - 2] && a[i - 2] == bj) {
                        best = min(best, dpPrevPrevRow[j - 2] + 1)
                    }
                    dpCurrRow[j] = best
                }
                val tmp = dpPrevPrevRow
                dpPrevPrevRow = dpPrevRow
                dpPrevRow = dpCurrRow
                dpCurrRow = tmp
            }
            return dpPrevRow[m]
        }
    }

    private fun weightedEditDistance(
        a: String,
        b: String,
        neighbors: Map<Char, String>
    ): Double {
        if (a.length == b.length) {
            var diffCount = 0
            var total = 0.0
            var i = 0
            while (i < a.length) {
                if (a[i] != b[i]) {
                    if (i + 1 < a.length && a[i] == b[i + 1] && a[i + 1] == b[i]) {
                        total += 0.65
                        diffCount++
                        i += 2
                        continue
                    }
                    val adj = neighbors[a[i]]?.contains(b[i]) == true
                    total += if (adj) 0.55 else 1.15
                    diffCount++
                }
                i++
            }
            return if (diffCount == 0) 0.0 else total
        }
        return damerauLevenshtein(a, b).toDouble()
    }

    companion object {
        private const val PREFS_NAME = "hilm_ime_user_words"
        private const val LEGACY_KEY_USER_WORDS = "learned_words_v1"
        private const val KEY_MIGRATED_V1_TO_PT_BR = "migrated_v1_to_pt_br"

        fun createForTesting(
            initialLanguage: HilmLanguageId,
            assetProvider: LexiconAssetProvider,
            userWordStore: UserWordStore = InMemoryUserWordStore()
        ): HilmWordSuggester {
            return HilmWordSuggester(
                initialLanguage = initialLanguage,
                assetProvider = assetProvider,
                userWordStore = userWordStore,
                asyncLoad = false
            )
        }

        fun normalizeEffectiveLanguage(language: HilmLanguageId): HilmLanguageId {
            return when (language) {
                HilmLanguageId.SYSTEM -> HilmLanguageId.PT_BR
                else -> language
            }
        }

        fun userWordsKey(language: HilmLanguageId): String {
            return when (normalizeEffectiveLanguage(language)) {
                HilmLanguageId.PT_BR -> "learned_words_pt_BR"
                HilmLanguageId.EN_US -> "learned_words_en_US"
                HilmLanguageId.ES -> "learned_words_es"
                HilmLanguageId.SYSTEM -> "learned_words_pt_BR"
            }
        }

        fun isWordTokenChar(ch: Char, fullToken: String, index: Int, language: HilmLanguageId): Boolean {
            if (Character.isLetter(ch)) return true
            if (normalizeEffectiveLanguage(language) == HilmLanguageId.EN_US &&
                (ch == '\'' || ch == '’') &&
                index > 0 &&
                index < fullToken.length - 1
            ) {
                return Character.isLetter(fullToken[index - 1]) && Character.isLetter(fullToken[index + 1])
            }
            return false
        }

        fun sanitizeToken(raw: String, language: HilmLanguageId): String {
            val plain = HilmUnicodeFontStyler.toPlainText(raw)
            val trimmed = plain.trim().replace('’', '\'')
            val sb = StringBuilder(trimmed.length)
            var i = 0
            val len = trimmed.length
            while (i < len) {
                val cp = Character.codePointAt(trimmed, i)
                val count = Character.charCount(cp)
                if (Character.isLetter(cp) && !HilmUnicodeFontStyler.isStyledCodePoint(cp)) {
                    sb.appendCodePoint(cp)
                } else if (normalizeEffectiveLanguage(language) == HilmLanguageId.EN_US &&
                    cp == '\''.code &&
                    i > 0 &&
                    i + count < len
                ) {
                    val prevCp = Character.codePointBefore(trimmed, i)
                    val nextCp = Character.codePointAt(trimmed, i + count)
                    if (Character.isLetter(prevCp) && Character.isLetter(nextCp)) {
                        sb.append('\'')
                    }
                }
                i += count
            }
            return sb.toString()
        }

        private fun isValidTokenString(clean: String, language: HilmLanguageId): Boolean {
            if (clean.isEmpty() || HilmUnicodeFontStyler.containsStyledUnicode(clean)) return false
            var hasLetter = false
            var i = 0
            val len = clean.length
            while (i < len) {
                val cp = Character.codePointAt(clean, i)
                val count = Character.charCount(cp)
                when {
                    Character.isLetter(cp) -> hasLetter = true
                    normalizeEffectiveLanguage(language) == HilmLanguageId.EN_US &&
                        cp == '\''.code &&
                        i > 0 &&
                        i + count < len -> {
                        val prevCp = Character.codePointBefore(clean, i)
                        val nextCp = Character.codePointAt(clean, i + count)
                        if (!Character.isLetter(prevCp) || !Character.isLetter(nextCp)) return false
                    }
                    else -> return false
                }
                i += count
            }
            return hasLetter
        }

        fun foldAccents(word: String, language: HilmLanguageId): String {
            val eff = normalizeEffectiveLanguage(language)
            val lower = word.lowercase(eff.locale).replace('’', '\'')
            val sentinelPrepared = if (eff == HilmLanguageId.ES) {
                lower.replace('ñ', '\uE001')
            } else {
                lower
            }
            val nfd = Normalizer.normalize(sentinelPrepared, Normalizer.Form.NFD)
            val sb = StringBuilder(nfd.length)
            for (ch in nfd) {
                if (ch == '\uE001') {
                    sb.append('ñ')
                } else if (Character.getType(ch) != Character.NON_SPACING_MARK.toInt()) {
                    sb.append(ch)
                }
            }
            return sb.toString()
        }

        private fun fallbackAbbreviations(language: HilmLanguageId): Map<String, String> {
            return when (normalizeEffectiveLanguage(language)) {
                HilmLanguageId.PT_BR -> mapOf(
                    "vc" to "você",
                    "vcs" to "vocês",
                    "pq" to "porque",
                    "tb" to "também",
                    "tbm" to "também",
                    "obg" to "obrigado",
                    "q" to "que",
                    "hj" to "hoje",
                    "msg" to "mensagem",
                    "blz" to "beleza",
                    "cmg" to "comigo",
                    "ctg" to "contigo",
                    "td" to "tudo",
                    "qd" to "quando",
                    "qnd" to "quando",
                    "mto" to "muito",
                    "abs" to "abraços",
                    "att" to "atenciosamente",
                    "pfv" to "por favor",
                    "vlw" to "valeu",
                    "flw" to "falou",
                    "nao" to "não"
                )
                HilmLanguageId.EN_US -> mapOf(
                    "u" to "you",
                    "ur" to "your",
                    "r" to "are",
                    "pls" to "please",
                    "plz" to "please",
                    "thx" to "thanks",
                    "ty" to "thank you",
                    "idk" to "I don't know",
                    "imo" to "in my opinion",
                    "tbh" to "to be honest",
                    "brb" to "be right back",
                    "omw" to "on my way",
                    "btw" to "by the way",
                    "fyi" to "for your information",
                    "im" to "I'm",
                    "dont" to "don't",
                    "cant" to "can't",
                    "wont" to "won't"
                )
                HilmLanguageId.ES, HilmLanguageId.SYSTEM -> mapOf(
                    "q" to "que",
                    "xq" to "porque",
                    "pq" to "porque",
                    "tb" to "también",
                    "tmb" to "también",
                    "porfa" to "por favor",
                    "dnd" to "donde",
                    "msj" to "mensaje",
                    "grax" to "gracias",
                    "salu2" to "saludos",
                    "bn" to "bien",
                    "tbien" to "también"
                )
            }
        }

        private fun fallbackNeighbors(language: HilmLanguageId): Map<Char, String> {
            val base = hashMapOf(
                'q' to "wa", 'w' to "qase", 'e' to "wsdr", 'r' to "edft", 't' to "rfgy",
                'y' to "tghu", 'u' to "yhji", 'i' to "ujko", 'o' to "iklp", 'p' to "olçñ",
                'a' to "qwsz", 's' to "awedxz", 'd' to "serfcx", 'f' to "drtgvc", 'g' to "ftyhbv",
                'h' to "gyujnb", 'j' to "huikmn", 'k' to "jiolm", 'l' to "kopçñ",
                'z' to "asx", 'x' to "zsdc", 'c' to "xdfvç", 'v' to "cfgb", 'b' to "vghn",
                'n' to "bhjmñ", 'm' to "njk"
            )
            when (normalizeEffectiveLanguage(language)) {
                HilmLanguageId.PT_BR -> base['ç'] = "lpoc"
                HilmLanguageId.ES -> base['ñ'] = "lpon"
                HilmLanguageId.EN_US, HilmLanguageId.SYSTEM -> Unit
            }
            return base
        }

        private class AndroidLexiconAssetProvider(private val appContext: Context) : LexiconAssetProvider {
            override fun openWordsStream(language: HilmLanguageId): InputStream? {
                val eff = normalizeEffectiveLanguage(language)
                val primary = "ime/packs/${eff.assetPackDir}/words.txt"
                return openAssetOrNull(primary)
                    ?: if (eff == HilmLanguageId.PT_BR) openAssetOrNull("ime/pt_br_words.txt") else null
            }

            override fun openAbbreviationsStream(language: HilmLanguageId): InputStream? {
                val eff = normalizeEffectiveLanguage(language)
                return openAssetOrNull("ime/packs/${eff.assetPackDir}/abbreviations.json")
            }

            override fun openLayoutMetaStream(language: HilmLanguageId): InputStream? {
                val eff = normalizeEffectiveLanguage(language)
                return openAssetOrNull("ime/packs/${eff.assetPackDir}/layout_meta.json")
            }

            private fun openAssetOrNull(path: String): InputStream? {
                return try {
                    appContext.assets.open(path)
                } catch (_: Exception) {
                    null
                }
            }
        }

        private class SharedPrefsUserWordStore(private val appContext: Context) : UserWordStore {
            override fun loadWords(language: HilmLanguageId): Map<String, Int> {
                val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                migrateLegacyV1IfNeeded(prefs)
                val key = userWordsKey(language)
                val raw = prefs.getString(key, "").orEmpty()
                val out = LinkedHashMap<String, Int>(64)
                raw.split('\n').forEach { line ->
                    val parts = line.split('\t')
                    if (parts.size == 2) {
                        val w = parts[0].trim()
                        val c = parts[1].toIntOrNull() ?: 1
                        if (w.isNotEmpty()) out[w] = c
                    }
                }
                return out
            }

            override fun saveWords(language: HilmLanguageId, words: Map<String, Int>) {
                val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                val serialized = words.entries.joinToString("\n") { "${it.key}\t${it.value}" }
                prefs.edit().putString(userWordsKey(language), serialized).apply()
            }

            private fun migrateLegacyV1IfNeeded(prefs: android.content.SharedPreferences) {
                if (prefs.getBoolean(KEY_MIGRATED_V1_TO_PT_BR, false)) return
                val legacy = prefs.getString(LEGACY_KEY_USER_WORDS, "").orEmpty()
                val ptKey = userWordsKey(HilmLanguageId.PT_BR)
                val editor = prefs.edit().putBoolean(KEY_MIGRATED_V1_TO_PT_BR, true)
                if (legacy.isNotBlank() && prefs.getString(ptKey, "").isNullOrBlank()) {
                    editor.putString(ptKey, legacy)
                }
                editor.apply()
            }
        }

        private class InMemoryUserWordStore : UserWordStore {
            private val backing = HashMap<HilmLanguageId, Map<String, Int>>()
            override fun loadWords(language: HilmLanguageId): Map<String, Int> {
                return backing[normalizeEffectiveLanguage(language)].orEmpty()
            }
            override fun saveWords(language: HilmLanguageId, words: Map<String, Int>) {
                backing[normalizeEffectiveLanguage(language)] = LinkedHashMap(words)
            }
        }
    }
}
