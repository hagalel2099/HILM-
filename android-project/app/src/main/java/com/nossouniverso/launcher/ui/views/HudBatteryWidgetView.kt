package com.nossouniverso.launcher.ui.views

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Typeface
import android.os.Build
import android.provider.Settings
import android.util.AttributeSet
import android.view.View
import android.view.animation.LinearInterpolator
import com.nossouniverso.launcher.R
import kotlin.math.max
import kotlin.math.min

/**
 * Custom aerospace capacitor energy-cell HUD widget for Battery telemetry.
 */
class HudBatteryWidgetView @JvmOverloads constructor(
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
                syncChargeAnimator()
                invalidate()
            }
        }

    private var batteryPercent: Int = 100
    private var isCharging: Boolean = false
    private var tempC: Float? = null
    private var chargePhase: Float = 0f
    private var chargeAnimator: ValueAnimator? = null

    private val density = resources.displayMetrics.density
    private val framePath = Path()
    private val cellPath = Path()

    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeJoin = Paint.Join.MITER
    }
    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val barPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val pctPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        color = Color.parseColor("#F8FAFC")
    }
    private val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
    }

    init {
        isClickable = true
        isFocusable = true
    }

    fun updateTelemetry(percent: Int, charging: Boolean, temperatureC: Float? = null) {
        val cleanPct = percent.coerceIn(0, 100)
        val changed = batteryPercent != cleanPct || isCharging != charging || tempC != temperatureC
        batteryPercent = cleanPct
        isCharging = charging
        tempC = temperatureC
        syncChargeAnimator()
        if (changed) invalidate()
    }

    private fun isReducedMotionEnabled(): Boolean {
        val scale = try {
            Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
        } catch (_: Exception) {
            1f
        }
        val sys = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            !ValueAnimator.areAnimatorsEnabled()
        } else {
            false
        }
        return scale == 0f || sys
    }

    private fun syncChargeAnimator() {
        val shouldRun = !stealthLowPowerMode &&
            isAttachedToWindow &&
            visibility == VISIBLE &&
            isCharging &&
            !isReducedMotionEnabled()
        if (shouldRun) {
            if (chargeAnimator == null) {
                chargeAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
                    duration = 1600L
                    repeatCount = ValueAnimator.INFINITE
                    interpolator = LinearInterpolator()
                    addUpdateListener { anim ->
                        chargePhase = anim.animatedValue as Float
                        invalidate()
                    }
                    start()
                }
            }
        } else {
            chargeAnimator?.cancel()
            chargeAnimator = null
            chargePhase = 0f
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        syncChargeAnimator()
    }

    override fun onDetachedFromWindow() {
        chargeAnimator?.cancel()
        chargeAnimator = null
        super.onDetachedFromWindow()
    }

    override fun onVisibilityChanged(changedView: View, visibility: Int) {
        super.onVisibilityChanged(changedView, visibility)
        syncChargeAnimator()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val desiredW = (118f * density).toInt()
        val desiredH = (56f * density).toInt()
        setMeasuredDimension(
            resolveSize(desiredW, widthMeasureSpec),
            resolveSize(desiredH, heightMeasureSpec)
        )
    }

    private fun primaryAccent(): Int = when {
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

    private fun secondaryAccent(): Int = when {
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
        val cham = min(10f * density, (bottom - top) * 0.26f)

        framePath.reset()
        if (floraEtereaThemeMode) {
            val majorR = min(15f * density, (bottom - top) * 0.42f)
            val minorR = min(7.5f * density, (bottom - top) * 0.22f)
            framePath.moveTo(left + minorR, top)
            framePath.lineTo(right - majorR, top)
            framePath.quadTo(right, top, right, top + majorR)
            framePath.lineTo(right, bottom - minorR)
            framePath.quadTo(right, bottom, right - minorR, bottom)
            framePath.lineTo(left + majorR, bottom)
            framePath.quadTo(left, bottom, left, bottom - majorR)
            framePath.lineTo(left, top + minorR)
            framePath.quadTo(left, top, left + minorR, top)
            framePath.close()
        } else {
            framePath.moveTo(left + cham * 0.45f, top)
            framePath.lineTo(right - cham, top)
            framePath.lineTo(right, top + cham)
            framePath.lineTo(right, bottom - cham * 0.45f)
            framePath.lineTo(right - cham * 0.45f, bottom)
            framePath.lineTo(left + cham, bottom)
            framePath.lineTo(left, bottom - cham)
            framePath.lineTo(left, top + cham * 0.45f)
            framePath.close()
        }

        val pri = if (stealthLowPowerMode) StealthVisualPalette.COLOR_STEALTH_CYAN else primaryAccent()
        val sec = if (stealthLowPowerMode) StealthVisualPalette.COLOR_STEALTH_AMBER else secondaryAccent()
        val stateColor = when {
            stealthLowPowerMode && batteryPercent < 20 -> StealthVisualPalette.COLOR_STEALTH_AMBER
            stealthLowPowerMode -> StealthVisualPalette.COLOR_STEALTH_CYAN
            hagalelThemeMode && batteryPercent <= 25 -> Color.parseColor("#FF2E2E")
            isCharging -> pri
            batteryPercent <= 20 -> Color.parseColor("#FB923C")
            batteryPercent <= 35 -> sec
            else -> pri
        }
        val glowScale = (if (customAccentEnabled) (glowIntensityPercent / 68f).coerceIn(0f, 1.55f) else 1f) *
            if (stealthLowPowerMode) StealthVisualPalette.GLOW_INTENSITY_FACTOR else 1f
        val fillAlpha = if (hagalelThemeMode || kintsugiLunarThemeMode || relojoariaAstralThemeMode) {
            ((panelOpacityPercent / 100f) * 224f).toInt().coerceIn(135, 238)
        } else {
            ((panelOpacityPercent / 100f) * 195f).toInt().coerceIn(72, 225)
        }
        fillPaint.color = when {
            stealthLowPowerMode -> Color.argb(242, 0, 0, 0)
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

        if (!hagalelThemeMode && !kintsugiLunarThemeMode && !relojoariaAstralThemeMode) {
            glowPaint.color = withAlpha(stateColor, (42 * glowScale).toInt().coerceIn(0, 180))
            glowPaint.strokeWidth = 3f * density
            canvas.drawPath(framePath, glowPaint)
        }

        strokePaint.color = withAlpha(
            stateColor,
            if (hagalelThemeMode || kintsugiLunarThemeMode || relojoariaAstralThemeMode) 225 else StealthVisualPalette.scaleAlpha(195, stealthLowPowerMode)
        )
        strokePaint.strokeWidth = max(1f, (if (hagalelThemeMode) 1.35f else if (kintsugiLunarThemeMode) 1.2f else if (relojoariaAstralThemeMode) 1.05f else 1.15f) * density)
        canvas.drawPath(framePath, strokePaint)

        if (auraQuartzThemeMode && !stealthLowPowerMode) {
            glowPaint.color = Color.argb(86, 255, 240, 245)
            glowPaint.strokeWidth = 0.85f * density
            canvas.drawLine(left + cham * 0.65f, top + 1.5f * density, right - cham * 1.15f, top + 1.5f * density, glowPaint)
        } else if (floraEtereaThemeMode && !stealthLowPowerMode) {
            glowPaint.color = Color.argb(95, 255, 138, 122)
            glowPaint.strokeWidth = 0.9f * density
            canvas.drawLine(left + cham * 0.85f, top + 1.5f * density, right - cham * 1.4f, top + 1.5f * density, glowPaint)
        } else if (kintsugiLunarThemeMode && !stealthLowPowerMode) {
            // Crisp metallic kintsugi corner joinery seam ticks (no diffuse glow)
            glowPaint.color = Color.argb(205, 245, 242, 235)
            glowPaint.strokeWidth = 1.05f * density
            canvas.drawLine(right - cham, top, right, top + cham, glowPaint)
            canvas.drawLine(left, bottom - cham, left + cham, bottom, glowPaint)
        } else if (relojoariaAstralThemeMode && !stealthLowPowerMode) {
            // Precision degree chamfer & dial scale ticks in Lunar Silver (no diffuse glow)
            glowPaint.color = Color.argb(200, 216, 226, 220)
            glowPaint.strokeWidth = 0.9f * density
            canvas.drawLine(right - cham, top, right, top + cham, glowPaint)
            canvas.drawLine(left, bottom - cham, left + cham, bottom, glowPaint)
            canvas.drawLine(left + 10f * density, top + 1.5f * density, left + 10f * density, top + 4.5f * density, glowPaint)
            canvas.drawLine(right - 10f * density, bottom - 4.5f * density, right - 10f * density, bottom - 1.5f * density, glowPaint)
        }

        // Percentage + status tag at top
        val innerLeft = left + 10f * density
        val innerRight = right - 10f * density
        pctPaint.color = when {
            stealthLowPowerMode -> StealthVisualPalette.COLOR_STEALTH_CYAN_SOFT
            hagalelThemeMode -> Color.parseColor("#F4F6F9")
            auraQuartzThemeMode -> Color.parseColor("#FFF0F5")
            floraEtereaThemeMode -> Color.parseColor("#FFF8EE")
            kintsugiLunarThemeMode -> Color.parseColor("#F5F2EB")
            relojoariaAstralThemeMode -> Color.parseColor("#D8E2DC")
            else -> Color.parseColor("#F8FAFC")
        }
        pctPaint.textSize = 15.5f * density
        val topBaseline = top + 21f * density
        canvas.drawText("$batteryPercent%", innerLeft, topBaseline, pctPaint)

        subPaint.textSize = 9.2f * density
        subPaint.color = when {
            stealthLowPowerMode -> StealthVisualPalette.COLOR_STEALTH_AMBER
            isCharging -> sec
            hagalelThemeMode -> Color.parseColor("#B0B7C3")
            auraQuartzThemeMode -> Color.parseColor("#DFC4D6")
            floraEtereaThemeMode -> Color.parseColor("#A8C9BA")
            kintsugiLunarThemeMode -> Color.parseColor("#C9B282")
            relojoariaAstralThemeMode -> Color.parseColor("#B5946B")
            else -> Color.parseColor("#94A3B8")
        }
        val statusTag = when {
            stealthLowPowerMode -> "ECO"
            isCharging -> context.getString(R.string.widget_battery_charging)
            tempC != null -> "${tempC!!.toInt()}°C"
            else -> context.getString(R.string.widget_battery_power)
        }
        val tagW = subPaint.measureText(statusTag)
        canvas.drawText(statusTag, innerRight - tagW, topBaseline - 2f * density, subPaint)

        // 8 Slanted capacitor energy cells along bottom
        val cellCount = 8
        val cellTop = top + 28f * density
        val cellBottom = bottom - 9f * density
        val skew = 3.2f * density
        val gap = 2.6f * density
        val totalSpan = (innerRight - innerLeft) - skew
        val cellW = (totalSpan - gap * (cellCount - 1)) / cellCount
        val litCount = ((batteryPercent / 100f) * cellCount).toInt().coerceIn(0, cellCount)
        val surgeIdx = if (isCharging && !stealthLowPowerMode) (chargePhase * cellCount).toInt() % cellCount else -1

        if (cellW > 1f && cellBottom > cellTop) {
            for (i in 0 until cellCount) {
                val x0 = innerLeft + i * (cellW + gap)
                cellPath.reset()
                cellPath.moveTo(x0 + skew, cellTop)
                cellPath.lineTo(x0 + skew + cellW, cellTop)
                cellPath.lineTo(x0 + cellW, cellBottom)
                cellPath.lineTo(x0, cellBottom)
                cellPath.close()

                barPaint.color = when {
                    i < litCount -> if (isCharging && i == surgeIdx) sec else stateColor
                    isCharging && i == surgeIdx -> withAlpha(sec, 130)
                    else -> withAlpha(stateColor, 40)
                }
                canvas.drawPath(cellPath, barPaint)
            }
        }
    }
}
