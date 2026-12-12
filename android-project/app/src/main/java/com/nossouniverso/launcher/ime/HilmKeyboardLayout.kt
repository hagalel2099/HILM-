package com.nossouniverso.launcher.ime

import com.nossouniverso.launcher.i18n.HilmLanguageId

enum class KeyboardMode {
    ALPHA,
    SYMBOLS_1,
    SYMBOLS_2,
    NUMERIC
}

enum class ShiftState {
    OFF,
    SHIFTED,
    CAPS_LOCK
}

sealed class KeyAction {
    data class Character(val value: String) : KeyAction()
    object Shift : KeyAction()
    object Backspace : KeyAction()
    object ToggleSymbols : KeyAction()
    object ToggleAltSymbols : KeyAction()
    object Space : KeyAction()
    object Enter : KeyAction()
}

data class KeyboardKey(
    val label: String,
    val altHint: String? = null,
    val action: KeyAction,
    val weight: Float = 1f,
    val isSpecial: Boolean = false,
    val isAction: Boolean = false,
    val longPressVariants: List<String> = emptyList()
)

object HilmKeyboardLayoutBuilder {

    fun buildRows(
        mode: KeyboardMode,
        shiftState: ShiftState,
        enterLabel: String,
        language: HilmLanguageId = HilmLanguageId.PT_BR,
        spaceLabel: String = "ESPAÇO",
        showDedicatedCedilla: Boolean = false
    ): List<List<KeyboardKey>> {
        return when (mode) {
            KeyboardMode.ALPHA -> buildAlphaRows(
                shiftState = shiftState,
                enterLabel = enterLabel,
                language = language,
                spaceLabel = spaceLabel,
                showDedicatedCedilla = showDedicatedCedilla
            )
            KeyboardMode.SYMBOLS_1 -> buildSymbols1Rows(enterLabel, language, spaceLabel)
            KeyboardMode.SYMBOLS_2 -> buildSymbols2Rows(enterLabel, spaceLabel)
            KeyboardMode.NUMERIC -> buildNumericRows(enterLabel)
        }
    }

    private fun buildAlphaRows(
        shiftState: ShiftState,
        enterLabel: String,
        language: HilmLanguageId,
        spaceLabel: String,
        showDedicatedCedilla: Boolean
    ): List<List<KeyboardKey>> {
        val upper = shiftState != ShiftState.OFF
        fun ch(lower: String): String = if (upper) lower.uppercase(language.locale) else lower
        fun variants(list: List<String>): List<String> =
            if (upper) list.map { it.uppercase(language.locale) } else list

        val row1 = when (language) {
            HilmLanguageId.EN_US -> listOf(
                key(ch("q"), "1", variants(listOf("1"))),
                key(ch("w"), "2", variants(listOf("2"))),
                key(ch("e"), "3", variants(listOf("3", "é", "è", "ê", "ë"))),
                key(ch("r"), "4", variants(listOf("4"))),
                key(ch("t"), "5", variants(listOf("5"))),
                key(ch("y"), "6", variants(listOf("6"))),
                key(ch("u"), "7", variants(listOf("7", "ú", "ü", "ù", "û"))),
                key(ch("i"), "8", variants(listOf("8", "í", "î", "ì", "ï"))),
                key(ch("o"), "9", variants(listOf("9", "ó", "ô", "ò", "ö"))),
                key(ch("p"), "0", variants(listOf("0")))
            )
            HilmLanguageId.ES -> listOf(
                key(ch("q"), "1", variants(listOf("1"))),
                key(ch("w"), "2", variants(listOf("2"))),
                key(ch("e"), "3", variants(listOf("3", "é", "è", "ê", "ë"))),
                key(ch("r"), "4", variants(listOf("4"))),
                key(ch("t"), "5", variants(listOf("5"))),
                key(ch("y"), "6", variants(listOf("6"))),
                key(ch("u"), "7", variants(listOf("7", "ú", "ü", "ù", "û"))),
                key(ch("i"), "8", variants(listOf("8", "í", "ï", "ì", "î"))),
                key(ch("o"), "9", variants(listOf("9", "ó", "ò", "ô", "ö"))),
                key(ch("p"), "0", variants(listOf("0")))
            )
            HilmLanguageId.PT_BR, HilmLanguageId.SYSTEM -> listOf(
                key(ch("q"), "1", variants(listOf("1"))),
                key(ch("w"), "2", variants(listOf("2"))),
                key(ch("e"), "3", variants(listOf("3", "é", "ê", "è", "ë"))),
                key(ch("r"), "4", variants(listOf("4"))),
                key(ch("t"), "5", variants(listOf("5"))),
                key(ch("y"), "6", variants(listOf("6"))),
                key(ch("u"), "7", variants(listOf("7", "ú", "ü", "ù", "û"))),
                key(ch("i"), "8", variants(listOf("8", "í", "î", "ì", "ï"))),
                key(ch("o"), "9", variants(listOf("9", "ó", "ô", "õ", "ò", "ö"))),
                key(ch("p"), "0", variants(listOf("0")))
            )
        }

        val row2Base = when (language) {
            HilmLanguageId.EN_US -> listOf(
                key(ch("a"), null, variants(listOf("á", "à", "â", "ä", "ã"))),
                key(ch("s"), null, variants(listOf("$", "ß"))),
                key(ch("d")),
                key(ch("f")),
                key(ch("g")),
                key(ch("h")),
                key(ch("j")),
                key(ch("k")),
                key(ch("l"))
            )
            HilmLanguageId.ES -> listOf(
                key(ch("a"), null, variants(listOf("á", "à", "â", "ä"))),
                key(ch("s"), null, variants(listOf("$", "§"))),
                key(ch("d")),
                key(ch("f")),
                key(ch("g")),
                key(ch("h")),
                key(ch("j")),
                key(ch("k")),
                key(ch("l")),
                key(ch("ñ"), null, variants(listOf("n", "ñ")))
            )
            HilmLanguageId.PT_BR, HilmLanguageId.SYSTEM -> listOf(
                key(ch("a"), null, variants(listOf("á", "à", "â", "ã", "ä"))),
                key(ch("s"), null, variants(listOf("$", "§"))),
                key(ch("d")),
                key(ch("f")),
                key(ch("g")),
                key(ch("h")),
                key(ch("j")),
                key(ch("k")),
                key(ch("l"))
            )
        }
        val row2 = if (showDedicatedCedilla && language != HilmLanguageId.ES) {
            row2Base + key(ch("ç"), null, if (upper) listOf("Ç", "ç", "C") else listOf("ç", "Ç", "c"))
        } else {
            row2Base
        }

        val shiftLabel = when (shiftState) {
            ShiftState.OFF -> "⇧"
            ShiftState.SHIFTED -> "⬆"
            ShiftState.CAPS_LOCK -> "⇪"
        }

        val cVariants = if (upper) listOf("Ç", "ç") else listOf("ç", "Ç")
        val cAltHint = if (!showDedicatedCedilla && language != HilmLanguageId.ES) ch("ç") else null

        val row3 = listOf(
            KeyboardKey(
                label = shiftLabel,
                action = KeyAction.Shift,
                weight = 1.5f,
                isSpecial = true
            ),
            key(ch("z")),
            key(ch("x")),
            key(ch("c"), cAltHint, cVariants),
            key(ch("v")),
            key(ch("b")),
            key(ch("n"), null, variants(listOf("ñ"))),
            key(ch("m")),
            KeyboardKey(
                label = "⌫",
                action = KeyAction.Backspace,
                weight = 1.5f,
                isSpecial = true
            )
        )

        val commaAltHint = when (language) {
            HilmLanguageId.EN_US -> "'"
            HilmLanguageId.ES -> "¿"
            HilmLanguageId.PT_BR, HilmLanguageId.SYSTEM -> "?"
        }
        val commaVariants = when (language) {
            HilmLanguageId.EN_US -> listOf("'", "?", "!", ";", ":")
            HilmLanguageId.ES -> listOf("¿", "?", "¡", "!", ";", ":")
            HilmLanguageId.PT_BR, HilmLanguageId.SYSTEM -> listOf("?", "!", ";", ":")
        }

        val row4 = listOf(
            KeyboardKey(
                label = "?123",
                action = KeyAction.ToggleSymbols,
                weight = 1.5f,
                isSpecial = true
            ),
            KeyboardKey(
                label = ",",
                altHint = commaAltHint,
                action = KeyAction.Character(","),
                weight = 1.0f,
                longPressVariants = commaVariants
            ),
            KeyboardKey(
                label = spaceLabel,
                action = KeyAction.Space,
                weight = 5.0f,
                isSpecial = true
            ),
            KeyboardKey(
                label = ".",
                altHint = "/",
                action = KeyAction.Character("."),
                weight = 1.0f,
                longPressVariants = listOf("/", "-", "_", "@", "…")
            ),
            KeyboardKey(
                label = enterLabel,
                action = KeyAction.Enter,
                weight = 1.5f,
                isAction = true
            )
        )

        return listOf(row1, row2, row3, row4)
    }

    private fun buildSymbols1Rows(
        enterLabel: String,
        language: HilmLanguageId,
        spaceLabel: String
    ): List<List<KeyboardKey>> {
        val currencySymbol = when (language) {
            HilmLanguageId.EN_US -> "$"
            HilmLanguageId.ES -> "€"
            HilmLanguageId.PT_BR, HilmLanguageId.SYSTEM -> "R$"
        }
        val row1 = listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "0").map { key(it) }
        val row2 = listOf("@", "#", currencySymbol, "_", "&", "-", "+", "(", ")", "/").map { key(it) }
        val exclKey = if (language == HilmLanguageId.ES) {
            key("!", altHint = "¡", variants = listOf("¡"))
        } else {
            key("!")
        }
        val questKey = if (language == HilmLanguageId.ES) {
            key("?", altHint = "¿", variants = listOf("¿"))
        } else {
            key("?")
        }
        val row3 = listOf(
            KeyboardKey(
                label = "=\\<",
                action = KeyAction.ToggleAltSymbols,
                weight = 1.5f,
                isSpecial = true
            ),
            key("*"),
            key("\""),
            key("'"),
            key(":"),
            key(";"),
            exclKey,
            questKey,
            KeyboardKey(
                label = "⌫",
                action = KeyAction.Backspace,
                weight = 1.5f,
                isSpecial = true
            )
        )
        val row4 = listOf(
            KeyboardKey(
                label = "ABC",
                action = KeyAction.ToggleSymbols,
                weight = 1.5f,
                isSpecial = true
            ),
            key(","),
            KeyboardKey(
                label = spaceLabel,
                action = KeyAction.Space,
                weight = 5.0f,
                isSpecial = true
            ),
            key("."),
            KeyboardKey(
                label = enterLabel,
                action = KeyAction.Enter,
                weight = 1.5f,
                isAction = true
            )
        )
        return listOf(row1, row2, row3, row4)
    }

    private fun buildSymbols2Rows(enterLabel: String, spaceLabel: String): List<List<KeyboardKey>> {
        val row1 = listOf("~", "`", "|", "•", "√", "π", "÷", "×", "¶", "Δ").map { key(it) }
        val row2 = listOf("£", "€", "¥", "¢", "^", "°", "=", "{", "}", "\\").map { key(it) }
        val row3 = listOf(
            KeyboardKey(
                label = "?123",
                action = KeyAction.ToggleAltSymbols,
                weight = 1.5f,
                isSpecial = true
            ),
            key("%"),
            key("©"),
            key("®"),
            key("™"),
            key("✓"),
            key("["),
            key("]"),
            KeyboardKey(
                label = "⌫",
                action = KeyAction.Backspace,
                weight = 1.5f,
                isSpecial = true
            )
        )
        val row4 = listOf(
            KeyboardKey(
                label = "ABC",
                action = KeyAction.ToggleSymbols,
                weight = 1.5f,
                isSpecial = true
            ),
            key("<"),
            KeyboardKey(
                label = spaceLabel,
                action = KeyAction.Space,
                weight = 5.0f,
                isSpecial = true
            ),
            key(">"),
            KeyboardKey(
                label = enterLabel,
                action = KeyAction.Enter,
                weight = 1.5f,
                isAction = true
            )
        )
        return listOf(row1, row2, row3, row4)
    }

    private fun buildNumericRows(enterLabel: String): List<List<KeyboardKey>> {
        val row1 = listOf(
            key("1", weight = 2.5f),
            key("2", weight = 2.5f),
            key("3", weight = 2.5f),
            key("-", weight = 2.5f, isSpecial = true)
        )
        val row2 = listOf(
            key("4", weight = 2.5f),
            key("5", weight = 2.5f),
            key("6", weight = 2.5f),
            key("+", weight = 2.5f, isSpecial = true)
        )
        val row3 = listOf(
            key("7", weight = 2.5f),
            key("8", weight = 2.5f),
            key("9", weight = 2.5f),
            KeyboardKey(
                label = "⌫",
                action = KeyAction.Backspace,
                weight = 2.5f,
                isSpecial = true
            )
        )
        val row4 = listOf(
            KeyboardKey(
                label = "ABC",
                action = KeyAction.ToggleSymbols,
                weight = 2.5f,
                isSpecial = true
            ),
            key("0", weight = 2.5f),
            key(".", altHint = ",", weight = 2.5f, variants = listOf(",", "*", "#")),
            KeyboardKey(
                label = enterLabel,
                action = KeyAction.Enter,
                weight = 2.5f,
                isAction = true
            )
        )
        return listOf(row1, row2, row3, row4)
    }

    private fun key(
        char: String,
        altHint: String? = null,
        variants: List<String> = emptyList(),
        weight: Float = 1f,
        isSpecial: Boolean = false
    ) = KeyboardKey(
        label = char,
        altHint = altHint,
        action = KeyAction.Character(char),
        weight = weight,
        isSpecial = isSpecial,
        longPressVariants = variants
    )
}
