package com.nossouniverso.launcher.ime

import java.text.Normalizer

/**
 * Unicode styled text transformer and aesthetic symbol palette for the HILM keyboard.
 *
 * Guarantees:
 * 1. PT-BR/ES accented characters (ã, õ, ç, á, é, í, ó, ú, ñ, ¿, ¡, etc.) and emojis are
 *    preserved intact when no native Unicode styled equivalent exists (never stripped).
 * 2. Already-styled Unicode characters are detected and never double-converted.
 * 3. Iteration & conversion operate strictly on full Unicode code points (UTF-16 surrogate safe).
 */
enum class HilmUnicodeFont(
    val id: String,
    val chipLabel: String
) {
    NORMAL("normal", "Normal"),
    SCRIPT("script", "𝒮𝒸𝓇𝒾𝓅𝓉"),
    BOLD("bold", "𝐁𝐨𝐥𝐝"),
    SMALL_CAPS("small_caps", "ˢᵐᵃˡˡ ᶜᵃᵖˢ"),
    AESTHETIC("aesthetic", "ａｅｓｔｈｅｔｉｃ"),
    FRAKTUR("fraktur", "𝔉𝔯𝔞𝔨𝔱𝔲𝔯");

    companion object {
        fun fromId(id: String?): HilmUnicodeFont {
            return values().firstOrNull { it.id == id } ?: NORMAL
        }
    }
}

object HilmUnicodeFontStyler {

    val aestheticSymbols: List<String> = listOf(
        "✦",
        "♡",
        "✧",
        "❀",
        "⋆｡°✩"
    )

    private val smallCapsMap: Map<Char, Char> = mapOf(
        'a' to 'ᴀ',
        'b' to 'ʙ',
        'c' to 'ᴄ',
        'd' to 'ᴅ',
        'e' to 'ᴇ',
        'f' to 'ꜰ',
        'g' to 'ɢ',
        'h' to 'ʜ',
        'i' to 'ɪ',
        'j' to 'ᴊ',
        'k' to 'ᴋ',
        'l' to 'ʟ',
        'm' to 'ᴍ',
        'n' to 'ɴ',
        'o' to 'ᴏ',
        'p' to 'ᴘ',
        'q' to 'ǫ',
        'r' to 'ʀ',
        's' to 'ꜱ',
        't' to 'ᴛ',
        'u' to 'ᴜ',
        'v' to 'ᴠ',
        'w' to 'ᴡ',
        'x' to 'x',
        'y' to 'ʏ',
        'z' to 'ᴢ'
    )

    private val styledCodePoints = HashSet<Int>(512)
    private val styledToPlainMap = HashMap<Int, Char>(512)

    init {
        val samplePool = ('A'..'Z') + ('a'..'z') + ('0'..'9')
        for (font in HilmUnicodeFont.values()) {
            if (font == HilmUnicodeFont.NORMAL) continue
            for (ch in samplePool) {
                val styledCp = mapAsciiCodePoint(ch.code, font)
                if (styledCp != ch.code && styledCp > 127) {
                    styledCodePoints.add(styledCp)
                    styledToPlainMap.putIfAbsent(styledCp, ch)
                }
            }
        }
    }

    fun isStyledCodePoint(cp: Int): Boolean {
        return styledCodePoints.contains(cp)
    }

    fun containsStyledUnicode(text: CharSequence): Boolean {
        var i = 0
        val len = text.length
        while (i < len) {
            val cp = Character.codePointAt(text, i)
            if (styledCodePoints.contains(cp)) return true
            i += Character.charCount(cp)
        }
        return false
    }

    fun toPlainText(input: CharSequence): String {
        if (input.isEmpty()) return ""
        if (!containsStyledUnicode(input)) return input.toString()
        val out = StringBuilder(input.length)
        var i = 0
        val len = input.length
        while (i < len) {
            val cp = Character.codePointAt(input, i)
            val plain = styledToPlainMap[cp]
            if (plain != null) {
                out.append(plain)
            } else {
                out.appendCodePoint(cp)
            }
            i += Character.charCount(cp)
        }
        return out.toString()
    }

    fun styleText(input: String, font: HilmUnicodeFont): String {
        if (font == HilmUnicodeFont.NORMAL || input.isEmpty()) return input

        // Compose any NFD sequences into NFC so accented characters (ã, õ, ç, á, ñ, etc.)
        // are evaluated as intact precomposed characters and preserved via fallback.
        val source = ensureNfcIfNonAscii(input)
        val out = StringBuilder(source.length * 2)
        var i = 0
        val len = source.length
        while (i < len) {
            val cp = Character.codePointAt(source, i)
            if (styledCodePoints.contains(cp)) {
                // Double-conversion guard: already-styled Unicode characters stay untouched.
                out.appendCodePoint(cp)
            } else {
                out.appendCodePoint(mapAsciiCodePoint(cp, font))
            }
            i += Character.charCount(cp)
        }
        return out.toString()
    }

    private fun ensureNfcIfNonAscii(input: String): String {
        var hasNonAscii = false
        for (i in input.indices) {
            if (input[i].code > 127) {
                hasNonAscii = true
                break
            }
        }
        if (!hasNonAscii) return input
        return if (Normalizer.isNormalized(input, Normalizer.Form.NFC)) {
            input
        } else {
            Normalizer.normalize(input, Normalizer.Form.NFC)
        }
    }

    private fun mapAsciiCodePoint(cp: Int, font: HilmUnicodeFont): Int {
        if (cp > 127) return cp
        val ch = cp.toChar()
        return when (font) {
            HilmUnicodeFont.NORMAL -> cp
            HilmUnicodeFont.SCRIPT -> mapScriptCodePoint(ch)
            HilmUnicodeFont.BOLD -> mapBoldCodePoint(ch)
            HilmUnicodeFont.SMALL_CAPS -> smallCapsMap[ch]?.code ?: cp
            HilmUnicodeFont.AESTHETIC -> mapAestheticCodePoint(ch)
            HilmUnicodeFont.FRAKTUR -> mapFrakturCodePoint(ch)
        }
    }

    private fun mapScriptCodePoint(ch: Char): Int {
        return when (ch) {
            'B' -> 0x212C
            'E' -> 0x2130
            'F' -> 0x2131
            'H' -> 0x210B
            'I' -> 0x2110
            'L' -> 0x2112
            'M' -> 0x2133
            'R' -> 0x211B
            'e' -> 0x212F
            'g' -> 0x210A
            'o' -> 0x2134
            in 'A'..'Z' -> 0x1D49C + (ch - 'A')
            in 'a'..'z' -> 0x1D4B6 + (ch - 'a')
            else -> ch.code
        }
    }

    private fun mapBoldCodePoint(ch: Char): Int {
        return when (ch) {
            in 'A'..'Z' -> 0x1D400 + (ch - 'A')
            in 'a'..'z' -> 0x1D41A + (ch - 'a')
            in '0'..'9' -> 0x1D7CE + (ch - '0')
            else -> ch.code
        }
    }

    private fun mapAestheticCodePoint(ch: Char): Int {
        return when (ch) {
            in 'A'..'Z' -> 0xFF21 + (ch - 'A')
            in 'a'..'z' -> 0xFF41 + (ch - 'a')
            in '0'..'9' -> 0xFF10 + (ch - '0')
            else -> ch.code
        }
    }

    private fun mapFrakturCodePoint(ch: Char): Int {
        return when (ch) {
            'C' -> 0x212D
            'H' -> 0x210C
            'I' -> 0x2111
            'R' -> 0x211C
            'Z' -> 0x2128
            in 'A'..'Z' -> 0x1D504 + (ch - 'A')
            in 'a'..'z' -> 0x1D51E + (ch - 'a')
            else -> ch.code
        }
    }
}
