package com.nossouniverso.launcher.ui.views

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.os.SystemClock
import android.util.AttributeSet
import android.view.View
import android.view.animation.DecelerateInterpolator
import android.view.animation.LinearInterpolator
import android.view.animation.PathInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import com.nossouniverso.launcher.R
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

/**
 * Hardware-friendly interactive container for launcher grid icons:
 * 1) Press (ACTION_DOWN): retracts icon to 0.92f in 80ms while surging electric neon-blue glow
 *    and agitated lightning sparks ("energy charging").
 * 2) Release / Click (ACTION_UP): triggers an Overload shockwave (#0088FF -> #FFFFFF, 150ms fade-out),
 *    springs icon to 1.08f -> 1.0f with a rapid white-blue silhouette/contour flash, and invokes
 *    launch callback within ~120ms (never delaying startActivity).
 * 3) Cancel (ACTION_CANCEL / scroll): smoothly restores scale and fades charge with zero flash.
 */
class ElectricIconTouchFrame @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : FrameLayout(context, attrs, defStyleAttr) {

    private val density = resources.displayMetrics.density

    private var iconTargetRef: View? = null

    private var chargeLevel: Float = 0f
    private var overloadProgress: Float = 0f
    private var flashStrength: Float = 0f
    private var ignitionStrength: Float = 0f
    private var lastAppliedFlashBucket: Int = -1

    var isPressCharging: Boolean = false
        private set
    var isOverloading: Boolean = false
        private set

    var stealthLowPowerMode: Boolean = false
        set(value) {
            if (field != value) {
                field = value
                if (value) {
                    sparkLoopAnimator?.cancel()
                    sparkLoopAnimator = null
                    cancelIgnitionPulse()
                }
                applyStealthIconFilterIfIdle(getIconTargetView())
                invalidate()
            }
        }

    private var chargeAnimator: ValueAnimator? = null
    private var overloadAnimator: ValueAnimator? = null
    private var ignitionAnimator: ValueAnimator? = null
    private var sparkLoopAnimator: ValueAnimator? = null

    private var activeLaunchCallback: (() -> Unit)? = null
    private var launchDispatched: Boolean = false

    private var rngState: Int = 0x5F3759DF
    private var lastArcStepMs: Long = 0L

    // Pre-allocated lightning paths & spark particle arrays (zero GC allocations in onDraw/dispatchDraw)
    private val arcPaths = Array(ARC_COUNT) { Path() }
    private val sparkAngle = FloatArray(SPARK_COUNT) { i -> (i.toFloat() / SPARK_COUNT) * TWO_PI }
    private val sparkDistFactor = FloatArray(SPARK_COUNT) { i -> 0.88f + (i % 3) * 0.14f }
    private val sparkSizeFactor = FloatArray(SPARK_COUNT) { i -> 0.85f + (i % 4) * 0.28f }
    private val sparkAlphaWeight = FloatArray(SPARK_COUNT) { i -> 0.55f + (i % 3) * 0.22f }

    private val auraMatrix = Matrix()
    private var auraShader: RadialGradient? = null
    private var burstShader: RadialGradient? = null

    private val auraPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val burstPaint = Paint(Paint.ANTI_ALIAS_FLAG)

    private val chargeRimOuterPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = COLOR_ELECTRIC_BLUE
    }
    private val chargeRimInnerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = COLOR_ELECTRIC_CYAN
    }

    private val arcOuterPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        color = COLOR_ELECTRIC_BLUE
    }
    private val arcCorePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        color = COLOR_ICE_WHITE_BLUE
    }

    private val sparkPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.WHITE
    }

    private val shockwaveOuterPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = COLOR_ELECTRIC_BLUE
    }
    private val shockwaveMidPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = COLOR_ELECTRIC_SKY
    }
    private val shockwaveCorePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = Color.WHITE
    }

    private val contourFlashOuterPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = COLOR_ELECTRIC_BLUE
    }
    private val contourFlashCorePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = Color.WHITE
    }

    private var ignitionFloorShader: LinearGradient? = null
    private var ignitionHaloShader: RadialGradient? = null
    private val ignitionLinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val ignitionReflectionPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val ignitionArcOuterPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        color = COLOR_ELECTRIC_BLUE
    }
    private val ignitionArcCorePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        color = COLOR_IGNITION_CYAN
    }
    private val ignitionRect = RectF()

    private val stealthContourPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = StealthVisualPalette.COLOR_STEALTH_CYAN
    }

    init {
        setWillNotDraw(false)
        clipChildren = false
        clipToPadding = false
    }

    fun setIconTarget(view: View) {
        iconTargetRef = view
        applyStealthIconFilterIfIdle(view)
    }

    fun getIconTargetView(): View {
        iconTargetRef?.let { return it }
        val byId = findViewById<View>(R.id.imgAppIcon)
        if (byId != null) {
            iconTargetRef = byId
            return byId
        }
        for (i in 0 until childCount) {
            val child = getChildAt(i)
            if (child is ImageView) {
                iconTargetRef = child
                return child
            }
        }
        return this
    }

    /**
     * Stage 1 (ACTION_DOWN):
     * Retracts icon from 1.0f to 0.92f in 80ms while charging electric blue glow and agitated sparks.
     */
    fun startPressCharge() {
        if (HilmTransitionAnimator.isSystemReducedMotionEnabled(context)) return
        cancelIgnitionPulse()
        if (isOverloading) {
            overloadAnimator?.cancel()
            overloadAnimator = null
            isOverloading = false
            overloadProgress = 0f
            activeLaunchCallback = null
        }

        val target = getIconTargetView()
        HilmTransitionAnimator.cancelRunning(target)
        target.translationX = 0f
        target.translationY = 0f
        target.rotation = 0f
        target.rotationX = 0f
        target.rotationY = 0f

        if (stealthLowPowerMode) {
            isPressCharging = true
            chargeLevel = 1f
            target.animate()
                .scaleX(STEALTH_PRESS_SCALE)
                .scaleY(STEALTH_PRESS_SCALE)
                .alpha(0.84f)
                .setDuration(STEALTH_PRESS_DURATION_MS)
                .setInterpolator(PRESS_DECEL)
                .start()
            invalidate()
            return
        }

        isPressCharging = true
        target.alpha = 1f
        target.animate()
            .scaleX(PRESS_SCALE)
            .scaleY(PRESS_SCALE)
            .setDuration(PRESS_DURATION_MS)
            .setInterpolator(PRESS_DECEL)
            .start()

        chargeAnimator?.cancel()
        val startCharge = chargeLevel
        chargeAnimator = ValueAnimator.ofFloat(startCharge, 1f).apply {
            duration = ((1f - startCharge) * PRESS_DURATION_MS).toLong().coerceIn(25L, PRESS_DURATION_MS)
            interpolator = PRESS_DECEL
            addUpdateListener { anim ->
                chargeLevel = anim.animatedValue as Float
                invalidate()
            }
            start()
        }

        ensureSparkLoopRunning()
        regenLightningPaths(force = true)
        invalidate()
    }

    /**
     * Stage 2 cancellation (ACTION_CANCEL / scroll / outside drag):
     * Restores icon scale to 1.0f cleanly and fades electric charge without shockwave.
     */
    fun cancelPressSmoothly() {
        if (!isPressCharging && chargeLevel <= 0f) return
        isPressCharging = false

        val target = getIconTargetView()
        target.animate().cancel()
        target.animate()
            .scaleX(1f)
            .scaleY(1f)
            .alpha(1f)
            .setDuration(if (stealthLowPowerMode) STEALTH_LAUNCH_DURATION_MS else CANCEL_RESTORE_MS)
            .setInterpolator(PRESS_DECEL)
            .start()

        applyStealthIconFilterIfIdle(target)

        if (stealthLowPowerMode) {
            chargeLevel = 0f
            invalidate()
            return
        }

        chargeAnimator?.cancel()
        val startCharge = chargeLevel
        if (startCharge > 0f) {
            chargeAnimator = ValueAnimator.ofFloat(startCharge, 0f).apply {
                duration = CANCEL_FADE_MS
                interpolator = PRESS_DECEL
                addUpdateListener { anim ->
                    chargeLevel = anim.animatedValue as Float
                    invalidate()
                }
                addListener(object : AnimatorListenerAdapter() {
                    override fun onAnimationEnd(animation: Animator) {
                        chargeLevel = 0f
                        stopSparkLoopIfIdle()
                        invalidate()
                    }
                })
                start()
            }
        } else {
            stopSparkLoopIfIdle()
            invalidate()
        }
    }

    /**
     * Stage 2 ("Overload" Pulse on ACTION_UP / Click):
     * - Circular shockwave (#0088FF -> #FFFFFF) expands outward in 150ms fading out.
     * - Icon springs to 1.08f -> 1.0f with a rapid white-blue contour flash.
     * - Triggers onLaunchReady at ~launchDelayMs (120ms) so ActivityOptions never lag.
     */
    fun triggerOverloadLaunch(
        launchDelayMs: Long = DEFAULT_LAUNCH_DELAY_MS,
        onLaunchReady: (() -> Unit)? = null
    ) {
        val target = getIconTargetView()
        if (HilmTransitionAnimator.isSystemReducedMotionEnabled(context)) {
            resetImmediate()
            onLaunchReady?.invoke()
            return
        }

        if (stealthLowPowerMode) {
            isPressCharging = false
            isOverloading = false
            chargeLevel = 0f
            overloadProgress = 0f
            flashStrength = 0f
            target.animate().cancel()
            target.animate()
                .scaleX(1.04f)
                .scaleY(1.04f)
                .alpha(0.75f)
                .setDuration(STEALTH_LAUNCH_DURATION_MS)
                .setInterpolator(PRESS_DECEL)
                .withEndAction {
                    onLaunchReady?.invoke()
                    if (isAttachedToWindow) {
                        target.animate()
                            .scaleX(1f)
                            .scaleY(1f)
                            .alpha(1f)
                            .setDuration(80L)
                            .start()
                    }
                }
                .start()
            invalidate()
            return
        }

        isPressCharging = false
        isOverloading = true
        launchDispatched = false
        activeLaunchCallback = onLaunchReady

        cancelIgnitionPulse()
        chargeAnimator?.cancel()
        chargeAnimator = null
        overloadAnimator?.cancel()

        // Crisp 1.08f spring jump -> settle back to 1.0f
        target.animate().cancel()
        target.translationX = 0f
        target.translationY = 0f
        target.rotation = 0f
        target.alpha = 1f
        target.animate()
            .scaleX(OVERLOAD_PEAK_SCALE)
            .scaleY(OVERLOAD_PEAK_SCALE)
            .setDuration(72L)
            .setInterpolator(QUINT_OUT)
            .withEndAction {
                if (isAttachedToWindow) {
                    target.animate()
                        .scaleX(1f)
                        .scaleY(1f)
                        .setDuration(78L)
                        .setInterpolator(PRESS_DECEL)
                        .start()
                }
            }
            .start()

        val clampedLaunchDelay = launchDelayMs.coerceIn(0L, SHOCKWAVE_DURATION_MS)
        val launchFraction = clampedLaunchDelay.toFloat() / SHOCKWAVE_DURATION_MS.toFloat()

        ensureSparkLoopRunning()
        regenLightningPaths(force = true)

        overloadProgress = 0.01f
        overloadAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = SHOCKWAVE_DURATION_MS
            interpolator = LinearInterpolator()
            addUpdateListener { anim ->
                val raw = anim.animatedValue as Float
                overloadProgress = raw

                // Rapid white-blue flash peaking around ~55ms and clearing cleanly before end
                val flashPhase = (raw / 0.78f).coerceIn(0f, 1f)
                flashStrength = if (raw < 0.78f) sin(flashPhase * PI.toFloat()) else 0f
                applyIconFlashFilter(target, flashStrength)

                if (raw > 0.35f && chargeLevel > 0f) {
                    chargeLevel = (chargeLevel * (1f - (raw - 0.35f) / 0.65f)).coerceAtLeast(0f)
                }

                if (!launchDispatched && raw >= launchFraction) {
                    launchDispatched = true
                    val cb = activeLaunchCallback
                    activeLaunchCallback = null
                    cb?.invoke()
                }
                invalidate()
            }
            addListener(object : AnimatorListenerAdapter() {
                private var cancelled = false

                override fun onAnimationCancel(animation: Animator) {
                    cancelled = true
                    isOverloading = false
                    overloadProgress = 0f
                    flashStrength = 0f
                    clearIconFlashFilter(target)
                    activeLaunchCallback = null
                    stopSparkLoopIfIdle()
                    invalidate()
                }

                override fun onAnimationEnd(animation: Animator) {
                    isOverloading = false
                    overloadProgress = 0f
                    chargeLevel = 0f
                    flashStrength = 0f
                    applyStealthIconFilterIfIdle(target)
                    if (!cancelled && !launchDispatched) {
                        launchDispatched = true
                        val cb = activeLaunchCallback
                        activeLaunchCallback = null
                        cb?.invoke()
                    } else {
                        activeLaunchCallback = null
                    }
                    stopSparkLoopIfIdle()
                    invalidate()
                }
            })
            start()
        }
    }

    /**
     * Power-Up ignition pulse (#0088FF -> #66CCFF) fired as a grid row locks into place:
     * surges electric rays and lower floor reflection without affecting touch responsiveness.
     */
    fun triggerIgnitionPulse(startDelayMs: Long = 0L) {
        if (stealthLowPowerMode || HilmTransitionAnimator.isSystemReducedMotionEnabled(context)) return
        if (isPressCharging || isOverloading) return

        ignitionAnimator?.cancel()
        ignitionStrength = 0f
        ensureShaders()
        regenLightningPaths(force = true)

        ignitionAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
            this.startDelay = startDelayMs.coerceAtLeast(0L)
            duration = IGNITION_DURATION_MS
            interpolator = LinearInterpolator()
            addUpdateListener { anim ->
                if (isPressCharging || isOverloading) {
                    cancel()
                    return@addUpdateListener
                }
                val raw = anim.animatedValue as Float
                // Fast rise to peak right as row settles, smooth exponential tail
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

    fun resetImmediate() {
        isPressCharging = false
        isOverloading = false
        launchDispatched = false
        activeLaunchCallback = null

        chargeAnimator?.cancel()
        chargeAnimator = null
        overloadAnimator?.cancel()
        overloadAnimator = null
        ignitionAnimator?.cancel()
        ignitionAnimator = null
        sparkLoopAnimator?.cancel()
        sparkLoopAnimator = null

        chargeLevel = 0f
        overloadProgress = 0f
        flashStrength = 0f
        ignitionStrength = 0f

        val target = getIconTargetView()
        target.animate().cancel()
        target.scaleX = 1f
        target.scaleY = 1f
        target.translationX = 0f
        target.translationY = 0f
        target.rotation = 0f
        target.alpha = 1f
        applyStealthIconFilterIfIdle(target)
        invalidate()
    }

    override fun onDetachedFromWindow() {
        resetImmediate()
        super.onDetachedFromWindow()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val cx = width / 2f
        val cy = height / 2f
        val target = getIconTargetView()
        val baseIconRadius = (if (target !== this && target.width > 0 && target.height > 0) {
            min(target.width, target.height) * 0.5f
        } else {
            min(width, height) * 0.44f
        }).coerceAtLeast(12f * density)

        if (stealthLowPowerMode) {
            val contourR = baseIconRadius * target.scaleX.coerceIn(0.88f, 1.06f) * 0.96f
            stealthContourPaint.strokeWidth = 1.0f * density
            stealthContourPaint.color = StealthVisualPalette.COLOR_STEALTH_CYAN
            stealthContourPaint.alpha = if (isPressCharging) 150 else 84
            canvas.drawCircle(cx, cy, contourR, stealthContourPaint)
            return
        }

        val hasIgnition = ignitionStrength > 0.02f && !isPressCharging && !isOverloading
        if (chargeLevel <= 0.01f && !isOverloading && !hasIgnition) return

        ensureShaders()

        if (hasIgnition) {
            val ig = ignitionStrength
            // Neon ignition halo (#0088FF -> #66CCFF) behind icon
            ignitionHaloShader?.let { shader ->
                val haloR = baseIconRadius * (1.15f + 0.36f * ig)
                auraMatrix.reset()
                auraMatrix.setScale(haloR, haloR)
                auraMatrix.postTranslate(cx, cy)
                shader.setLocalMatrix(auraMatrix)
                auraPaint.shader = shader
                auraPaint.alpha = (195f * ig).toInt().coerceIn(0, 235)
                canvas.drawCircle(cx, cy, haloR, auraPaint)
            }

            // Bottom reflection surge below the icon (#0088FF -> #66CCFF)
            val floorY = cy + baseIconRadius * 0.98f
            val floorHalfW = baseIconRadius * (0.90f + 0.18f * ig)
            ignitionHaloShader?.let { shader ->
                auraMatrix.reset()
                auraMatrix.setScale(floorHalfW, baseIconRadius * 0.30f)
                auraMatrix.postTranslate(cx, floorY + 2.5f * density)
                shader.setLocalMatrix(auraMatrix)
                ignitionReflectionPaint.shader = shader
                ignitionReflectionPaint.alpha = (225f * ig).toInt().coerceIn(0, 245)
                ignitionRect.set(cx - floorHalfW, floorY - 2f * density, cx + floorHalfW, floorY + 10f * density)
                canvas.drawOval(ignitionRect, ignitionReflectionPaint)
            }

            ignitionFloorShader?.let { lineShader ->
                auraMatrix.reset()
                auraMatrix.setScale(floorHalfW, 1f)
                auraMatrix.postTranslate(cx, floorY)
                lineShader.setLocalMatrix(auraMatrix)
                ignitionLinePaint.shader = lineShader
                ignitionLinePaint.strokeWidth = (2.1f * density) * (0.6f + 0.4f * ig)
                ignitionLinePaint.alpha = (240f * ig).toInt().coerceIn(0, 255)
                canvas.drawLine(cx - floorHalfW, floorY, cx + floorHalfW, floorY, ignitionLinePaint)
            }

            // Electric ray/lightning ignition flash around icon perimeter
            ignitionArcOuterPaint.strokeWidth = 2.6f * density
            ignitionArcOuterPaint.alpha = (180f * ig).toInt().coerceIn(0, 240)
            ignitionArcCorePaint.strokeWidth = 1.1f * density
            ignitionArcCorePaint.alpha = (235f * ig).toInt().coerceIn(0, 255)
            for (i in 0 until ARC_COUNT) {
                val p = arcPaths[i]
                if (!p.isEmpty) {
                    canvas.drawPath(p, ignitionArcOuterPaint)
                    canvas.drawPath(p, ignitionArcCorePaint)
                }
            }
        }

        if (chargeLevel <= 0.01f && !isOverloading) return

        // 1. Surging Neon-Blue Energy Aura behind icon (intensifies on ACTION_DOWN & peaks at Overload)
        val combinedGlow = maxOf(chargeLevel, if (isOverloading) (1f - overloadProgress * 0.8f) * 1.15f else 0f)
        if (combinedGlow > 0.01f) {
            auraShader?.let { shader ->
                val pulseBreath = if (isPressCharging) {
                    1f + 0.08f * sin(SystemClock.uptimeMillis() * 0.022f)
                } else {
                    1f + 0.25f * overloadProgress
                }
                val auraR = baseIconRadius * (1.36f + 0.34f * chargeLevel) * pulseBreath
                auraMatrix.reset()
                auraMatrix.setScale(auraR, auraR)
                auraMatrix.postTranslate(cx, cy)
                shader.setLocalMatrix(auraMatrix)
                auraPaint.shader = shader
                auraPaint.alpha = (210f * combinedGlow.coerceIn(0f, 1.15f)).toInt().coerceIn(0, 245)
                canvas.drawCircle(cx, cy, auraR, auraPaint)
            }
        }

        // 2. Agitated Lightning Tendrils + Charging Sparks (while pressed or early overload)
        val sparkIntensity = if (isOverloading) {
            (1f - overloadProgress * 1.15f).coerceIn(0f, 1f)
        } else {
            chargeLevel
        }
        if (sparkIntensity > 0.04f) {
            val scaleFactor = target.scaleX.coerceIn(0.85f, 1.12f)
            val rimR = baseIconRadius * scaleFactor * 0.98f

            chargeRimOuterPaint.strokeWidth = (3.4f * density) * (0.65f + 0.35f * sparkIntensity)
            chargeRimOuterPaint.alpha = (165f * sparkIntensity).toInt().coerceIn(0, 255)
            canvas.drawCircle(cx, cy, rimR, chargeRimOuterPaint)

            chargeRimInnerPaint.strokeWidth = (1.35f * density)
            chargeRimInnerPaint.alpha = (215f * sparkIntensity).toInt().coerceIn(0, 255)
            canvas.drawCircle(cx, cy, rimR, chargeRimInnerPaint)

            arcOuterPaint.strokeWidth = (2.8f * density)
            arcOuterPaint.alpha = (185f * sparkIntensity).toInt().coerceIn(0, 255)
            arcCorePaint.strokeWidth = (1.1f * density)
            arcCorePaint.alpha = (235f * sparkIntensity).toInt().coerceIn(0, 255)

            for (i in 0 until ARC_COUNT) {
                val p = arcPaths[i]
                if (!p.isEmpty) {
                    canvas.drawPath(p, arcOuterPaint)
                    canvas.drawPath(p, arcCorePaint)
                }
            }

            // Orbiting/jittering charging sparks behind icon edge
            for (i in 0 until SPARK_COUNT) {
                if (i % 2 == 1) continue
                val dist = baseIconRadius * sparkDistFactor[i] * (0.94f + 0.14f * sparkIntensity)
                val sx = cx + cos(sparkAngle[i]) * dist
                val sy = cy + sin(sparkAngle[i]) * dist
                sparkPaint.color = if (i % 4 == 0) Color.WHITE else COLOR_ELECTRIC_CYAN
                sparkPaint.alpha = (235f * sparkIntensity * sparkAlphaWeight[i]).toInt().coerceIn(0, 255)
                canvas.drawCircle(sx, sy, (1.45f * density) * sparkSizeFactor[i], sparkPaint)
            }
        }
    }

    override fun dispatchDraw(canvas: Canvas) {
        super.dispatchDraw(canvas)
        if (stealthLowPowerMode || !isOverloading || overloadProgress <= 0f) return

        val cx = width / 2f
        val cy = height / 2f
        val target = getIconTargetView()
        val baseIconRadius = (if (target !== this && target.width > 0 && target.height > 0) {
            min(target.width, target.height) * 0.5f
        } else {
            min(width, height) * 0.44f
        }).coerceAtLeast(12f * density)

        ensureShaders()
        val raw = overloadProgress.coerceIn(0f, 1f)
        val eased = QUINT_OUT.getInterpolation(raw)
        val fadeOut = (1f - raw).pow(1.20f).coerceIn(0f, 1f)

        // 3. Quick Overload Flash Burst in Center
        if (raw < 0.72f) {
            val burstFade = (1f - raw / 0.72f).pow(1.35f).coerceIn(0f, 1f)
            burstShader?.let { shader ->
                val burstR = baseIconRadius * (0.95f + 0.72f * eased)
                auraMatrix.reset()
                auraMatrix.setScale(burstR, burstR)
                auraMatrix.postTranslate(cx, cy)
                shader.setLocalMatrix(auraMatrix)
                burstPaint.shader = shader
                burstPaint.alpha = (165f * burstFade).toInt().coerceIn(0, 255)
                canvas.drawCircle(cx, cy, burstR, burstPaint)
            }
        }

        // 4. Rapid White-Blue Contour Flash Ring tightly hugging the jumping icon
        if (flashStrength > 0.02f) {
            val iconR = baseIconRadius * target.scaleX.coerceIn(0.92f, 1.12f)
            contourFlashOuterPaint.strokeWidth = (4.2f * density) * (0.6f + 0.4f * flashStrength)
            contourFlashOuterPaint.alpha = (220f * flashStrength).toInt().coerceIn(0, 255)
            canvas.drawCircle(cx, cy, iconR, contourFlashOuterPaint)

            contourFlashCorePaint.strokeWidth = (1.7f * density)
            contourFlashCorePaint.alpha = (255f * flashStrength).toInt().coerceIn(0, 255)
            canvas.drawCircle(cx, cy, iconR, contourFlashCorePaint)
        }

        // 5. Circular Electric Shockwave (#0088FF -> #FFFFFF) expanding center -> outward over 150ms
        val waveRadius = baseIconRadius * 0.40f + baseIconRadius * 1.48f * eased
        shockwaveOuterPaint.strokeWidth = (6.8f * density) * (1f - 0.55f * eased)
        shockwaveOuterPaint.alpha = (210f * fadeOut).toInt().coerceIn(0, 255)
        canvas.drawCircle(cx, cy, waveRadius, shockwaveOuterPaint)

        shockwaveMidPaint.strokeWidth = (3.4f * density) * (1f - 0.45f * eased)
        shockwaveMidPaint.alpha = (235f * fadeOut).toInt().coerceIn(0, 255)
        canvas.drawCircle(cx, cy, waveRadius, shockwaveMidPaint)

        shockwaveCorePaint.strokeWidth = (1.45f * density) * (1f - 0.30f * eased)
        shockwaveCorePaint.alpha = (255f * fadeOut).toInt().coerceIn(0, 255)
        canvas.drawCircle(cx, cy, waveRadius, shockwaveCorePaint)

        // 6. Outward radial overload sparks flying ahead of shockwave
        for (i in 0 until SPARK_COUNT) {
            val ang = sparkAngle[i] + eased * 0.22f
            val r = baseIconRadius * (0.72f + (0.85f + 0.35f * (i % 3)) * eased)
            val sx = cx + cos(ang) * r
            val sy = cy + sin(ang) * r
            sparkPaint.color = if (i % 3 == 0) Color.WHITE else COLOR_ICE_WHITE_BLUE
            sparkPaint.alpha = (245f * fadeOut * sparkAlphaWeight[i]).toInt().coerceIn(0, 255)
            val dotR = (1.6f * density) * sparkSizeFactor[i] * (1f - 0.45f * eased)
            canvas.drawCircle(sx, sy, dotR, sparkPaint)
        }
    }

    private fun ensureSparkLoopRunning() {
        val existing = sparkLoopAnimator
        if (existing != null && existing.isRunning) return
        sparkLoopAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 600L
            repeatCount = ValueAnimator.INFINITE
            repeatMode = ValueAnimator.RESTART
            interpolator = LinearInterpolator()
            addUpdateListener {
                if (!isPressCharging && !isOverloading) {
                    cancel()
                    return@addUpdateListener
                }
                val now = SystemClock.uptimeMillis()
                // Snap crackling plasma tendrils every ~28ms for vivid electric agitation even at 120Hz
                if (now - lastArcStepMs >= 28L) {
                    lastArcStepMs = now
                    regenLightningPaths(force = false)
                }
                // Advance spark drift every single frame for 60/120fps silky motion
                for (i in 0 until SPARK_COUNT) {
                    val dir = if (i % 2 == 0) 1f else -1f
                    sparkAngle[i] = sparkAngle[i] + dir * (0.045f + (i % 3) * 0.018f)
                }
                invalidate()
            }
            start()
        }
    }

    private fun stopSparkLoopIfIdle() {
        if (!isPressCharging && !isOverloading && chargeLevel <= 0.01f) {
            sparkLoopAnimator?.cancel()
            sparkLoopAnimator = null
        }
    }

    private fun regenLightningPaths(force: Boolean) {
        if (width <= 0 || height <= 0) return
        if (!force && !isPressCharging && !isOverloading) return

        val cx = width / 2f
        val cy = height / 2f
        val target = getIconTargetView()
        val baseR = (if (target !== this && target.width > 0 && target.height > 0) {
            min(target.width, target.height) * 0.5f
        } else {
            min(width, height) * 0.44f
        }).coerceAtLeast(12f * density) * target.scaleX.coerceIn(0.88f, 1.08f)

        for (i in 0 until ARC_COUNT) {
            val p = arcPaths[i]
            p.rewind()
            val baseAngle = (i.toFloat() / ARC_COUNT) * TWO_PI + nextUnitFloat() * 0.9f
            val rStart = baseR * (0.86f + nextUnitFloat() * 0.14f)
            var x = cx + cos(baseAngle) * rStart
            var y = cy + sin(baseAngle) * rStart
            p.moveTo(x, y)

            val segLen = baseR * (0.16f + 0.14f * maxOf(chargeLevel, 0.55f))
            var curAngle = baseAngle + (nextUnitFloat() - 0.5f) * 0.7f
            for (step in 0 until 3) {
                curAngle += (nextUnitFloat() - 0.5f) * 1.35f
                x += cos(curAngle) * segLen
                y += sin(curAngle) * segLen
                p.lineTo(x, y)
            }
        }

        for (i in 0 until SPARK_COUNT) {
            sparkDistFactor[i] = 0.84f + nextUnitFloat() * 0.40f
        }
    }

    private fun nextUnitFloat(): Float {
        var x = rngState
        x = x xor (x shl 13)
        x = x xor (x ushr 17)
        x = x xor (x shl 5)
        rngState = x
        return ((x ushr 8) and 0xFFFF) / 65535f
    }

    private fun applyIconFlashFilter(target: View, strength: Float) {
        if (target !is ImageView) return
        val clamped = strength.coerceIn(0f, 1f)
        if (clamped <= 0.03f) {
            clearIconFlashFilter(target)
            return
        }
        val bucket = (clamped * (FLASH_FILTER_BUCKETS.size - 1)).toInt()
            .coerceIn(0, FLASH_FILTER_BUCKETS.lastIndex)
        if (bucket != lastAppliedFlashBucket) {
            lastAppliedFlashBucket = bucket
            target.colorFilter = FLASH_FILTER_BUCKETS[bucket]
        }
    }

    private fun applyStealthIconFilterIfIdle(target: View) {
        lastAppliedFlashBucket = -1
        if (target !is ImageView) return
        if (stealthLowPowerMode) {
            target.colorFilter = StealthVisualPalette.STEALTH_ICON_COLOR_FILTER
        } else if (target.colorFilter != null) {
            target.clearColorFilter()
        }
    }

    private fun clearIconFlashFilter(target: View) {
        applyStealthIconFilterIfIdle(target)
    }

    private fun ensureShaders() {
        if (auraShader == null) {
            auraShader = RadialGradient(
                0f,
                0f,
                1f,
                intArrayOf(
                    Color.argb(235, 0, 136, 255),
                    Color.argb(150, 56, 189, 248),
                    Color.argb(45, 0, 102, 255),
                    Color.TRANSPARENT
                ),
                floatArrayOf(0f, 0.45f, 0.76f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        if (burstShader == null) {
            burstShader = RadialGradient(
                0f,
                0f,
                1f,
                intArrayOf(
                    Color.argb(250, 255, 255, 255),
                    Color.argb(200, 125, 211, 252),
                    Color.argb(115, 0, 136, 255),
                    Color.TRANSPARENT
                ),
                floatArrayOf(0f, 0.30f, 0.68f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        if (ignitionHaloShader == null) {
            ignitionHaloShader = RadialGradient(
                0f,
                0f,
                1f,
                intArrayOf(
                    Color.argb(235, 102, 204, 255),
                    Color.argb(175, 0, 136, 255),
                    Color.TRANSPARENT
                ),
                floatArrayOf(0f, 0.52f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        if (ignitionFloorShader == null) {
            ignitionFloorShader = LinearGradient(
                -1f,
                0f,
                1f,
                0f,
                intArrayOf(
                    Color.TRANSPARENT,
                    COLOR_ELECTRIC_BLUE,
                    COLOR_IGNITION_CYAN,
                    Color.WHITE,
                    COLOR_IGNITION_CYAN,
                    COLOR_ELECTRIC_BLUE,
                    Color.TRANSPARENT
                ),
                floatArrayOf(0f, 0.18f, 0.38f, 0.5f, 0.62f, 0.82f, 1f),
                Shader.TileMode.CLAMP
            )
        }
    }

    companion object {
        private const val ARC_COUNT = 6
        private const val SPARK_COUNT = 12
        private const val TWO_PI = (PI * 2.0).toFloat()

        private const val PRESS_SCALE = 0.92f
        private const val PRESS_DURATION_MS = 80L
        private const val STEALTH_PRESS_SCALE = 0.93f
        private const val STEALTH_PRESS_DURATION_MS = 65L
        private const val STEALTH_LAUNCH_DURATION_MS = 70L
        private const val OVERLOAD_PEAK_SCALE = 1.08f
        private const val SHOCKWAVE_DURATION_MS = 150L
        private const val DEFAULT_LAUNCH_DELAY_MS = 120L
        private const val IGNITION_DURATION_MS = 195L
        private const val CANCEL_RESTORE_MS = 120L
        private const val CANCEL_FADE_MS = 110L

        private val COLOR_ELECTRIC_BLUE = Color.parseColor("#0088FF")
        private val COLOR_ELECTRIC_SKY = Color.parseColor("#58C4FF")
        private val COLOR_ELECTRIC_CYAN = Color.parseColor("#38BDF8")
        private val COLOR_IGNITION_CYAN = Color.parseColor("#66CCFF")
        private val COLOR_ICE_WHITE_BLUE = Color.parseColor("#C7F2FF")

        private val PRESS_DECEL = DecelerateInterpolator(1.3f)
        private val QUINT_OUT = PathInterpolator(0.16f, 1f, 0.3f, 1f)

        // Shared pre-allocated ColorFilter buckets so 120fps silhouette flashes allocate 0 objects
        private val FLASH_FILTER_BUCKETS = Array(12) { i ->
            val alpha = (((i + 1).toFloat() / 12f) * 145f).toInt().coerceIn(0, 150)
            PorterDuffColorFilter(Color.argb(alpha, 216, 246, 255), PorterDuff.Mode.SRC_ATOP)
        }
    }
}
