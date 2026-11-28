package com.nossouniverso.launcher.ime

import android.graphics.Color
import com.nossouniverso.launcher.data.ShortcutStorage

data class HilmKeyboardPalette(
    val id: String,
    val badgeText: String,
    val backgroundTop: Int,
    val backgroundBottom: Int,
    val topBarBorder: Int,
    val keyFill: Int,
    val keySpecialFill: Int,
    val keyActionFill: Int,
    val keyPressedFill: Int,
    val keyBorder: Int,
    val keySpecialBorder: Int,
    val keyPressedBorder: Int,
    val accentPrimary: Int,
    val accentSecondary: Int,
    val textPrimary: Int,
    val textSecondary: Int,
    val actionTextColor: Int,
    val popupFill: Int,
    val popupBorder: Int,
    val popupHighlightFill: Int,
    val cornerRadiusDp: Float = 7.5f,
    val useMonospace: Boolean = false
)

object HilmKeyboardThemeProvider {

    fun forTheme(themeId: String): HilmKeyboardPalette {
        return when (themeId) {
            ShortcutStorage.THEME_LUNA -> lunaPalette()
            ShortcutStorage.THEME_MAYA -> mayaPalette()
            ShortcutStorage.KEYBOARD_STYLE_IRIS -> irisSolarPalette()
            ShortcutStorage.KEYBOARD_STYLE_OBSIDIAN -> obsidianStealthPalette()
            ShortcutStorage.KEYBOARD_STYLE_TRON -> hudTronPalette()
            ShortcutStorage.KEYBOARD_STYLE_TITANIUM -> titaniumLiquidPalette()
            ShortcutStorage.KEYBOARD_STYLE_TERMINAL -> terminalRetroPalette()
            else -> defaultHilmPalette()
        }
    }

    private fun defaultHilmPalette() = HilmKeyboardPalette(
        id = ShortcutStorage.THEME_DEFAULT,
        badgeText = "HILM · PT-BR",
        backgroundTop = Color.parseColor("#070D16"),
        backgroundBottom = Color.parseColor("#04070C"),
        topBarBorder = Color.parseColor("#6622D3EE"),
        keyFill = Color.parseColor("#111B2B"),
        keySpecialFill = Color.parseColor("#0C1524"),
        keyActionFill = Color.parseColor("#16324A"),
        keyPressedFill = Color.parseColor("#1B3B54"),
        keyBorder = Color.parseColor("#4D22D3EE"),
        keySpecialBorder = Color.parseColor("#45F59E0B"),
        keyPressedBorder = Color.parseColor("#FF22D3EE"),
        accentPrimary = Color.parseColor("#22D3EE"),
        accentSecondary = Color.parseColor("#F59E0B"),
        textPrimary = Color.parseColor("#F1F5F9"),
        textSecondary = Color.parseColor("#8FA4BD"),
        actionTextColor = Color.parseColor("#22D3EE"),
        popupFill = Color.parseColor("#132338"),
        popupBorder = Color.parseColor("#22D3EE"),
        popupHighlightFill = Color.parseColor("#22D3EE")
    )

    private fun lunaPalette() = HilmKeyboardPalette(
        id = ShortcutStorage.THEME_LUNA,
        badgeText = "LUNA · HOLO KEY",
        backgroundTop = Color.parseColor("#060913"),
        backgroundBottom = Color.parseColor("#030509"),
        topBarBorder = Color.parseColor("#7300E5FF"),
        keyFill = Color.parseColor("#0E172A"),
        keySpecialFill = Color.parseColor("#111329"),
        keyActionFill = Color.parseColor("#162E4E"),
        keyPressedFill = Color.parseColor("#1D335B"),
        keyBorder = Color.parseColor("#5200E5FF"),
        keySpecialBorder = Color.parseColor("#668B5CF6"),
        keyPressedBorder = Color.parseColor("#00E5FF"),
        accentPrimary = Color.parseColor("#00E5FF"),
        accentSecondary = Color.parseColor("#8B5CF6"),
        textPrimary = Color.parseColor("#D9F7FF"),
        textSecondary = Color.parseColor("#9BA8D9"),
        actionTextColor = Color.parseColor("#00E5FF"),
        popupFill = Color.parseColor("#131E3A"),
        popupBorder = Color.parseColor("#00E5FF"),
        popupHighlightFill = Color.parseColor("#8B5CF6")
    )

    private fun mayaPalette() = HilmKeyboardPalette(
        id = ShortcutStorage.THEME_MAYA,
        badgeText = "MAYA · CERAMIC KEY",
        backgroundTop = Color.parseColor("#0B0E14"),
        backgroundBottom = Color.parseColor("#07090E"),
        topBarBorder = Color.parseColor("#73F5B942"),
        keyFill = Color.parseColor("#151A25"),
        keySpecialFill = Color.parseColor("#1B1819"),
        keyActionFill = Color.parseColor("#193052"),
        keyPressedFill = Color.parseColor("#2B261C"),
        keyBorder = Color.parseColor("#52F5B942"),
        keySpecialBorder = Color.parseColor("#66C47A48"),
        keyPressedBorder = Color.parseColor("#F5B942"),
        accentPrimary = Color.parseColor("#F5B942"),
        accentSecondary = Color.parseColor("#38BDF8"),
        textPrimary = Color.parseColor("#FFE49E"),
        textSecondary = Color.parseColor("#C47A48"),
        actionTextColor = Color.parseColor("#38BDF8"),
        popupFill = Color.parseColor("#1D2230"),
        popupBorder = Color.parseColor("#F5B942"),
        popupHighlightFill = Color.parseColor("#F5B942")
    )

    private fun irisSolarPalette() = HilmKeyboardPalette(
        id = ShortcutStorage.KEYBOARD_STYLE_IRIS,
        badgeText = "ÍRIS · SOLAR KEY",
        backgroundTop = Color.parseColor("#0D0806"),
        backgroundBottom = Color.parseColor("#070403"),
        topBarBorder = Color.parseColor("#78EA580C"),
        keyFill = Color.parseColor("#18100C"),
        keySpecialFill = Color.parseColor("#120B08"),
        keyActionFill = Color.parseColor("#2F160A"),
        keyPressedFill = Color.parseColor("#3D1E0E"),
        keyBorder = Color.parseColor("#59EA580C"),
        keySpecialBorder = Color.parseColor("#66F59E0B"),
        keyPressedBorder = Color.parseColor("#FB923C"),
        accentPrimary = Color.parseColor("#FB923C"),
        accentSecondary = Color.parseColor("#F59E0B"),
        textPrimary = Color.parseColor("#FFF3E0"),
        textSecondary = Color.parseColor("#D69E73"),
        actionTextColor = Color.parseColor("#FBBF24"),
        popupFill = Color.parseColor("#24140D"),
        popupBorder = Color.parseColor("#FB923C"),
        popupHighlightFill = Color.parseColor("#F59E0B")
    )

    private fun obsidianStealthPalette() = HilmKeyboardPalette(
        id = ShortcutStorage.KEYBOARD_STYLE_OBSIDIAN,
        badgeText = "OBSIDIANA · OLED",
        backgroundTop = Color.parseColor("#000000"),
        backgroundBottom = Color.parseColor("#000000"),
        topBarBorder = Color.parseColor("#3394A3B8"),
        keyFill = Color.parseColor("#080A0D"),
        keySpecialFill = Color.parseColor("#040507"),
        keyActionFill = Color.parseColor("#0E1722"),
        keyPressedFill = Color.parseColor("#162330"),
        keyBorder = Color.parseColor("#2294A3B8"),
        keySpecialBorder = Color.parseColor("#2E22D3EE"),
        keyPressedBorder = Color.parseColor("#22D3EE"),
        accentPrimary = Color.parseColor("#22D3EE"),
        accentSecondary = Color.parseColor("#64748B"),
        textPrimary = Color.parseColor("#E2E8F0"),
        textSecondary = Color.parseColor("#64748B"),
        actionTextColor = Color.parseColor("#22D3EE"),
        popupFill = Color.parseColor("#0E131A"),
        popupBorder = Color.parseColor("#22D3EE"),
        popupHighlightFill = Color.parseColor("#22D3EE")
    )

    private fun hudTronPalette() = HilmKeyboardPalette(
        id = ShortcutStorage.KEYBOARD_STYLE_TRON,
        badgeText = "TRON · VETORIAL",
        backgroundTop = Color.parseColor("#030A0F"),
        backgroundBottom = Color.parseColor("#02060A"),
        topBarBorder = Color.parseColor("#9910B981"),
        keyFill = Color.parseColor("#05121A"),
        keySpecialFill = Color.parseColor("#040E14"),
        keyActionFill = Color.parseColor("#082924"),
        keyPressedFill = Color.parseColor("#0C3B34"),
        keyBorder = Color.parseColor("#8810B981"),
        keySpecialBorder = Color.parseColor("#8822D3EE"),
        keyPressedBorder = Color.parseColor("#34D399"),
        accentPrimary = Color.parseColor("#34D399"),
        accentSecondary = Color.parseColor("#22D3EE"),
        textPrimary = Color.parseColor("#D1FAE5"),
        textSecondary = Color.parseColor("#5EEAD4"),
        actionTextColor = Color.parseColor("#34D399"),
        popupFill = Color.parseColor("#071E26"),
        popupBorder = Color.parseColor("#34D399"),
        popupHighlightFill = Color.parseColor("#10B981"),
        cornerRadiusDp = 3.5f
    )

    private fun titaniumLiquidPalette() = HilmKeyboardPalette(
        id = ShortcutStorage.KEYBOARD_STYLE_TITANIUM,
        badgeText = "TITÂNIO · AÇO",
        backgroundTop = Color.parseColor("#0F131A"),
        backgroundBottom = Color.parseColor("#090C11"),
        topBarBorder = Color.parseColor("#66CBD5E1"),
        keyFill = Color.parseColor("#1B212C"),
        keySpecialFill = Color.parseColor("#141922"),
        keyActionFill = Color.parseColor("#1B314A"),
        keyPressedFill = Color.parseColor("#293446"),
        keyBorder = Color.parseColor("#59CBD5E1"),
        keySpecialBorder = Color.parseColor("#5994A3B8"),
        keyPressedBorder = Color.parseColor("#E2E8F0"),
        accentPrimary = Color.parseColor("#E2E8F0"),
        accentSecondary = Color.parseColor("#38BDF8"),
        textPrimary = Color.parseColor("#F8FAFC"),
        textSecondary = Color.parseColor("#94A3B8"),
        actionTextColor = Color.parseColor("#38BDF8"),
        popupFill = Color.parseColor("#222A38"),
        popupBorder = Color.parseColor("#CBD5E1"),
        popupHighlightFill = Color.parseColor("#38BDF8"),
        cornerRadiusDp = 6.5f
    )

    private fun terminalRetroPalette() = HilmKeyboardPalette(
        id = ShortcutStorage.KEYBOARD_STYLE_TERMINAL,
        badgeText = "TERM // PT-BR",
        backgroundTop = Color.parseColor("#040904"),
        backgroundBottom = Color.parseColor("#020502"),
        topBarBorder = Color.parseColor("#8822C55E"),
        keyFill = Color.parseColor("#081308"),
        keySpecialFill = Color.parseColor("#060E06"),
        keyActionFill = Color.parseColor("#0D2612"),
        keyPressedFill = Color.parseColor("#143D1C"),
        keyBorder = Color.parseColor("#6622C55E"),
        keySpecialBorder = Color.parseColor("#884ADE80"),
        keyPressedBorder = Color.parseColor("#4ADE80"),
        accentPrimary = Color.parseColor("#4ADE80"),
        accentSecondary = Color.parseColor("#22C55E"),
        textPrimary = Color.parseColor("#86EFAC"),
        textSecondary = Color.parseColor("#4ADE80"),
        actionTextColor = Color.parseColor("#4ADE80"),
        popupFill = Color.parseColor("#0B1C0D"),
        popupBorder = Color.parseColor("#4ADE80"),
        popupHighlightFill = Color.parseColor("#22C55E"),
        cornerRadiusDp = 3f,
        useMonospace = true
    )
}
