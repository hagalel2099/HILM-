package com.nossouniverso.launcher.ime

import android.content.Context
import android.content.SharedPreferences
import java.io.BufferedReader
import java.io.InputStreamReader
import java.text.Normalizer
import java.util.Locale
import java.util.concurrent.Executors
import kotlin.math.abs
import kotlin.math.min

data class WordSuggestion(
    val text: String,
    val isPrimaryCorrection: Boolean = false
)

data class SuggestionResult(
    val suggestions: List<WordSuggestion> = emptyList(),
    val autoCorrectTarget: String? = null
)

class HilmWordSuggester(context: Context) {

    private data class WordEntry(
        val word: String,
        val folded: String,
        val baseRank: Int,
        var userBoost: Int = 0
    )

    private val appContext = context.applicationContext
    private val ptLocale = Locale("pt", "BR")
    private val prefs: SharedPreferences =
        appContext.getSharedPreferences(USER_DICT_PREFS, Context.MODE_PRIVATE)

    @Volatile
    private var isLoaded = false
    private val loadExecutor = Executors.newSingleThreadExecutor()

    private val exactSet = HashSet<String>(2400)
    private val foldedMap = HashMap<String, MutableList<WordEntry>>(2200)
    private val prefixBuckets = HashMap<String, MutableList<WordEntry>>(600)
    private val allEntries = ArrayList<WordEntry>(2400)
    private val lock = Any()

    init {
        loadExecutor.execute {
            loadDictionaryInternal()
        }
    }

    private fun loadDictionaryInternal() {
        val loadedEntries = ArrayList<WordEntry>(2000)
        val loadedExact = HashSet<String>(2000)
        val loadedFolded = HashMap<String, MutableList<WordEntry>>(1800)
        val loadedPrefix = HashMap<String, MutableList<WordEntry>>(512)

        try {
            appContext.assets.open("ime/pt_br_words.txt").use { stream ->
                BufferedReader(InputStreamReader(stream, Charsets.UTF_8)).use { reader ->
                    var rank = 0
                    while (true) {
                        val line = reader.readLine() ?: break
                        val word = line.trim().lowercase(ptLocale)
                        if (word.isEmpty()) continue
                        if (!loadedExact.add(word)) continue

                        val folded = foldAccents(word)
                        val entry = WordEntry(word = word, folded = folded, baseRank = rank++)
                        loadedEntries.add(entry)
                        loadedFolded.getOrPut(folded) { ArrayList(2) }.add(entry)
                        if (folded.length >= 2) {
                            val key2 = folded.substring(0, 2)
                            loadedPrefix.getOrPut(key2) { ArrayList(8) }.add(entry)
                        }
                    }
                }
            }
        } catch (_: Exception) {
            // Keep safe empty fallback if asset missing
        }

        // Load lightweight local user word boosts
        val savedUserWords = prefs.getStringSet(KEY_USER_WORDS, emptySet()).orEmpty()
        savedUserWords.forEach { encoded ->
            val parts = encoded.split('|')
            val w = parts.firstOrNull()?.trim()?.lowercase(ptLocale).orEmpty()
            val count = parts.getOrNull(1)?.toIntOrNull() ?: 1
            if (w.length >= 2) {
                val folded = foldAccents(w)
                val existing = loadedFolded[folded]?.firstOrNull { it.word == w }
                if (existing != null) {
                    existing.userBoost += count * 40
                } else if (loadedExact.add(w)) {
                    val entry = WordEntry(
                        word = w,
                        folded = folded,
                        baseRank = 800,
                        userBoost = count * 40
                    )
                    loadedEntries.add(entry)
                    loadedFolded.getOrPut(folded) { ArrayList(2) }.add(entry)
                    if (folded.length >= 2) {
                        val key2 = folded.substring(0, 2)
                        loadedPrefix.getOrPut(key2) { ArrayList(8) }.add(entry)
                    }
                }
            }
        }

        synchronized(lock) {
            exactSet.clear()
            exactSet.addAll(loadedExact)
            foldedMap.clear()
            foldedMap.putAll(loadedFolded)
            prefixBuckets.clear()
            prefixBuckets.putAll(loadedPrefix)
            allEntries.clear()
            allEntries.addAll(loadedEntries)
            isLoaded = true
        }
    }

    fun recordUserWord(rawWord: String) {
        if (!isLoaded) return
        val clean = rawWord.trim().lowercase(ptLocale)
        if (clean.length < 2 || clean.length > 24) return
        if (!clean.all { Character.isLetter(it) }) return

        synchronized(lock) {
            val folded = foldAccents(clean)
            val existing = foldedMap[folded]?.firstOrNull { it.word == clean }
            if (existing != null) {
                existing.userBoost = (existing.userBoost + 25).coerceAtMost(600)
            } else if (allEntries.size < 2800 && exactSet.add(clean)) {
                val entry = WordEntry(
                    word = clean,
                    folded = folded,
                    baseRank = 900,
                    userBoost = 50
                )
                allEntries.add(entry)
                foldedMap.getOrPut(folded) { ArrayList(2) }.add(entry)
                if (folded.length >= 2) {
                    val key2 = folded.substring(0, 2)
                    prefixBuckets.getOrPut(key2) { ArrayList(8) }.add(entry)
                }
            }
        }

        // Persist compact user vocabulary (max 150 custom words)
        val existingSet = prefs.getStringSet(KEY_USER_WORDS, emptySet()).orEmpty().toMutableList()
        val updated = LinkedHashMap<String, Int>()
        existingSet.forEach { item ->
            val p = item.split('|')
            val w = p.firstOrNull().orEmpty()
            val c = p.getOrNull(1)?.toIntOrNull() ?: 1
            if (w.isNotBlank()) updated[w] = c
        }
        updated[clean] = ((updated[clean] ?: 0) + 1).coerceAtMost(50)
        val trimmed = updated.entries
            .sortedByDescending { it.value }
            .take(150)
            .map { "${it.key}|${it.value}" }
            .toSet()
        prefs.edit().putStringSet(KEY_USER_WORDS, trimmed).apply()
    }

    fun suggest(rawInput: String): SuggestionResult {
        if (!isLoaded) return SuggestionResult()
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty()) return SuggestionResult()

        val lowerInput = trimmed.lowercase(ptLocale)
        val foldedInput = foldAccents(lowerInput)
        if (foldedInput.isEmpty()) return SuggestionResult()

        val candidates = ArrayList<Pair<String, Int>>(6)
        val seen = HashSet<String>(8)
        var autoCorrectTarget: String? = null

        synchronized(lock) {
            // 0. Common PT-BR quick abbreviations -> show as top suggestion without forced overwrite
            ABBREVIATIONS[foldedInput]?.let { expanded ->
                if (seen.add(expanded)) {
                    candidates.add(expanded to 10_000)
                }
            }

            // 1. Exact accent-folded matches (e.g. "nao" -> "não", "voce" -> "você", "esta" -> "está")
            val foldedMatches = foldedMap[foldedInput].orEmpty()
                .sortedBy { it.baseRank - it.userBoost }
            val inputIsExactValidWord = exactSet.contains(lowerInput)

            for (entry in foldedMatches) {
                if (seen.add(entry.word)) {
                    val score = 9500 - entry.baseRank + entry.userBoost
                    candidates.add(entry.word to score)
                }
            }

            // If user typed a non-accented version of an accented word (and unaccented isn't itself valid), auto-correct!
            if (!inputIsExactValidWord && foldedMatches.isNotEmpty() && foldedInput.length >= 2) {
                autoCorrectTarget = foldedMatches.first().word
            }

            // 2. Prefix completions (same first 2+ folded letters)
            if (foldedInput.length >= 2) {
                val bucket = prefixBuckets[foldedInput.substring(0, 2)].orEmpty()
                val prefixMatches = bucket.asSequence()
                    .filter { it.folded.startsWith(foldedInput) && it.folded != foldedInput }
                    .sortedBy { (it.baseRank - it.userBoost) + (it.folded.length - foldedInput.length) * 35 }
                    .take(5)
                for (entry in prefixMatches) {
                    if (seen.add(entry.word)) {
                        val score = 7000 - entry.baseRank + entry.userBoost - (entry.folded.length - foldedInput.length) * 40
                        candidates.add(entry.word to score)
                    }
                }
            } else {
                // Single-letter quick completions (e.g. "v" -> "você", "vai", "vamos")
                val topSingle = allEntries.asSequence()
                    .filter { it.folded.startsWith(foldedInput) }
                    .sortedBy { it.baseRank - it.userBoost }
                    .take(3)
                for (entry in topSingle) {
                    if (seen.add(entry.word)) {
                        candidates.add(entry.word to (6000 - entry.baseRank))
                    }
                }
            }

            // 3. Fuzzy typo correction if not an exact valid word and few/no folded matches
            if (!inputIsExactValidWord && foldedInput.length >= 3 && foldedMatches.isEmpty()) {
                val maxDist = if (foldedInput.length >= 6) 2 else 1
                var bestFuzzyWord: String? = null
                var bestFuzzyScore = Int.MIN_VALUE

                for (i in 0 until allEntries.size) {
                    val entry = allEntries[i]
                    val lenDiff = abs(entry.folded.length - foldedInput.length)
                    if (lenDiff > maxDist) continue
                    // Quick first-char or second-char filter to keep scan ultra-fast (< 0.5 ms)
                    if (entry.folded[0] != foldedInput[0] &&
                        (entry.folded.length < 2 || entry.folded[1] != foldedInput[1]) &&
                        entry.baseRank > 450
                    ) {
                        continue
                    }

                    val dist = damerauLevenshtein(foldedInput, entry.folded, maxDist)
                    if (dist in 1..maxDist) {
                        val sameStartBonus = if (entry.folded[0] == foldedInput[0]) 600 else 0
                        val neighborBonus = if (dist == 1) singleSubstitutionNeighborBonus(foldedInput, entry.folded) else 0
                        val score = 5000 - dist * 1600 + sameStartBonus + neighborBonus - entry.baseRank + entry.userBoost
                        if (score > bestFuzzyScore) {
                            bestFuzzyScore = score
                            bestFuzzyWord = entry.word
                        }
                        if (seen.add(entry.word)) {
                            candidates.add(entry.word to score)
                        }
                    }
                }

                if (autoCorrectTarget == null && bestFuzzyWord != null && bestFuzzyScore > 2600) {
                    autoCorrectTarget = bestFuzzyWord
                }
            }
        }

        val sorted = candidates
            .sortedByDescending { it.second }
            .map { it.first }
            .distinct()
            .take(3)
            .toMutableList()

        // If user typed a valid exact word or new word, ensure typed word is easy to keep unless already top
        if (sorted.isEmpty()) {
            sorted.add(trimmed)
        } else if (exactSet.contains(lowerInput) && sorted.none { it == lowerInput }) {
            if (sorted.size >= 3) sorted[2] = lowerInput else sorted.add(lowerInput)
        }

        val finalSuggestions = sorted.map { word ->
            val cased = applyInputCasing(trimmed, word)
            WordSuggestion(
                text = cased,
                isPrimaryCorrection = autoCorrectTarget != null && word == autoCorrectTarget
            )
        }

        val finalAutoCorrect = autoCorrectTarget?.let { applyInputCasing(trimmed, it) }
        return SuggestionResult(
            suggestions = finalSuggestions,
            autoCorrectTarget = finalAutoCorrect
        )
    }

    private fun applyInputCasing(original: String, target: String): String {
        if (original.isEmpty() || target.isEmpty()) return target
        val letters = original.filter { Character.isLetter(it) }
        if (letters.length >= 2 && letters.all { Character.isUpperCase(it) }) {
            return target.uppercase(ptLocale)
        }
        if (Character.isUpperCase(original[0])) {
            return target.replaceFirstChar { ch ->
                if (ch.isLowerCase()) ch.titlecase(ptLocale) else ch.toString()
            }
        }
        return target
    }

    private fun foldAccents(input: String): String {
        val decomposed = Normalizer.normalize(input, Normalizer.Form.NFD)
        val sb = StringBuilder(decomposed.length)
        for (i in 0 until decomposed.length) {
            val ch = decomposed[i]
            if (Character.getType(ch) != Character.NON_SPACING_MARK.toInt()) {
                sb.append(ch)
            }
        }
        return sb.toString()
    }

    private fun damerauLevenshtein(a: String, b: String, maxDist: Int): Int {
        val n = a.length
        val m = b.length
        if (abs(n - m) > maxDist) return maxDist + 1

        val d = Array(n + 1) { IntArray(m + 1) }
        for (i in 0..n) d[i][0] = i
        for (j in 0..m) d[0][j] = j

        for (i in 1..n) {
            var rowMin = Int.MAX_VALUE
            val ac = a[i - 1]
            for (j in 1..m) {
                val bc = b[j - 1]
                val cost = if (ac == bc) 0 else 1
                var best = min(
                    min(d[i - 1][j] + 1, d[i][j - 1] + 1),
                    d[i - 1][j - 1] + cost
                )
                if (i > 1 && j > 1 && ac == b[j - 2] && a[i - 2] == bc) {
                    best = min(best, d[i - 2][j - 2] + 1)
                }
                d[i][j] = best
                if (best < rowMin) rowMin = best
            }
            if (rowMin > maxDist) return maxDist + 1
        }
        return d[n][m]
    }

    private fun singleSubstitutionNeighborBonus(a: String, b: String): Int {
        if (a.length != b.length) return 0
        var diffIdx = -1
        for (i in a.indices) {
            if (a[i] != b[i]) {
                if (diffIdx != -1) return 0
                diffIdx = i
            }
        }
        if (diffIdx == -1) return 0
        val neighbors = KEY_NEIGHBORS[a[diffIdx]] ?: return 0
        return if (b[diffIdx] in neighbors) 420 else 0
    }

    companion object {
        private const val USER_DICT_PREFS = "hilm_ime_user_dict"
        private const val KEY_USER_WORDS = "learned_words_v1"

        private val ABBREVIATIONS = mapOf(
            "vc" to "você",
            "vcs" to "vocês",
            "tb" to "também",
            "tbm" to "também",
            "pq" to "porque",
            "hj" to "hoje",
            "obg" to "obrigado",
            "blz" to "beleza",
            "msg" to "mensagem",
            "cmg" to "comigo",
            "ctg" to "contigo",
            "nd" to "nada",
            "td" to "tudo",
            "q" to "que"
        )

        private val KEY_NEIGHBORS = mapOf(
            'q' to "wa",
            'w' to "qesa",
            'e' to "wrsd",
            'r' to "etdf",
            't' to "ryfg",
            'y' to "tugh",
            'u' to "yihj",
            'i' to "uojk",
            'o' to "ipkl",
            'p' to "olç",
            'a' to "qwsz",
            's' to "awedxz",
            'd' to "serfcx",
            'f' to "drtgvc",
            'g' to "ftyhbv",
            'h' to "gyujnb",
            'j' to "huikmn",
            'k' to "jiolm",
            'l' to "kopç",
            'z' to "asx",
            'x' to "zsdc",
            'c' to "xdfv",
            'v' to "cfgb",
            'b' to "vghn",
            'n' to "bhjm",
            'm' to "njk"
        )
    }
}
