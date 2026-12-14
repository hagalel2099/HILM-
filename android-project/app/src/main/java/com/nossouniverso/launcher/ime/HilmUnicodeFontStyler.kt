package com.nossouniverso.launcher.ime

import java.text.Normalizer

/**
 * Unicode styled text transformer and aesthetic symbol palette for the HILM keyboard.
 * Maps Latin letters (and digits where defined in Unicode blocks) without breaking
 * surrogate pairs, punctuation, or spacing.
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
    FRAKTUR("fraktur", "𝔉𝔯𝔞𝔨𝔱𝔲𝔯")
}

object HilmUnicodeFontStyler {

    val aestheticSymbols: List<String> = listOf(
        "✦",
        "♡",
        "✧",
        "❀",
        "⋆｡°✩"
    )

    private val diacriticRegex = Regex("\\p{InCombiningDiacriticalMarks}+")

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

    fun styleText(input: String, font: HilmUnicodeFont): String {
        if (font == HilmUnicodeFont.NORMAL || input.isEmpty()) return input
        val normalized = stripLatinDiacritics(input)
        val out = StringBuilder(normalized.length * 2)
        for (i in normalized.indices) {
            val ch = normalized[i]
            appendStyledChar(out, ch, font)
        }
        return out.toString()
    }

    private fun stripLatinDiacritics(input: String): String {
        var needsNormalize = false
        for (i in input.indices) {
            if (input[i].code > 127) {
                needsNormalize = true
                break
            }
        }
        if (!needsNormalize) return input
        val decomposed = Normalizer.normalize(input, Normalizer.Form.NFD)
        return diacriticRegex.replace(decomposed, "")
    }

    private fun appendStyledChar(out: StringBuilder, ch: Char, font: HilmUnicodeFont) {
        when (font) {
            HilmUnicodeFont.NORMAL -> out.append(ch)
            HilmUnicodeFont.SCRIPT -> appendScriptChar(out, ch)
            HilmUnicodeFont.BOLD -> appendBoldChar(out, ch)
            HilmUnicodeFont.SMALL_CAPS -> appendSmallCapsChar(out, ch)
            HilmUnicodeFont.AESTHETIC -> appendAestheticChar(out, ch)
            HilmUnicodeFont.FRAKTUR -> appendFrakturChar(out, ch)
        }
    }

    private fun appendScriptChar(out: StringBuilder, ch: Char) {
        when (ch) {
            'B' -> out.append('\u212C')
            'E' -> out.append('\u2130')
            'F' -> out.append('\u2131')
            'H' -> out.append('\u210B')
            'I' -> out.append('\u2110')
            'L' -> out.append('\u2112')
            'M' -> out.append('\u2133')
            'R' -> out.append('\u211B')
            'e' -> out.append('\u212F')
            'g' -> out.append('\u210A')
            'o' -> out.append('\u2134')
            in 'A'..'Z' -> out.appendCodePoint(0x1D49C + (ch - 'A'))
            in 'a'..'z' -> out.appendCodePoint(0x1D4B6 + (ch - 'a'))
            else -> out.append(ch)
        }
    }

    private fun appendBoldChar(out: StringBuilder, ch: Char) {
        when (ch) {
            in 'A'..'Z' -> out.appendCodePoint(0x1D400 + (ch - 'A'))
            in 'a'..'z' -> out.appendCodePoint(0x1D41A + (ch - 'a'))
            in '0'..'9' -> out.appendCodePoint(0x1D7CE + (ch - '0'))
            else -> out.append(ch)
        }
    }

    private fun appendSmallCapsChar(out: StringBuilder, ch: Char) {
        val mapped = smallCapsMap[ch]
        if (mapped != null) {
            out.append(mapped)
        } else {
            out.append(ch)
        }
    }

    private fun appendAestheticChar(out: StringBuilder, ch: Char) {
        when (ch) {
            in 'A'..'Z' -> out.append((0xFF21 + (ch - 'A')).toChar())
            in 'a'..'z' -> out.append((0xFF41 + (ch - 'a')).toChar())
            in '0'..'9' -> out.append((0xFF10 + (ch - '0')).toChar())
            else -> out.append(ch)
        }
    }

    private fun appendFrakturChar(out: StringBuilder, ch: Char) {
        when (ch) {
            'C' -> out.append('\u212D')
            'H' -> out.append('\u210C')
            'I' -> out.append('\u2111')
            'R' -> out.append('\u211C')
            'Z' -> out.append('\u2128')
            in 'A'..'Z' -> out.appendCodePoint(0x1D504 + (ch - 'A'))
            in 'a'..'z' -> out.appendCodePoint(0x1D51E + (ch - 'a'))
            else -> out.append(ch)
        }
    }
}
