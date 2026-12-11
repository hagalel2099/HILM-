package com.nossouniverso.launcher.ui.views

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.os.Build
import android.provider.Settings
import android.util.AttributeSet
import android.view.View
import android.view.animation.LinearInterpolator
import kotlin.math.PI
import kotlin.math.cos

/**
 * Draws the futuristic HUD structural frame from Reference 1:
 * - Top ornamental cyan/amber rail (large upper clock removed as specified)
 * - Left & right vertical HUD side rails
 * - Bottom vertical dotted matrix behind the 5-slot dock
 * The central HILM nucleus floats freely over the wallpaper without any enclosing ring or border.
 */
class HudFrameView @JvmOverloads constructor(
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
                updatePulseAnimatorState()
                invalidate()
            }
        }

    var mayaThemeMode: Boolean = false
        set(value) {
            if (field != value) {
                field = value
                updatePulseAnimatorState()
                invalidate()
            }
        }

    var irisThemeMode: Boolean = false
        set(value) {
            if (field != value) {
                field = value
                updatePulseAnimatorState()
                invalidate()
            }
        }

    var hagalelThemeMode: Boolean = false
        set(value) {
            if (field != value) {
                field = value
                updatePulseAnimatorState()
                invalidate()
            }
        }

    var auraQuartzThemeMode: Boolean = false
        set(value) {
            if (field != value) {
                field = value
                updatePulseAnimatorState()
                invalidate()
            }
        }

    var floraEtereaThemeMode: Boolean = false
        set(value) {
            if (field != value) {
                field = value
                updatePulseAnimatorState()
                invalidate()
            }
        }

    var kintsugiLunarThemeMode: Boolean = false
        set(value) {
            if (field != value) {
                field = value
                updatePulseAnimatorState()
                invalidate()
            }
        }

    var relojoariaAstralThemeMode: Boolean = false
        set(value) {
            if (field != value) {
                field = value
                updatePulseAnimatorState()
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
            val clean = value.coerceIn(0, 100)
            if (field != clean) {
                field = clean
                invalidate()
            }
        }

    var stealthLowPowerMode: Boolean = false
        set(value) {
            if (field != value) {
                field = value
                updatePulseAnimatorState()
                invalidate()
            }
        }

    private fun glowScaleFactor(): Float {
        val base = if (!customAccentEnabled) 1f else (glowIntensityPercent / 68f).coerceIn(0f, 1.55f)
        return if (stealthLowPowerMode) base * StealthVisualPalette.GLOW_INTENSITY_FACTOR else base
    }

    private fun scaledGlowAlpha(baseAlpha: Int): Int {
        return (baseAlpha * glowScaleFactor()).toInt().coerceIn(0, 255)
    }

    private fun stealthStrokeAlpha(baseAlpha: Int): Int {
        return StealthVisualPalette.scaleAlpha(baseAlpha, stealthLowPowerMode)
    }

    private var pulsePhase: Float = 0f
    private var pulseAnimator: ValueAnimator? = null

    private val density = resources.displayMetrics.density

    private val cyanPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#22D3EE")
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.SQUARE
    }

    private val cyanFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#22D3EE")
        style = Paint.Style.FILL
    }

    private val amberPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#F59E0B")
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.SQUARE
    }

    private val silverPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#CBD5E1")
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.SQUARE
    }

    private val electricBluePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#398BFF")
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }

    private val mayaSignaturePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#FFE49E")
        textAlign = Paint.Align.CENTER
        letterSpacing = 0.24f
    }

    private val dotMatrixPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#4D64748B")
        style = Paint.Style.FILL
    }

    private val glowStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }

    init {
        setBackgroundColor(Color.TRANSPARENT)
    }

    private fun isReducedMotionEnabled(): Boolean {
        val animScale = try {
            Settings.Global.getFloat(
                context.contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                1f
            )
        } catch (_: Exception) {
            1f
        }
        val sysEnabled = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            ValueAnimator.areAnimatorsEnabled()
        } else {
            true
        }
        return animScale <= 0f || !sysEnabled
    }

    private fun updatePulseAnimatorState() {
        val shouldAnimate = !stealthLowPowerMode &&
            (lunaThemeMode || mayaThemeMode || irisThemeMode || auraQuartzThemeMode || floraEtereaThemeMode) &&
            isAttachedToWindow &&
            windowVisibility == VISIBLE &&
            visibility == VISIBLE &&
            !isReducedMotionEnabled()

        if (!shouldAnimate) {
            pulseAnimator?.cancel()
            pulseAnimator = null
            pulsePhase = 0f
            return
        }

        val targetDuration = if (lunaThemeMode || irisThemeMode || auraQuartzThemeMode || floraEtereaThemeMode) 5200L else 4200L
        val existing = pulseAnimator
        if (existing != null && existing.duration == targetDuration) {
            if (!existing.isStarted) existing.start()
            return
        }

        existing?.cancel()
        pulseAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = targetDuration
            repeatCount = ValueAnimator.INFINITE
            repeatMode = ValueAnimator.RESTART
            interpolator = LinearInterpolator()
            addUpdateListener { anim ->
                pulsePhase = anim.animatedValue as Float
                invalidate()
            }
            start()
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        updatePulseAnimatorState()
    }

    override fun onDetachedFromWindow() {
        pulseAnimator?.cancel()
        pulseAnimator = null
        super.onDetachedFromWindow()
    }

    override fun onWindowVisibilityChanged(visibility: Int) {
        super.onWindowVisibilityChanged(visibility)
        updatePulseAnimatorState()
    }

    override fun onVisibilityChanged(changedView: View, visibility: Int) {
        super.onVisibilityChanged(changedView, visibility)
        updatePulseAnimatorState()
    }

    private fun wave(offsetFraction: Float = 0f): Float {
        if (!lunaThemeMode && !mayaThemeMode && !irisThemeMode && !auraQuartzThemeMode && !floraEtereaThemeMode) return 0f
        if (stealthLowPowerMode) return 0f
        if (isReducedMotionEnabled()) return 0.5f
        val angle = ((pulsePhase + offsetFraction) % 1f) * (2f * PI.toFloat())
        return 0.5f - 0.5f * cos(angle)
    }

    private fun lerpColor(colorA: Int, colorB: Int, t: Float): Int {
        val c = t.coerceIn(0f, 1f)
        val a = (Color.alpha(colorA) + (Color.alpha(colorB) - Color.alpha(colorA)) * c).toInt()
        val r = (Color.red(colorA) + (Color.red(colorB) - Color.red(colorA)) * c).toInt()
        val g = (Color.green(colorA) + (Color.green(colorB) - Color.green(colorA)) * c).toInt()
        val b = (Color.blue(colorA) + (Color.blue(colorB) - Color.blue(colorA)) * c).toInt()
        return Color.argb(a, r, g, b)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        if (stealthLowPowerMode) {
            drawStealthFrame(canvas, w, h)
            return
        }
        if (hagalelThemeMode) {
            drawHagalelTacticalVisorFrame(canvas, w, h)
            return
        }
        if (auraQuartzThemeMode) {
            drawAuraQuartzCrystalFrame(canvas, w, h)
            return
        }
        if (floraEtereaThemeMode) {
            drawFloraBotanicalFrame(canvas, w, h)
            return
        }
        if (kintsugiLunarThemeMode) {
            drawKintsugiLunarFrame(canvas, w, h)
            return
        }
        if (relojoariaAstralThemeMode) {
            drawRelojoariaAstralFrame(canvas, w, h)
            return
        }
        if (lunaThemeMode) {
            drawLunaHoloFrame(canvas, w, h)
            return
        }
        if (mayaThemeMode) {
            drawMayaCeramicFrame(canvas, w, h)
            return
        }
        if (irisThemeMode) {
            drawIrisLumenFrame(canvas, w, h)
            return
        }

        drawTopOrnamentalHeader(canvas, w)
        drawSideRails(canvas, w, h)
        drawBottomSpectrumMatrix(canvas, w, h)
    }

    private fun drawHagalelTacticalVisorFrame(canvas: Canvas, w: Float, h: Float) {
        val margin = 12f * density
        val topY = paddingTop + 5.5f * density
        val bottomY = h - paddingBottom - 8f * density
        val cx = w / 2f

        val emberOrange = if (customAccentEnabled) customPrimaryColor else Color.parseColor("#FF6B00")
        val tacticalRed = if (customAccentEnabled) customSecondaryColor else Color.parseColor("#FF2E2E")
        val titaniumDim = Color.parseColor("#F4F6F9")

        // Dry angular helmet-visor corner brackets (top & bottom, zero diffuse glow)
        val armW = 24f * density
        val armH = 15f * density
        cyanPaint.color = emberOrange
        cyanPaint.strokeWidth = 1.6f * density
        cyanPaint.alpha = 232

        // Top-left & top-right sharp right-angle brackets
        canvas.drawLine(margin, topY + armH, margin, topY, cyanPaint)
        canvas.drawLine(margin, topY, margin + armW, topY, cyanPaint)
        canvas.drawLine(w - margin - armW, topY, w - margin, topY, cyanPaint)
        canvas.drawLine(w - margin, topY, w - margin, topY + armH, cyanPaint)

        // Inner corner notch lines in Tactical Red
        amberPaint.color = tacticalRed
        amberPaint.strokeWidth = 1.4f * density
        amberPaint.alpha = 228
        canvas.drawLine(margin + 4f * density, topY + 4f * density, margin + 10f * density, topY + 4f * density, amberPaint)
        canvas.drawLine(w - margin - 10f * density, topY + 4f * density, w - margin - 4f * density, topY + 4f * density, amberPaint)

        // Bottom-left & bottom-right visor brackets
        canvas.drawLine(margin, bottomY - armH * 0.85f, margin, bottomY, cyanPaint)
        canvas.drawLine(margin, bottomY, margin + armW, bottomY, cyanPaint)
        canvas.drawLine(w - margin - armW, bottomY, w - margin, bottomY, cyanPaint)
        canvas.drawLine(w - margin, bottomY, w - margin, bottomY - armH * 0.85f, cyanPaint)

        // Top split tactical rangefinder hairline + crisp center targeting chevron
        cyanPaint.strokeWidth = 1.05f * density
        cyanPaint.alpha = 150
        val topBridgeStart = margin + armW + 10f * density
        val topBridgeEnd = cx - 34f * density
        if (topBridgeEnd > topBridgeStart) {
            canvas.drawLine(topBridgeStart, topY + 2f * density, topBridgeEnd, topY + 2f * density, cyanPaint)
            canvas.drawLine(w - topBridgeEnd, topY + 2f * density, w - topBridgeStart, topY + 2f * density, cyanPaint)
        }

        val visorChevron = Path().apply {
            moveTo(cx - 14f * density, topY + 5f * density)
            lineTo(cx, topY + 12.5f * density)
            lineTo(cx + 14f * density, topY + 5f * density)
        }
        cyanPaint.strokeWidth = 1.45f * density
        cyanPaint.alpha = 225
        canvas.drawPath(visorChevron, cyanPaint)

        // 3 angular tactical aiming pips (Ember outer, Tactical Red center)
        val pipHalf = 1.6f * density
        val pipGap = 7f * density
        val pipY = topY + 19.5f * density
        cyanFillPaint.color = emberOrange
        cyanFillPaint.alpha = 215
        canvas.drawRect(cx - pipGap - pipHalf, pipY - pipHalf, cx - pipGap + pipHalf, pipY + pipHalf, cyanFillPaint)
        canvas.drawRect(cx + pipGap - pipHalf, pipY - pipHalf, cx + pipGap + pipHalf, pipY + pipHalf, cyanFillPaint)
        cyanFillPaint.color = tacticalRed
        cyanFillPaint.alpha = 240
        canvas.drawRect(cx - pipHalf * 1.15f, pipY - pipHalf * 1.15f, cx + pipHalf * 1.15f, pipY + pipHalf * 1.15f, cyanFillPaint)

        // Lateral altimeter / pitch scale tick ladders (left & right visor edges)
        val midY = h * 0.42f
        val tickStep = 12f * density
        val railSpan = 60f * density
        val leftX = 5f * density
        val rightX = w - 5f * density

        silverPaint.color = emberOrange
        silverPaint.strokeWidth = 1.0f * density
        silverPaint.alpha = 145
        canvas.drawLine(leftX, midY - railSpan, leftX, midY + railSpan, silverPaint)
        canvas.drawLine(rightX, midY - railSpan, rightX, midY + railSpan, silverPaint)

        for (i in -5..5) {
            val y = midY + i * tickStep
            val isHorizon = i == 0
            val isMajor = i % 2 == 0
            val tickLen = when {
                isHorizon -> 10.5f * density
                isMajor -> 7.5f * density
                else -> 4.2f * density
            }
            if (isHorizon) {
                amberPaint.color = tacticalRed
                amberPaint.strokeWidth = 1.75f * density
                amberPaint.alpha = 240
                canvas.drawLine(leftX, y, leftX + tickLen, y, amberPaint)
                canvas.drawLine(rightX - tickLen, y, rightX, y, amberPaint)
            } else {
                cyanPaint.color = if (isMajor) emberOrange else titaniumDim
                cyanPaint.strokeWidth = if (isMajor) 1.3f * density else 0.95f * density
                cyanPaint.alpha = if (isMajor) 205 else 115
                canvas.drawLine(leftX, y, leftX + tickLen, y, cyanPaint)
                canvas.drawLine(rightX - tickLen, y, rightX, y, cyanPaint)
            }
        }

        // Crisp bottom tactical horizon line with Tactical Red center reticle mark
        cyanPaint.color = emberOrange
        cyanPaint.strokeWidth = 1.05f * density
        cyanPaint.alpha = 135
        canvas.drawLine(margin + armW + 10f * density, bottomY, cx - 16f * density, bottomY, cyanPaint)
        canvas.drawLine(cx + 16f * density, bottomY, w - margin - armW - 10f * density, bottomY, cyanPaint)

        amberPaint.color = tacticalRed
        amberPaint.strokeWidth = 1.5f * density
        amberPaint.alpha = 225
        canvas.drawLine(cx - 10f * density, bottomY, cx + 10f * density, bottomY, amberPaint)
    }

    private fun drawAuraQuartzCrystalFrame(canvas: Canvas, w: Float, h: Float) {
        val margin = 13f * density
        val topY = paddingTop + 5.5f * density
        val bottomY = h - paddingBottom - 8f * density
        val facet = 14f * density
        val armW = 24f * density
        val cx = w / 2f

        val topWave = wave(0f)
        val railWave = wave(0.24f)
        val horizonWave = wave(0.46f)

        val roseGold = if (customAccentEnabled) customPrimaryColor else Color.parseColor("#F4A2B8")
        val lavender = if (customAccentEnabled) customSecondaryColor else Color.parseColor("#E0AAFF")
        val pearlWhite = Color.parseColor("#FFF0F5")

        val topTint = lerpColor(roseGold, lavender, topWave * 0.45f)
        val topLeftFacet = Path().apply {
            moveTo(margin, topY + facet * 0.72f)
            lineTo(margin + facet * 0.52f, topY)
            lineTo(margin + armW, topY)
        }
        val topRightFacet = Path().apply {
            moveTo(w - margin - armW, topY)
            lineTo(w - margin - facet * 0.52f, topY)
            lineTo(w - margin, topY + facet * 0.72f)
        }
        val crystalChevron = Path().apply {
            moveTo(cx - 14f * density, topY + 6.5f * density)
            lineTo(cx, topY + 13.5f * density)
            lineTo(cx + 14f * density, topY + 6.5f * density)
        }

        glowStrokePaint.color = topTint
        glowStrokePaint.strokeWidth = 3.3f * density
        glowStrokePaint.alpha = scaledGlowAlpha(20 + (34 * topWave).toInt())
        if (glowStrokePaint.alpha > 0) {
            canvas.drawPath(topLeftFacet, glowStrokePaint)
            canvas.drawPath(topRightFacet, glowStrokePaint)
            canvas.drawPath(crystalChevron, glowStrokePaint)
        }

        cyanPaint.color = topTint
        cyanPaint.strokeWidth = 1.25f * density
        cyanPaint.alpha = (165 + (68 * topWave).toInt()).coerceIn(0, 255)
        canvas.drawPath(topLeftFacet, cyanPaint)
        canvas.drawPath(topRightFacet, cyanPaint)
        canvas.drawPath(crystalChevron, cyanPaint)

        // Subtle Pearl White inner crystal facet highlights
        silverPaint.color = pearlWhite
        silverPaint.strokeWidth = 0.95f * density
        silverPaint.alpha = (135 + (65 * topWave).toInt()).coerceIn(0, 255)
        canvas.drawLine(margin + armW + 6f * density, topY + 2.5f * density, margin + armW + 24f * density, topY + 2.5f * density, silverPaint)
        canvas.drawLine(w - margin - armW - 24f * density, topY + 2.5f * density, w - margin - armW - 6f * density, topY + 2.5f * density, silverPaint)

        // Three crystalline indicator dots below chevron (Rose Gold outer, Pearl White center)
        val dotR = 1.65f * density
        val dotGap = 6.5f * density
        val dotY = topY + 20f * density
        cyanFillPaint.color = lavender
        cyanFillPaint.alpha = (155 + (70 * topWave).toInt()).coerceIn(0, 255)
        canvas.drawCircle(cx - dotGap, dotY, dotR, cyanFillPaint)
        canvas.drawCircle(cx + dotGap, dotY, dotR, cyanFillPaint)
        cyanFillPaint.color = pearlWhite
        cyanFillPaint.alpha = (195 + (55 * topWave).toInt()).coerceIn(0, 255)
        canvas.drawCircle(cx, dotY, dotR * 1.1f, cyanFillPaint)

        // Faceted prismatic side drawer rails
        val midY = h * 0.40f
        val railSpan = 38f * density
        val railColor = lerpColor(roseGold, lavender, railWave * 0.55f)
        glowStrokePaint.color = railColor
        glowStrokePaint.strokeWidth = 3.5f * density
        glowStrokePaint.alpha = scaledGlowAlpha(20 + (34 * railWave).toInt())
        if (glowStrokePaint.alpha > 0) {
            canvas.drawLine(5.5f * density, midY - railSpan, 5.5f * density, midY + railSpan, glowStrokePaint)
            canvas.drawLine(w - 5.5f * density, midY - railSpan, w - 5.5f * density, midY + railSpan, glowStrokePaint)
        }

        electricBluePaint.color = railColor
        electricBluePaint.strokeWidth = 1.4f * density
        electricBluePaint.alpha = (155 + (78 * railWave).toInt()).coerceIn(0, 255)
        canvas.drawLine(5.5f * density, midY - railSpan, 5.5f * density, midY + railSpan, electricBluePaint)
        canvas.drawLine(w - 5.5f * density, midY - railSpan, w - 5.5f * density, midY + railSpan, electricBluePaint)

        amberPaint.color = pearlWhite
        amberPaint.strokeWidth = 1.35f * density
        amberPaint.alpha = (155 + (68 * railWave).toInt()).coerceIn(0, 255)
        canvas.drawLine(9.2f * density, midY - 12f * density, 9.2f * density, midY - 2f * density, amberPaint)
        canvas.drawLine(w - 9.2f * density, midY + 2f * density, w - 9.2f * density, midY + 12f * density, amberPaint)

        // Delicate bottom crystal horizon line in Rose Gold & Pearl caps
        cyanPaint.color = lerpColor(roseGold, lavender, horizonWave * 0.45f)
        cyanPaint.alpha = (80 + (62 * horizonWave).toInt()).coerceIn(0, 255)
        cyanPaint.strokeWidth = 1.0f * density
        canvas.drawLine(margin + 22f * density, bottomY, w - margin - 22f * density, bottomY, cyanPaint)

        amberPaint.color = pearlWhite
        amberPaint.alpha = (120 + (68 * horizonWave).toInt()).coerceIn(0, 255)
        amberPaint.strokeWidth = 1.25f * density
        canvas.drawLine(margin + 14f * density, bottomY, margin + 20f * density, bottomY, amberPaint)
        canvas.drawLine(w - margin - 20f * density, bottomY, w - margin - 14f * density, bottomY, amberPaint)
    }

    private fun drawFloraBotanicalFrame(canvas: Canvas, w: Float, h: Float) {
        val margin = 13f * density
        val topY = paddingTop + 6f * density
        val bottomY = h - paddingBottom - 8.5f * density
        val curveR = 16f * density
        val armW = 28f * density
        val cx = w / 2f

        val topWave = wave(0f)
        val railWave = wave(0.24f)
        val horizonWave = wave(0.46f)

        val emerald = if (customAccentEnabled) customPrimaryColor else Color.parseColor("#00F59B")
        val coral = if (customAccentEnabled) customSecondaryColor else Color.parseColor("#FF8A7A")
        val ivoryPetal = Color.parseColor("#FFF8EE")

        // Organic sweeping leaf-arch corner vines
        val topTint = lerpColor(emerald, coral, topWave * 0.25f)
        val topLeftVine = Path().apply {
            moveTo(margin, topY + curveR)
            quadTo(margin, topY, margin + curveR, topY)
            lineTo(margin + armW, topY)
        }
        val topRightVine = Path().apply {
            moveTo(w - margin - armW, topY)
            lineTo(w - margin - curveR, topY)
            quadTo(w - margin, topY, w - margin, topY + curveR)
        }
        val leafArchChevron = Path().apply {
            moveTo(cx - 15f * density, topY + 6.5f * density)
            quadTo(cx, topY + 14.5f * density, cx + 15f * density, topY + 6.5f * density)
        }

        glowStrokePaint.color = emerald
        glowStrokePaint.strokeWidth = 3.4f * density
        glowStrokePaint.alpha = scaledGlowAlpha(22 + (36 * topWave).toInt())
        if (glowStrokePaint.alpha > 0) {
            canvas.drawPath(topLeftVine, glowStrokePaint)
            canvas.drawPath(topRightVine, glowStrokePaint)
            canvas.drawPath(leafArchChevron, glowStrokePaint)
        }

        cyanPaint.color = topTint
        cyanPaint.strokeCap = Paint.Cap.ROUND
        cyanPaint.strokeWidth = 1.25f * density
        cyanPaint.alpha = (165 + (68 * topWave).toInt()).coerceIn(0, 255)
        canvas.drawPath(topLeftVine, cyanPaint)
        canvas.drawPath(topRightVine, cyanPaint)
        canvas.drawPath(leafArchChevron, cyanPaint)

        // Subtle coral inner botanical tendrils
        amberPaint.color = coral
        amberPaint.strokeCap = Paint.Cap.ROUND
        amberPaint.strokeWidth = 1.0f * density
        amberPaint.alpha = (135 + (68 * topWave).toInt()).coerceIn(0, 255)
        canvas.drawLine(margin + armW + 6f * density, topY + 2.5f * density, margin + armW + 22f * density, topY + 2.5f * density, amberPaint)
        canvas.drawLine(w - margin - armW - 22f * density, topY + 2.5f * density, w - margin - armW - 6f * density, topY + 2.5f * density, amberPaint)

        // Three floating pollen spores under leaf arch
        val dotR = 1.65f * density
        val dotGap = 6.5f * density
        val dotY = topY + 20f * density
        cyanFillPaint.color = coral
        cyanFillPaint.alpha = (165 + (65 * topWave).toInt()).coerceIn(0, 255)
        canvas.drawCircle(cx - dotGap, dotY, dotR, cyanFillPaint)
        canvas.drawCircle(cx + dotGap, dotY, dotR, cyanFillPaint)
        cyanFillPaint.color = ivoryPetal
        cyanFillPaint.alpha = (195 + (55 * topWave).toInt()).coerceIn(0, 255)
        canvas.drawCircle(cx, dotY, dotR * 1.12f, cyanFillPaint)

        // Gently curved side drawer vine handles
        val midY = h * 0.40f
        val railSpan = 38f * density
        val leftRailVine = Path().apply {
            moveTo(6.5f * density, midY - railSpan)
            quadTo(4.0f * density, midY, 6.5f * density, midY + railSpan)
        }
        val rightRailVine = Path().apply {
            moveTo(w - 6.5f * density, midY - railSpan)
            quadTo(w - 4.0f * density, midY, w - 6.5f * density, midY + railSpan)
        }
        val railColor = lerpColor(emerald, coral, railWave * 0.30f)
        glowStrokePaint.color = railColor
        glowStrokePaint.strokeWidth = 3.5f * density
        glowStrokePaint.alpha = scaledGlowAlpha(20 + (34 * railWave).toInt())
        if (glowStrokePaint.alpha > 0) {
            canvas.drawPath(leftRailVine, glowStrokePaint)
            canvas.drawPath(rightRailVine, glowStrokePaint)
        }

        electricBluePaint.color = railColor
        electricBluePaint.strokeWidth = 1.4f * density
        electricBluePaint.alpha = (158 + (76 * railWave).toInt()).coerceIn(0, 255)
        canvas.drawPath(leftRailVine, electricBluePaint)
        canvas.drawPath(rightRailVine, electricBluePaint)

        // Small coral blossom nodes alongside rails
        cyanFillPaint.color = coral
        cyanFillPaint.alpha = (175 + (65 * railWave).toInt()).coerceIn(0, 255)
        canvas.drawCircle(9.5f * density, midY - 7f * density, 1.55f * density, cyanFillPaint)
        canvas.drawCircle(w - 9.5f * density, midY + 7f * density, 1.55f * density, cyanFillPaint)

        // Flowing bottom emerald horizon with coral dew caps
        cyanPaint.color = lerpColor(emerald, coral, horizonWave * 0.28f)
        cyanPaint.alpha = (85 + (60 * horizonWave).toInt()).coerceIn(0, 255)
        cyanPaint.strokeWidth = 1.0f * density
        canvas.drawLine(margin + 24f * density, bottomY, w - margin - 24f * density, bottomY, cyanPaint)

        cyanFillPaint.color = coral
        cyanFillPaint.alpha = (155 + (70 * horizonWave).toInt()).coerceIn(0, 255)
        canvas.drawCircle(margin + 17f * density, bottomY, 1.5f * density, cyanFillPaint)
        canvas.drawCircle(w - margin - 17f * density, bottomY, 1.5f * density, cyanFillPaint)
        cyanPaint.strokeCap = Paint.Cap.SQUARE
    }

    private fun drawKintsugiLunarFrame(canvas: Canvas, w: Float, h: Float) {
        val margin = 13f * density
        val topY = paddingTop + 5.5f * density
        val bottomY = h - paddingBottom - 8.5f * density
        val cx = w / 2f

        val liquidGold = if (customAccentEnabled) customPrimaryColor else Color.parseColor("#E6B85C")
        val lunarIvory = if (customAccentEnabled) customSecondaryColor else Color.parseColor("#F5F2EB")
        val antiqueBronze = Color.parseColor("#9E7630")

        // Crisp chamfered Kintsugi corner joinery brackets (zero diffuse neon glow)
        val armW = 24f * density
        val armH = 14f * density
        val bevel = 5.5f * density

        cyanPaint.color = liquidGold
        cyanPaint.strokeCap = Paint.Cap.SQUARE
        cyanPaint.strokeWidth = 1.2f * density
        cyanPaint.alpha = 225

        // Top-left & top-right joinery corner brackets
        val topLeftJoint = Path().apply {
            moveTo(margin, topY + armH)
            lineTo(margin, topY + bevel)
            lineTo(margin + bevel, topY)
            lineTo(margin + armW, topY)
        }
        val topRightJoint = Path().apply {
            moveTo(w - margin - armW, topY)
            lineTo(w - margin - bevel, topY)
            lineTo(w - margin, topY + bevel)
            lineTo(w - margin, topY + armH)
        }
        canvas.drawPath(topLeftJoint, cyanPaint)
        canvas.drawPath(topRightJoint, cyanPaint)

        // Bottom-left & bottom-right joinery corner brackets
        val botLeftJoint = Path().apply {
            moveTo(margin, bottomY - armH * 0.85f)
            lineTo(margin, bottomY - bevel)
            lineTo(margin + bevel, bottomY)
            lineTo(margin + armW, bottomY)
        }
        val botRightJoint = Path().apply {
            moveTo(w - margin - armW, bottomY)
            lineTo(w - margin - bevel, bottomY)
            lineTo(w - margin, bottomY - bevel)
            lineTo(w - margin, bottomY - armH * 0.85f)
        }
        canvas.drawPath(botLeftJoint, cyanPaint)
        canvas.drawPath(botRightJoint, cyanPaint)

        // Small metallic kintsugi corner rivets & inner joinery stitches in Lunar Ivory / Gold
        cyanFillPaint.color = lunarIvory
        cyanFillPaint.alpha = 215
        val rivetR = 1.45f * density
        canvas.drawCircle(margin + bevel * 0.9f, topY + bevel * 0.9f, rivetR, cyanFillPaint)
        canvas.drawCircle(w - margin - bevel * 0.9f, topY + bevel * 0.9f, rivetR, cyanFillPaint)
        canvas.drawCircle(margin + bevel * 0.9f, bottomY - bevel * 0.9f, rivetR, cyanFillPaint)
        canvas.drawCircle(w - margin - bevel * 0.9f, bottomY - bevel * 0.9f, rivetR, cyanFillPaint)

        silverPaint.color = antiqueBronze
        silverPaint.strokeWidth = 0.95f * density
        silverPaint.alpha = 180
        canvas.drawLine(margin + armW + 5f * density, topY + 3f * density, margin + armW + 17f * density, topY + 3f * density, silverPaint)
        canvas.drawLine(w - margin - armW - 17f * density, topY + 3f * density, w - margin - armW - 5f * density, topY + 3f * density, silverPaint)

        // Top hairline bridge & center Kintsugi seam chevron
        cyanPaint.strokeWidth = 0.95f * density
        cyanPaint.alpha = 135
        val bridgeStart = margin + armW + 22f * density
        val bridgeEnd = cx - 28f * density
        if (bridgeEnd > bridgeStart) {
            canvas.drawLine(bridgeStart, topY + 1.5f * density, bridgeEnd, topY + 1.5f * density, cyanPaint)
            canvas.drawLine(w - bridgeEnd, topY + 1.5f * density, w - bridgeStart, topY + 1.5f * density, cyanPaint)
        }

        val seamChevron = Path().apply {
            moveTo(cx - 14f * density, topY + 6f * density)
            lineTo(cx, topY + 13.5f * density)
            lineTo(cx + 14f * density, topY + 6f * density)
        }
        cyanPaint.strokeWidth = 1.25f * density
        cyanPaint.alpha = 220
        canvas.drawPath(seamChevron, cyanPaint)

        // Three lunar-gold indicator pips below chevron
        val pipR = 1.55f * density
        val pipGap = 6.5f * density
        val pipY = topY + 19.5f * density
        cyanFillPaint.color = liquidGold
        cyanFillPaint.alpha = 210
        canvas.drawCircle(cx - pipGap, pipY, pipR, cyanFillPaint)
        canvas.drawCircle(cx + pipGap, pipY, pipR, cyanFillPaint)
        cyanFillPaint.color = lunarIvory
        cyanFillPaint.alpha = 235
        canvas.drawCircle(cx, pipY, pipR * 1.1f, cyanFillPaint)

        // Side drawer rails with gold seam & metallic joinery notches
        val midY = h * 0.40f
        val railSpan = 38f * density
        val leftX = 5.5f * density
        val rightX = w - 5.5f * density

        cyanPaint.color = liquidGold
        cyanPaint.strokeWidth = 1.2f * density
        cyanPaint.alpha = 195
        canvas.drawLine(leftX, midY - railSpan, leftX, midY + railSpan, cyanPaint)
        canvas.drawLine(rightX, midY - railSpan, rightX, midY + railSpan, cyanPaint)

        amberPaint.color = lunarIvory
        amberPaint.strokeWidth = 1.15f * density
        amberPaint.alpha = 185
        canvas.drawLine(leftX + 3.8f * density, midY - 12f * density, leftX + 3.8f * density, midY - 2f * density, amberPaint)
        canvas.drawLine(rightX - 3.8f * density, midY + 2f * density, rightX - 3.8f * density, midY + 12f * density, amberPaint)

        cyanFillPaint.color = liquidGold
        cyanFillPaint.alpha = 225
        canvas.drawCircle(leftX, midY - railSpan, 1.3f * density, cyanFillPaint)
        canvas.drawCircle(leftX, midY + railSpan, 1.3f * density, cyanFillPaint)
        canvas.drawCircle(rightX, midY - railSpan, 1.3f * density, cyanFillPaint)
        canvas.drawCircle(rightX, midY + railSpan, 1.3f * density, cyanFillPaint)

        // Bottom crisp gold horizon line
        cyanPaint.color = liquidGold
        cyanPaint.strokeWidth = 0.95f * density
        cyanPaint.alpha = 140
        canvas.drawLine(margin + armW + 10f * density, bottomY, cx - 14f * density, bottomY, cyanPaint)
        canvas.drawLine(cx + 14f * density, bottomY, w - margin - armW - 10f * density, bottomY, cyanPaint)

        amberPaint.color = lunarIvory
        amberPaint.strokeWidth = 1.2f * density
        amberPaint.alpha = 200
        canvas.drawLine(cx - 8f * density, bottomY, cx + 8f * density, bottomY, amberPaint)
    }

    private fun drawRelojoariaAstralFrame(canvas: Canvas, w: Float, h: Float) {
        val margin = 13f * density
        val topY = paddingTop + 5.5f * density
        val bottomY = h - paddingBottom - 8.5f * density
        val cx = w / 2f

        val champagneGold = if (customAccentEnabled) customPrimaryColor else Color.parseColor("#F2D0A9")
        val lunarSilver = if (customAccentEnabled) customSecondaryColor else Color.parseColor("#D8E2DC")

        // Razor-thin precision astronomical dial corner brackets with degree/vernier ticks (zero neon glow)
        val armW = 26f * density
        val armH = 15f * density
        val bevel = 4.5f * density

        cyanPaint.color = champagneGold
        cyanPaint.strokeCap = Paint.Cap.SQUARE
        cyanPaint.strokeWidth = 1.05f * density
        cyanPaint.alpha = 225

        // Top-left & top-right astrolabe dial corner arms
        val topLeftDial = Path().apply {
            moveTo(margin, topY + armH)
            lineTo(margin, topY + bevel)
            lineTo(margin + bevel, topY)
            lineTo(margin + armW, topY)
        }
        val topRightDial = Path().apply {
            moveTo(w - margin - armW, topY)
            lineTo(w - margin - bevel, topY)
            lineTo(w - margin, topY + bevel)
            lineTo(w - margin, topY + armH)
        }
        canvas.drawPath(topLeftDial, cyanPaint)
        canvas.drawPath(topRightDial, cyanPaint)

        // Bottom-left & bottom-right astrolabe dial corner arms
        val botLeftDial = Path().apply {
            moveTo(margin, bottomY - armH * 0.85f)
            lineTo(margin, bottomY - bevel)
            lineTo(margin + bevel, bottomY)
            lineTo(margin + armW, bottomY)
        }
        val botRightDial = Path().apply {
            moveTo(w - margin - armW, bottomY)
            lineTo(w - margin - bevel, bottomY)
            lineTo(w - margin, bottomY - bevel)
            lineTo(w - margin, bottomY - armH * 0.85f)
        }
        canvas.drawPath(botLeftDial, cyanPaint)
        canvas.drawPath(botRightDial, cyanPaint)

        // Fine Lunar Silver inner corner hairline + degree tick marks along horizontal and vertical legs
        silverPaint.color = lunarSilver
        silverPaint.strokeWidth = 0.85f * density
        silverPaint.alpha = 185
        for (t in 0..3) {
            val offset = (7f + t * 5f) * density
            val tickLen = if (t % 2 == 0) 3.4f * density else 2.0f * density
            canvas.drawLine(margin + offset, topY, margin + offset, topY + tickLen, silverPaint)
            canvas.drawLine(w - margin - offset, topY, w - margin - offset, topY + tickLen, silverPaint)
            canvas.drawLine(margin + offset, bottomY - tickLen, margin + offset, bottomY, silverPaint)
            canvas.drawLine(w - margin - offset, bottomY - tickLen, w - margin - offset, bottomY, silverPaint)
        }
        for (t in 0..2) {
            val vOff = (6f + t * 3.8f) * density
            val tickLen = if (t == 0) 3.2f * density else 2.0f * density
            canvas.drawLine(margin, topY + vOff, margin + tickLen, topY + vOff, silverPaint)
            canvas.drawLine(w - margin - tickLen, topY + vOff, w - margin, topY + vOff, silverPaint)
        }

        // Precision degree crosshairs & astrolabe vernier top bridge
        cyanPaint.strokeWidth = 0.8f * density
        cyanPaint.alpha = 130
        val bridgeStart = margin + armW + 10f * density
        val bridgeEnd = cx - 26f * density
        if (bridgeEnd > bridgeStart) {
            canvas.drawLine(bridgeStart, topY + 1.5f * density, bridgeEnd, topY + 1.5f * density, cyanPaint)
            canvas.drawLine(w - bridgeEnd, topY + 1.5f * density, w - bridgeStart, topY + 1.5f * density, cyanPaint)
        }

        // Top astronomical reticle pointer & cardinal dial pips
        val dialChevron = Path().apply {
            moveTo(cx - 13f * density, topY + 6f * density)
            lineTo(cx, topY + 13f * density)
            lineTo(cx + 13f * density, topY + 6f * density)
        }
        cyanPaint.strokeWidth = 1.05f * density
        cyanPaint.alpha = 220
        canvas.drawPath(dialChevron, cyanPaint)

        val pipR = 1.35f * density
        val pipGap = 6.5f * density
        val pipY = topY + 19f * density
        cyanFillPaint.color = champagneGold
        cyanFillPaint.alpha = 215
        canvas.drawCircle(cx - pipGap, pipY, pipR, cyanFillPaint)
        canvas.drawCircle(cx + pipGap, pipY, pipR, cyanFillPaint)
        cyanFillPaint.color = lunarSilver
        cyanFillPaint.alpha = 240
        canvas.drawCircle(cx, pipY, pipR * 1.15f, cyanFillPaint)

        // Lateral vernier degree scale along left & right drawer edges
        val midY = h * 0.40f
        val railSpan = 42f * density
        val leftX = 5.5f * density
        val rightX = w - 5.5f * density

        cyanPaint.color = champagneGold
        cyanPaint.strokeWidth = 1.0f * density
        cyanPaint.alpha = 195
        canvas.drawLine(leftX, midY - railSpan, leftX, midY + railSpan, cyanPaint)
        canvas.drawLine(rightX, midY - railSpan, rightX, midY + railSpan, cyanPaint)

        silverPaint.color = lunarSilver
        silverPaint.strokeWidth = 0.85f * density
        silverPaint.alpha = 180
        for (step in -3..3) {
            val ty = midY + step * 11f * density
            val len = if (step == 0) 5.5f * density else if (step % 2 == 0) 4.0f * density else 2.5f * density
            canvas.drawLine(leftX, ty, leftX + len, ty, silverPaint)
            canvas.drawLine(rightX - len, ty, rightX, ty, silverPaint)
        }

        // Bottom horology meridian line with Lunar Silver index tick
        cyanPaint.color = champagneGold
        cyanPaint.strokeWidth = 0.85f * density
        cyanPaint.alpha = 140
        canvas.drawLine(margin + armW + 10f * density, bottomY, cx - 14f * density, bottomY, cyanPaint)
        canvas.drawLine(cx + 14f * density, bottomY, w - margin - armW - 10f * density, bottomY, cyanPaint)

        amberPaint.color = lunarSilver
        amberPaint.strokeWidth = 1.05f * density
        amberPaint.alpha = 210
        canvas.drawLine(cx - 8f * density, bottomY, cx + 8f * density, bottomY, amberPaint)
    }

    private fun drawStealthFrame(canvas: Canvas, w: Float, h: Float) {
        val margin = 14f * density
        val topY = paddingTop + 6f * density
        val bottomY = h - paddingBottom - 8f * density
        val cx = w / 2f

        val topPath = Path().apply {
            moveTo(margin, topY + 6f * density)
            lineTo(margin + 18f * density, topY)
            lineTo(w - margin - 18f * density, topY)
            lineTo(w - margin, topY + 6f * density)
        }
        val chevron = Path().apply {
            moveTo(cx - 14f * density, topY + 6f * density)
            lineTo(cx, topY + 14f * density)
            lineTo(cx + 14f * density, topY + 6f * density)
        }

        cyanPaint.color = StealthVisualPalette.COLOR_STEALTH_CYAN
        cyanPaint.strokeWidth = 1.25f * density
        cyanPaint.alpha = stealthStrokeAlpha(190)
        canvas.drawPath(topPath, cyanPaint)
        canvas.drawPath(chevron, cyanPaint)

        amberPaint.color = StealthVisualPalette.COLOR_STEALTH_CYAN_DIM
        amberPaint.strokeWidth = 1.25f * density
        amberPaint.alpha = stealthStrokeAlpha(175)
        canvas.drawLine(margin + 30f * density, topY + 4f * density, margin + 52f * density, topY + 4f * density, amberPaint)
        canvas.drawLine(w - margin - 52f * density, topY + 4f * density, w - margin - 30f * density, topY + 4f * density, amberPaint)

        cyanFillPaint.color = StealthVisualPalette.COLOR_STEALTH_CYAN
        cyanFillPaint.alpha = stealthStrokeAlpha(185)
        val dotR = 1.7f * density
        val dotGap = 6.8f * density
        val dotY = topY + 21f * density
        canvas.drawCircle(cx - dotGap, dotY, dotR, cyanFillPaint)
        canvas.drawCircle(cx, dotY, dotR, cyanFillPaint)
        canvas.drawCircle(cx + dotGap, dotY, dotR, cyanFillPaint)

        val midY = h * 0.40f
        val railSpan = 36f * density
        electricBluePaint.color = StealthVisualPalette.COLOR_STEALTH_CYAN_DIM
        electricBluePaint.strokeWidth = 1.35f * density
        electricBluePaint.alpha = stealthStrokeAlpha(185)
        canvas.drawLine(5.5f * density, midY - railSpan, 5.5f * density, midY + railSpan, electricBluePaint)
        canvas.drawLine(w - 5.5f * density, midY - railSpan, w - 5.5f * density, midY + railSpan, electricBluePaint)

        cyanPaint.alpha = stealthStrokeAlpha(120)
        cyanPaint.strokeWidth = 1.0f * density
        canvas.drawLine(margin + 20f * density, bottomY, w - margin - 20f * density, bottomY, cyanPaint)
    }

    private fun drawIrisLumenFrame(canvas: Canvas, w: Float, h: Float) {
        val margin = 13f * density
        val topY = paddingTop + 5.5f * density
        val bottomY = h - paddingBottom - 8f * density
        val cornerLen = 24f * density
        val cx = w / 2f

        val topWave = wave(0f)
        val railWave = wave(0.22f)
        val horizonWave = wave(0.42f)

        val irisCyan = if (customAccentEnabled) customPrimaryColor else Color.parseColor("#22D3EE")
        val irisViolet = Color.parseColor("#8B5CF6")
        val irisCopper = if (customAccentEnabled) customSecondaryColor else Color.parseColor("#FB923C")

        val frameTint = lerpColor(irisCyan, irisViolet, topWave * 0.42f)
        glowStrokePaint.color = frameTint
        glowStrokePaint.strokeWidth = 3.4f * density
        glowStrokePaint.alpha = scaledGlowAlpha(20 + (36 * topWave).toInt())
        if (glowStrokePaint.alpha > 0) {
            canvas.drawLine(margin, topY + cornerLen * 0.42f, margin, topY, glowStrokePaint)
            canvas.drawLine(margin, topY, margin + cornerLen, topY, glowStrokePaint)
            canvas.drawLine(w - margin - cornerLen, topY, w - margin, topY, glowStrokePaint)
            canvas.drawLine(w - margin, topY, w - margin, topY + cornerLen * 0.42f, glowStrokePaint)
        }

        val irisChevron = Path().apply {
            moveTo(cx - 14f * density, topY + 6.5f * density)
            lineTo(cx, topY + 14.5f * density)
            lineTo(cx + 14f * density, topY + 6.5f * density)
        }
        if (glowStrokePaint.alpha > 0) {
            canvas.drawPath(irisChevron, glowStrokePaint)
        }

        cyanPaint.color = frameTint
        cyanPaint.strokeWidth = 1.35f * density
        cyanPaint.alpha = (145 + (82 * topWave).toInt()).coerceIn(0, 255)
        canvas.drawLine(margin, topY + cornerLen * 0.42f, margin, topY, cyanPaint)
        canvas.drawLine(margin, topY, margin + cornerLen, topY, cyanPaint)
        canvas.drawLine(w - margin - cornerLen, topY, w - margin, topY, cyanPaint)
        canvas.drawLine(w - margin, topY, w - margin, topY + cornerLen * 0.42f, cyanPaint)
        canvas.drawPath(irisChevron, cyanPaint)

        // Subtle warm copper upper shoulder ticks reinforcing Iris Lumen identity
        amberPaint.color = irisCopper
        amberPaint.strokeWidth = 1.45f * density
        amberPaint.alpha = (150 + (75 * topWave).toInt()).coerceIn(0, 255)
        canvas.drawLine(margin + cornerLen + 5f * density, topY + 3f * density, margin + cornerLen + 19f * density, topY + 3f * density, amberPaint)
        canvas.drawLine(w - margin - cornerLen - 19f * density, topY + 3f * density, w - margin - cornerLen - 5f * density, topY + 3f * density, amberPaint)

        val dotR = 1.65f * density
        val dotGap = 6.5f * density
        val dotY = topY + 21f * density
        cyanFillPaint.color = frameTint
        cyanFillPaint.alpha = (145 + (80 * topWave).toInt()).coerceIn(0, 255)
        canvas.drawCircle(cx - dotGap, dotY, dotR, cyanFillPaint)
        canvas.drawCircle(cx + dotGap, dotY, dotR, cyanFillPaint)
        cyanFillPaint.color = irisCopper
        cyanFillPaint.alpha = (175 + (70 * topWave).toInt()).coerceIn(0, 255)
        canvas.drawCircle(cx, dotY, dotR, cyanFillPaint)

        // Spatial holographic side drawer rails (cyan <-> violet with copper telemetry ticks)
        val midY = h * 0.40f
        val railSpan = 38f * density
        val railColor = lerpColor(irisCyan, irisViolet, railWave * 0.48f)
        glowStrokePaint.color = railColor
        glowStrokePaint.strokeWidth = 3.8f * density
        glowStrokePaint.alpha = scaledGlowAlpha(22 + (38 * railWave).toInt())
        if (glowStrokePaint.alpha > 0) {
            canvas.drawLine(5.5f * density, midY - railSpan, 5.5f * density, midY + railSpan, glowStrokePaint)
            canvas.drawLine(w - 5.5f * density, midY - railSpan, w - 5.5f * density, midY + railSpan, glowStrokePaint)
        }

        electricBluePaint.color = railColor
        electricBluePaint.strokeWidth = 1.55f * density
        electricBluePaint.alpha = (142 + (88 * railWave).toInt()).coerceIn(0, 255)
        canvas.drawLine(5.5f * density, midY - railSpan, 5.5f * density, midY + railSpan, electricBluePaint)
        canvas.drawLine(w - 5.5f * density, midY - railSpan, w - 5.5f * density, midY + railSpan, electricBluePaint)

        amberPaint.color = irisCopper
        amberPaint.strokeWidth = 1.65f * density
        amberPaint.alpha = (165 + (68 * railWave).toInt()).coerceIn(0, 255)
        canvas.drawLine(9.5f * density, midY - 14f * density, 9.5f * density, midY - 2f * density, amberPaint)
        canvas.drawLine(w - 9.5f * density, midY + 2f * density, w - 9.5f * density, midY + 14f * density, amberPaint)

        // Controlled bottom glass horizon line with copper end caps
        cyanPaint.color = lerpColor(irisCyan, irisViolet, horizonWave * 0.4f)
        cyanPaint.alpha = (70 + (68 * horizonWave).toInt()).coerceIn(0, 255)
        cyanPaint.strokeWidth = 1.1f * density
        canvas.drawLine(margin + 22f * density, bottomY, w - margin - 22f * density, bottomY, cyanPaint)

        amberPaint.alpha = (120 + (75 * horizonWave).toInt()).coerceIn(0, 255)
        amberPaint.strokeWidth = 1.5f * density
        canvas.drawLine(margin + 14f * density, bottomY, margin + 20f * density, bottomY, amberPaint)
        canvas.drawLine(w - margin - 20f * density, bottomY, w - margin - 14f * density, bottomY, amberPaint)
    }

    private fun drawMayaCeramicFrame(canvas: Canvas, w: Float, h: Float) {
        val topY = paddingTop + 6f * density
        val margin = 16f * density
        val cx = w / 2f

        val topWave = wave(0f)
        val sideWave = wave(0.18f)
        val horizonWave = wave(0.32f)

        // Sculpted golden-honey upper rail split cleanly around signature with soft ceramic-gold pulse aura
        val gapHalf = 96f * density
        val leftTopPath = Path().apply {
            moveTo(margin, topY + 6f * density)
            lineTo(margin + 14f * density, topY)
            lineTo((cx - gapHalf).coerceAtLeast(margin + 24f * density), topY)
        }
        val rightTopPath = Path().apply {
            moveTo((cx + gapHalf).coerceAtMost(w - margin - 24f * density), topY)
            lineTo(w - margin - 14f * density, topY)
            lineTo(w - margin, topY + 6f * density)
        }
        val primaryGold = if (customAccentEnabled) customPrimaryColor else Color.parseColor("#F5B942")
        val secondaryBlue = if (customAccentEnabled) customSecondaryColor else Color.parseColor("#38BDF8")
        val copperAccent = if (customAccentEnabled) lerpColor(customSecondaryColor, customPrimaryColor, 0.35f) else Color.parseColor("#C47A48")

        glowStrokePaint.color = primaryGold
        glowStrokePaint.strokeWidth = 4.4f * density
        glowStrokePaint.alpha = scaledGlowAlpha(22 + (46 * topWave).toInt())
        if (glowStrokePaint.alpha > 0) {
            canvas.drawPath(leftTopPath, glowStrokePaint)
            canvas.drawPath(rightTopPath, glowStrokePaint)
        }

        amberPaint.color = primaryGold
        amberPaint.strokeWidth = 1.6f * density
        amberPaint.alpha = (168 + (80 * topWave).toInt()).coerceIn(0, 255)
        canvas.drawPath(leftTopPath, amberPaint)
        canvas.drawPath(rightTopPath, amberPaint)

        // Copper shoulder bevel ticks
        silverPaint.color = copperAccent
        silverPaint.strokeWidth = 1.6f * density
        silverPaint.alpha = (158 + (78 * topWave).toInt()).coerceIn(0, 255)
        canvas.drawLine(margin + 22f * density, topY + 4.5f * density, margin + 44f * density, topY + 4.5f * density, silverPaint)
        canvas.drawLine(w - margin - 44f * density, topY + 4.5f * density, w - margin - 22f * density, topY + 4.5f * density, silverPaint)

        mayaSignaturePaint.color = if (customAccentEnabled) lerpColor(primaryGold, Color.WHITE, 0.55f) else Color.parseColor("#FFE49E")
        mayaSignaturePaint.textSize = 7.4f * density
        mayaSignaturePaint.alpha = (166 + (74 * topWave).toInt()).coerceIn(0, 255)
        canvas.drawText("MAYA — HOLOGRAPHIC PRESENCE", cx, topY + 4.5f * density, mayaSignaturePaint)

        // Electric blue center reticle chevron with subtle halo + 3 indicator dots
        val chevron = Path().apply {
            moveTo(cx - 14f * density, topY + 11f * density)
            lineTo(cx, topY + 18.5f * density)
            lineTo(cx + 14f * density, topY + 11f * density)
        }
        glowStrokePaint.color = secondaryBlue
        glowStrokePaint.strokeWidth = 3.8f * density
        glowStrokePaint.alpha = scaledGlowAlpha(24 + (48 * topWave).toInt())
        if (glowStrokePaint.alpha > 0) {
            canvas.drawPath(chevron, glowStrokePaint)
        }

        electricBluePaint.color = secondaryBlue
        electricBluePaint.strokeWidth = 1.5f * density
        electricBluePaint.alpha = (168 + (82 * topWave).toInt()).coerceIn(0, 255)
        canvas.drawPath(chevron, electricBluePaint)

        val dotR = 1.7f * density
        val dotGap = 6.5f * density
        val dotY = topY + 24.5f * density
        cyanFillPaint.color = primaryGold
        cyanFillPaint.alpha = (165 + (75 * topWave).toInt()).coerceIn(0, 255)
        canvas.drawCircle(cx - dotGap, dotY, dotR, cyanFillPaint)
        canvas.drawCircle(cx + dotGap, dotY, dotR, cyanFillPaint)
        cyanFillPaint.color = secondaryBlue
        cyanFillPaint.alpha = (175 + (75 * topWave).toInt()).coerceIn(0, 255)
        canvas.drawCircle(cx, dotY, dotR, cyanFillPaint)

        // Ceramic side drawer rails (graphite copper + golden-honey + electric blue core)
        val top = h * 0.24f
        val bottom = h * 0.72f
        val mid = (top + bottom) / 2f
        val edgeInset = 6f * density
        val step = 10f * density

        silverPaint.alpha = (150 + (82 * sideWave).toInt()).coerceIn(0, 255)
        amberPaint.alpha = (162 + (84 * sideWave).toInt()).coerceIn(0, 255)
        electricBluePaint.alpha = (165 + (82 * sideWave).toInt()).coerceIn(0, 255)

        val leftPath = Path().apply {
            moveTo(edgeInset, top)
            lineTo(edgeInset + step, top + step)
            lineTo(edgeInset + step, mid - 28f * density)
            lineTo(edgeInset + 3f * density, mid - 20f * density)
            lineTo(edgeInset + 3f * density, mid + 20f * density)
            lineTo(edgeInset + step, mid + 28f * density)
            lineTo(edgeInset + step, bottom - step)
            lineTo(edgeInset, bottom)
        }
        canvas.drawPath(leftPath, silverPaint)
        canvas.drawLine(edgeInset + 6f * density, mid - 34f * density, edgeInset + 6f * density, mid - 12f * density, amberPaint)
        canvas.drawLine(edgeInset + 6f * density, mid + 12f * density, edgeInset + 6f * density, mid + 34f * density, electricBluePaint)

        val rightPath = Path().apply {
            moveTo(w - edgeInset, top)
            lineTo(w - edgeInset - step, top + step)
            lineTo(w - edgeInset - step, mid - 28f * density)
            lineTo(w - edgeInset - 3f * density, mid - 20f * density)
            lineTo(w - edgeInset - 3f * density, mid + 20f * density)
            lineTo(w - edgeInset - step, mid + 28f * density)
            lineTo(w - edgeInset - step, bottom - step)
            lineTo(w - edgeInset, bottom)
        }
        canvas.drawPath(rightPath, silverPaint)
        canvas.drawLine(w - edgeInset - 6f * density, mid - 34f * density, w - edgeInset - 6f * density, mid - 12f * density, amberPaint)
        canvas.drawLine(w - edgeInset - 6f * density, mid + 12f * density, w - edgeInset - 6f * density, mid + 34f * density, electricBluePaint)

        // Subtle warm golden bottom horizon line
        val bottomY = h - paddingBottom - 8f * density
        amberPaint.alpha = (75 + (78 * horizonWave).toInt()).coerceIn(0, 255)
        amberPaint.strokeWidth = 1.1f * density
        canvas.drawLine(margin + 24f * density, bottomY, w - margin - 24f * density, bottomY, amberPaint)
    }

    private fun drawLunaHoloFrame(canvas: Canvas, w: Float, h: Float) {
        val margin = 12f * density
        val topY = paddingTop + 5f * density
        val bottomY = h - paddingBottom - 8f * density
        val cornerLen = 22f * density
        val cx = w / 2f

        val cornerWave = wave(0f)
        val railWave = wave(0.24f)
        val horizonWave = wave(0.45f)

        val lunaCyan = if (customAccentEnabled) customPrimaryColor else Color.parseColor("#00E5FF")
        val lunaViolet = if (customAccentEnabled) customSecondaryColor else Color.parseColor("#8B5CF6")
        val lunaBlue = if (customAccentEnabled) lerpColor(customPrimaryColor, customSecondaryColor, 0.35f) else Color.parseColor("#398BFF")

        // Subtle holographic cyan-to-violet upper corner ticks & centered top-drawer V-indicator
        val cornerColor = lerpColor(lunaCyan, lunaViolet, cornerWave * 0.45f)
        glowStrokePaint.color = cornerColor
        glowStrokePaint.strokeWidth = 3.2f * density
        glowStrokePaint.alpha = scaledGlowAlpha(18 + (34 * cornerWave).toInt())
        if (glowStrokePaint.alpha > 0) {
            canvas.drawLine(margin, topY + cornerLen * 0.45f, margin, topY, glowStrokePaint)
            canvas.drawLine(margin, topY, margin + cornerLen, topY, glowStrokePaint)
            canvas.drawLine(w - margin - cornerLen, topY, w - margin, topY, glowStrokePaint)
            canvas.drawLine(w - margin, topY, w - margin, topY + cornerLen * 0.45f, glowStrokePaint)
        }

        val lunaChevron = Path().apply {
            moveTo(cx - 13f * density, topY + 6f * density)
            lineTo(cx, topY + 13.5f * density)
            lineTo(cx + 13f * density, topY + 6f * density)
        }
        if (glowStrokePaint.alpha > 0) {
            canvas.drawPath(lunaChevron, glowStrokePaint)
        }

        cyanPaint.color = cornerColor
        cyanPaint.strokeWidth = 1.2f * density
        cyanPaint.alpha = (128 + (84 * cornerWave).toInt()).coerceIn(0, 255)
        canvas.drawLine(margin, topY + cornerLen * 0.45f, margin, topY, cyanPaint)
        canvas.drawLine(margin, topY, margin + cornerLen, topY, cyanPaint)
        canvas.drawLine(w - margin - cornerLen, topY, w - margin, topY, cyanPaint)
        canvas.drawLine(w - margin, topY, w - margin, topY + cornerLen * 0.45f, cyanPaint)
        canvas.drawPath(lunaChevron, cyanPaint)

        val dotR = 1.6f * density
        val dotGap = 6.5f * density
        val dotY = topY + 20f * density
        cyanFillPaint.color = cornerColor
        cyanFillPaint.alpha = (130 + (82 * cornerWave).toInt()).coerceIn(0, 255)
        canvas.drawCircle(cx - dotGap, dotY, dotR, cyanFillPaint)
        canvas.drawCircle(cx + dotGap, dotY, dotR, cyanFillPaint)
        cyanFillPaint.color = lunaViolet
        cyanFillPaint.alpha = (145 + (80 * cornerWave).toInt()).coerceIn(0, 255)
        canvas.drawCircle(cx, dotY, dotR, cyanFillPaint)

        // Slim side-drawer handle indicators (subtle electric blue-violet & restrained copper glint)
        val midY = h * 0.40f
        val railSpan = 36f * density
        val railColor = lerpColor(lunaBlue, lunaViolet, railWave * 0.52f)
        glowStrokePaint.color = railColor
        glowStrokePaint.strokeWidth = 3.6f * density
        glowStrokePaint.alpha = scaledGlowAlpha(20 + (36 * railWave).toInt())
        if (glowStrokePaint.alpha > 0) {
            canvas.drawLine(5f * density, midY - railSpan, 5f * density, midY + railSpan, glowStrokePaint)
            canvas.drawLine(w - 5f * density, midY - railSpan, w - 5f * density, midY + railSpan, glowStrokePaint)
        }

        electricBluePaint.color = railColor
        electricBluePaint.strokeWidth = 1.5f * density
        electricBluePaint.alpha = (128 + (86 * railWave).toInt()).coerceIn(0, 255)
        canvas.drawLine(5f * density, midY - railSpan, 5f * density, midY + railSpan, electricBluePaint)
        canvas.drawLine(w - 5f * density, midY - railSpan, w - 5f * density, midY + railSpan, electricBluePaint)

        amberPaint.color = if (customAccentEnabled) lunaViolet else Color.parseColor("#C47A48")
        amberPaint.strokeWidth = 1.6f * density
        amberPaint.alpha = (145 + (68 * railWave).toInt()).coerceIn(0, 255)
        canvas.drawLine(8.5f * density, midY - 12f * density, 8.5f * density, midY - 2f * density, amberPaint)
        canvas.drawLine(w - 8.5f * density, midY + 2f * density, w - 8.5f * density, midY + 12f * density, amberPaint)

        // Discreet bottom horizon hairline
        cyanPaint.color = lerpColor(lunaCyan, lunaViolet, horizonWave * 0.4f)
        cyanPaint.alpha = (54 + (62 * horizonWave).toInt()).coerceIn(0, 255)
        cyanPaint.strokeWidth = 1.0f * density
        canvas.drawLine(margin + 18f * density, bottomY, w - margin - 18f * density, bottomY, cyanPaint)
    }

    private fun drawTopOrnamentalHeader(canvas: Canvas, w: Float) {
        val topY = paddingTop + 6f * density
        val margin = 18f * density
        val primaryColor = if (customAccentEnabled) customPrimaryColor else Color.parseColor("#22D3EE")
        val secondaryColor = if (customAccentEnabled) customSecondaryColor else Color.parseColor("#F59E0B")

        val path = Path().apply {
            moveTo(margin, topY + 6f * density)
            lineTo(margin + 18f * density, topY)
            lineTo(w - margin - 18f * density, topY)
            lineTo(w - margin, topY + 6f * density)
        }
        val cx = w / 2f
        val chevron = Path().apply {
            moveTo(cx - 14f * density, topY + 6f * density)
            lineTo(cx, topY + 14f * density)
            lineTo(cx + 14f * density, topY + 6f * density)
        }

        if (customAccentEnabled && glowIntensityPercent > 0) {
            glowStrokePaint.color = primaryColor
            glowStrokePaint.strokeWidth = 4.0f * density
            glowStrokePaint.alpha = ((glowIntensityPercent / 100f) * 95f).toInt().coerceIn(0, 140)
            canvas.drawPath(path, glowStrokePaint)
            canvas.drawPath(chevron, glowStrokePaint)
        }

        cyanPaint.color = primaryColor
        cyanPaint.strokeWidth = 1.5f * density
        cyanPaint.alpha = 205
        canvas.drawPath(path, cyanPaint)

        // Secondary edge ticks
        amberPaint.color = secondaryColor
        amberPaint.strokeWidth = 1.5f * density
        amberPaint.alpha = 215
        canvas.drawLine(margin + 30f * density, topY + 4f * density, margin + 52f * density, topY + 4f * density, amberPaint)
        canvas.drawLine(w - margin - 52f * density, topY + 4f * density, w - margin - 30f * density, topY + 4f * density, amberPaint)

        // Center downward chevron
        canvas.drawPath(chevron, cyanPaint)

        // Three centered indicator dots
        cyanFillPaint.color = primaryColor
        drawThreeDots(canvas, cx, topY + 21f * density)
    }

    private fun drawSideRails(canvas: Canvas, w: Float, h: Float) {
        val top = h * 0.24f
        val bottom = h * 0.72f
        val mid = (top + bottom) / 2f
        val edgeInset = 6f * density
        val step = 10f * density
        val primaryColor = if (customAccentEnabled) customPrimaryColor else Color.parseColor("#22D3EE")
        val secondaryColor = if (customAccentEnabled) customSecondaryColor else Color.parseColor("#F59E0B")

        silverPaint.color = if (customAccentEnabled) lerpColor(Color.parseColor("#CBD5E1"), primaryColor, 0.28f) else Color.parseColor("#CBD5E1")
        silverPaint.strokeWidth = 1.8f * density
        silverPaint.alpha = 185
        cyanPaint.color = primaryColor
        cyanPaint.strokeWidth = 1.8f * density
        cyanPaint.alpha = 215
        amberPaint.color = secondaryColor
        amberPaint.strokeWidth = 2f * density
        amberPaint.alpha = 220

        // Left rail
        val leftPath = Path().apply {
            moveTo(edgeInset, top)
            lineTo(edgeInset + step, top + step)
            lineTo(edgeInset + step, mid - 28f * density)
            lineTo(edgeInset + 3f * density, mid - 20f * density)
            lineTo(edgeInset + 3f * density, mid + 20f * density)
            lineTo(edgeInset + step, mid + 28f * density)
            lineTo(edgeInset + step, bottom - step)
            lineTo(edgeInset, bottom)
        }
        canvas.drawPath(leftPath, silverPaint)
        if (customAccentEnabled && glowIntensityPercent > 0) {
            glowStrokePaint.strokeWidth = 3.8f * density
            glowStrokePaint.alpha = ((glowIntensityPercent / 100f) * 90f).toInt().coerceIn(0, 140)
            glowStrokePaint.color = secondaryColor
            canvas.drawLine(edgeInset + 6f * density, mid - 34f * density, edgeInset + 6f * density, mid - 12f * density, glowStrokePaint)
            glowStrokePaint.color = primaryColor
            canvas.drawLine(edgeInset + 6f * density, mid + 12f * density, edgeInset + 6f * density, mid + 34f * density, glowStrokePaint)
        }
        canvas.drawLine(edgeInset + 6f * density, mid - 34f * density, edgeInset + 6f * density, mid - 12f * density, amberPaint)
        canvas.drawLine(edgeInset + 6f * density, mid + 12f * density, edgeInset + 6f * density, mid + 34f * density, cyanPaint)

        // Right rail (mirrored)
        val rightPath = Path().apply {
            moveTo(w - edgeInset, top)
            lineTo(w - edgeInset - step, top + step)
            lineTo(w - edgeInset - step, mid - 28f * density)
            lineTo(w - edgeInset - 3f * density, mid - 20f * density)
            lineTo(w - edgeInset - 3f * density, mid + 20f * density)
            lineTo(w - edgeInset - step, mid + 28f * density)
            lineTo(w - edgeInset - step, bottom - step)
            lineTo(w - edgeInset, bottom)
        }
        canvas.drawPath(rightPath, silverPaint)
        if (customAccentEnabled && glowIntensityPercent > 0) {
            glowStrokePaint.strokeWidth = 3.8f * density
            glowStrokePaint.alpha = ((glowIntensityPercent / 100f) * 90f).toInt().coerceIn(0, 140)
            glowStrokePaint.color = secondaryColor
            canvas.drawLine(w - edgeInset - 6f * density, mid - 34f * density, w - edgeInset - 6f * density, mid - 12f * density, glowStrokePaint)
            glowStrokePaint.color = primaryColor
            canvas.drawLine(w - edgeInset - 6f * density, mid + 12f * density, w - edgeInset - 6f * density, mid + 34f * density, glowStrokePaint)
        }
        canvas.drawLine(w - edgeInset - 6f * density, mid - 34f * density, w - edgeInset - 6f * density, mid - 12f * density, amberPaint)
        canvas.drawLine(w - edgeInset - 6f * density, mid + 12f * density, w - edgeInset - 6f * density, mid + 34f * density, cyanPaint)
    }

    private fun drawBottomSpectrumMatrix(canvas: Canvas, w: Float, h: Float) {
        val bottomY = h - paddingBottom - 6f * density
        val cols = 38
        val colSpacing = w / cols
        val dotSize = 2.6f * density
        val dotStep = 5.5f * density

        for (c in 0 until cols) {
            val x = c * colSpacing + colSpacing * 0.5f
            val norm = (c.toFloat() / (cols - 1)) * 2f - 1f
            val envelope = (0.35f + 0.65f * kotlin.math.abs(norm)) * (if (c % 3 == 0) 1.0f else 0.7f)
            val rows = (4 + (envelope * 11)).toInt()
            for (r in 0 until rows) {
                val y = bottomY - r * dotStep
                dotMatrixPaint.alpha = (115 - r * 7).coerceAtLeast(20)
                canvas.drawRect(x, y - dotSize, x + dotSize, y, dotMatrixPaint)
            }
        }
    }

    private fun drawThreeDots(canvas: Canvas, cx: Float, cy: Float) {
        val r = 2f * density
        val gap = 7f * density
        cyanFillPaint.alpha = 190
        canvas.drawCircle(cx - gap, cy, r, cyanFillPaint)
        canvas.drawCircle(cx, cy, r, cyanFillPaint)
        canvas.drawCircle(cx + gap, cy, r, cyanFillPaint)
    }
}
