package com.nossouniverso.launcher.ui.views

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Typeface
import android.os.Handler
import android.os.Looper
import android.util.AttributeSet
import android.view.View
import androidx.core.os.ConfigurationCompat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.max
import kotlin.math.min

/**
 * Custom chamfered tactical HUD Clock & Date telemetry blade.
 * Designed specifically for Nosso Universo HUD (not a standard TextView box).
 */
class HudClockWidgetView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    var panelOpacityPercent: Int = 78
        set(value) {
            field = value.coerceIn(25, 95)
            invalidate()
        }

    var lunaThemeMode: Boolean = false
        set(value) {
            if (field != value) {
                field = value
                invalidate()
            }
        }

    var mayaThemeMode: Boolean = false
        set(value) {
            if (field != value) {
                field = value
                invalidate()
            }
        }

    var irisThemeMode: Boolean = false
        set(value) {
            if (field != value) {
                field = value
                invalidate()
            }
        }

    var hagalelThemeMode: Boolean = false
        set(value) {
            if (field != value) {
                field = value
                invalidate()
            }
        }

    var auraQuartzThemeMode: Boolean = false
        set(value) {
            if (field != value) {
                field = value
                invalidate()
            }
        }

    var floraEtereaThemeMode: Boolean = false
        set(value) {
            if (field != value) {
                field = value
                invalidate()
            }
        }

    var kintsugiLunarThemeMode: Boolean = false
        set(value) {
            if (field != value) {
                field = value
                invalidate()
            }
        }

    var relojoariaAstralThemeMode: Boolean = false
        set(value) {
            if (field != value) {
                field = value
                invalidate()
            }
        }

    var customAccentEnabled: Boolean = false
        set(value) {
            if (field != value) {
                field = value
                invalidate()
            }
        }

    var customPrimaryColor: Int = Color.parseColor("#22D3EE")
        set(value) {
            if (field != value) {
                field = value
                invalidate()
            }
        }

    var customSecondaryColor: Int = Color.parseColor("#F59E0B")
        set(value) {
            if (field != value) {
                field = value
                invalidate()
            }
        }

    var glowIntensityPercent: Int = 68
        set(value) {
            field = value.coerceIn(0, 100)
            invalidate()
        }

    var stealthLowPowerMode: Boolean = false
        set(value) {
            if (field != value) {
                field = value
                invalidate()
            }
        }

    private val density = resources.displayMetrics.density
    private val framePath = Path()

    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeJoin = Paint.Join.MITER
    }
    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
    }
    private val accentPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.SQUARE
    }
    private val barFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val timePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        color = Color.parseColor("#F8FAFC")
    }
    private val secPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
    }
    private val datePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
    }
    private val subTagPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.create(Typeface.MONOSPACE, Typeface.NORMAL)
        color = Color.parseColor("#94A3B8")
    }

    private var displayLocale: Locale = resolveContextLocale()
    private var hmFormat = SimpleDateFormat("HH:mm", displayLocale)
    private var secFormat = SimpleDateFormat("ss", displayLocale)
    private var dayOfWeekFormat = SimpleDateFormat("EEE", displayLocale)
    private var dateMonthFormat = SimpleDateFormat("dd MMM", displayLocale)

    private var cachedHm = "00:00"
    private var cachedSec = "00"
    private var cachedSecondInt = 0
    private var cachedDayTag = "---"
    private var cachedDateTag = "01 JAN"

    private val tickHandler = Handler(Looper.getMainLooper())
    private var isTicking = false
    private val tickRunnable = object : Runnable {
        override fun run() {
            if (!isTicking) return
            updateClockStrings()
            invalidate()
            val delayMs = (1000L - (System.currentTimeMillis() % 1000L)).coerceIn(250L, 1000L)
            tickHandler.postDelayed(this, delayMs)
        }
    }

    init {
        isClickable = true
        isFocusable = true
        refreshLocale()
    }

    private fun resolveContextLocale(): Locale {
        val locales = ConfigurationCompat.getLocales(context.resources.configuration)
        return if (!locales.isEmpty) {
            locales[0] ?: Locale.getDefault()
        } else {
            Locale.getDefault()
        }
    }

    fun refreshLocale() {
        val target = resolveContextLocale()
        if (target != displayLocale) {
            displayLocale = target
            hmFormat = SimpleDateFormat("HH:mm", target)
            secFormat = SimpleDateFormat("ss", target)
            dayOfWeekFormat = SimpleDateFormat("EEE", target)
            dateMonthFormat = SimpleDateFormat("dd MMM", target)
        }
        updateClockStrings()
        invalidate()
    }

    private var isDesiredActive = false

    fun setActive(active: Boolean) {
        isDesiredActive = active
        syncTickState()
    }

    private fun syncTickState() {
        if (isDesiredActive && isAttachedToWindow && visibility == VISIBLE) {
            startTicking()
        } else {
            stopTicking()
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (visibility == VISIBLE) {
            refreshLocale()
        }
        syncTickState()
    }

    override fun onDetachedFromWindow() {
        stopTicking()
        super.onDetachedFromWindow()
    }

    override fun onVisibilityChanged(changedView: View, visibility: Int) {
        super.onVisibilityChanged(changedView, visibility)
        syncTickState()
    }

    private fun startTicking() {
        updateClockStrings()
        invalidate()
        if (isTicking) return
        isTicking = true
        tickHandler.removeCallbacks(tickRunnable)
        val delayMs = (1000L - (System.currentTimeMillis() % 1000L)).coerceIn(250L, 1000L)
        tickHandler.postDelayed(tickRunnable, delayMs)
    }

    private fun stopTicking() {
        isTicking = false
        tickHandler.removeCallbacks(tickRunnable)
    }

    private fun updateClockStrings() {
        val now = Date()
        cachedHm = hmFormat.format(now)
        cachedSec = secFormat.format(now)
        cachedSecondInt = cachedSec.toIntOrNull() ?: 0
        cachedDayTag = dayOfWeekFormat.format(now)
            .replace(".", "")
            .trim()
            .uppercase(displayLocale)
            .take(3)
        cachedDateTag = dateMonthFormat.format(now)
            .replace(".", "")
            .trim()
            .uppercase(displayLocale)
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val desiredH = (56f * density).toInt()
        val desiredW = (204f * density).toInt()
        val w = resolveSize(desiredW, widthMeasureSpec)
        val h = resolveSize(desiredH, heightMeasureSpec)
        setMeasuredDimension(w, h)
    }

    private fun primaryAccent(): Int = if (stealthLowPowerMode) {
        StealthVisualPalette.COLOR_STEALTH_CYAN
    } else when {
        customAccentEnabled -> customPrimaryColor
        hagalelThemeMode -> Color.parseColor("#FF6B00")
        auraQuartzThemeMode -> Color.parseColor("#F4A2B8")
        floraEtereaThemeMode -> Color.parseColor("#00F59B")
        kintsugiLunarThemeMode -> Color.parseColor("#E6B85C")
        relojoariaAstralThemeMode -> Color.parseColor("#F2D0A9")
        lunaThemeMode -> Color.parseColor("#00E5FF")
        mayaThemeMode -> Color.parseColor("#F5B942")
        irisThemeMode -> Color.parseColor("#22D3EE")
        else -> Color.parseColor("#22D3EE")
    }

    private fun secondaryAccent(): Int = if (stealthLowPowerMode) {
        StealthVisualPalette.COLOR_STEALTH_AMBER
    } else when {
        customAccentEnabled -> customSecondaryColor
        hagalelThemeMode -> Color.parseColor("#FF2E2E")
        auraQuartzThemeMode -> Color.parseColor("#E0AAFF")
        floraEtereaThemeMode -> Color.parseColor("#FF8A7A")
        kintsugiLunarThemeMode -> Color.parseColor("#F5F2EB")
        relojoariaAstralThemeMode -> Color.parseColor("#D8E2DC")
        lunaThemeMode -> Color.parseColor("#8B5CF6")
        mayaThemeMode -> Color.parseColor("#38BDF8")
        irisThemeMode -> Color.parseColor("#FB923C")
        else -> Color.parseColor("#F59E0B")
    }

    private fun withAlpha(color: Int, alpha: Int): Int {
        return Color.argb(alpha.coerceIn(0, 255), Color.red(color), Color.green(color), Color.blue(color))
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 8f || h <= 8f) return

        val pad = 2f * density
        val left = pad
        val top = pad
        val right = w - pad
        val bottom = h - pad
        val cham = min(11f * density, (bottom - top) * 0.28f)

        framePath.reset()
        if (floraEtereaThemeMode) {
            val majorR = min(15f * density, (bottom - top) * 0.42f)
            val minorR = min(7.5f * density, (bottom - top) * 0.22f)
            framePath.moveTo(left + majorR, top)
            framePath.lineTo(right - minorR, top)
            framePath.quadTo(right, top, right, top + minorR)
            framePath.lineTo(right, bottom - majorR)
            framePath.quadTo(right, bottom, right - majorR, bottom)
            framePath.lineTo(left + minorR, bottom)
            framePath.quadTo(left, bottom, left, bottom - minorR)
            framePath.lineTo(left, top + majorR)
            framePath.quadTo(left, top, left + majorR, top)
            framePath.close()
        } else {
            framePath.moveTo(left + cham, top)
            framePath.lineTo(right - cham * 0.45f, top)
            framePath.lineTo(right, top + cham * 0.45f)
            framePath.lineTo(right, bottom - cham)
            framePath.lineTo(right - cham, bottom)
            framePath.lineTo(left + cham * 0.45f, bottom)
            framePath.lineTo(left, bottom - cham * 0.45f)
            framePath.lineTo(left, top + cham)
            framePath.close()
        }

        val pri = primaryAccent()
        val sec = secondaryAccent()
        val baseGlowScale = if (customAccentEnabled) (glowIntensityPercent / 68f).coerceIn(0f, 1.55f) else 1f
        val glowScale = if (stealthLowPowerMode) {
            baseGlowScale * StealthVisualPalette.GLOW_INTENSITY_FACTOR
        } else {
            baseGlowScale
        }
        val fillAlpha = if (hagalelThemeMode || kintsugiLunarThemeMode || relojoariaAstralThemeMode) {
            ((panelOpacityPercent / 100f) * 224f).toInt().coerceIn(135, 238)
        } else {
            ((panelOpacityPercent / 100f) * 195f).toInt().coerceIn(72, 225)
        }
        fillPaint.color = when {
            stealthLowPowerMode -> StealthVisualPalette.COLOR_OLED_BLACK
            hagalelThemeMode -> Color.argb(fillAlpha, 13, 14, 18)
            kintsugiLunarThemeMode -> Color.argb(fillAlpha, 17, 17, 20)
            relojoariaAstralThemeMode -> Color.argb(fillAlpha, 11, 19, 43)
            auraQuartzThemeMode -> Color.argb(fillAlpha, 22, 13, 24)
            floraEtereaThemeMode -> Color.argb(fillAlpha, 7, 20, 16)
            mayaThemeMode -> Color.argb(fillAlpha, 14, 18, 28)
            irisThemeMode -> Color.argb(fillAlpha, 7, 16, 34)
            lunaThemeMode -> Color.argb(fillAlpha, 8, 14, 26)
            else -> Color.argb(fillAlpha, 7, 13, 22)
        }
        canvas.drawPath(framePath, fillPaint)

        // Subtle outer HUD glow (suppressed on Hagalel visor, Kintsugi porcelain, and Relojoaria Astral dial)
        if (!hagalelThemeMode && !kintsugiLunarThemeMode && !relojoariaAstralThemeMode) {
            glowPaint.color = withAlpha(pri, (42 * glowScale).toInt().coerceIn(0, 180))
            glowPaint.strokeWidth = 3.2f * density
            canvas.drawPath(framePath, glowPaint)
        }

        // Crisp tactical polygon stroke
        strokePaint.color = withAlpha(
            pri,
            if (hagalelThemeMode || kintsugiLunarThemeMode || relojoariaAstralThemeMode) 225 else StealthVisualPalette.scaleAlpha(195, stealthLowPowerMode)
        )
        strokePaint.strokeWidth = max(1f, (if (hagalelThemeMode) 1.35f else if (kintsugiLunarThemeMode) 1.2f else if (relojoariaAstralThemeMode) 1.05f else 1.15f) * density)
        canvas.drawPath(framePath, strokePaint)

        if (auraQuartzThemeMode && !stealthLowPowerMode) {
            accentPaint.color = Color.argb(92, 255, 240, 245)
            accentPaint.strokeWidth = 0.85f * density
            canvas.drawLine(left + cham * 1.1f, top + 1.5f * density, right - cham * 0.7f, top + 1.5f * density, accentPaint)
        } else if (floraEtereaThemeMode && !stealthLowPowerMode) {
            accentPaint.color = Color.argb(95, 255, 138, 122)
            accentPaint.strokeWidth = 0.9f * density
            canvas.drawLine(left + cham * 1.3f, top + 1.5f * density, right - cham * 0.9f, top + 1.5f * density, accentPaint)
        } else if (kintsugiLunarThemeMode && !stealthLowPowerMode) {
            accentPaint.color = Color.argb(205, 245, 242, 235)
            accentPaint.strokeWidth = 1.05f * density
            canvas.drawLine(left + cham, top, left, top + cham, accentPaint)
            canvas.drawLine(right, bottom - cham, right - cham, bottom, accentPaint)
        } else if (relojoariaAstralThemeMode && !stealthLowPowerMode) {
            accentPaint.color = Color.argb(205, 216, 226, 220)
            accentPaint.strokeWidth = 0.9f * density
            canvas.drawLine(left + cham, top, left, top + cham, accentPaint)
            canvas.drawLine(right, bottom - cham, right - cham, bottom, accentPaint)
            canvas.drawLine(right - 14f * density, top + 1.5f * density, right - 14f * density, top + 4.5f * density, accentPaint)
            canvas.drawLine(left + 14f * density, bottom - 4.5f * density, left + 14f * density, bottom - 1.5f * density, accentPaint)
        }

        // Top-left & bottom-right secondary accent telemetry brackets
        accentPaint.color = withAlpha(sec, 230)
        accentPaint.strokeWidth = max(1.4f, 1.7f * density)
        canvas.drawLine(left + cham * 0.9f, top + 0.5f * density, left + cham * 2.1f, top + 0.5f * density, accentPaint)
        canvas.drawLine(right - cham * 2.2f, bottom - 0.5f * density, right - cham * 0.9f, bottom - 0.5f * density, accentPaint)

        // Time readout on left
        val innerLeft = left + 12f * density
        timePaint.color = when {
            hagalelThemeMode -> Color.parseColor("#F4F6F9")
            auraQuartzThemeMode -> Color.parseColor("#FFF0F5")
            floraEtereaThemeMode -> Color.parseColor("#FFF8EE")
            kintsugiLunarThemeMode -> Color.parseColor("#F5F2EB")
            relojoariaAstralThemeMode -> Color.parseColor("#D8E2DC")
            else -> Color.parseColor("#F8FAFC")
        }
        timePaint.textSize = min(21f * density, h * 0.41f)
        val timeBaseline = top + (bottom - top) * 0.56f
        canvas.drawText(cachedHm, innerLeft, timeBaseline, timePaint)

        val hmWidth = timePaint.measureText(cachedHm)
        secPaint.textSize = 10f * density
        secPaint.color = pri
        canvas.drawText(cachedSec, innerLeft + hmWidth + 3.5f * density, timeBaseline - 7f * density, secPaint)

        // Slanted tactical separator
        val sepX = innerLeft + hmWidth + 21f * density
        accentPaint.color = withAlpha(pri, if (hagalelThemeMode || kintsugiLunarThemeMode || relojoariaAstralThemeMode) 165 else 115)
        accentPaint.strokeWidth = 1.1f * density
        canvas.drawLine(sepX + 4f * density, top + 10f * density, sepX - 3f * density, bottom - 12f * density, accentPaint)

        // Date & day tag on right
        val dateLeft = sepX + 9f * density
        datePaint.textSize = 10.5f * density
        datePaint.color = sec
        canvas.drawText(cachedDayTag, dateLeft, timeBaseline - 8.5f * density, datePaint)

        subTagPaint.color = when {
            hagalelThemeMode -> Color.parseColor("#B0B7C3")
            auraQuartzThemeMode -> Color.parseColor("#DFC4D6")
            floraEtereaThemeMode -> Color.parseColor("#A8C9BA")
            kintsugiLunarThemeMode -> Color.parseColor("#C9B282")
            relojoariaAstralThemeMode -> Color.parseColor("#B5946B")
            else -> Color.parseColor("#94A3B8")
        }
        subTagPaint.textSize = 10f * density
        canvas.drawText(cachedDateTag, dateLeft, timeBaseline + 3.5f * density, subTagPaint)

        // Segmented seconds sweep track along bottom
        val barTop = bottom - 6.5f * density
        val barH = 2.2f * density
        val trackLeft = innerLeft
        val trackRight = right - 12f * density
        val segCount = 12
        val gap = 2.2f * density
        val segW = ((trackRight - trackLeft) - gap * (segCount - 1)) / segCount
        val activeSegs = ((cachedSecondInt / 59f) * segCount).toInt().coerceIn(0, segCount)
        if (segW > 1f) {
            for (i in 0 until segCount) {
                val sx = trackLeft + i * (segW + gap)
                barFillPaint.color = if (i <= activeSegs) {
                    if (i == activeSegs) sec else withAlpha(pri, 210)
                } else {
                    withAlpha(pri, 42)
                }
                canvas.drawRect(sx, barTop, sx + segW, barTop + barH, barFillPaint)
            }
        }
    }
}
