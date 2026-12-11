package com.nossouniverso.launcher.ui.views

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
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
    ),
    HAGALEL_TACTICAL(
        primaryColor = Color.parseColor("#FF6B00"),
        midColor = Color.parseColor("#FF2E2E"),
        rimColor = Color.parseColor("#FF8533"),
        ignitionMidColor = Color.parseColor("#FF6B00"),
        coreColor = Color.parseColor("#F4F6F9"),
        drawSharpRays = true,
        drawSparks = true
    ),
    AURA_QUARTZ(
        primaryColor = Color.parseColor("#F4A2B8"),
        midColor = Color.parseColor("#E0AAFF"),
        rimColor = Color.parseColor("#FFF0F5"),
        ignitionMidColor = Color.parseColor("#E0AAFF"),
        coreColor = Color.parseColor("#FFF0F5"),
        drawSharpRays = false,
        drawSparks = true
    ),
    FLORA_ETEREA(
        primaryColor = Color.parseColor("#00F59B"),
        midColor = Color.parseColor("#FF8A7A"),
        rimColor = Color.parseColor("#FFF8EE"),
        ignitionMidColor = Color.parseColor("#FF8A7A"),
        coreColor = Color.parseColor("#FFF8EE"),
        drawSharpRays = false,
        drawSparks = true
    ),
    KINTSUGI_LUNAR(
        primaryColor = Color.parseColor("#E6B85C"),
        midColor = Color.parseColor("#C99738"),
        rimColor = Color.parseColor("#F5F2EB"),
        ignitionMidColor = Color.parseColor("#E6B85C"),
        coreColor = Color.parseColor("#FFF9E6"),
        drawSharpRays = false,
        drawSparks = true
    ),
    ASTRAL_HOROLOGY(
        primaryColor = Color.parseColor("#F2D0A9"),
        midColor = Color.parseColor("#D8E2DC"),
        rimColor = Color.parseColor("#F2D0A9"),
        ignitionMidColor = Color.parseColor("#D8E2DC"),
        coreColor = Color.parseColor("#F2F6F4"),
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
                IconPackInfo.STYLE_HAGALEL_CARBON_STENCIL -> HAGALEL_TACTICAL
                IconPackInfo.STYLE_AURA_QUARTZ -> AURA_QUARTZ
                IconPackInfo.STYLE_FLORA_BIOLUMINESCENT -> FLORA_ETEREA
                IconPackInfo.STYLE_KINTSUGI_LUNAR -> KINTSUGI_LUNAR
                IconPackInfo.STYLE_ASTRAL_HOROLOGY -> ASTRAL_HOROLOGY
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
    private var lastAppliedHeartbeatBucket: Int = -1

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
    private var lastSakuraFrameMs: Long = 0L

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
    private val sakuraGlowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val sakuraGlintPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }

    private val ecgPath = Path()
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
    private var ecgSweepShader: LinearGradient? = null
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
        ecgSweepShader = null
        lastAppliedFlashBucket = -1
        lastAppliedHeartbeatBucket = -1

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
                if (touchPalette == IconTouchPalette.HEARTBEAT_PULSE) {
                    applyHeartbeatLuminosityFilter(
                        target,
                        maxOf(chargeLevel, computeHeartbeatDoublePulse(SystemClock.uptimeMillis()))
                    )
                }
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
        val isHeartbeat = touchPalette == IconTouchPalette.HEARTBEAT_PULSE
        val isSakura = touchPalette == IconTouchPalette.CYBER_SAKURA
        val shouldAnimate = (isHeartbeat || isSakura) &&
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
                if (lastAppliedHeartbeatBucket != -1) {
                    applyStealthIconFilterIfIdle(target)
                }
            }
            return
        }

        val targetDuration = if (isHeartbeat) HEARTBEAT_CYCLE_MS else SAKURA_CYCLE_MS
        val existing = heartbeatLoopAnimator
        if (existing != null && existing.isRunning && existing.duration == targetDuration) return
        existing?.cancel()

        lastHeartbeatFrameMs = 0L
        lastSakuraFrameMs = 0L
        heartbeatLoopAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = targetDuration
            repeatCount = ValueAnimator.INFINITE
            repeatMode = ValueAnimator.RESTART
            interpolator = LinearInterpolator()
            addUpdateListener {
                val now = SystemClock.uptimeMillis()
                if (touchPalette == IconTouchPalette.HEARTBEAT_PULSE) {
                    if (now - lastHeartbeatFrameMs < HEARTBEAT_IDLE_FRAME_INTERVAL_MS) {
                        return@addUpdateListener
                    }
                    lastHeartbeatFrameMs = now
                    if (!isPressCharging && !isOverloading && !stealthLowPowerMode) {
                        val pulse = computeHeartbeatDoublePulse(now)
                        val target = getIconTargetView()
                        if (target.scaleX != 1f || target.scaleY != 1f) {
                            target.scaleX = 1f
                            target.scaleY = 1f
                        }
                        applyHeartbeatLuminosityFilter(target, pulse)
                    }
                    invalidate()
                } else if (touchPalette == IconTouchPalette.CYBER_SAKURA) {
                    if (now - lastSakuraFrameMs < SAKURA_IDLE_FRAME_INTERVAL_MS) {
                        return@addUpdateListener
                    }
                    lastSakuraFrameMs = now
                    if (!isPressCharging && !isOverloading && !stealthLowPowerMode) {
                        invalidate()
                    }
                }
            }
            start()
        }
    }

    private fun computeHeartbeatCyclePhase(nowMs: Long): Float {
        return (nowMs % HEARTBEAT_CYCLE_MS).toFloat() / HEARTBEAT_CYCLE_MS.toFloat()
    }

    private fun computeHeartbeatDoublePulse(nowMs: Long): Float {
        val t = computeHeartbeatCyclePhase(nowMs)
        // Calm resting double-beat ("tum-tum") with natural pause between cardiac cycles
        val d1 = (t - 0.23f) / 0.062f
        val beat1 = exp((-d1 * d1).toDouble()).toFloat()
        val d2 = (t - 0.42f) / 0.072f
        val beat2 = 0.68f * exp((-d2 * d2).toDouble()).toFloat()
        return maxOf(beat1, beat2).coerceIn(0f, 1f)
    }

    private fun computeHeartbeatEcgSweepPos(nowMs: Long): Float {
        val t = computeHeartbeatCyclePhase(nowMs)
        if (t < 0.05f || t > 0.66f) return -1f
        return ((t - 0.05f) / 0.61f).coerceIn(0f, 1f)
    }

    private fun buildTravelingEcgPath(
        cx: Float,
        baseY: Float,
        halfW: Float,
        maxAmp: Float,
        sweepPos: Float,
        waveStrength: Float
    ) {
        val startX = cx - halfW
        val totalW = halfW * 2f
        ecgPath.rewind()
        ecgPath.moveTo(startX, baseY)

        if (sweepPos < 0f || waveStrength <= 0.01f) {
            ecgPath.lineTo(startX + totalW, baseY)
            return
        }

        val steps = 44
        val packetHalfWidth = 0.14f
        val ampScale = maxAmp * waveStrength
        for (i in 1..steps) {
            val u = i.toFloat() / steps.toFloat()
            val x = startX + totalW * u
            val rel = (u - sweepPos) / packetHalfWidth
            val yOffset = if (kotlin.math.abs(rel) < 1.85f) {
                val edgeEnvelope = sin(u * PI.toFloat()).coerceAtLeast(0f).pow(0.45f)
                val qDip = -0.22f * exp(-((rel - 0.42f) / 0.22f).let { it * it }.toDouble()).toFloat()
                val rPeak = 1.00f * exp(-(rel / 0.24f).let { it * it }.toDouble()).toFloat()
                val sDip = -0.30f * exp(-((rel + 0.45f) / 0.22f).let { it * it }.toDouble()).toFloat()
                val tWave = 0.28f * exp(-((rel + 0.95f) / 0.34f).let { it * it }.toDouble()).toFloat()
                (qDip + rPeak + sDip + tWave) * ampScale * edgeEnvelope
            } else {
                0f
            }
            ecgPath.lineTo(x, baseY - yOffset)
        }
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
        if (isHeartbeatTheme) {
            // Heartbeat Pulse animates directly via icon luminosity + horizontal base ECG in dispatchDraw;
            // no outer circles, circular glows, or ignition rings are drawn around the icon.
            return
        }

        if (touchPalette == IconTouchPalette.CYBER_SAKURA &&
            chargeLevel <= 0.01f &&
            !isOverloading &&
            !hasIgnition &&
            !HilmTransitionAnimator.isSystemReducedMotionEnabled(context)
        ) {
            ensureShaders()
            val phase = (SystemClock.uptimeMillis() % SAKURA_CYCLE_MS).toFloat() / SAKURA_CYCLE_MS.toFloat()
            val breath = 0.5f + 0.5f * sin(phase * TWO_PI)
            auraShader?.let { shader ->
                val auraR = baseIconRadius * (1.14f + 0.10f * breath)
                auraMatrix.reset()
                auraMatrix.setScale(auraR, auraR)
                auraMatrix.postTranslate(cx, cy)
                shader.setLocalMatrix(auraMatrix)
                auraPaint.shader = shader
                auraPaint.alpha = (22f + 36f * breath).toInt().coerceIn(0, 64)
                canvas.drawCircle(cx, cy, auraR, auraPaint)
            }
            return
        }

        if (chargeLevel <= 0.01f && !isOverloading && !hasIgnition) return

        ensureShaders()

        val glareScale = when (touchPalette) {
            IconTouchPalette.AURA_ROSE -> 0.90f
            IconTouchPalette.CYBER_SAKURA -> 0.94f
            IconTouchPalette.PEARL_IVORY -> 0.82f
            IconTouchPalette.AURA_QUARTZ -> 0.92f
            IconTouchPalette.FLORA_ETEREA -> 0.90f
            IconTouchPalette.KINTSUGI_LUNAR -> 0.86f
            IconTouchPalette.ASTRAL_HOROLOGY -> 0.84f
            else -> 1f
        }

        if (hasIgnition) {
            val ig = ignitionStrength
            // Neon ignition halo behind icon
            ignitionHaloShader?.let { shader ->
                val haloR = baseIconRadius * (1.15f + 0.36f * ig)
                auraMatrix.reset()
                auraMatrix.setScale(haloR, haloR)
                auraMatrix.postTranslate(cx, cy)
                shader.setLocalMatrix(auraMatrix)
                auraPaint.shader = shader
                auraPaint.alpha = (195f * ig * glareScale).toInt().coerceIn(0, 235)
                canvas.drawCircle(cx, cy, haloR, auraPaint)
            }

            // Bottom reflection surge below the icon
            val floorY = cy + baseIconRadius * 0.98f
            val floorHalfW = baseIconRadius * (0.90f + 0.18f * ig)
            ignitionHaloShader?.let { shader ->
                auraMatrix.reset()
                auraMatrix.setScale(floorHalfW, baseIconRadius * 0.30f)
                auraMatrix.postTranslate(cx, floorY + 2.5f * density)
                shader.setLocalMatrix(auraMatrix)
                ignitionReflectionPaint.shader = shader
                ignitionReflectionPaint.alpha = (225f * ig * glareScale).toInt().coerceIn(0, 245)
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
                ignitionLinePaint.alpha = (240f * ig * glareScale).toInt().coerceIn(0, 255)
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
                auraPaint.alpha = (210f * combinedGlow.coerceIn(0f, 1.15f) * glareScale).toInt().coerceIn(0, 245)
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
            chargeRimOuterPaint.alpha = (165f * sparkIntensity * glareScale).toInt().coerceIn(0, 255)
            canvas.drawCircle(cx, cy, rimR, chargeRimOuterPaint)

            chargeRimInnerPaint.strokeWidth = (1.35f * density)
            chargeRimInnerPaint.alpha = (215f * sparkIntensity * glareScale).toInt().coerceIn(0, 255)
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
                        IconTouchPalette.AURA_QUARTZ -> if (i % 4 == 0) touchPalette.rimColor else touchPalette.midColor
                        IconTouchPalette.FLORA_ETEREA -> if (i % 4 == 0) touchPalette.primaryColor else touchPalette.midColor
                        IconTouchPalette.KINTSUGI_LUNAR -> if (i % 4 == 0) touchPalette.rimColor else touchPalette.primaryColor
                        IconTouchPalette.ASTRAL_HOROLOGY -> if (i % 4 == 0) touchPalette.midColor else touchPalette.primaryColor
                        IconTouchPalette.CYBER_SAKURA -> if (i % 4 == 0) touchPalette.midColor else touchPalette.primaryColor
                        IconTouchPalette.HAGALEL_TACTICAL -> if (i % 4 == 0) touchPalette.midColor else touchPalette.primaryColor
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
            ensureShaders()
            val nowMs = SystemClock.uptimeMillis()
            val scaleFactor = target.scaleX.coerceIn(0.85f, 1.12f)
            val beatPulse = computeHeartbeatDoublePulse(nowMs)
            val overloadSpike = if (isOverloading) {
                sin((overloadProgress / 0.85f).coerceIn(0f, 1f) * PI.toFloat())
            } else {
                0f
            }
            val rawSweep = computeHeartbeatEcgSweepPos(nowMs)
            val sweepPos = when {
                rawSweep >= 0f -> rawSweep
                overloadSpike > 0.02f || chargeLevel > 0.02f ->
                    (0.18f + 0.64f * overloadProgress).coerceIn(0.15f, 0.85f)
                else -> -1f
            }
            val waveStrength = maxOf(
                0.35f + 0.65f * beatPulse,
                maxOf(chargeLevel * 0.75f, overloadSpike)
            ).coerceIn(0f, 1.35f)

            // Horizontal ECG pulse traveling smoothly across the icon base (never around contour)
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
            val ecgHalfW = baseIconRadius * 0.66f * scaleFactor
            val ecgAmp = ecgLayout.maxPeakUpwardAmplitude
            val startX = cx - ecgHalfW
            val totalW = ecgHalfW * 2f

            buildTravelingEcgPath(cx, ecgY, ecgHalfW, ecgAmp, sweepPos, waveStrength)

            if (sweepPos >= 0f) {
                val crestX = startX + totalW * sweepPos
                val glowSpan = totalW * 0.34f
                ecgSweepShader?.let { sweepShader ->
                    auraMatrix.reset()
                    auraMatrix.setScale(glowSpan, 1f)
                    auraMatrix.postTranslate(crestX, ecgY)
                    sweepShader.setLocalMatrix(auraMatrix)
                    ecgGlowPaint.shader = sweepShader
                    ecgCorePaint.shader = sweepShader
                }
                ecgGlowPaint.strokeWidth = ecgLayout.glowStrokeWidth
                ecgGlowPaint.alpha = (46f + 78f * maxOf(beatPulse, maxOf(chargeLevel, overloadSpike))).toInt().coerceIn(0, 170)
                canvas.drawPath(ecgPath, ecgGlowPaint)

                ecgCorePaint.strokeWidth = ecgLayout.coreStrokeWidth
                ecgCorePaint.alpha = (118f + 92f * maxOf(beatPulse, maxOf(chargeLevel, overloadSpike))).toInt().coerceIn(0, 225)
                canvas.drawPath(ecgPath, ecgCorePaint)
                ecgGlowPaint.shader = null
                ecgCorePaint.shader = null
            } else {
                // Calm resting baseline during pause between cardiac cycles
                ecgCorePaint.shader = null
                ecgCorePaint.color = touchPalette.midColor
                ecgCorePaint.strokeWidth = ecgLayout.coreStrokeWidth * 0.85f
                ecgCorePaint.alpha = 62
                canvas.drawPath(ecgPath, ecgCorePaint)
            }
            return
        }

        if (!isOverloading || overloadProgress <= 0f) {
            if (touchPalette == IconTouchPalette.CYBER_SAKURA &&
                !isPressCharging &&
                !HilmTransitionAnimator.isSystemReducedMotionEnabled(context)
            ) {
                val nowMs = SystemClock.uptimeMillis()
                val phase = (nowMs % SAKURA_CYCLE_MS).toFloat() / SAKURA_CYCLE_MS.toFloat()
                val scaleFactor = target.scaleX.coerceIn(0.88f, 1.08f)
                for (i in SAKURA_SPARKLE_ANGLES.indices) {
                    val wave = 0.5f + 0.5f * sin((phase + SAKURA_SPARKLE_PHASES[i]) * TWO_PI)
                    val pulse = wave.pow(1.45f)
                    if (pulse <= 0.08f) continue
                    val dist = baseIconRadius * scaleFactor * SAKURA_SPARKLE_RADII[i]
                    val sx = cx + cos(SAKURA_SPARKLE_ANGLES[i]) * dist
                    val sy = cy + sin(SAKURA_SPARKLE_ANGLES[i]) * dist * 0.92f
                    val isMagenta = i % 2 == 0
                    val primary = if (isMagenta) touchPalette.midColor else touchPalette.primaryColor
                    val dotR = (1.15f + 0.95f * pulse) * density

                    sakuraGlowPaint.color = withAlpha(primary, (48f + 92f * pulse).toInt())
                    canvas.drawCircle(sx, sy, dotR * 2.15f, sakuraGlowPaint)

                    sparkPaint.color = withAlpha(touchPalette.coreColor, (125f + 120f * pulse).toInt())
                    canvas.drawCircle(sx, sy, dotR * 0.72f, sparkPaint)

                    val crossLen = dotR * (1.7f + 0.9f * pulse)
                    sakuraGlintPaint.color = withAlpha(touchPalette.coreColor, (90f + 130f * pulse).toInt())
                    sakuraGlintPaint.strokeWidth = 0.95f * density
                    canvas.drawLine(sx - crossLen, sy, sx + crossLen, sy, sakuraGlintPaint)
                    canvas.drawLine(sx, sy - crossLen, sx, sy + crossLen, sakuraGlintPaint)
                }
            }
            return
        }

        ensureShaders()
        val raw = overloadProgress.coerceIn(0f, 1f)
        val eased = QUINT_OUT.getInterpolation(raw)
        val fadeOut = (1f - raw).pow(1.20f).coerceIn(0f, 1f)

        val glareScale = when (touchPalette) {
            IconTouchPalette.AURA_ROSE -> 0.90f
            IconTouchPalette.CYBER_SAKURA -> 0.94f
            IconTouchPalette.PEARL_IVORY -> 0.82f
            IconTouchPalette.AURA_QUARTZ -> 0.92f
            IconTouchPalette.FLORA_ETEREA -> 0.90f
            IconTouchPalette.KINTSUGI_LUNAR -> 0.86f
            IconTouchPalette.ASTRAL_HOROLOGY -> 0.84f
            else -> 1f
        }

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
                burstPaint.alpha = (165f * burstFade * glareScale).toInt().coerceIn(0, 255)
                canvas.drawCircle(cx, cy, burstR, burstPaint)
            }
        }

        // 4. Rapid Contour Flash Ring tightly hugging the jumping icon
        if (flashStrength > 0.02f) {
            val iconR = baseIconRadius * target.scaleX.coerceIn(0.92f, 1.12f)
            contourFlashOuterPaint.strokeWidth = (4.2f * density) * (0.6f + 0.4f * flashStrength)
            contourFlashOuterPaint.alpha = (220f * flashStrength * glareScale).toInt().coerceIn(0, 255)
            canvas.drawCircle(cx, cy, iconR, contourFlashOuterPaint)

            contourFlashCorePaint.strokeWidth = (1.7f * density)
            contourFlashCorePaint.alpha = (255f * flashStrength * glareScale).toInt().coerceIn(0, 255)
            canvas.drawCircle(cx, cy, iconR, contourFlashCorePaint)
        }

        // 5. Circular Shockwave expanding center -> outward over 150ms
        val waveRadius = baseIconRadius * 0.40f + baseIconRadius * 1.48f * eased
        shockwaveOuterPaint.strokeWidth = (6.8f * density) * (1f - 0.55f * eased)
        shockwaveOuterPaint.alpha = (210f * fadeOut * glareScale).toInt().coerceIn(0, 255)
        canvas.drawCircle(cx, cy, waveRadius, shockwaveOuterPaint)

        shockwaveMidPaint.strokeWidth = (3.4f * density) * (1f - 0.45f * eased)
        shockwaveMidPaint.alpha = (235f * fadeOut * glareScale).toInt().coerceIn(0, 255)
        canvas.drawCircle(cx, cy, waveRadius, shockwaveMidPaint)

        shockwaveCorePaint.strokeWidth = (1.45f * density) * (1f - 0.30f * eased)
        shockwaveCorePaint.alpha = (255f * fadeOut * glareScale).toInt().coerceIn(0, 255)
        canvas.drawCircle(cx, cy, waveRadius, shockwaveCorePaint)

        // 6. Outward radial overload sparks / stardust ahead of shockwave
        if (touchPalette.drawSparks) {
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
                    IconTouchPalette.AURA_QUARTZ -> when (i % 3) {
                        0 -> touchPalette.coreColor
                        1 -> touchPalette.primaryColor
                        else -> touchPalette.midColor
                    }
                    IconTouchPalette.FLORA_ETEREA -> when (i % 3) {
                        0 -> touchPalette.coreColor
                        1 -> touchPalette.primaryColor
                        else -> touchPalette.midColor
                    }
                    IconTouchPalette.KINTSUGI_LUNAR -> when (i % 3) {
                        0 -> touchPalette.rimColor
                        1 -> touchPalette.primaryColor
                        else -> touchPalette.midColor
                    }
                    IconTouchPalette.ASTRAL_HOROLOGY -> when (i % 3) {
                        0 -> touchPalette.coreColor
                        1 -> touchPalette.primaryColor
                        else -> touchPalette.midColor
                    }
                    IconTouchPalette.CYBER_SAKURA -> when (i % 3) {
                        0 -> touchPalette.coreColor
                        1 -> touchPalette.midColor
                        else -> touchPalette.primaryColor
                    }
                    IconTouchPalette.HAGALEL_TACTICAL -> when (i % 3) {
                        0 -> touchPalette.coreColor
                        1 -> touchPalette.primaryColor
                        else -> touchPalette.midColor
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

    private fun applyHeartbeatLuminosityFilter(target: View, beatPulse: Float) {
        if (target !is ImageView) return
        val clamped = beatPulse.coerceIn(0f, 1f)
        if (clamped <= 0.03f) {
            if (lastAppliedHeartbeatBucket != -1) {
                applyStealthIconFilterIfIdle(target)
            }
            return
        }
        val bucket = (clamped * (HEARTBEAT_LUMINOSITY_BUCKETS.size - 1)).toInt()
            .coerceIn(0, HEARTBEAT_LUMINOSITY_BUCKETS.lastIndex)
        if (bucket != lastAppliedHeartbeatBucket) {
            lastAppliedHeartbeatBucket = bucket
            lastAppliedFlashBucket = -1
            target.colorFilter = HEARTBEAT_LUMINOSITY_BUCKETS[bucket]
        }
    }

    private fun applyIconFlashFilter(target: View, strength: Float) {
        if (target !is ImageView) return
        val clamped = strength.coerceIn(0f, 1f)
        if (clamped <= 0.03f) {
            clearIconFlashFilter(target)
            return
        }
        lastAppliedHeartbeatBucket = -1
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
        lastAppliedHeartbeatBucket = -1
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
        if (ecgSweepShader == null) {
            ecgSweepShader = LinearGradient(
                -1f,
                0f,
                1f,
                0f,
                intArrayOf(
                    Color.argb(42, 128, 15, 47),
                    Color.argb(150, 201, 24, 74),
                    Color.argb(235, 255, 42, 95),
                    Color.argb(245, 255, 179, 193),
                    Color.argb(235, 255, 42, 95),
                    Color.argb(150, 201, 24, 74),
                    Color.argb(42, 128, 15, 47)
                ),
                floatArrayOf(0f, 0.22f, 0.40f, 0.50f, 0.60f, 0.78f, 1f),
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
        private const val HEARTBEAT_CYCLE_MS = 2100L
        private const val HEARTBEAT_IDLE_FRAME_INTERVAL_MS = 32L
        private const val SAKURA_CYCLE_MS = 2600L
        private const val SAKURA_IDLE_FRAME_INTERVAL_MS = 36L
        private const val CANCEL_RESTORE_MS = 120L
        private const val CANCEL_FADE_MS = 110L

        private val SAKURA_SPARKLE_ANGLES = floatArrayOf(-2.45f, -0.78f, 0.72f, 2.38f)
        private val SAKURA_SPARKLE_RADII = floatArrayOf(0.95f, 1.02f, 0.96f, 1.01f)
        private val SAKURA_SPARKLE_PHASES = floatArrayOf(0.00f, 0.27f, 0.54f, 0.81f)

        private val PRESS_DECEL = DecelerateInterpolator(1.3f)
        private val QUINT_OUT = PathInterpolator(0.16f, 1f, 0.3f, 1f)

        // Pre-allocated subtle ruby-carmine luminosity buckets for direct icon heartbeat glow (0 allocs/frame)
        private val HEARTBEAT_LUMINOSITY_BUCKETS = Array(16) { i ->
            val level = (i + 1).toFloat() / 16f
            val rgbScale = 1.0f + 0.17f * level
            val rLift = 22f * level
            val gLift = 3f * level
            val bLift = 8f * level
            ColorMatrixColorFilter(
                ColorMatrix(
                    floatArrayOf(
                        rgbScale, 0f, 0f, 0f, rLift,
                        0f, rgbScale, 0f, 0f, gLift,
                        0f, 0f, rgbScale, 0f, bLift,
                        0f, 0f, 0f, 1f, 0f
                    )
                )
            )
        }

        // Shared pre-allocated ColorFilter buckets per palette so 120fps silhouette flashes allocate 0 objects
        private val FLASH_FILTER_BUCKETS_BLUE = Array(12) { i ->
            val alpha = (((i + 1).toFloat() / 12f) * 145f).toInt().coerceIn(0, 150)
            PorterDuffColorFilter(Color.argb(alpha, 216, 246, 255), PorterDuff.Mode.SRC_ATOP)
        }
        private val FLASH_FILTER_BUCKETS_ROSE = Array(12) { i ->
            val alpha = (((i + 1).toFloat() / 12f) * 115f).toInt().coerceIn(0, 120)
            PorterDuffColorFilter(Color.argb(alpha, 255, 224, 228), PorterDuff.Mode.SRC_ATOP)
        }
        private val FLASH_FILTER_BUCKETS_SAKURA = Array(12) { i ->
            val alpha = (((i + 1).toFloat() / 12f) * 125f).toInt().coerceIn(0, 130)
            PorterDuffColorFilter(Color.argb(alpha, 255, 206, 250), PorterDuff.Mode.SRC_ATOP)
        }
        private val FLASH_FILTER_BUCKETS_IVORY = Array(12) { i ->
            val alpha = (((i + 1).toFloat() / 12f) * 96f).toInt().coerceIn(0, 100)
            PorterDuffColorFilter(Color.argb(alpha, 255, 248, 240), PorterDuff.Mode.SRC_ATOP)
        }
        private val FLASH_FILTER_BUCKETS_RUBY = Array(12) { i ->
            val alpha = (((i + 1).toFloat() / 12f) * 120f).toInt().coerceIn(0, 125)
            PorterDuffColorFilter(Color.argb(alpha, 255, 42, 95), PorterDuff.Mode.SRC_ATOP)
        }
        private val FLASH_FILTER_BUCKETS_HAGALEL = Array(12) { i ->
            val alpha = (((i + 1).toFloat() / 12f) * 130f).toInt().coerceIn(0, 135)
            PorterDuffColorFilter(Color.argb(alpha, 255, 107, 0), PorterDuff.Mode.SRC_ATOP)
        }
        private val FLASH_FILTER_BUCKETS_QUARTZ = Array(12) { i ->
            val alpha = (((i + 1).toFloat() / 12f) * 115f).toInt().coerceIn(0, 120)
            PorterDuffColorFilter(Color.argb(alpha, 244, 162, 184), PorterDuff.Mode.SRC_ATOP)
        }
        private val FLASH_FILTER_BUCKETS_FLORA = Array(12) { i ->
            val alpha = (((i + 1).toFloat() / 12f) * 115f).toInt().coerceIn(0, 120)
            PorterDuffColorFilter(Color.argb(alpha, 0, 245, 155), PorterDuff.Mode.SRC_ATOP)
        }
        private val FLASH_FILTER_BUCKETS_KINTSUGI = Array(12) { i ->
            val alpha = (((i + 1).toFloat() / 12f) * 112f).toInt().coerceIn(0, 118)
            PorterDuffColorFilter(Color.argb(alpha, 230, 184, 92), PorterDuff.Mode.SRC_ATOP)
        }
        private val FLASH_FILTER_BUCKETS_ASTRAL = Array(12) { i ->
            val alpha = (((i + 1).toFloat() / 12f) * 108f).toInt().coerceIn(0, 114)
            PorterDuffColorFilter(Color.argb(alpha, 242, 208, 169), PorterDuff.Mode.SRC_ATOP)
        }

        private fun flashBucketsForPalette(palette: IconTouchPalette): Array<PorterDuffColorFilter> {
            return when (palette) {
                IconTouchPalette.AURA_ROSE -> FLASH_FILTER_BUCKETS_ROSE
                IconTouchPalette.CYBER_SAKURA -> FLASH_FILTER_BUCKETS_SAKURA
                IconTouchPalette.PEARL_IVORY -> FLASH_FILTER_BUCKETS_IVORY
                IconTouchPalette.HEARTBEAT_PULSE -> FLASH_FILTER_BUCKETS_RUBY
                IconTouchPalette.HAGALEL_TACTICAL -> FLASH_FILTER_BUCKETS_HAGALEL
                IconTouchPalette.AURA_QUARTZ -> FLASH_FILTER_BUCKETS_QUARTZ
                IconTouchPalette.FLORA_ETEREA -> FLASH_FILTER_BUCKETS_FLORA
                IconTouchPalette.KINTSUGI_LUNAR -> FLASH_FILTER_BUCKETS_KINTSUGI
                IconTouchPalette.ASTRAL_HOROLOGY -> FLASH_FILTER_BUCKETS_ASTRAL
                IconTouchPalette.ELECTRIC_BLUE -> FLASH_FILTER_BUCKETS_BLUE
            }
        }
    }
}
