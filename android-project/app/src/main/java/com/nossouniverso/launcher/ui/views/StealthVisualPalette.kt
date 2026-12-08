package com.nossouniverso.launcher.ui.views

import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter

/**
 * Shared color tokens and zero-allocation ColorFilters for Low-Power Stealth Mode:
 * - 40% glow/alpha attenuation (0.60f)
 * - Shifts electric blue (#0088FF / #66CCFF) toward cool stealth cyan (#4B9CB8 / #2F6E85)
 *   and warm standby amber (#B8863B) over true OLED #000000 backgrounds.
 */
object StealthVisualPalette {

    const val GLOW_INTENSITY_FACTOR = 0.60f

    val COLOR_STEALTH_CYAN = Color.parseColor("#4B9CB8")
    val COLOR_STEALTH_CYAN_DIM = Color.parseColor("#2F6E85")
    val COLOR_STEALTH_CYAN_SOFT = Color.parseColor("#7AB8CC")
    val COLOR_STEALTH_AMBER = Color.parseColor("#B8863B")
    val COLOR_OLED_BLACK = Color.BLACK

    /**
     * Attenuates bitmap neon glow by ~40% and cools blue hues slightly toward stealth cyan
     * while preserving metallic icon contrast on #000000 OLED surfaces.
     */
    val STEALTH_ICON_COLOR_FILTER: ColorMatrixColorFilter by lazy {
        val sat = ColorMatrix().apply { setSaturation(0.68f) }
        val scale = ColorMatrix(
            floatArrayOf(
                0.56f, 0f, 0f, 0f, 2f,
                0f, 0.64f, 0f, 0f, 4f,
                0f, 0f, 0.64f, 0f, 4f,
                0f, 0f, 0f, 1f, 0f
            )
        )
        sat.postConcat(scale)
        ColorMatrixColorFilter(sat)
    }

    val STEALTH_CURSOR_FILTER: PorterDuffColorFilter by lazy {
        PorterDuffColorFilter(COLOR_STEALTH_CYAN, PorterDuff.Mode.SRC_IN)
    }

    fun scaleAlpha(baseAlpha: Int, stealth: Boolean): Int {
        if (!stealth) return baseAlpha.coerceIn(0, 255)
        return (baseAlpha * GLOW_INTENSITY_FACTOR).toInt().coerceIn(0, 255)
    }
}
