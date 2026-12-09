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
import com.nossouniverso.launcher.data.SilhouetteExtractionEngine
import com.nossouniverso.launcher.model.IconPackInfo
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

enum class IconTouchPalette(
    val primaryColor: Int,
    val midColor: Int,
    val rimColor: Int,
    val ignitionMidColor: Int,
    val coreColor: Int,
    val drawSharpRays: Boolean,
    val drawSparks: Boolean
) {
    ELECTRIC_BLUE(
        primaryColor = Color.parseColor("#0088FF"),
        midColor = Color.parseColor("#58C4FF"),
        rimColor = Color.parseColor("#38BDF8"),
        ignitionMidColor = Color.parseColor("#66CCFF"),
        coreColor = Color.parseColor("#C7F2FF"),
        drawSharpRays = true,
        drawSparks = true
    ),
    AURA_ROSE(
        primaryColor = Color.parseColor("#E5989B"),
        midColor = Color.parseColor("#FFB5A7"),
        rimColor = Color.parseColor("#FDE68A"),
        ignitionMidColor = Color.parseColor("#FFB5A7"),
        coreColor = Color.parseColor("#FFF0F3"),
        drawSharpRays = false,
        drawSparks = true
    ),
    CYBER_SAKURA(
        primaryColor = Color.parseColor("#B388FF"),
        midColor = Color.parseColor("#FF66C4"),
        rimColor = Color.parseColor("#FF8AD4"),
        ignitionMidColor = Color.parseColor("#FF66C4"),
        coreColor = Color.parseColor("#FFE4F5"),
        drawSharpRays = true,
        drawSparks = true
    ),
    PEARL_IVORY(
        primaryColor = Color.parseColor("#DFC29D"),
        midColor = Color.parseColor("#F5E2C8"),
        rimColor = Color.parseColor("#FFF8F0"),
        ignitionMidColor = Color.parseColor("#F7E7D0"),
        coreColor = Color.parseColor("#FFF8F0"),
        drawSharpRays = false,
        drawSparks = false
    ),
    HEARTBEAT_PULSE(
        primaryColor = Color.parseColor("#FF2A5F"),
        midColor = Color.parseColor("#C9184A"),
        rimColor = Color.parseColor("#FF6B8B"),
        ignitionMidColor = Color.parseColor("#C9184A"),
        coreColor = Color.parseColor("#FFB3C1"),
        drawSharpRays = false,
        drawSparks = true
    );

    companion object {
        fun forIconPack(packId: String?): IconTouchPalette {
            return when (packId) {
                IconPackInfo.STYLE_AURA_ROSE -> AURA_ROSE
                IconPackInfo.STYLE_CYBER_SAKURA -> CYBER_SAKURA
                IconPackInfo.STYLE_PEARL_IVORY -> PEARL_IVORY
                IconPackInfo.STYLE_HEARTBEAT_PULSE -> HEARTBEAT_PULSE
                else -> ELECTRIC_BLUE
            }
        }
    }
}

/**
 * Hardware-friendly interactive container for launcher grid icons:
 * 1) Press (ACTION_DOWN): retracts icon to 0.92f in 80ms while surging themed glow
 *    and particles/energy ("energy charging").
 * 2) Release / Click (ACTION_UP): triggers an Overload shockwave expanding outward in 150ms,
 *    springs icon to 1.08f -> 1.0f with a rapid silhouette/contour flash, and invokes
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

    var touchPalette: IconTouchPalette = IconTouchPalette.ELECTRIC_BLUE
        set(value) {
            if (field != value) {
                field = value
                applyPaletteToPaints()
                updateHeartbeatLoopState()
                invalidate()
            }
        }

    fun setTouchPaletteForIconPack(packId: String?) {
        touchPalette = IconTouchPalette.forIconPack(packId)
    }

    var stealthLowPowerMode: Boolean = false
        set(value) {
            if (field != value) {
                field = value
                if (value) {
                    sparkLoopAnimator?.cancel()
                    sparkLoopAnimator = null
                    cancelIgnitionPulse()
                }
                updateHeartbeatLoopState()
                applyStealthIconFilterIfIdle(getIconTargetView())
                invalidate()
            }
        }

    private var chargeAnimator: ValueAnimator? = null
    private var overloadAnimator: ValueAnimator? = null
    private var ignitionAnimator: ValueAnimator? = null
    private var sparkLoopAnimator: ValueAnimator? = null
    private var heartbeatLoopAnimator: ValueAnimator? = null

    private var activeLaunchCallback: (() -> Unit)? = null
    private var launchDispatched: Boolean = false

    private var rngState: Int = 0x5F3759DF
    private var lastArcStepMs: Long = 0L
    private var lastHeartbeatFrameMs: Long = 0L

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
    }
    private val chargeRimInnerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
    }

    private val arcOuterPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val arcCorePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }

    private val sparkPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.WHITE
    }

    private val ecgPath = Path()
    private val heartPath = Path()
    private val heartbeatContourPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = Color.parseColor("#FF2A5F")
    }
    private val ecgGlowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        color = Color.parseColor("#FF2A5F")
    }
    private val ecgCorePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        color = Color.parseColor("#C9184A")
    }
    private val heartGlowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#FF2A5F")
    }
    private val heartFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#FF6B8B")
    }

    private val shockwaveOuterPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
    }
    private val shockwaveMidPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
    }
    private val shockwaveCorePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = Color.WHITE
    }

    private val contourFlashOuterPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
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
    }
    private val ignitionArcCorePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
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
        applyPaletteToPaints()
    }

    private fun applyPaletteToPaints() {
        val p = touchPalette
        auraShader = null
        burstShader = null
        ignitionHaloShader = null
        ignitionFloorShader = null
        lastAppliedFlashBucket = -1

        chargeRimOuterPaint.color = p.primaryColor
        chargeRimInnerPaint.color = p.rimColor
        arcOuterPaint.color = p.primaryColor
        arcCorePaint.color = p.coreColor
        shockwaveOuterPaint.color = p.primaryColor
        shockwaveMidPaint.color = p.midColor
        shockwaveCorePaint.color = Color.WHITE
        contourFlashOuterPaint.color = p.primaryColor
        contourFlashCorePaint.color = p.coreColor
        ignitionArcOuterPaint.color = p.primaryColor
        ignitionArcCorePaint.color = p.ignitionMidColor
        heartbeatContourPaint.color = p.primaryColor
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
        updateHeartbeatLoopState()
        invalidate()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        updateHeartbeatLoopState()
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        heartbeatLoopAnimator?.cancel()
        heartbeatLoopAnimator = null
        resetImmediate()
    }

    override fun onWindowVisibilityChanged(visibility: Int) {
        super.onWindowVisibilityChanged(visibility)
        updateHeartbeatLoopState()
    }

    override fun onVisibilityChanged(changedView: View, visibility: Int) {
        super.onVisibilityChanged(changedView, visibility)
        updateHeartbeatLoopState()
    }

    private fun updateHeartbeatLoopState() {
        val shouldAnimate = touchPalette == IconTouchPalette.HEARTBEAT_PULSE &&
            !stealthLowPowerMode &&
            isAttachedToWindow &&
            windowVisibility == VISIBLE &&
            visibility == VISIBLE &&
            !HilmTransitionAnimator.isSystemReducedMotionEnabled(context)

        if (!shouldAnimate) {
            heartbeatLoopAnimator?.cancel()
            heartbeatLoopAnimator = null
            if (!isPressCharging && !isOverloading) {
                val target = getIconTargetView()
                if (target.scaleX != 1f || target.scaleY != 1f) {
                    target.scaleX = 1f
                    target.scaleY = 1f
                }
            }
            return
        }

        val existing = heartbeatLoopAnimator
        if (existing != null && existing.isRunning) return

        lastHeartbeatFrameMs = 0L
        heartbeatLoopAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = HEARTBEAT_CYCLE_MS
            repeatCount = ValueAnimator.INFINITE
            repeatMode = ValueAnimator.RESTART
            interpolator = LinearInterpolator()
            addUpdateListener {
                val now = SystemClock.uptimeMillis()
                if (now - lastHeartbeatFrameMs < HEARTBEAT_IDLE_FRAME_INTERVAL_MS) {
                    return@addUpdateListener
                }
                lastHeartbeatFrameMs = now
                if (!isPressCharging && !isOverloading && !stealthLowPowerMode) {
                    val pulse = computeHeartbeatDoublePulse(now)
                    val idleScale = 1f + HEARTBEAT_ICON_SCALE_AMPLITUDE * pulse
                    val target = getIconTargetView()
                    target.scaleX = idleScale
                    target.scaleY = idleScale
                }
                invalidate()
            }
            start()
        }
    }

    private fun computeHeartbeatDoublePulse(nowMs: Long): Float {
        val t = (nowMs % HEARTBEAT_CYCLE_MS).toFloat() / HEARTBEAT_CYCLE_MS.toFloat()
        // Smooth physiological lub-dub ("tum-tum") curve: glides cleanly without jarring flashes
        val d1 = (t - 0.16f) / 0.068f
        val beat1 = exp((-d1 * d1).toDouble()).toFloat()
        val d2 = (t - 0.34f) / 0.080f
        val beat2 = 0.68f * exp((-d2 * d2).toDouble()).toFloat()
        return maxOf(beat1, beat2).coerceIn(0f, 1f)
    }

    private fun buildEcgPath(cx: Float, baseY: Float, halfW: Float, amp: Float) {
        val startX = cx - halfW
        val w = halfW * 2f
        ecgPath.rewind()
        ecgPath.moveTo(startX, baseY)
        ecgPath.lineTo(startX + w * 0.20f, baseY)
        ecgPath.lineTo(startX + w * 0.25f, baseY - amp * 0.20f)
        ecgPath.lineTo(startX + w * 0.30f, baseY)
        ecgPath.lineTo(startX + w * 0.36f, baseY)
        ecgPath.lineTo(startX + w * 0.41f, baseY + amp * 0.25f)
        ecgPath.lineTo(startX + w * 0.46f, baseY - amp * 1.00f)
        ecgPath.lineTo(startX + w * 0.51f, baseY + amp * 0.36f)
        ecgPath.lineTo(startX + w * 0.56f, baseY)
        ecgPath.lineTo(startX + w * 0.62f, baseY - amp * 0.58f)
        ecgPath.lineTo(startX + w * 0.67f, baseY + amp * 0.16f)
        ecgPath.lineTo(startX + w * 0.72f, baseY)
        ecgPath.lineTo(startX + w, baseY)
    }

    private fun drawMicroHeart(canvas: Canvas, px: Float, py: Float, hr: Float, glowAlpha: Int, fillColor: Int, fillAlpha: Int) {
        heartPath.rewind()
        heartPath.moveTo(px, py + hr * 0.72f)
        heartPath.cubicTo(
            px - hr * 1.12f, py + hr * 0.06f,
            px - hr * 0.96f, py - hr * 0.88f,
            px, py - hr * 0.24f
        )
        heartPath.cubicTo(
            px + hr * 0.96f, py - hr * 0.88f,
            px + hr * 1.12f, py + hr * 0.06f,
            px, py + hr * 0.72f
        )
        heartPath.close()

        if (glowAlpha > 0) {
            heartGlowPaint.color = touchPalette.primaryColor
            heartGlowPaint.alpha = glowAlpha.coerceIn(0, 255)
            canvas.drawCircle(px, py, hr * 1.45f, heartGlowPaint)
        }
        heartFillPaint.color = fillColor
        heartFillPaint.alpha = fillAlpha.coerceIn(0, 255)
        canvas.drawPath(heartPath, heartFillPaint)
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
        val isHeartbeatTheme = touchPalette == IconTouchPalette.HEARTBEAT_PULSE
        if (chargeLevel <= 0.01f && !isOverloading && !hasIgnition && !isHeartbeatTheme) return

        ensureShaders()

        if (isHeartbeatTheme) {
            val nowMs = SystemClock.uptimeMillis()
            val beatPulse = computeHeartbeatDoublePulse(nowMs)
            val scaleFactor = target.scaleX.coerceIn(0.85f, 1.12f)

            // Tight edge-focused ruby glow synchronized with heartbeat pulse (no muddy ambient bloom)
            auraShader?.let { shader ->
                val auraR = baseIconRadius * (0.98f + 0.08f * beatPulse + 0.22f * chargeLevel) * scaleFactor
                auraMatrix.reset()
                auraMatrix.setScale(auraR, auraR)
                auraMatrix.postTranslate(cx, cy)
                shader.setLocalMatrix(auraMatrix)
                auraPaint.shader = shader
                auraPaint.alpha = (22f + 56f * beatPulse + 88f * chargeLevel).toInt().coerceIn(0, 175)
                canvas.drawCircle(cx, cy, auraR, auraPaint)
            }

            // Crisp neon ruby (#FF2A5F) contour ring synchronized cleanly with the icon pulse
            val contourR = baseIconRadius * scaleFactor * 0.96f
            heartbeatContourPaint.color = touchPalette.primaryColor
            heartbeatContourPaint.strokeWidth = (1.30f + 0.65f * beatPulse + 0.70f * chargeLevel) * density
            heartbeatContourPaint.alpha = (36f + 104f * beatPulse + 85f * chargeLevel).toInt().coerceIn(0, 210)
            canvas.drawCircle(cx, cy, contourR, heartbeatContourPaint)

            // Discrete floating micro-hearts (<= 2) framed quietly along the upper outer contour
            for (i in 0 until SilhouetteExtractionEngine.HEARTBEAT_MAX_MICRO_HEARTS) {
                val life = ((nowMs * 0.00032f) + (i * 0.50f)) % 1f
                val lifeAlpha = sin(life * PI.toFloat()).pow(0.85f).coerceIn(0f, 1f)
                val baseTheta = if (i == 0) -PI.toFloat() * 0.80f else -PI.toFloat() * 0.20f
                val anchorR = baseIconRadius * (0.90f + 0.04f * (i % 2)) * scaleFactor
                val swayX = sin(life * TWO_PI + i * 1.9f) * (1.2f * density)
                val px = cx + cos(baseTheta) * anchorR + swayX
                val py = cy + sin(baseTheta) * anchorR - life * baseIconRadius * 0.22f
                val intensity = (0.45f + 0.45f * beatPulse + 0.25f * chargeLevel).coerceIn(0f, 1.0f)
                val hr = 1.25f * density * (0.92f + 0.12f * beatPulse)
                val heartColor = if (i % 2 == 0) touchPalette.rimColor else touchPalette.midColor
                drawMicroHeart(
                    canvas = canvas,
                    px = px,
                    py = py,
                    hr = hr,
                    glowAlpha = (34f * lifeAlpha * intensity).toInt(),
                    fillColor = heartColor,
                    fillAlpha = (128f * lifeAlpha).toInt()
                )
            }
        }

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

            // Energy arc / gentle contour flash around icon perimeter
            if (touchPalette.drawSharpRays) {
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
        }

        if (chargeLevel <= 0.01f && !isOverloading) return

        // 1. Surging Themed Aura behind icon (intensifies on ACTION_DOWN & peaks at Overload)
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

        // 2. Rim + Themed Energy Rays / Stardust Sparks (while pressed or early overload)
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

            if (touchPalette.drawSharpRays) {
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
            }

            if (touchPalette.drawSparks && touchPalette != IconTouchPalette.HEARTBEAT_PULSE) {
                // Orbiting/drifting stardust or charging sparks behind icon edge
                for (i in 0 until SPARK_COUNT) {
                    if (i % 2 == 1) continue
                    val dist = baseIconRadius * sparkDistFactor[i] * (0.94f + 0.14f * sparkIntensity)
                    val sx = cx + cos(sparkAngle[i]) * dist
                    val sy = cy + sin(sparkAngle[i]) * dist
                    sparkPaint.color = when (touchPalette) {
                        IconTouchPalette.AURA_ROSE -> if (i % 4 == 0) touchPalette.rimColor else touchPalette.midColor
                        IconTouchPalette.CYBER_SAKURA -> if (i % 4 == 0) touchPalette.midColor else touchPalette.primaryColor
                        else -> if (i % 4 == 0) Color.WHITE else touchPalette.rimColor
                    }
                    sparkPaint.alpha = (235f * sparkIntensity * sparkAlphaWeight[i]).toInt().coerceIn(0, 255)
                    canvas.drawCircle(sx, sy, (1.45f * density) * sparkSizeFactor[i], sparkPaint)
                }
            }
        }
    }

    override fun dispatchDraw(canvas: Canvas) {
        super.dispatchDraw(canvas)
        if (stealthLowPowerMode) return

        val cx = width / 2f
        val cy = height / 2f
        val target = getIconTargetView()
        val baseIconRadius = (if (target !== this && target.width > 0 && target.height > 0) {
            min(target.width, target.height) * 0.5f
        } else {
            min(width, height) * 0.44f
        }).coerceAtLeast(12f * density)

        val isHeartbeatTheme = touchPalette == IconTouchPalette.HEARTBEAT_PULSE
        if (isHeartbeatTheme) {
            val scaleFactor = target.scaleX.coerceIn(0.85f, 1.12f)
            val beatPulse = computeHeartbeatDoublePulse(SystemClock.uptimeMillis())
            val overloadSpike = if (isOverloading) {
                sin((overloadProgress / 0.85f).coerceIn(0f, 1f) * PI.toFloat())
            } else {
                0f
            }
            // Thin double-beat ECG waveform positioned cleanly at the lower floor base (never over icon body)
            val ecgLayout = SilhouetteExtractionEngine.computeDynamicEcgLayout(
                cy = cy,
                baseIconRadius = baseIconRadius,
                scaleFactor = scaleFactor,
                density = density,
                beatPulse = beatPulse,
                chargeLevel = chargeLevel,
                overloadSpike = overloadSpike
            )
            val ecgY = ecgLayout.baselineY
            val ecgHalfW = baseIconRadius * (0.64f + 0.08f * overloadSpike) * scaleFactor
            val ecgAmp = ecgLayout.maxPeakUpwardAmplitude

            buildEcgPath(cx, ecgY, ecgHalfW, ecgAmp)
            ecgGlowPaint.color = touchPalette.primaryColor
            ecgGlowPaint.strokeWidth = ecgLayout.glowStrokeWidth
            ecgGlowPaint.alpha = (38f + 64f * beatPulse + 80f * maxOf(chargeLevel, overloadSpike)).toInt().coerceIn(0, 175)
            canvas.drawPath(ecgPath, ecgGlowPaint)

            ecgCorePaint.color = if (overloadSpike > 0.35f) touchPalette.primaryColor else touchPalette.midColor
            ecgCorePaint.strokeWidth = ecgLayout.coreStrokeWidth
            ecgCorePaint.alpha = (110f + 78f * maxOf(beatPulse, maxOf(chargeLevel, overloadSpike))).toInt().coerceIn(0, 215)
            canvas.drawPath(ecgPath, ecgCorePaint)

            val peakX = (cx - ecgHalfW) + (ecgHalfW * 2f) * 0.46f
            val peakY = ecgY - ecgAmp
            heartGlowPaint.color = touchPalette.rimColor
            heartGlowPaint.alpha = (48f + 88f * maxOf(beatPulse, overloadSpike)).toInt().coerceIn(0, 180)
            canvas.drawCircle(peakX, peakY, (0.85f + 0.45f * maxOf(beatPulse, overloadSpike)) * density, heartGlowPaint)
        }

        if (!isOverloading || overloadProgress <= 0f) return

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

        // 4. Rapid Contour Flash Ring tightly hugging the jumping icon
        if (flashStrength > 0.02f) {
            val iconR = baseIconRadius * target.scaleX.coerceIn(0.92f, 1.12f)
            contourFlashOuterPaint.strokeWidth = (4.2f * density) * (0.6f + 0.4f * flashStrength)
            contourFlashOuterPaint.alpha = (220f * flashStrength).toInt().coerceIn(0, 255)
            canvas.drawCircle(cx, cy, iconR, contourFlashOuterPaint)

            contourFlashCorePaint.strokeWidth = (1.7f * density)
            contourFlashCorePaint.alpha = (255f * flashStrength).toInt().coerceIn(0, 255)
            canvas.drawCircle(cx, cy, iconR, contourFlashCorePaint)
        }

        // 5. Circular Shockwave expanding center -> outward over 150ms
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

        // 6. Outward radial overload sparks / stardust / discrete micro-hearts ahead of shockwave
        if (touchPalette == IconTouchPalette.HEARTBEAT_PULSE) {
            for (i in 0 until SilhouetteExtractionEngine.HEARTBEAT_MAX_MICRO_HEARTS) {
                val ang = -PI.toFloat() * (0.78f - i * 0.56f) + eased * 0.12f
                val r = baseIconRadius * (0.88f + (0.68f + 0.14f * (i % 2)) * eased)
                val px = cx + cos(ang) * r
                val py = cy + sin(ang) * r - eased * baseIconRadius * 0.18f
                val hr = (1.55f * density) * (1f - 0.25f * eased)
                val heartColor = if (i % 2 == 0) touchPalette.rimColor else touchPalette.midColor
                drawMicroHeart(
                    canvas = canvas,
                    px = px,
                    py = py,
                    hr = hr,
                    glowAlpha = (56f * fadeOut).toInt(),
                    fillColor = heartColor,
                    fillAlpha = (185f * fadeOut).toInt()
                )
            }
        } else if (touchPalette.drawSparks) {
            for (i in 0 until SPARK_COUNT) {
                val ang = sparkAngle[i] + eased * 0.22f
                val r = baseIconRadius * (0.72f + (0.85f + 0.35f * (i % 3)) * eased)
                val sx = cx + cos(ang) * r
                val sy = cy + sin(ang) * r
                sparkPaint.color = when (touchPalette) {
                    IconTouchPalette.AURA_ROSE -> when (i % 3) {
                        0 -> Color.WHITE
                        1 -> touchPalette.rimColor
                        else -> touchPalette.midColor
                    }
                    IconTouchPalette.CYBER_SAKURA -> when (i % 3) {
                        0 -> touchPalette.coreColor
                        1 -> touchPalette.midColor
                        else -> touchPalette.primaryColor
                    }
                    else -> if (i % 3 == 0) Color.WHITE else touchPalette.coreColor
                }
                sparkPaint.alpha = (245f * fadeOut * sparkAlphaWeight[i]).toInt().coerceIn(0, 255)
                val dotR = (1.6f * density) * sparkSizeFactor[i] * (1f - 0.45f * eased)
                canvas.drawCircle(sx, sy, dotR, sparkPaint)
            }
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
        val buckets = flashBucketsForPalette(touchPalette)
        val bucket = (clamped * (buckets.size - 1)).toInt()
            .coerceIn(0, buckets.lastIndex)
        if (bucket != lastAppliedFlashBucket) {
            lastAppliedFlashBucket = bucket
            target.colorFilter = buckets[bucket]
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
        val p = touchPalette
        if (auraShader == null) {
            auraShader = RadialGradient(
                0f,
                0f,
                1f,
                intArrayOf(
                    withAlpha(p.primaryColor, 235),
                    withAlpha(p.midColor, 150),
                    withAlpha(p.rimColor, 45),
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
                    withAlpha(p.coreColor, 200),
                    withAlpha(p.primaryColor, 115),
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
                    withAlpha(p.ignitionMidColor, 235),
                    withAlpha(p.primaryColor, 175),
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
                    p.primaryColor,
                    p.ignitionMidColor,
                    Color.WHITE,
                    p.ignitionMidColor,
                    p.primaryColor,
                    Color.TRANSPARENT
                ),
                floatArrayOf(0f, 0.18f, 0.38f, 0.5f, 0.62f, 0.82f, 1f),
                Shader.TileMode.CLAMP
            )
        }
    }

    private fun withAlpha(color: Int, alpha: Int): Int {
        return Color.argb(alpha.coerceIn(0, 255), Color.red(color), Color.green(color), Color.blue(color))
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
        private const val HEARTBEAT_CYCLE_MS = 1600L
        private const val HEARTBEAT_IDLE_FRAME_INTERVAL_MS = 32L
        private const val HEARTBEAT_ICON_SCALE_AMPLITUDE = 0.032f
        private const val CANCEL_RESTORE_MS = 120L
        private const val CANCEL_FADE_MS = 110L

        private val PRESS_DECEL = DecelerateInterpolator(1.3f)
        private val QUINT_OUT = PathInterpolator(0.16f, 1f, 0.3f, 1f)

        // Shared pre-allocated ColorFilter buckets per palette so 120fps silhouette flashes allocate 0 objects
        private val FLASH_FILTER_BUCKETS_BLUE = Array(12) { i ->
            val alpha = (((i + 1).toFloat() / 12f) * 145f).toInt().coerceIn(0, 150)
            PorterDuffColorFilter(Color.argb(alpha, 216, 246, 255), PorterDuff.Mode.SRC_ATOP)
        }
        private val FLASH_FILTER_BUCKETS_ROSE = Array(12) { i ->
            val alpha = (((i + 1).toFloat() / 12f) * 145f).toInt().coerceIn(0, 150)
            PorterDuffColorFilter(Color.argb(alpha, 255, 224, 226), PorterDuff.Mode.SRC_ATOP)
        }
        private val FLASH_FILTER_BUCKETS_SAKURA = Array(12) { i ->
            val alpha = (((i + 1).toFloat() / 12f) * 145f).toInt().coerceIn(0, 150)
            PorterDuffColorFilter(Color.argb(alpha, 255, 206, 244), PorterDuff.Mode.SRC_ATOP)
        }
        private val FLASH_FILTER_BUCKETS_IVORY = Array(12) { i ->
            val alpha = (((i + 1).toFloat() / 12f) * 125f).toInt().coerceIn(0, 130)
            PorterDuffColorFilter(Color.argb(alpha, 255, 248, 240), PorterDuff.Mode.SRC_ATOP)
        }
        private val FLASH_FILTER_BUCKETS_RUBY = Array(12) { i ->
            val alpha = (((i + 1).toFloat() / 12f) * 135f).toInt().coerceIn(0, 140)
            PorterDuffColorFilter(Color.argb(alpha, 255, 42, 95), PorterDuff.Mode.SRC_ATOP)
        }

        private fun flashBucketsForPalette(palette: IconTouchPalette): Array<PorterDuffColorFilter> {
            return when (palette) {
                IconTouchPalette.AURA_ROSE -> FLASH_FILTER_BUCKETS_ROSE
                IconTouchPalette.CYBER_SAKURA -> FLASH_FILTER_BUCKETS_SAKURA
                IconTouchPalette.PEARL_IVORY -> FLASH_FILTER_BUCKETS_IVORY
                IconTouchPalette.HEARTBEAT_PULSE -> FLASH_FILTER_BUCKETS_RUBY
                IconTouchPalette.ELECTRIC_BLUE -> FLASH_FILTER_BUCKETS_BLUE
            }
        }
    }
}
