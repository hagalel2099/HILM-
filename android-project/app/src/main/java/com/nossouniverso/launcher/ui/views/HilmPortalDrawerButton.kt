package com.nossouniverso.launcher.ui.views

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.content.Context
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.os.Build
import android.provider.Settings
import android.util.AttributeSet
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.animation.LinearInterpolator
import android.view.animation.OvershootInterpolator
import android.view.animation.PathInterpolator
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

/**
 * Portal de Comando HILM (HilmPortalDrawerButton).
 *
 * Floating hollow HUD command reticle for the bottom dock center App Drawer trigger:
 * - 4 chamfered dark-metal translucent arcs with a completely open/transparent center
 * - 4 inward-pointing triangular tactical markers in the cardinal gaps
 * - Theme-reactive primary & secondary glowing strokes (Default, Luna, Maya, Iris, HUD Builder)
 * - Soft BlurMaskFilter outer glow around arcs and reticle markers
 * - Interactive 45° arc rotation + expansion/glow pulse on open, smooth return on close
 */
class HilmPortalDrawerButton @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private val density = resources.displayMetrics.density

    var lunaThemeMode: Boolean = false
        set(value) {
            if (field != value) {
                field = value
                rebuildMetalShaderIfReady()
                invalidate()
            }
        }

    var mayaThemeMode: Boolean = false
        set(value) {
            if (field != value) {
                field = value
                rebuildMetalShaderIfReady()
                invalidate()
            }
        }

    var irisThemeMode: Boolean = false
        set(value) {
            if (field != value) {
                field = value
                rebuildMetalShaderIfReady()
                invalidate()
            }
        }

    var hagalelThemeMode: Boolean = false
        set(value) {
            if (field != value) {
                field = value
                rebuildMetalShaderIfReady()
                invalidate()
            }
        }

    var auraQuartzThemeMode: Boolean = false
        set(value) {
            if (field != value) {
                field = value
                rebuildMetalShaderIfReady()
                invalidate()
            }
        }

    var floraEtereaThemeMode: Boolean = false
        set(value) {
            if (field != value) {
                field = value
                rebuildMetalShaderIfReady()
                invalidate()
            }
        }

    var kintsugiLunarThemeMode: Boolean = false
        set(value) {
            if (field != value) {
                field = value
                rebuildMetalShaderIfReady()
                invalidate()
            }
        }

    var relojoariaAstralThemeMode: Boolean = false
        set(value) {
            if (field != value) {
                field = value
                rebuildMetalShaderIfReady()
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
                if (value) {
                    cancelIgnitionPulse()
                }
                rebuildMetalShaderIfReady()
                invalidate()
            }
        }

    var pulsePhaseOffsetFraction: Float = 0f
    var iconTouchPalette: IconTouchPalette = IconTouchPalette.ELECTRIC_BLUE

    private val arcsPath = Path()
    private val markersPath = Path()
    private val outerRect = RectF()
    private val innerRect = RectF()
    private var geometryRadius: Float = 0f

    private var metalShader: LinearGradient? = null

    private val arcOuterGlowFilter = BlurMaskFilter(5.2f * density, BlurMaskFilter.Blur.OUTER)
    private val markerOuterGlowFilter = BlurMaskFilter(3.4f * density, BlurMaskFilter.Blur.OUTER)

    private val arcGlowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeJoin = Paint.Join.ROUND
        strokeCap = Paint.Cap.ROUND
        maskFilter = arcOuterGlowFilter
    }

    private val metalFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }

    private val arcEdgePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeJoin = Paint.Join.MITER
    }

    private val markerGlowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeJoin = Paint.Join.ROUND
        maskFilter = markerOuterGlowFilter
    }

    private val markerFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }

    private val markerEdgePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeJoin = Paint.Join.MITER
    }

    private var openProgress: Float = 0f
    private var openTarget: Float = 0f
    private var openAnimator: ValueAnimator? = null

    private var pulseBoost: Float = 0f
    private var pulseAnimator: ValueAnimator? = null

    private var touchPressProgress: Float = 0f
    private var touchPressTarget: Float = 0f
    private var touchPressAnimator: ValueAnimator? = null

    private var ignitionStrength: Float = 0f
    private var ignitionAnimator: ValueAnimator? = null

    private val openOvershootInterpolator = OvershootInterpolator(1.45f)
    private val fastOutSlowInInterpolator = PathInterpolator(0.4f, 0f, 0.2f, 1f)
    private val linearInterpolator = LinearInterpolator()

    init {
        isClickable = true
        isFocusable = true
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) {
            setLayerType(LAYER_TYPE_SOFTWARE, null)
        }
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        val baseR = min(w, h) * 0.39f
        if (baseR <= 0f) {
            geometryRadius = 0f
            return
        }
        geometryRadius = baseR
        rebuildGeometry(baseR)
        rebuildMetalShaderIfReady()
    }

    private fun rebuildGeometry(outerR: Float) {
        arcsPath.reset()
        markersPath.reset()

        val innerR = outerR * 0.64f
        val bevelDepth = outerR * 0.115f
        val midR = outerR - bevelDepth

        outerRect.set(-outerR, -outerR, outerR, outerR)
        innerRect.set(-innerR, -innerR, innerR, innerR)

        val innerHalfDeg = 20.5f
        val bevelHalfDeg = 25.5f
        val outerHalfDeg = 21.5f

        val arcCenters = floatArrayOf(45f, 135f, 225f, 315f)
        for (centerDeg in arcCenters) {
            val a0 = centerDeg - innerHalfDeg
            val a1 = centerDeg - bevelHalfDeg
            val a2 = centerDeg - outerHalfDeg
            val a3 = centerDeg + outerHalfDeg
            val a4 = centerDeg + bevelHalfDeg
            val a5 = centerDeg + innerHalfDeg

            val p0x = innerR * cosDeg(a0)
            val p0y = innerR * sinDeg(a0)
            val p1x = midR * cosDeg(a1)
            val p1y = midR * sinDeg(a1)
            val p2x = outerR * cosDeg(a2)
            val p2y = outerR * sinDeg(a2)
            val p4x = midR * cosDeg(a4)
            val p4y = midR * sinDeg(a4)
            val p5x = innerR * cosDeg(a5)
            val p5y = innerR * sinDeg(a5)

            arcsPath.moveTo(p0x, p0y)
            arcsPath.lineTo(p1x, p1y)
            arcsPath.lineTo(p2x, p2y)
            arcsPath.arcTo(outerRect, a2, outerHalfDeg * 2f, false)
            arcsPath.lineTo(p4x, p4y)
            arcsPath.lineTo(p5x, p5y)
            arcsPath.arcTo(innerRect, a5, -(innerHalfDeg * 2f), false)
            arcsPath.close()
        }

        // 4 small tactical triangular markers pointing inward at 0°, 90°, 180°, 270°
        val tipR = innerR * 0.62f
        val baseRMarker = innerR * 0.94f
        val notchR = innerR * 0.86f
        val markerHalfDeg = 7.8f
        val markerCenters = floatArrayOf(0f, 90f, 180f, 270f)
        for (deg in markerCenters) {
            val tx = tipR * cosDeg(deg)
            val ty = tipR * sinDeg(deg)
            val rx = baseRMarker * cosDeg(deg + markerHalfDeg)
            val ry = baseRMarker * sinDeg(deg + markerHalfDeg)
            val nx = notchR * cosDeg(deg)
            val ny = notchR * sinDeg(deg)
            val lx = baseRMarker * cosDeg(deg - markerHalfDeg)
            val ly = baseRMarker * sinDeg(deg - markerHalfDeg)

            markersPath.moveTo(tx, ty)
            markersPath.lineTo(rx, ry)
            markersPath.lineTo(nx, ny)
            markersPath.lineTo(lx, ly)
            markersPath.close()
        }
    }

    private fun rebuildMetalShaderIfReady() {
        val r = geometryRadius
        if (r <= 0f) return
        val colors = when {
            stealthLowPowerMode -> intArrayOf(
                Color.argb(216, 6, 10, 16),
                Color.argb(206, 2, 4, 8),
                Color.argb(216, 8, 14, 22)
            )
            hagalelThemeMode -> intArrayOf(
                Color.argb(232, 22, 25, 34),
                Color.argb(226, 13, 14, 18),
                Color.argb(234, 18, 21, 28)
            )
            auraQuartzThemeMode -> intArrayOf(
                Color.argb(224, 42, 23, 49),
                Color.argb(204, 22, 13, 24),
                Color.argb(220, 52, 27, 58)
            )
            floraEtereaThemeMode -> intArrayOf(
                Color.argb(224, 13, 34, 27),
                Color.argb(206, 7, 20, 16),
                Color.argb(220, 16, 42, 33)
            )
            kintsugiLunarThemeMode -> intArrayOf(
                Color.argb(232, 24, 24, 29),
                Color.argb(226, 17, 17, 20),
                Color.argb(234, 22, 22, 26)
            )
            relojoariaAstralThemeMode -> intArrayOf(
                Color.argb(234, 18, 29, 61),
                Color.argb(228, 11, 19, 43),
                Color.argb(234, 15, 24, 52)
            )
            mayaThemeMode -> intArrayOf(
                Color.argb(214, 28, 26, 32),
                Color.argb(198, 12, 13, 18),
                Color.argb(212, 36, 32, 38)
            )
            else -> intArrayOf(
                Color.argb(216, 18, 29, 48),
                Color.argb(196, 8, 14, 24),
                Color.argb(212, 24, 39, 62)
            )
        }
        metalShader = LinearGradient(
            -r, -r, r, r,
            colors,
            floatArrayOf(0f, 0.52f, 1f),
            Shader.TileMode.CLAMP
        )
        metalFillPaint.shader = metalShader
    }

    private fun resolvePrimaryColor(): Int = when {
        stealthLowPowerMode -> StealthVisualPalette.COLOR_STEALTH_CYAN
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

    private fun resolveSecondaryColor(): Int = when {
        stealthLowPowerMode -> StealthVisualPalette.COLOR_STEALTH_CYAN_DIM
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

    private fun glowScaleFactor(): Float {
        val base = if (!customAccentEnabled) 1f else (glowIntensityPercent / 68f).coerceIn(0f, 1.55f)
        return if (stealthLowPowerMode) base * StealthVisualPalette.GLOW_INTENSITY_FACTOR else base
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

    fun animatePortalOpen() {
        openAnimator?.cancel()
        openAnimator = null
        pulseAnimator?.cancel()
        pulseAnimator = null

        if (isReducedMotionEnabled()) {
            openTarget = 1f
            openProgress = 1f
            pulseBoost = 0f
            invalidate()
            return
        }

        openTarget = 1f
        val startOpen = openProgress
        openAnimator = ValueAnimator.ofFloat(startOpen, 1f).apply {
            duration = if (stealthLowPowerMode) 190L else 360L
            interpolator = if (stealthLowPowerMode) fastOutSlowInInterpolator else openOvershootInterpolator
            addUpdateListener { anim ->
                openProgress = anim.animatedValue as Float
                invalidate()
            }
            start()
        }

        val pulsePeak = if (stealthLowPowerMode) 0.35f else 1f
        pulseAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = if (stealthLowPowerMode) 180L else 340L
            interpolator = linearInterpolator
            addUpdateListener { anim ->
                val raw = anim.animatedValue as Float
                pulseBoost = pulsePeak * sin(raw * PI.toFloat()).pow(0.75f).coerceIn(0f, 1f)
                invalidate()
            }
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationCancel(animation: Animator) {
                    pulseBoost = 0f
                    invalidate()
                }

                override fun onAnimationEnd(animation: Animator) {
                    pulseBoost = 0f
                    invalidate()
                }
            })
            start()
        }
    }

    fun animatePortalClose() {
        openAnimator?.cancel()
        openAnimator = null
        pulseAnimator?.cancel()
        pulseAnimator = null

        if (isReducedMotionEnabled()) {
            openTarget = 0f
            openProgress = 0f
            pulseBoost = 0f
            invalidate()
            return
        }

        openTarget = 0f
        val startOpen = openProgress
        if (abs(startOpen) < 0.005f) {
            openProgress = 0f
            pulseBoost = 0f
            invalidate()
            return
        }

        openAnimator = ValueAnimator.ofFloat(startOpen, 0f).apply {
            duration = if (stealthLowPowerMode) 180L else 320L
            interpolator = fastOutSlowInInterpolator
            addUpdateListener { anim ->
                openProgress = anim.animatedValue as Float
                invalidate()
            }
            start()
        }

        val settlePeak = if (stealthLowPowerMode) 0.2f else 0.45f
        pulseAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = if (stealthLowPowerMode) 160L else 260L
            interpolator = linearInterpolator
            addUpdateListener { anim ->
                val raw = anim.animatedValue as Float
                pulseBoost = settlePeak * sin(raw * PI.toFloat()).coerceIn(0f, 1f)
                invalidate()
            }
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationCancel(animation: Animator) {
                    pulseBoost = 0f
                    invalidate()
                }

                override fun onAnimationEnd(animation: Animator) {
                    pulseBoost = 0f
                    invalidate()
                }
            })
            start()
        }
    }

    fun triggerIgnitionPulse(startDelayMs: Long = 0L) {
        if (stealthLowPowerMode || isReducedMotionEnabled()) return
        ignitionAnimator?.cancel()
        ignitionStrength = 0f
        ignitionAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
            this.startDelay = startDelayMs.coerceAtLeast(0L)
            duration = 210L
            interpolator = linearInterpolator
            addUpdateListener { anim ->
                val raw = anim.animatedValue as Float
                ignitionStrength = sin(raw * PI.toFloat()).pow(0.85f).coerceIn(0f, 1f)
                invalidate()
            }
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationCancel(animation: Animator) {
                    ignitionStrength = 0f
                    invalidate()
                }

                override fun onAnimationEnd(animation: Animator) {
                    ignitionStrength = 0f
                    invalidate()
                }
            })
            start()
        }
    }

    fun cancelIgnitionPulse() {
        ignitionAnimator?.cancel()
        ignitionAnimator = null
        if (ignitionStrength != 0f) {
            ignitionStrength = 0f
            invalidate()
        }
    }

    private fun animateTouchPress(target: Float, durationMs: Long) {
        val cleanTarget = target.coerceIn(0f, 1f)
        if (touchPressTarget == cleanTarget && touchPressAnimator?.isRunning == true) return
        touchPressTarget = cleanTarget
        touchPressAnimator?.cancel()
        touchPressAnimator = null
        if (isReducedMotionEnabled()) {
            touchPressProgress = cleanTarget
            invalidate()
            return
        }
        if (abs(touchPressProgress - cleanTarget) < 0.01f) {
            touchPressProgress = cleanTarget
            invalidate()
            return
        }
        touchPressAnimator = ValueAnimator.ofFloat(touchPressProgress, cleanTarget).apply {
            duration = durationMs
            interpolator = fastOutSlowInInterpolator
            addUpdateListener { anim ->
                touchPressProgress = anim.animatedValue as Float
                invalidate()
            }
            start()
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                animateTouchPress(1f, 85L)
            }
            MotionEvent.ACTION_MOVE -> {
                val margin = 4f * density
                val inside = event.x in -margin..(width + margin) &&
                    event.y in -margin..(height + margin)
                animateTouchPress(if (inside) 1f else 0f, if (inside) 85L else 150L)
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                animateTouchPress(0f, 160L)
            }
        }
        return super.onTouchEvent(event)
    }

    override fun onHoverEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_HOVER_ENTER, MotionEvent.ACTION_HOVER_MOVE ->
                animateTouchPress(0.45f, 100L)
            MotionEvent.ACTION_HOVER_EXIT ->
                animateTouchPress(0f, 180L)
        }
        return super.onHoverEvent(event)
    }

    override fun onDetachedFromWindow() {
        openAnimator?.cancel()
        openAnimator = null
        pulseAnimator?.cancel()
        pulseAnimator = null
        touchPressAnimator?.cancel()
        touchPressAnimator = null
        ignitionAnimator?.cancel()
        ignitionAnimator = null
        pulseBoost = 0f
        touchPressProgress = 0f
        ignitionStrength = 0f
        super.onDetachedFromWindow()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (geometryRadius <= 0f) return

        val cx = width * 0.5f
        val cy = height * 0.5f

        val primaryColor = resolvePrimaryColor()
        val secondaryColor = resolveSecondaryColor()
        val glowScale = glowScaleFactor()

        val energyBoost = (pulseBoost * 0.9f + ignitionStrength * 0.65f + touchPressProgress * 0.40f)
            .coerceIn(0f, 1.35f)
        val arcScale = (1f + 0.085f * pulseBoost + 0.035f * ignitionStrength - 0.055f * touchPressProgress)
            .coerceIn(0.88f, 1.16f)
        val markerScale = (1f + 0.055f * pulseBoost + 0.025f * ignitionStrength - 0.045f * touchPressProgress)
            .coerceIn(0.90f, 1.12f)

        val arcRotationDeg = 45f * openProgress

        // 1. 4 Chamfered Metallic Arcs rotating 45° around the hollow center
        canvas.save()
        canvas.translate(cx, cy)
        canvas.scale(arcScale, arcScale)
        canvas.rotate(arcRotationDeg)

        val arcGlowAlpha = if ((hagalelThemeMode || kintsugiLunarThemeMode || relojoariaAstralThemeMode) && !customAccentEnabled) {
            0
        } else {
            ((96f + 115f * energyBoost) * glowScale).toInt().coerceIn(0, 245)
        }
        if (arcGlowAlpha > 0) {
            arcGlowPaint.color = primaryColor
            arcGlowPaint.alpha = arcGlowAlpha
            arcGlowPaint.strokeWidth = (3.4f + 1.8f * energyBoost) * density
            canvas.drawPath(arcsPath, arcGlowPaint)
        }

        metalFillPaint.alpha = when {
            stealthLowPowerMode -> 210
            hagalelThemeMode || kintsugiLunarThemeMode || relojoariaAstralThemeMode -> 236
            else -> 225
        }
        canvas.drawPath(arcsPath, metalFillPaint)

        val edgeBlendTarget = when {
            hagalelThemeMode -> Color.parseColor("#F4F6F9")
            auraQuartzThemeMode -> Color.parseColor("#FFF0F5")
            floraEtereaThemeMode -> Color.parseColor("#FFF8EE")
            kintsugiLunarThemeMode -> Color.parseColor("#F5F2EB")
            relojoariaAstralThemeMode -> Color.parseColor("#D8E2DC")
            else -> Color.WHITE
        }
        arcEdgePaint.color = lerpColor(primaryColor, edgeBlendTarget, (0.12f + 0.32f * energyBoost).coerceIn(0f, 0.55f))
        arcEdgePaint.alpha = (212f + 43f * energyBoost.coerceAtMost(1f)).toInt().coerceIn(0, 255)
        arcEdgePaint.strokeWidth = (1.30f + 0.35f * energyBoost.coerceAtMost(1f)) * density
        canvas.drawPath(arcsPath, arcEdgePaint)

        canvas.restore()

        // 2. 4 Stationary Tactical Inner Triangular Reticle Markers in the gaps
        canvas.save()
        canvas.translate(cx, cy)
        canvas.scale(markerScale, markerScale)

        val markerGlowAlpha = if ((hagalelThemeMode || kintsugiLunarThemeMode || relojoariaAstralThemeMode) && !customAccentEnabled) {
            0
        } else {
            ((88f + 120f * energyBoost) * glowScale).toInt().coerceIn(0, 240)
        }
        if (markerGlowAlpha > 0) {
            markerGlowPaint.color = secondaryColor
            markerGlowPaint.alpha = markerGlowAlpha
            markerGlowPaint.strokeWidth = (2.3f + 1.3f * energyBoost) * density
            canvas.drawPath(markersPath, markerGlowPaint)
        }

        markerFillPaint.color = secondaryColor
        markerFillPaint.alpha = when {
            stealthLowPowerMode -> 170
            hagalelThemeMode || kintsugiLunarThemeMode || relojoariaAstralThemeMode -> (220f + 35f * energyBoost.coerceAtMost(1f)).toInt().coerceIn(0, 255)
            else -> (205f + 50f * energyBoost.coerceAtMost(1f)).toInt().coerceIn(0, 255)
        }
        canvas.drawPath(markersPath, markerFillPaint)

        markerEdgePaint.color = lerpColor(secondaryColor, edgeBlendTarget, (0.28f + 0.30f * energyBoost).coerceIn(0f, 0.65f))
        markerEdgePaint.alpha = if (stealthLowPowerMode) 190 else 240
        markerEdgePaint.strokeWidth = 0.85f * density
        canvas.drawPath(markersPath, markerEdgePaint)

        canvas.restore()
    }

    private fun cosDeg(deg: Float): Float = cos(Math.toRadians(deg.toDouble())).toFloat()
    private fun sinDeg(deg: Float): Float = sin(Math.toRadians(deg.toDouble())).toFloat()

    private fun lerpColor(colorA: Int, colorB: Int, t: Float): Int {
        val c = t.coerceIn(0f, 1f)
        val a = (Color.alpha(colorA) + (Color.alpha(colorB) - Color.alpha(colorA)) * c).toInt()
        val r = (Color.red(colorA) + (Color.red(colorB) - Color.red(colorA)) * c).toInt()
        val g = (Color.green(colorA) + (Color.green(colorB) - Color.green(colorA)) * c).toInt()
        val b = (Color.blue(colorA) + (Color.blue(colorB) - Color.blue(colorA)) * c).toInt()
        return Color.argb(a, r, g, b)
    }
}
