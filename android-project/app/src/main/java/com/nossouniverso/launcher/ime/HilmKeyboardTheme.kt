package com.nossouniverso.launcher.ime

import android.graphics.Color
import com.nossouniverso.launcher.data.ShortcutStorage

enum class HilmKeyShape {
    ROUNDED,
    CHAMFERED,
    PILL,
    SQUARE,
    UNDERLINE,
    HEXAGON,
    PIXEL
}

enum class HilmPressEffectKind {
    ORBITAL_GLOW,
    SOLAR_PULSE,
    TECH_SCAN,
    METALLIC_SHEEN,
    CRT_FLASH
}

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
    val surfaceHighlight: Int,
    val surfaceTopTint: Int,
    val innerShadowColor: Int,
    val dropShadowColor: Int,
    val pressGlowColor: Int,
    val pressEffectKind: HilmPressEffectKind,
    val cornerRadiusDp: Float = 7.5f,
    val useMonospace: Boolean = false,
    val defaultShape: HilmKeyShape = HilmKeyShape.ROUNDED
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
            ShortcutStorage.KEYBOARD_STYLE_HEX_HIVE -> hexHivePalette()
            ShortcutStorage.KEYBOARD_STYLE_PIXEL_8BIT -> pixel8BitPalette()
            else -> defaultHilmPalette()
        }
    }

    fun resolveShape(shapePref: String, palette: HilmKeyboardPalette): HilmKeyShape {
        return when (shapePref) {
            ShortcutStorage.KEY_SHAPE_ROUNDED -> HilmKeyShape.ROUNDED
            ShortcutStorage.KEY_SHAPE_CHAMFERED -> HilmKeyShape.CHAMFERED
            ShortcutStorage.KEY_SHAPE_PILL -> HilmKeyShape.PILL
            ShortcutStorage.KEY_SHAPE_SQUARE -> HilmKeyShape.SQUARE
            ShortcutStorage.KEY_SHAPE_UNDERLINE -> HilmKeyShape.UNDERLINE
            ShortcutStorage.KEY_SHAPE_HEXAGON -> HilmKeyShape.HEXAGON
            ShortcutStorage.KEY_SHAPE_PIXEL -> HilmKeyShape.PIXEL
            else -> palette.defaultShape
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
        popupHighlightFill = Color.parseColor("#22D3EE"),
        surfaceHighlight = Color.parseColor("#40BAE6FD"),
        surfaceTopTint = Color.parseColor("#1838BDF8"),
        innerShadowColor = Color.parseColor("#9902050A"),
        dropShadowColor = Color.parseColor("#AA010307"),
        pressGlowColor = Color.parseColor("#9922D3EE"),
        pressEffectKind = HilmPressEffectKind.ORBITAL_GLOW,
        defaultShape = HilmKeyShape.ROUNDED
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
        popupHighlightFill = Color.parseColor("#8B5CF6"),
        surfaceHighlight = Color.parseColor("#4867E8F9"),
        surfaceTopTint = Color.parseColor("#1A8B5CF6"),
        innerShadowColor = Color.parseColor("#9E02030C"),
        dropShadowColor = Color.parseColor("#B0010208"),
        pressGlowColor = Color.parseColor("#8C00E5FF"),
        pressEffectKind = HilmPressEffectKind.ORBITAL_GLOW,
        defaultShape = HilmKeyShape.PILL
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
        popupHighlightFill = Color.parseColor("#F5B942"),
        surfaceHighlight = Color.parseColor("#4DFDE68A"),
        surfaceTopTint = Color.parseColor("#1AF5B942"),
        innerShadowColor = Color.parseColor("#A6040508"),
        dropShadowColor = Color.parseColor("#B5020306"),
        pressGlowColor = Color.parseColor("#99F5B942"),
        pressEffectKind = HilmPressEffectKind.TECH_SCAN,
        defaultShape = HilmKeyShape.CHAMFERED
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
        popupHighlightFill = Color.parseColor("#F59E0B"),
        surfaceHighlight = Color.parseColor("#4DFDBA74"),
        surfaceTopTint = Color.parseColor("#1EF59E0B"),
        innerShadowColor = Color.parseColor("#A8050201"),
        dropShadowColor = Color.parseColor("#B8020100"),
        pressGlowColor = Color.parseColor("#A8F59E0B"),
        pressEffectKind = HilmPressEffectKind.SOLAR_PULSE,
        defaultShape = HilmKeyShape.PILL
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
        keyBorder = Color.parseColor("#3894A3B8"),
        keySpecialBorder = Color.parseColor("#4D22D3EE"),
        keyPressedBorder = Color.parseColor("#22D3EE"),
        accentPrimary = Color.parseColor("#22D3EE"),
        accentSecondary = Color.parseColor("#64748B"),
        textPrimary = Color.parseColor("#E2E8F0"),
        textSecondary = Color.parseColor("#64748B"),
        actionTextColor = Color.parseColor("#22D3EE"),
        popupFill = Color.parseColor("#0E131A"),
        popupBorder = Color.parseColor("#22D3EE"),
        popupHighlightFill = Color.parseColor("#22D3EE"),
        surfaceHighlight = Color.parseColor("#2E94A3B8"),
        surfaceTopTint = Color.parseColor("#0F64748B"),
        innerShadowColor = Color.parseColor("#B3000000"),
        dropShadowColor = Color.parseColor("#80000000"),
        pressGlowColor = Color.parseColor("#6622D3EE"),
        pressEffectKind = HilmPressEffectKind.CRT_FLASH,
        defaultShape = HilmKeyShape.UNDERLINE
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
        surfaceHighlight = Color.parseColor("#556EE7B7"),
        surfaceTopTint = Color.parseColor("#1C10B981"),
        innerShadowColor = Color.parseColor("#A6010508"),
        dropShadowColor = Color.parseColor("#B0010305"),
        pressGlowColor = Color.parseColor("#9E34D399"),
        pressEffectKind = HilmPressEffectKind.TECH_SCAN,
        cornerRadiusDp = 3.5f,
        defaultShape = HilmKeyShape.CHAMFERED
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
        keyPressedFill = Color.parseColor("#2B374B"),
        keyBorder = Color.parseColor("#66CBD5E1"),
        keySpecialBorder = Color.parseColor("#5E94A3B8"),
        keyPressedBorder = Color.parseColor("#F1F5F9"),
        accentPrimary = Color.parseColor("#E2E8F0"),
        accentSecondary = Color.parseColor("#38BDF8"),
        textPrimary = Color.parseColor("#F8FAFC"),
        textSecondary = Color.parseColor("#94A3B8"),
        actionTextColor = Color.parseColor("#38BDF8"),
        popupFill = Color.parseColor("#222A38"),
        popupBorder = Color.parseColor("#CBD5E1"),
        popupHighlightFill = Color.parseColor("#38BDF8"),
        surfaceHighlight = Color.parseColor("#78F8FAFC"),
        surfaceTopTint = Color.parseColor("#2AE2E8F0"),
        innerShadowColor = Color.parseColor("#BD06080C"),
        dropShadowColor = Color.parseColor("#C4030508"),
        pressGlowColor = Color.parseColor("#99E2E8F0"),
        pressEffectKind = HilmPressEffectKind.METALLIC_SHEEN,
        cornerRadiusDp = 6.5f,
        defaultShape = HilmKeyShape.SQUARE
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
        surfaceHighlight = Color.parseColor("#4886EFAC"),
        surfaceTopTint = Color.parseColor("#1822C55E"),
        innerShadowColor = Color.parseColor("#AD010401"),
        dropShadowColor = Color.parseColor("#B0000200"),
        pressGlowColor = Color.parseColor("#8C4ADE80"),
        pressEffectKind = HilmPressEffectKind.CRT_FLASH,
        cornerRadiusDp = 3f,
        useMonospace = true,
        defaultShape = HilmKeyShape.SQUARE
    )

    private fun hexHivePalette() = HilmKeyboardPalette(
        id = ShortcutStorage.KEYBOARD_STYLE_HEX_HIVE,
        badgeText = "COLMEIA · HEX",
        backgroundTop = Color.parseColor("#0B0904"),
        backgroundBottom = Color.parseColor("#050402"),
        topBarBorder = Color.parseColor("#88F59E0B"),
        keyFill = Color.parseColor("#181209"),
        keySpecialFill = Color.parseColor("#120D05"),
        keyActionFill = Color.parseColor("#3B2408"),
        keyPressedFill = Color.parseColor("#4C2F0A"),
        keyBorder = Color.parseColor("#73F59E0B"),
        keySpecialBorder = Color.parseColor("#66D97706"),
        keyPressedBorder = Color.parseColor("#FDE047"),
        accentPrimary = Color.parseColor("#FBBF24"),
        accentSecondary = Color.parseColor("#F59E0B"),
        textPrimary = Color.parseColor("#FEF3C7"),
        textSecondary = Color.parseColor("#D99B4E"),
        actionTextColor = Color.parseColor("#FDE047"),
        popupFill = Color.parseColor("#24190A"),
        popupBorder = Color.parseColor("#FBBF24"),
        popupHighlightFill = Color.parseColor("#F59E0B"),
        surfaceHighlight = Color.parseColor("#5CFDE68A"),
        surfaceTopTint = Color.parseColor("#22F59E0B"),
        innerShadowColor = Color.parseColor("#AD050300"),
        dropShadowColor = Color.parseColor("#B8020100"),
        pressGlowColor = Color.parseColor("#A6FBBF24"),
        pressEffectKind = HilmPressEffectKind.SOLAR_PULSE,
        cornerRadiusDp = 4f,
        defaultShape = HilmKeyShape.HEXAGON
    )

    private fun pixel8BitPalette() = HilmKeyboardPalette(
        id = ShortcutStorage.KEYBOARD_STYLE_PIXEL_8BIT,
        badgeText = "8-BIT · PIXEL",
        backgroundTop = Color.parseColor("#0D0A1A"),
        backgroundBottom = Color.parseColor("#070510"),
        topBarBorder = Color.parseColor("#99EC4899"),
        keyFill = Color.parseColor("#1B1536"),
        keySpecialFill = Color.parseColor("#251842"),
        keyActionFill = Color.parseColor("#3B1C54"),
        keyPressedFill = Color.parseColor("#4F2570"),
        keyBorder = Color.parseColor("#8838BDF8"),
        keySpecialBorder = Color.parseColor("#88EC4899"),
        keyPressedBorder = Color.parseColor("#FACC15"),
        accentPrimary = Color.parseColor("#FACC15"),
        accentSecondary = Color.parseColor("#EC4899"),
        textPrimary = Color.parseColor("#F8FAFC"),
        textSecondary = Color.parseColor("#7DD3FC"),
        actionTextColor = Color.parseColor("#FACC15"),
        popupFill = Color.parseColor("#231947"),
        popupBorder = Color.parseColor("#FACC15"),
        popupHighlightFill = Color.parseColor("#EC4899"),
        surfaceHighlight = Color.parseColor("#6693C5FD"),
        surfaceTopTint = Color.parseColor("#2238BDF8"),
        innerShadowColor = Color.parseColor("#BD05030D"),
        dropShadowColor = Color.parseColor("#CC020108"),
        pressGlowColor = Color.parseColor("#A6FACC15"),
        pressEffectKind = HilmPressEffectKind.CRT_FLASH,
        cornerRadiusDp = 0f,
        useMonospace = true,
        defaultShape = HilmKeyShape.PIXEL
    )
}
