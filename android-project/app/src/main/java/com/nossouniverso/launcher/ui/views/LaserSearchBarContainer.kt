package com.nossouniverso.launcher.ui.views

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PathMeasure
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.os.SystemClock
import android.util.AttributeSet
import android.view.animation.DecelerateInterpolator
import android.view.animation.LinearInterpolator
import android.view.animation.PathInterpolator
import android.widget.LinearLayout
import android.widget.TextView
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

/**
 * Lightweight 60/120fps Canvas-driven container for the bottom HUD command/search bar:
 * 1) On Focus: fires a 250ms laser scanline from bottom-center outward to left & right corners,
 *    illuminating the rounded contour with electric blue glow (#0088FF / #66CCFF) and pulsing '>'.
 * 2) While Typing: maintains a flowing plasma segment around the perimeter that boosts on keystrokes
 *    and smoothly decelerates when typing pauses.
 * 3) On Clear or Blur/IME Hide: retracts the illuminated border back to bottom-center in 200ms.
 */
class LaserSearchBarContainer @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : LinearLayout(context, attrs, defStyleAttr) {

    private val density = resources.displayMetrics.density

    private var surfaceColor: Int = Color.parseColor("#E60B121F")
    private var restingStrokeColor: Int = Color.argb(128, 34, 211, 238)
    private var cornerRadiusPx: Float = 11f * density

    private var promptView: TextView? = null
    private var restingPromptColor: Int = Color.parseColor("#22D3EE")
    private var tacticalNoGlowMode: Boolean = false
    private var activePrimaryColor: Int = COLOR_ELECTRIC_BLUE
    private var activeSecondaryColor: Int = COLOR_ELECTRIC_CYAN
    private var activeCoreColor: Int = COLOR_LASER_CORE

    var stealthLowPowerMode: Boolean = false
        set(value) {
            if (field != value) {
                field = value
                if (value) {
                    scanAnimator?.cancel()
                    scanAnimator = null
                    stopLoop()
                    typingEnergy = 0f
                    scanProgress = if (isLaserActive) 1f else 0f
                    applyPromptPulseVisual(0f, active = isLaserActive)
                }
                invalidate()
            }
        }

    private var isLaserActive: Boolean = false
    private var scanProgress: Float = 0f
    private var flowPhase: Float = 0f
    private var typingEnergy: Float = 0f
    private var promptPulsePhase: Float = 0f
    private var lastFrameMs: Long = 0L

    private var scanAnimator: ValueAnimator? = null
    private var loopAnimator: ValueAnimator? = null

    private val borderRect = RectF()
    private val leftHalfPath = Path()
    private val rightHalfPath = Path()
    private val fullPerimeterPath = Path()
    private val activeLeftPath = Path()
    private val activeRightPath = Path()
    private val flowSegmentPath1 = Path()
    private val flowSegmentPath2 = Path()

    private val leftMeasure = PathMeasure()
    private val rightMeasure = PathMeasure()
    private val fullMeasure = PathMeasure()
    private var leftLen: Float = 0f
    private var rightLen: Float = 0f
    private var fullLen: Float = 0f

    private val leftHeadPos = FloatArray(2)
    private val rightHeadPos = FloatArray(2)
    private val flowHeadPos = FloatArray(2)

    private var headGlowShader: RadialGradient? = null
    private val headMatrix = Matrix()

    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val restingStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = (1.1f * density).coerceAtLeast(1f)
    }
    private val outerGlowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        color = COLOR_ELECTRIC_BLUE
    }
    private val midGlowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        color = COLOR_ELECTRIC_CYAN
    }
    private val coreLaserPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        color = COLOR_LASER_CORE
    }
    private val plasmaOuterPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        color = COLOR_ELECTRIC_BLUE
    }
    private val plasmaCorePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        color = COLOR_LASER_CORE
    }
    private val nodePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }

    init {
        setWillNotDraw(false)
        background = null
    }

    fun configureStyle(
        surfaceColor: Int,
        restingStrokeColor: Int,
        cornerRadiusDp: Float = 11f,
        promptView: TextView? = null,
        restingPromptColor: Int = Color.parseColor("#22D3EE"),
        tacticalNoGlow: Boolean = false,
        activePrimaryColor: Int = COLOR_ELECTRIC_BLUE,
        activeSecondaryColor: Int = COLOR_ELECTRIC_CYAN,
        activeCoreColor: Int = COLOR_LASER_CORE
    ) {
        this.surfaceColor = surfaceColor
        this.restingStrokeColor = restingStrokeColor
        this.cornerRadiusPx = cornerRadiusDp * density
        this.promptView = promptView
        this.restingPromptColor = restingPromptColor
        this.tacticalNoGlowMode = tacticalNoGlow
        if (this.activePrimaryColor != activePrimaryColor ||
            this.activeSecondaryColor != activeSecondaryColor ||
            this.activeCoreColor != activeCoreColor
        ) {
            this.activePrimaryColor = activePrimaryColor
            this.activeSecondaryColor = activeSecondaryColor
            this.activeCoreColor = activeCoreColor
            headGlowShader = null
        }
        outerGlowPaint.color = activePrimaryColor
        midGlowPaint.color = activeSecondaryColor
        coreLaserPaint.color = activeCoreColor
        plasmaOuterPaint.color = activePrimaryColor
        plasmaCorePaint.color = activeCoreColor
        background = null
        rebuildPathsIfReady()
        invalidate()
    }

    fun setSearchFocused(focused: Boolean) {
        if (focused) {
            igniteLaserOutward()
        } else {
            retractToRest()
        }
    }

    fun ensureFocusedLaserActive() {
        if (!isLaserActive) {
            igniteLaserOutward()
        }
    }

    fun onTypingActivity() {
        if (!isLaserActive) {
            igniteLaserOutward()
        }
        if (stealthLowPowerMode) {
            typingEnergy = 0f
            return
        }
        typingEnergy = 1f
        if (!HilmTransitionAnimator.isSystemReducedMotionEnabled(context)) {
            ensureLoopRunning()
        }
        invalidate()
    }

    fun igniteLaserOutward() {
        val wasActive = isLaserActive
        isLaserActive = true
        if (stealthLowPowerMode || HilmTransitionAnimator.isSystemReducedMotionEnabled(context)) {
            scanAnimator?.cancel()
            scanAnimator = null
            stopLoop()
            scanProgress = 1f
            typingEnergy = 0f
            applyPromptPulseVisual(0.4f, active = true)
            invalidate()
            return
        }
        if (wasActive && scanAnimator?.isRunning == true) return

        scanAnimator?.cancel()
        val start = scanProgress.coerceIn(0f, 1f)
        if (start >= 0.995f) {
            scanProgress = 1f
            ensureLoopRunning()
            invalidate()
            return
        }
        val durationMs = ((1f - start) * FOCUS_SCAN_DURATION_MS)
            .toLong()
            .coerceIn(40L, FOCUS_SCAN_DURATION_MS)
        scanAnimator = ValueAnimator.ofFloat(start, 1f).apply {
            duration = durationMs
            interpolator = SCAN_OUT_EASING
            addUpdateListener { anim ->
                scanProgress = anim.animatedValue as Float
                invalidate()
            }
            start()
        }
        ensureLoopRunning()
    }

    fun retractToRest() {
        val wasInactive = !isLaserActive
        isLaserActive = false
        typingEnergy = 0f
        if (stealthLowPowerMode || HilmTransitionAnimator.isSystemReducedMotionEnabled(context)) {
            scanAnimator?.cancel()
            scanAnimator = null
            scanProgress = 0f
            stopLoop()
            applyPromptPulseVisual(0f, active = false)
            invalidate()
            return
        }
        if (wasInactive && scanAnimator?.isRunning == true) return

        scanAnimator?.cancel()
        val start = scanProgress.coerceIn(0f, 1f)
        if (start <= 0.005f) {
            scanProgress = 0f
            stopLoop()
            applyPromptPulseVisual(0f, active = false)
            invalidate()
            return
        }
        val durationMs = (start * RETRACT_DURATION_MS)
            .toLong()
            .coerceIn(40L, RETRACT_DURATION_MS)
        scanAnimator = ValueAnimator.ofFloat(start, 0f).apply {
            duration = durationMs
            interpolator = RETRACT_EASING
            addUpdateListener { anim ->
                scanProgress = anim.animatedValue as Float
                if (scanProgress <= 0.01f && !isLaserActive) {
                    applyPromptPulseVisual(0f, active = false)
                }
                invalidate()
            }
            addListener(object : android.animation.AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: android.animation.Animator) {
                    if (!isLaserActive && scanProgress <= 0.01f) {
                        scanProgress = 0f
                        stopLoop()
                        applyPromptPulseVisual(0f, active = false)
                        invalidate()
                    }
                }
            })
            start()
        }
    }

    fun cancelAnimations() {
        scanAnimator?.cancel()
        scanAnimator = null
        stopLoop()
        isLaserActive = false
        scanProgress = 0f
        typingEnergy = 0f
        applyPromptPulseVisual(0f, active = false)
        invalidate()
    }

    override fun onDetachedFromWindow() {
        scanAnimator?.cancel()
        scanAnimator = null
        stopLoop()
        super.onDetachedFromWindow()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        rebuildPathsIfReady()
    }

    private fun rebuildPathsIfReady() {
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        val inset = 2.4f * density
        borderRect.set(inset, inset, w - inset, h - inset)
        val r = cornerRadiusPx.coerceIn(2f * density, min(borderRect.width(), borderRect.height()) * 0.48f)
        val cx = borderRect.centerX()
        val left = borderRect.left
        val top = borderRect.top
        val right = borderRect.right
        val bottom = borderRect.bottom

        // Left half: bottom-center -> bottom-left -> top-left -> top-center
        leftHalfPath.reset()
        leftHalfPath.moveTo(cx, bottom)
        leftHalfPath.lineTo(left + r, bottom)
        leftHalfPath.arcTo(left, bottom - 2f * r, left + 2f * r, bottom, 90f, 90f, false)
        leftHalfPath.lineTo(left, top + r)
        leftHalfPath.arcTo(left, top, left + 2f * r, top + 2f * r, 180f, 90f, false)
        leftHalfPath.lineTo(cx, top)
        leftMeasure.setPath(leftHalfPath, false)
        leftLen = leftMeasure.length

        // Right half: bottom-center -> bottom-right -> top-right -> top-center
        rightHalfPath.reset()
        rightHalfPath.moveTo(cx, bottom)
        rightHalfPath.lineTo(right - r, bottom)
        rightHalfPath.arcTo(right - 2f * r, bottom - 2f * r, right, bottom, 90f, -90f, false)
        rightHalfPath.lineTo(right, top + r)
        rightHalfPath.arcTo(right - 2f * r, top, right, top + 2f * r, 0f, -90f, false)
        rightHalfPath.lineTo(cx, top)
        rightMeasure.setPath(rightHalfPath, false)
        rightLen = rightMeasure.length

        fullPerimeterPath.reset()
        fullPerimeterPath.addRoundRect(borderRect, r, r, Path.Direction.CW)
        fullMeasure.setPath(fullPerimeterPath, true)
        fullLen = fullMeasure.length

        if (headGlowShader == null) {
            headGlowShader = RadialGradient(
                0f, 0f, 1f,
                intArrayOf(
                    activeCoreColor,
                    Color.argb(230, Color.red(activeSecondaryColor), Color.green(activeSecondaryColor), Color.blue(activeSecondaryColor)),
                    Color.argb(150, Color.red(activePrimaryColor), Color.green(activePrimaryColor), Color.blue(activePrimaryColor)),
                    Color.TRANSPARENT
                ),
                floatArrayOf(0f, 0.28f, 0.62f, 1f),
                Shader.TileMode.CLAMP
            )
        }
    }

    private fun ensureLoopRunning() {
        val existing = loopAnimator
        if (existing != null && existing.isRunning) return
        lastFrameMs = SystemClock.uptimeMillis()
        loopAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 1000L
            repeatCount = ValueAnimator.INFINITE
            interpolator = LinearInterpolator()
            addUpdateListener {
                val now = SystemClock.uptimeMillis()
                val dt = ((now - lastFrameMs).coerceIn(1L, 50L)) / 1000f
                lastFrameMs = now

                if (!isLaserActive && scanProgress <= 0.005f) {
                    stopLoop()
                    return@addUpdateListener
                }

                // Decelerate smoothly once keystrokes stop
                if (typingEnergy > 0.002f) {
                    typingEnergy = (typingEnergy * kotlin.math.exp(-dt * 2.25f)).coerceAtLeast(0f)
                    if (typingEnergy <= 0.005f) typingEnergy = 0f
                }

                val speedLapsPerSec = if (typingEnergy > 0.01f) {
                    0.22f + 1.35f * typingEnergy
                } else {
                    0.18f
                }
                flowPhase = (flowPhase + dt * speedLapsPerSec) % 1f

                if (isLaserActive) {
                    promptPulsePhase = (promptPulsePhase + dt * (1.15f + 0.95f * typingEnergy)) % 1f
                    val wave = 0.5f - 0.5f * cos(promptPulsePhase * TWO_PI)
                    applyPromptPulseVisual(wave, active = true)
                }

                invalidate()
            }
            start()
        }
    }

    private fun stopLoop() {
        loopAnimator?.cancel()
        loopAnimator = null
    }

    private fun applyPromptPulseVisual(wave: Float, active: Boolean) {
        val tv = promptView ?: return
        if (stealthLowPowerMode) {
            tv.scaleX = 1f
            tv.scaleY = 1f
            tv.setShadowLayer(0f, 0f, 0f, Color.TRANSPARENT)
            tv.setTextColor(
                if (active) StealthVisualPalette.COLOR_STEALTH_CYAN
                else StealthVisualPalette.COLOR_STEALTH_CYAN_DIM
            )
            return
        }
        if (!active || tv.visibility != VISIBLE) {
            tv.scaleX = 1f
            tv.scaleY = 1f
            tv.setTextColor(restingPromptColor)
            tv.setShadowLayer(0f, 0f, 0f, Color.TRANSPARENT)
            return
        }
        if (tacticalNoGlowMode) {
            val boostedWave = (wave * 0.72f + typingEnergy * 0.28f).coerceIn(0f, 1f)
            tv.scaleX = 1f + 0.08f * boostedWave
            tv.scaleY = 1f + 0.08f * boostedWave
            tv.setTextColor(if (boostedWave > 0.55f) activeSecondaryColor else activePrimaryColor)
            tv.setShadowLayer(0f, 0f, 0f, Color.TRANSPARENT)
            return
        }
        val boostedWave = (wave * 0.72f + typingEnergy * 0.28f).coerceIn(0f, 1f)
        val scale = 1f + 0.11f * boostedWave
        tv.scaleX = scale
        tv.scaleY = scale
        val r = lerpInt(Color.red(activePrimaryColor), Color.red(activeSecondaryColor), boostedWave)
        val g = lerpInt(Color.green(activePrimaryColor), Color.green(activeSecondaryColor), boostedWave)
        val b = lerpInt(Color.blue(activePrimaryColor), Color.blue(activeSecondaryColor), boostedWave)
        tv.setTextColor(Color.rgb(r, g, b))
        tv.setShadowLayer(
            (4f + 5f * boostedWave) * density,
            0f,
            0f,
            Color.argb(
                (150 + 90 * boostedWave).toInt(),
                Color.red(activePrimaryColor),
                Color.green(activePrimaryColor),
                Color.blue(activePrimaryColor)
            )
        )
    }

    override fun onDraw(canvas: Canvas) {
        if (width <= 0 || height <= 0) {
            super.onDraw(canvas)
            return
        }
        if (leftLen <= 0f || rightLen <= 0f || fullLen <= 0f) {
            rebuildPathsIfReady()
        }

        val r = cornerRadiusPx.coerceIn(2f * density, min(borderRect.width(), borderRect.height()) * 0.48f)

        if (stealthLowPowerMode) {
            fillPaint.color = Color.BLACK
            canvas.drawRoundRect(borderRect, r, r, fillPaint)
            restingStrokePaint.color = if (isLaserActive) {
                StealthVisualPalette.COLOR_STEALTH_CYAN
            } else {
                StealthVisualPalette.COLOR_STEALTH_CYAN_DIM
            }
            restingStrokePaint.alpha = StealthVisualPalette.scaleAlpha(if (isLaserActive) 220 else 145, true)
            canvas.drawRoundRect(borderRect, r, r, restingStrokePaint)
            super.onDraw(canvas)
            return
        }

        // Dark HUD fill + discreet resting border
        fillPaint.color = surfaceColor
        canvas.drawRoundRect(borderRect, r, r, fillPaint)

        restingStrokePaint.color = restingStrokeColor
        restingStrokePaint.alpha = Color.alpha(restingStrokeColor)
        canvas.drawRoundRect(borderRect, r, r, restingStrokePaint)

        val scan = scanProgress.coerceIn(0f, 1f)
        if (scan > 0.01f && leftLen > 0f && rightLen > 0f) {
            val leftDist = scan * leftLen
            val rightDist = scan * rightLen

            activeLeftPath.reset()
            leftMeasure.getSegment(0f, leftDist, activeLeftPath, true)
            activeRightPath.reset()
            rightMeasure.getSegment(0f, rightDist, activeRightPath, true)

            val glowStrength = scan.pow(0.75f)
            val energyBoost = 1f + 0.30f * typingEnergy

            if (!tacticalNoGlowMode) {
                // Outer neon halo
                outerGlowPaint.strokeWidth = (5.4f + 1.4f * typingEnergy) * density
                outerGlowPaint.alpha = (115f * glowStrength * energyBoost).toInt().coerceIn(0, 175)
                canvas.drawPath(activeLeftPath, outerGlowPaint)
                canvas.drawPath(activeRightPath, outerGlowPaint)
            }

            // Crisp mid line
            midGlowPaint.strokeWidth = (if (tacticalNoGlowMode) 1.75f else 2.4f) * density
            midGlowPaint.alpha = (210f * glowStrength).toInt().coerceIn(0, 245)
            canvas.drawPath(activeLeftPath, midGlowPaint)
            canvas.drawPath(activeRightPath, midGlowPaint)

            // Fine technical core
            coreLaserPaint.strokeWidth = 1.05f * density
            coreLaserPaint.alpha = (if (tacticalNoGlowMode) 190f else 225f * glowStrength).toInt().coerceIn(0, 255)
            canvas.drawPath(activeLeftPath, coreLaserPaint)
            canvas.drawPath(activeRightPath, coreLaserPaint)

            // Racing scanline laser heads (while expanding outward or retracting to center)
            if (!tacticalNoGlowMode && scan < 0.99f) {
                leftMeasure.getPosTan(leftDist, leftHeadPos, null)
                rightMeasure.getPosTan(rightDist, rightHeadPos, null)
                val headRadius = (7.5f + 3.0f * (1f - scan)) * density
                val headAlpha = (235f * sin(scan * PI.toFloat()).coerceAtLeast(0.35f)).toInt().coerceIn(0, 255)
                drawLaserNode(canvas, leftHeadPos[0], leftHeadPos[1], headRadius, headAlpha)
                drawLaserNode(canvas, rightHeadPos[0], rightHeadPos[1], headRadius, headAlpha)
            }

            // Bottom-center origin flare during initial burst / final retract convergence
            if (!tacticalNoGlowMode && scan < 0.42f) {
                val originStrength = (1f - scan / 0.42f).coerceIn(0f, 1f)
                drawLaserNode(
                    canvas,
                    borderRect.centerX(),
                    borderRect.bottom,
                    (11f * originStrength + 3f) * density,
                    (240f * originStrength).toInt().coerceIn(0, 255)
                )
            }

            // Flowing plasma / telemetry sweep along perimeter while actively typing
            val plasmaVisibility = (scan * (0.28f + 0.72f * typingEnergy)).coerceIn(0f, 1f)
            if (scan > 0.85f && fullLen > 0f && plasmaVisibility > 0.04f) {
                val segLen = fullLen * (0.12f + 0.10f * typingEnergy)
                val start1 = flowPhase * fullLen
                val start2 = ((flowPhase + 0.5f) % 1f) * fullLen

                extractWrappedSegment(start1, segLen, flowSegmentPath1)
                extractWrappedSegment(start2, segLen, flowSegmentPath2)

                if (!tacticalNoGlowMode) {
                    plasmaOuterPaint.strokeWidth = (4.6f + 1.8f * typingEnergy) * density
                    plasmaOuterPaint.alpha = (120f * plasmaVisibility).toInt().coerceIn(0, 175)
                    canvas.drawPath(flowSegmentPath1, plasmaOuterPaint)
                    canvas.drawPath(flowSegmentPath2, plasmaOuterPaint)
                }

                plasmaCorePaint.strokeWidth = 1.55f * density
                plasmaCorePaint.alpha = (235f * plasmaVisibility).toInt().coerceIn(0, 255)
                canvas.drawPath(flowSegmentPath1, plasmaCorePaint)
                canvas.drawPath(flowSegmentPath2, plasmaCorePaint)

                if (!tacticalNoGlowMode && typingEnergy > 0.08f) {
                    val headDist1 = (start1 + segLen) % fullLen
                    val headDist2 = (start2 + segLen) % fullLen
                    fullMeasure.getPosTan(headDist1, flowHeadPos, null)
                    drawLaserNode(
                        canvas,
                        flowHeadPos[0],
                        flowHeadPos[1],
                        5.5f * density,
                        (215f * typingEnergy).toInt().coerceIn(0, 235)
                    )
                    fullMeasure.getPosTan(headDist2, flowHeadPos, null)
                    drawLaserNode(
                        canvas,
                        flowHeadPos[0],
                        flowHeadPos[1],
                        5.5f * density,
                        (215f * typingEnergy).toInt().coerceIn(0, 235)
                    )
                }
            }
        }

        super.onDraw(canvas)
    }

    private fun extractWrappedSegment(startDist: Float, segLen: Float, outPath: Path) {
        outPath.reset()
        if (fullLen <= 0f) return
        val s = ((startDist % fullLen) + fullLen) % fullLen
        val end = s + segLen
        if (end <= fullLen) {
            fullMeasure.getSegment(s, end, outPath, true)
        } else {
            fullMeasure.getSegment(s, fullLen, outPath, true)
            fullMeasure.getSegment(0f, end - fullLen, outPath, true)
        }
    }

    private fun drawLaserNode(canvas: Canvas, x: Float, y: Float, radius: Float, alpha: Int) {
        val shader = headGlowShader ?: return
        if (alpha <= 4 || radius <= 0f) return
        headMatrix.reset()
        headMatrix.setScale(radius, radius)
        headMatrix.postTranslate(x, y)
        shader.setLocalMatrix(headMatrix)
        nodePaint.shader = shader
        nodePaint.alpha = alpha.coerceIn(0, 255)
        canvas.drawCircle(x, y, radius, nodePaint)
    }

    private fun lerpInt(a: Int, b: Int, t: Float): Int {
        return (a + (b - a) * t.coerceIn(0f, 1f)).toInt()
    }

    companion object {
        private const val FOCUS_SCAN_DURATION_MS = 250L
        private const val RETRACT_DURATION_MS = 200L
        private const val TWO_PI = (2.0 * PI).toFloat()

        private val COLOR_ELECTRIC_BLUE = Color.parseColor("#0088FF")
        private val COLOR_ELECTRIC_CYAN = Color.parseColor("#66CCFF")
        private val COLOR_LASER_CORE = Color.parseColor("#E6F7FF")

        private val SCAN_OUT_EASING = PathInterpolator(0.22f, 1f, 0.36f, 1f)
        private val RETRACT_EASING = DecelerateInterpolator(1.4f)
    }
}
