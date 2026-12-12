package com.nossouniverso.launcher.ui.views

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.os.Build
import android.provider.Settings
import android.util.AttributeSet
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.animation.LinearInterpolator
import android.view.animation.OvershootInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import com.nossouniverso.launcher.R
import com.nossouniverso.launcher.model.HilmTransitionConfig
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

/**
 * Circular segmented HUD dock slot for the 4 side dock shortcuts and central App Drawer ring.
 */
class HudDockSlotView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : FrameLayout(context, attrs, defStyleAttr) {

    private val density = resources.displayMetrics.density
    private val iconView: ImageView

    var isCenterDrawerButton: Boolean = false
        set(value) {
            if (field != value) {
                field = value
                updateIconPadding()
            } else {
                field = value
            }
            invalidate()
        }

    var isEditModeActive: Boolean = false
        set(value) {
            field = value
            invalidate()
        }

    var panelOpacityPercent: Int = 78
        set(value) {
            field = value.coerceIn(25, 95)
            invalidate()
        }

    var transparentHudMode: Boolean = false
        set(value) {
            field = value
            updateIconPadding()
            invalidate()
        }

    var floatingDockMode: Boolean = false
        set(value) {
            if (field != value) {
                field = value
                updateIconPadding()
                updatePulseAnimatorState()
                if (isCenterDrawerButton) {
                    iconView.setImageResource(R.drawable.ic_launcher_foreground)
                }
                if (!value) {
                    cancelTouchGlow()
                }
                invalidate()
            }
        }

    var drawerSlotCleanMode: Boolean = false
        set(value) {
            if (field != value) {
                field = value
                updateIconPadding()
                invalidate()
            }
        }

    var lunaThemeMode: Boolean = false
        set(value) {
            if (field != value) {
                field = value
                updateIconPadding()
                updatePulseAnimatorState()
                invalidate()
            }
        }

    var mayaThemeMode: Boolean = false
        set(value) {
            if (field != value) {
                field = value
                updateIconPadding()
                updatePulseAnimatorState()
                invalidate()
            }
        }

    var irisThemeMode: Boolean = false
        set(value) {
            if (field != value) {
                field = value
                updateIconPadding()
                updatePulseAnimatorState()
                invalidate()
            }
        }

    var hagalelThemeMode: Boolean = false
        set(value) {
            if (field != value) {
                field = value
                updateIconPadding()
                updatePulseAnimatorState()
                invalidate()
            }
        }

    var auraQuartzThemeMode: Boolean = false
        set(value) {
            if (field != value) {
                field = value
                updateIconPadding()
                updatePulseAnimatorState()
                invalidate()
            }
        }

    var floraEtereaThemeMode: Boolean = false
        set(value) {
            if (field != value) {
                field = value
                updateIconPadding()
                updatePulseAnimatorState()
                invalidate()
            }
        }

    var kintsugiLunarThemeMode: Boolean = false
        set(value) {
            if (field != value) {
                field = value
                updateIconPadding()
                updatePulseAnimatorState()
                invalidate()
            }
        }

    var relojoariaAstralThemeMode: Boolean = false
        set(value) {
            if (field != value) {
                field = value
                updateIconPadding()
                updatePulseAnimatorState()
                invalidate()
            }
        }

    var pulsePhaseOffsetFraction: Float = 0f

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

    var notificationCount: Int = 0
        set(value) {
            val clean = value.coerceAtLeast(0)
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
                    cancelTouchGlow()
                }
                updatePulseAnimatorState()
                applyStealthIconFilter()
                invalidate()
            }
        }

    private var folderIcons: List<Drawable> = emptyList()
    private val folderClipPath = Path()

    private fun applyStealthIconFilter() {
        iconView.colorFilter = if (stealthLowPowerMode) {
            StealthVisualPalette.STEALTH_ICON_COLOR_FILTER
        } else {
            null
        }
    }

    private fun glowScaleFactor(): Float {
        val base = if (!customAccentEnabled) 1f else (glowIntensityPercent / 68f).coerceIn(0f, 1.55f)
        return if (stealthLowPowerMode) base * StealthVisualPalette.GLOW_INTENSITY_FACTOR else base
    }

    private fun scaledGlowAlpha(baseAlpha: Int): Int {
        return (baseAlpha * glowScaleFactor()).toInt().coerceIn(0, 255)
    }

    private var pulsePhase: Float = 0f
    private var pulseAnimator: ValueAnimator? = null
    var iconTouchPalette: IconTouchPalette = IconTouchPalette.ELECTRIC_BLUE
        set(value) {
            if (field != value) {
                field = value
                ignitionHaloShader = null
                ignitionFloorShader = null
                invalidate()
            }
        }
    private var ignitionStrength: Float = 0f
    private var ignitionAnimator: ValueAnimator? = null
    private val ignitionMatrix = Matrix()
    private var ignitionHaloShader: RadialGradient? = null
    private var ignitionFloorShader: LinearGradient? = null
    private val ignitionFloorRect = RectF()
    private val ignitionGlowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val ignitionArcPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }

    private var touchGlowStrength: Float = 0f
    private var touchGlowTarget: Float = 0f
    private var touchGlowAnimator: ValueAnimator? = null
    private val touchGlowMatrix = Matrix()
    private val touchGlowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var cachedTouchGlowShader: RadialGradient? = null
    private var cachedTouchGlowColor: Int = Int.MIN_VALUE

    private fun resolveTouchGlowColor(): Int {
        return when {
            stealthLowPowerMode -> StealthVisualPalette.COLOR_STEALTH_CYAN
            customAccentEnabled -> customPrimaryColor
            hagalelThemeMode -> Color.parseColor("#FF6B00")
            auraQuartzThemeMode -> Color.parseColor("#F4A2B8")
            floraEtereaThemeMode -> Color.parseColor("#00F59B")
            kintsugiLunarThemeMode -> Color.parseColor("#E6B85C")
            relojoariaAstralThemeMode -> Color.parseColor("#F2D0A9")
            mayaThemeMode -> Color.parseColor("#F5B942")
            lunaThemeMode -> Color.parseColor("#00E5FF")
            irisThemeMode -> Color.parseColor("#22D3EE")
            else -> Color.parseColor("#38BDF8")
        }
    }

    private fun resolveTouchGlowShader(): RadialGradient {
        val color = resolveTouchGlowColor()
        val existing = cachedTouchGlowShader
        if (existing != null && cachedTouchGlowColor == color) return existing
        val r = Color.red(color)
        val g = Color.green(color)
        val b = Color.blue(color)
        return RadialGradient(
            0f, 0f, 1f,
            intArrayOf(
                Color.argb(190, r, g, b),
                Color.argb(95, r, g, b),
                Color.TRANSPARENT
            ),
            floatArrayOf(0f, 0.48f, 1f),
            Shader.TileMode.CLAMP
        ).also {
            cachedTouchGlowColor = color
            cachedTouchGlowShader = it
        }
    }
    private val centerIdleGlowShader = RadialGradient(
        0f, 0f, 1f,
        intArrayOf(
            Color.argb(128, 56, 189, 248),
            Color.argb(58, 34, 211, 238),
            Color.TRANSPARENT
        ),
        floatArrayOf(0f, 0.52f, 1f),
        Shader.TileMode.CLAMP
    )
    private val editFloatingGlowShader = RadialGradient(
        0f, 0f, 1f,
        intArrayOf(
            Color.argb(120, 245, 158, 11),
            Color.argb(46, 56, 189, 248),
            Color.TRANSPARENT
        ),
        floatArrayOf(0f, 0.52f, 1f),
        Shader.TileMode.CLAMP
    )

    private fun updateIconPadding() {
        val padDp = when {
            drawerSlotCleanMode -> 3.6f
            floatingDockMode && isCenterDrawerButton -> 10f
            floatingDockMode -> 4f
            transparentHudMode || ((lunaThemeMode || irisThemeMode || hagalelThemeMode || auraQuartzThemeMode || floraEtereaThemeMode || kintsugiLunarThemeMode || relojoariaAstralThemeMode) && !isCenterDrawerButton) -> 4.5f
            (lunaThemeMode || irisThemeMode || hagalelThemeMode || auraQuartzThemeMode || floraEtereaThemeMode || kintsugiLunarThemeMode || relojoariaAstralThemeMode) && isCenterDrawerButton -> 8.5f
            mayaThemeMode && !isCenterDrawerButton -> 6.0f
            else -> 9f
        }
        val pad = (padDp * density).toInt()
        iconView.setPadding(pad, pad, pad, pad)
    }

    var innerAccentColor: Int = Color.parseColor("#F59E0B")
        set(value) {
            field = value
            amberPaint.color = value
            invalidate()
        }

    private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(8, 14, 23)
        style = Paint.Style.FILL
    }

    private val cyanPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#22D3EE")
        style = Paint.Style.STROKE
        strokeWidth = 1.8f * density
    }

    private val amberPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = innerAccentColor
        style = Paint.Style.STROKE
        strokeWidth = 1.6f * density
    }

    private val transparentRingPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(64, 255, 255, 255)
        style = Paint.Style.STROKE
        strokeWidth = 1.2f * density
    }

    private val haloPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }

    private val notifBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }

    private val notifStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.2f * density
    }

    private val notifTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        textSize = 9.5f * density
    }

    private val folderInnerBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.argb(120, 12, 22, 38)
    }

    init {
        setWillNotDraw(false)
        clipChildren = false
        clipToPadding = false
        iconView = ImageView(context).apply {
            val pad = (9 * density).toInt()
            layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT).apply {
                gravity = Gravity.CENTER
            }
            setPadding(pad, pad, pad, pad)
            scaleType = ImageView.ScaleType.FIT_CENTER
        }
        addView(iconView)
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
            !floatingDockMode &&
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
        ignitionAnimator?.cancel()
        ignitionAnimator = null
        touchGlowAnimator?.cancel()
        touchGlowAnimator = null
        touchGlowStrength = 0f
        touchGlowTarget = 0f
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

    private fun currentPulseWave(): Float {
        if (!lunaThemeMode && !mayaThemeMode && !irisThemeMode && !auraQuartzThemeMode && !floraEtereaThemeMode) return 0f
        if (isReducedMotionEnabled()) return 0.5f
        val angle = ((pulsePhase + pulsePhaseOffsetFraction) % 1f) * (2f * PI.toFloat())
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

    fun getPortalOriginView(): View = iconView

    fun getPortalIconDrawable(): Drawable? = iconView.drawable

    fun triggerPortalLaunchReaction(config: HilmTransitionConfig = HilmTransitionConfig()) {
        HilmTransitionAnimator.animateIconTapReaction(iconView, config)
    }

    fun triggerIgnitionPulse(startDelayMs: Long = 0L) {
        if (stealthLowPowerMode || isReducedMotionEnabled()) return
        ignitionAnimator?.cancel()
        ignitionStrength = 0f
        val pal = iconTouchPalette
        if (ignitionHaloShader == null) {
            ignitionHaloShader = RadialGradient(
                0f, 0f, 1f,
                intArrayOf(
                    Color.argb(230, Color.red(pal.ignitionMidColor), Color.green(pal.ignitionMidColor), Color.blue(pal.ignitionMidColor)),
                    Color.argb(170, Color.red(pal.primaryColor), Color.green(pal.primaryColor), Color.blue(pal.primaryColor)),
                    Color.TRANSPARENT
                ),
                floatArrayOf(0f, 0.52f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        if (ignitionFloorShader == null) {
            ignitionFloorShader = LinearGradient(
                -1f, 0f, 1f, 0f,
                intArrayOf(
                    Color.TRANSPARENT,
                    pal.primaryColor,
                    pal.ignitionMidColor,
                    Color.WHITE,
                    pal.ignitionMidColor,
                    pal.primaryColor,
                    Color.TRANSPARENT
                ),
                floatArrayOf(0f, 0.18f, 0.38f, 0.5f, 0.62f, 0.82f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        ignitionAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
            this.startDelay = startDelayMs.coerceAtLeast(0L)
            duration = 195L
            interpolator = LinearInterpolator()
            addUpdateListener { anim ->
                val raw = anim.animatedValue as Float
                ignitionStrength = sin(raw * PI.toFloat()).pow(0.85f).coerceIn(0f, 1f)
                invalidate()
            }
            addListener(object : android.animation.AnimatorListenerAdapter() {
                override fun onAnimationCancel(animation: android.animation.Animator) {
                    ignitionStrength = 0f
                    invalidate()
                }

                override fun onAnimationEnd(animation: android.animation.Animator) {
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

    private fun animateTouchGlow(target: Float, durationMs: Long) {
        val cleanTarget = target.coerceIn(0f, 1f)
        if (!floatingDockMode) {
            touchGlowTarget = 0f
            if (touchGlowStrength != 0f) {
                touchGlowStrength = 0f
                invalidate()
            }
            return
        }
        if (touchGlowTarget == cleanTarget && touchGlowAnimator?.isRunning == true) return
        touchGlowTarget = cleanTarget
        touchGlowAnimator?.cancel()
        touchGlowAnimator = null
        if (isReducedMotionEnabled()) {
            touchGlowStrength = cleanTarget
            invalidate()
            return
        }
        if (abs(touchGlowStrength - cleanTarget) < 0.01f) {
            touchGlowStrength = cleanTarget
            invalidate()
            return
        }
        touchGlowAnimator = ValueAnimator.ofFloat(touchGlowStrength, cleanTarget).apply {
            duration = durationMs
            addUpdateListener { anim ->
                touchGlowStrength = anim.animatedValue as Float
                invalidate()
            }
            start()
        }
    }

    private fun cancelTouchGlow() {
        touchGlowAnimator?.cancel()
        touchGlowAnimator = null
        touchGlowTarget = 0f
        if (touchGlowStrength != 0f) {
            touchGlowStrength = 0f
            invalidate()
        }
    }

    private fun drawFloatingRadialGlow(
        canvas: Canvas,
        shader: RadialGradient,
        cx: Float,
        cy: Float,
        radius: Float,
        alpha: Int
    ) {
        if (alpha <= 0 || radius <= 0f) return
        touchGlowMatrix.reset()
        touchGlowMatrix.setScale(radius, radius)
        touchGlowMatrix.postTranslate(cx, cy)
        shader.setLocalMatrix(touchGlowMatrix)
        touchGlowPaint.shader = shader
        touchGlowPaint.alpha = alpha.coerceIn(0, 255)
        canvas.drawCircle(cx, cy, radius, touchGlowPaint)
        touchGlowPaint.shader = null
    }

    fun bindIcon(drawable: Drawable?, contentDescriptionText: String) {
        isCenterDrawerButton = false
        folderIcons = emptyList()
        iconView.visibility = View.VISIBLE
        contentDescription = contentDescriptionText
        if (drawable != null) {
            iconView.setImageDrawable(drawable)
            iconView.alpha = 1f
        } else {
            iconView.setImageResource(android.R.drawable.ic_input_add)
            iconView.alpha = when {
                floatingDockMode -> 0.36f
                transparentHudMode -> 0.40f
                else -> 0.55f
            }
        }
        applyStealthIconFilter()
        invalidate()
    }

    fun bindFolder(icons: List<Drawable>, contentDescriptionText: String) {
        isCenterDrawerButton = false
        folderIcons = icons.take(4)
        contentDescription = contentDescriptionText
        iconView.setImageDrawable(folderIcons.firstOrNull())
        iconView.visibility = View.INVISIBLE
        applyStealthIconFilter()
        invalidate()
    }

    fun bindCenterButton(contentDescriptionText: String) {
        isCenterDrawerButton = true
        folderIcons = emptyList()
        iconView.visibility = View.VISIBLE
        contentDescription = contentDescriptionText
        iconView.setImageResource(R.drawable.ic_launcher_foreground)
        iconView.alpha = 1f
        applyStealthIconFilter()
        invalidate()
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                animate().cancel()
                translationY = 0f
                animateTouchGlow(1f, 95L)
                if (stealthLowPowerMode) {
                    animate()
                        .scaleX(0.94f)
                        .scaleY(0.94f)
                        .alpha(0.84f)
                        .setDuration(70L)
                        .start()
                } else {
                    alpha = 1f
                    animate()
                        .scaleX(0.88f)
                        .scaleY(0.88f)
                        .setDuration(90L)
                        .start()
                }
            }
            MotionEvent.ACTION_MOVE -> {
                if (floatingDockMode) {
                    val margin = 4f * density
                    val inside = event.x in -margin..(width + margin) &&
                        event.y in -margin..(height + margin)
                    animateTouchGlow(if (inside) 1f else 0f, if (inside) 95L else 170L)
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                animateTouchGlow(0f, 220L)
                animate().cancel()
                translationY = 0f
                if (stealthLowPowerMode) {
                    animate()
                        .scaleX(1f)
                        .scaleY(1f)
                        .alpha(1f)
                        .setDuration(95L)
                        .start()
                } else {
                    alpha = 1f
                    animate()
                        .scaleX(1f)
                        .scaleY(1f)
                        .setDuration(230L)
                        .setInterpolator(OvershootInterpolator(1.7f))
                        .start()
                }
            }
        }
        return super.onTouchEvent(event)
    }

    override fun onHoverEvent(event: MotionEvent): Boolean {
        if (floatingDockMode) {
            when (event.actionMasked) {
                MotionEvent.ACTION_HOVER_ENTER, MotionEvent.ACTION_HOVER_MOVE ->
                    animateTouchGlow(0.75f, 110L)
                MotionEvent.ACTION_HOVER_EXIT ->
                    animateTouchGlow(0f, 200L)
            }
        }
        return super.onHoverEvent(event)
    }

    override fun onDraw(canvas: Canvas) {
        val cx = width / 2f
        val cy = height / 2f
        val r = min(width, height) / 2f - 3f * density
        if (r <= 0f) return

        if (floatingDockMode) {
            val baseSize = min(width, height).toFloat()
            if (isCenterDrawerButton) {
                val idleAlpha = if (stealthLowPowerMode) 48 else 96
                val boostAlpha = (92f * touchGlowStrength).toInt()
                drawFloatingRadialGlow(
                    canvas = canvas,
                    shader = centerIdleGlowShader,
                    cx = cx,
                    cy = cy + 1.5f * density,
                    radius = baseSize * (0.54f + 0.06f * touchGlowStrength),
                    alpha = idleAlpha + boostAlpha
                )
            } else {
                if (isEditModeActive && !stealthLowPowerMode) {
                    drawFloatingRadialGlow(
                        canvas = canvas,
                        shader = editFloatingGlowShader,
                        cx = cx,
                        cy = if (drawerSlotCleanMode) cy else cy + 1.5f * density,
                        radius = baseSize * (if (drawerSlotCleanMode) 0.54f else 0.56f),
                        alpha = if (drawerSlotCleanMode) 105 else 115
                    )
                }
                if (touchGlowStrength > 0.01f) {
                    val maxTouchAlpha = when {
                        stealthLowPowerMode -> 95f
                        drawerSlotCleanMode -> 165f
                        else -> 185f
                    }
                    drawFloatingRadialGlow(
                        canvas = canvas,
                        shader = resolveTouchGlowShader(),
                        cx = cx,
                        cy = if (drawerSlotCleanMode) cy else cy + 3.0f * density,
                        radius = baseSize * (if (drawerSlotCleanMode) 0.54f + 0.05f * touchGlowStrength else 0.56f + 0.05f * touchGlowStrength),
                        alpha = (maxTouchAlpha * touchGlowStrength).toInt()
                    )
                }
            }
            super.onDraw(canvas)
            drawFolderMiniGrid(canvas, cx, cy, r)
            drawNotificationBadge(canvas, cx, cy, r)
            return
        }

        val outerRect = RectF(cx - r, cy - r, cx + r, cy + r)

        if (stealthLowPowerMode) {
            if (!transparentHudMode || isCenterDrawerButton) {
                bgPaint.color = Color.BLACK
                bgPaint.alpha = 242
                canvas.drawCircle(cx, cy, r, bgPaint)
            }
            cyanPaint.strokeWidth = (if (isEditModeActive) 1.5f else 1.2f) * density
            cyanPaint.color = if (isEditModeActive && !isCenterDrawerButton) {
                StealthVisualPalette.COLOR_STEALTH_AMBER
            } else {
                StealthVisualPalette.COLOR_STEALTH_CYAN
            }
            cyanPaint.alpha = StealthVisualPalette.scaleAlpha(if (isCenterDrawerButton) 210 else 175, true)
            canvas.drawArc(outerRect, 20f, 140f, false, cyanPaint)
            canvas.drawArc(outerRect, 200f, 140f, false, cyanPaint)

            if (isCenterDrawerButton) {
                val innerR = r * 0.84f
                val innerRect = RectF(cx - innerR, cy - innerR, cx + innerR, cy + innerR)
                amberPaint.color = StealthVisualPalette.COLOR_STEALTH_CYAN_DIM
                amberPaint.alpha = StealthVisualPalette.scaleAlpha(180, true)
                amberPaint.strokeWidth = 1.25f * density
                canvas.drawArc(innerRect, 145f, 40f, false, amberPaint)
                canvas.drawArc(innerRect, 325f, 40f, false, amberPaint)
            }
            super.onDraw(canvas)
            drawFolderMiniGrid(canvas, cx, cy, r)
            drawNotificationBadge(canvas, cx, cy, r)
            return
        }

        if (transparentHudMode) {
            if (hagalelThemeMode) {
                val ember = if (isEditModeActive && !isCenterDrawerButton) {
                    Color.parseColor("#FF2E2E")
                } else if (customAccentEnabled) {
                    customPrimaryColor
                } else {
                    Color.parseColor("#FF6B00")
                }
                transparentRingPaint.color = ember
                transparentRingPaint.alpha = 205
                canvas.drawArc(outerRect, 20f, 140f, false, transparentRingPaint)
                canvas.drawArc(outerRect, 200f, 140f, false, transparentRingPaint)
            } else if (kintsugiLunarThemeMode) {
                val gold = if (isEditModeActive && !isCenterDrawerButton) {
                    Color.parseColor("#F5F2EB")
                } else if (customAccentEnabled) {
                    customPrimaryColor
                } else {
                    Color.parseColor("#E6B85C")
                }
                transparentRingPaint.color = gold
                transparentRingPaint.alpha = 205
                canvas.drawArc(outerRect, 20f, 140f, false, transparentRingPaint)
                canvas.drawArc(outerRect, 200f, 140f, false, transparentRingPaint)
            } else if (relojoariaAstralThemeMode) {
                val champagneGold = if (isEditModeActive && !isCenterDrawerButton) {
                    Color.parseColor("#D8E2DC")
                } else if (customAccentEnabled) {
                    customPrimaryColor
                } else {
                    Color.parseColor("#F2D0A9")
                }
                transparentRingPaint.color = champagneGold
                transparentRingPaint.alpha = 205
                canvas.drawArc(outerRect, 20f, 140f, false, transparentRingPaint)
                canvas.drawArc(outerRect, 200f, 140f, false, transparentRingPaint)
            } else if (mayaThemeMode || lunaThemeMode || irisThemeMode || auraQuartzThemeMode || floraEtereaThemeMode) {
                val wave = currentPulseWave()
                val ringScale = 0.985f + 0.025f * wave
                val pulseR = r * ringScale
                val pulseRect = RectF(cx - pulseR, cy - pulseR, cx + pulseR, cy + pulseR)
                val themeColor = when {
                    isEditModeActive -> Color.argb(205, 251, 146, 60)
                    customAccentEnabled -> lerpColor(customPrimaryColor, customSecondaryColor, wave * 0.45f)
                    auraQuartzThemeMode -> lerpColor(
                        Color.argb(145, 244, 162, 184),
                        Color.argb(190, 224, 170, 255),
                        wave * 0.65f
                    )
                    floraEtereaThemeMode -> lerpColor(
                        Color.argb(150, 0, 245, 155),
                        Color.argb(185, 255, 138, 122),
                        wave * 0.45f
                    )
                    mayaThemeMode -> Color.argb((122 + (90 * wave).toInt()).coerceIn(0, 255), 245, 185, 66)
                    irisThemeMode -> lerpColor(
                        Color.argb(115, 34, 211, 238),
                        Color.argb(175, 139, 92, 246),
                        wave * 0.72f
                    )
                    else -> lerpColor(
                        Color.argb(92, 0, 229, 255),
                        Color.argb(165, 139, 92, 246),
                        wave
                    )
                }
                haloPaint.color = themeColor
                haloPaint.strokeWidth = 3.0f * density
                haloPaint.alpha = scaledGlowAlpha(18 + (34 * wave).toInt())
                if (haloPaint.alpha > 0) {
                    canvas.drawArc(pulseRect, 20f, 140f, false, haloPaint)
                    canvas.drawArc(pulseRect, 200f, 140f, false, haloPaint)
                }

                transparentRingPaint.color = themeColor
                if (customAccentEnabled && !isEditModeActive) {
                    transparentRingPaint.alpha = (135 + (70 * wave).toInt()).coerceIn(0, 255)
                }
                canvas.drawArc(pulseRect, 20f, 140f, false, transparentRingPaint)
                canvas.drawArc(pulseRect, 200f, 140f, false, transparentRingPaint)
            } else {
                val ringColor = when {
                    isEditModeActive -> Color.argb(190, 245, 158, 11)
                    customAccentEnabled -> customPrimaryColor
                    else -> Color.argb(62, 255, 255, 255)
                }
                if (customAccentEnabled && !isEditModeActive && glowIntensityPercent > 0) {
                    haloPaint.color = customPrimaryColor
                    haloPaint.strokeWidth = 3.2f * density
                    haloPaint.alpha = ((glowIntensityPercent / 100f) * 68f).toInt().coerceIn(0, 120)
                    canvas.drawArc(outerRect, 20f, 140f, false, haloPaint)
                    canvas.drawArc(outerRect, 200f, 140f, false, haloPaint)
                }
                transparentRingPaint.color = ringColor
                if (customAccentEnabled && !isEditModeActive) {
                    transparentRingPaint.alpha = 148
                }
                canvas.drawArc(outerRect, 20f, 140f, false, transparentRingPaint)
                canvas.drawArc(outerRect, 200f, 140f, false, transparentRingPaint)
            }
            super.onDraw(canvas)
            drawFolderMiniGrid(canvas, cx, cy, r)
            drawNotificationBadge(canvas, cx, cy, r)
            return
        }

        if (hagalelThemeMode) {
            val left = cx - r
            val top = cy - r
            val right = cx + r
            val bottom = cy + r
            val cham = r * 0.36f
            folderClipPath.reset()
            folderClipPath.moveTo(left + cham, top)
            folderClipPath.lineTo(right - cham, top)
            folderClipPath.lineTo(right, top + cham)
            folderClipPath.lineTo(right, bottom - cham)
            folderClipPath.lineTo(right - cham, bottom)
            folderClipPath.lineTo(left + cham, bottom)
            folderClipPath.lineTo(left, bottom - cham)
            folderClipPath.lineTo(left, top + cham)
            folderClipPath.close()

            bgPaint.color = Color.rgb(13, 14, 18)
            bgPaint.alpha = if (isCenterDrawerButton) 232 else ((panelOpacityPercent / 100f) * 224f).toInt().coerceIn(135, 238)
            canvas.drawPath(folderClipPath, bgPaint)

            val ember = if (customAccentEnabled) customPrimaryColor else Color.parseColor("#FF6B00")
            val redAlert = if (customAccentEnabled) customSecondaryColor else Color.parseColor("#FF2E2E")
            cyanPaint.strokeWidth = (if (isEditModeActive) 1.75f else 1.35f) * density
            cyanPaint.color = if (isEditModeActive && !isCenterDrawerButton) redAlert else ember
            cyanPaint.alpha = 225
            canvas.drawPath(folderClipPath, cyanPaint)

            // Dry corner tactical red index ticks on top-left & bottom-right chamfers
            amberPaint.color = redAlert
            amberPaint.alpha = 230
            amberPaint.strokeWidth = 1.6f * density
            canvas.drawLine(left + cham, top, left, top + cham, amberPaint)
            canvas.drawLine(right, bottom - cham, right - cham, bottom, amberPaint)

            super.onDraw(canvas)
            drawFolderMiniGrid(canvas, cx, cy, r)
            drawNotificationBadge(canvas, cx, cy, r)
            return
        }

        if (auraQuartzThemeMode) {
            val wave = currentPulseWave()
            val pulseR = r * (0.988f + 0.020f * wave)
            val left = cx - pulseR
            val top = cy - pulseR
            val right = cx + pulseR
            val bottom = cy + pulseR
            val cham = pulseR * 0.34f
            folderClipPath.reset()
            folderClipPath.moveTo(left + cham, top)
            folderClipPath.lineTo(right - cham, top)
            folderClipPath.lineTo(right, top + cham)
            folderClipPath.lineTo(right, bottom - cham)
            folderClipPath.lineTo(right - cham, bottom)
            folderClipPath.lineTo(left + cham, bottom)
            folderClipPath.lineTo(left, bottom - cham)
            folderClipPath.lineTo(left, top + cham)
            folderClipPath.close()

            bgPaint.color = Color.rgb(22, 13, 24)
            bgPaint.alpha = if (isCenterDrawerButton) {
                (176 + (34 * wave).toInt()).coerceIn(0, 235)
            } else {
                ((panelOpacityPercent / 100f) * 195f).toInt().coerceIn(80, 210)
            }
            canvas.drawPath(folderClipPath, bgPaint)

            val roseGold = if (customAccentEnabled) customPrimaryColor else Color.parseColor("#F4A2B8")
            val lavender = if (customAccentEnabled) customSecondaryColor else Color.parseColor("#E0AAFF")
            val pearlWhite = Color.parseColor("#FFF0F5")

            haloPaint.color = lerpColor(roseGold, lavender, wave * 0.52f)
            haloPaint.strokeWidth = 3.2f * density
            haloPaint.alpha = scaledGlowAlpha(
                if (isCenterDrawerButton) 26 + (42 * wave).toInt() else 16 + (28 * wave).toInt()
            )
            if (haloPaint.alpha > 0) {
                canvas.drawPath(folderClipPath, haloPaint)
            }

            cyanPaint.strokeWidth = (if (isEditModeActive) 1.65f else 1.25f) * density
            cyanPaint.color = if (isEditModeActive && !isCenterDrawerButton) {
                lavender
            } else {
                lerpColor(roseGold, lavender, wave * 0.45f)
            }
            if (!isEditModeActive) {
                cyanPaint.alpha = if (isCenterDrawerButton) {
                    (195 + (55 * wave).toInt()).coerceIn(0, 255)
                } else {
                    (155 + (65 * wave).toInt()).coerceIn(0, 255)
                }
            }
            canvas.drawPath(folderClipPath, cyanPaint)

            amberPaint.color = pearlWhite
            amberPaint.alpha = (135 + (65 * wave).toInt()).coerceIn(0, 255)
            amberPaint.strokeWidth = 1.15f * density
            canvas.drawLine(left + cham, top, left, top + cham, amberPaint)
            canvas.drawLine(right, bottom - cham, right - cham, bottom, amberPaint)

            super.onDraw(canvas)
            drawFolderMiniGrid(canvas, cx, cy, r)
            drawNotificationBadge(canvas, cx, cy, r)
            return
        }

        if (floraEtereaThemeMode) {
            val wave = currentPulseWave()
            val pulseR = r * (0.988f + 0.022f * wave)
            val left = cx - pulseR
            val top = cy - pulseR
            val right = cx + pulseR
            val bottom = cy + pulseR
            val majorR = pulseR * 0.88f
            val minorR = pulseR * 0.52f
            folderClipPath.reset()
            folderClipPath.moveTo(left + majorR, top)
            folderClipPath.lineTo(right - minorR, top)
            folderClipPath.quadTo(right, top, right, top + minorR)
            folderClipPath.lineTo(right, bottom - majorR)
            folderClipPath.quadTo(right, bottom, right - majorR, bottom)
            folderClipPath.lineTo(left + minorR, bottom)
            folderClipPath.quadTo(left, bottom, left, bottom - minorR)
            folderClipPath.lineTo(left, top + majorR)
            folderClipPath.quadTo(left, top, left + majorR, top)
            folderClipPath.close()

            bgPaint.color = Color.rgb(7, 20, 16)
            bgPaint.alpha = if (isCenterDrawerButton) {
                (176 + (34 * wave).toInt()).coerceIn(0, 235)
            } else {
                ((panelOpacityPercent / 100f) * 195f).toInt().coerceIn(80, 210)
            }
            canvas.drawPath(folderClipPath, bgPaint)

            val emerald = if (customAccentEnabled) customPrimaryColor else Color.parseColor("#00F59B")
            val coral = if (customAccentEnabled) customSecondaryColor else Color.parseColor("#FF8A7A")

            haloPaint.color = lerpColor(emerald, coral, wave * 0.30f)
            haloPaint.strokeWidth = 3.2f * density
            haloPaint.alpha = scaledGlowAlpha(
                if (isCenterDrawerButton) 26 + (42 * wave).toInt() else 16 + (28 * wave).toInt()
            )
            if (haloPaint.alpha > 0) {
                canvas.drawPath(folderClipPath, haloPaint)
            }

            cyanPaint.strokeWidth = (if (isEditModeActive) 1.65f else 1.25f) * density
            cyanPaint.color = if (isEditModeActive && !isCenterDrawerButton) {
                coral
            } else {
                lerpColor(emerald, coral, wave * 0.25f)
            }
            if (!isEditModeActive) {
                cyanPaint.alpha = if (isCenterDrawerButton) {
                    (195 + (55 * wave).toInt()).coerceIn(0, 255)
                } else {
                    (155 + (65 * wave).toInt()).coerceIn(0, 255)
                }
            }
            canvas.drawPath(folderClipPath, cyanPaint)

            // Subtle Coral spore dot at top-right organic corner
            notifBgPaint.color = coral
            notifBgPaint.alpha = (165 + (65 * wave).toInt()).coerceIn(0, 255)
            canvas.drawCircle(right - pulseR * 0.34f, top + pulseR * 0.34f, 1.55f * density, notifBgPaint)

            super.onDraw(canvas)
            drawFolderMiniGrid(canvas, cx, cy, r)
            drawNotificationBadge(canvas, cx, cy, r)
            return
        }

        if (kintsugiLunarThemeMode) {
            val left = cx - r
            val top = cy - r
            val right = cx + r
            val bottom = cy + r
            val cham = r * 0.34f
            folderClipPath.reset()
            folderClipPath.moveTo(left + cham, top)
            folderClipPath.lineTo(right - cham, top)
            folderClipPath.lineTo(right, top + cham)
            folderClipPath.lineTo(right, bottom - cham)
            folderClipPath.lineTo(right - cham, bottom)
            folderClipPath.lineTo(left + cham, bottom)
            folderClipPath.lineTo(left, bottom - cham)
            folderClipPath.lineTo(left, top + cham)
            folderClipPath.close()

            bgPaint.color = Color.rgb(17, 17, 20)
            bgPaint.alpha = if (isCenterDrawerButton) 232 else ((panelOpacityPercent / 100f) * 224f).toInt().coerceIn(140, 238)
            canvas.drawPath(folderClipPath, bgPaint)

            val liquidGold = if (customAccentEnabled) customPrimaryColor else Color.parseColor("#E6B85C")
            val lunarIvory = if (customAccentEnabled) customSecondaryColor else Color.parseColor("#F5F2EB")
            cyanPaint.strokeWidth = (if (isEditModeActive) 1.65f else 1.25f) * density
            cyanPaint.color = if (isEditModeActive && !isCenterDrawerButton) lunarIvory else liquidGold
            cyanPaint.alpha = 225
            canvas.drawPath(folderClipPath, cyanPaint)

            // Artisanal metallic corner joinery seams in Lunar Ivory (zero diffuse neon glow)
            amberPaint.color = lunarIvory
            amberPaint.alpha = 215
            amberPaint.strokeWidth = 1.2f * density
            canvas.drawLine(left + cham, top, left, top + cham, amberPaint)
            canvas.drawLine(right, bottom - cham, right - cham, bottom, amberPaint)

            super.onDraw(canvas)
            drawFolderMiniGrid(canvas, cx, cy, r)
            drawNotificationBadge(canvas, cx, cy, r)
            return
        }

        if (relojoariaAstralThemeMode) {
            bgPaint.color = Color.rgb(11, 19, 43)
            bgPaint.alpha = if (isCenterDrawerButton) 232 else ((panelOpacityPercent / 100f) * 224f).toInt().coerceIn(140, 238)
            canvas.drawCircle(cx, cy, r, bgPaint)

            val champagneGold = if (customAccentEnabled) customPrimaryColor else Color.parseColor("#F2D0A9")
            val lunarSilver = if (customAccentEnabled) customSecondaryColor else Color.parseColor("#D8E2DC")

            cyanPaint.strokeWidth = (if (isEditModeActive) 1.55f else 1.2f) * density
            cyanPaint.color = if (isEditModeActive && !isCenterDrawerButton) lunarSilver else champagneGold
            cyanPaint.alpha = 228
            canvas.drawCircle(cx, cy, r, cyanPaint)

            val innerR = r * 0.87f
            amberPaint.color = lunarSilver
            amberPaint.alpha = 185
            amberPaint.strokeWidth = 0.9f * density
            canvas.drawCircle(cx, cy, innerR, amberPaint)

            val tickInner = r * 0.91f
            val tickOuter = r * 0.99f
            for (step in 0 until 4) {
                val angle = (step * PI / 2.0) + (PI / 4.0)
                val cosA = cos(angle).toFloat()
                val sinA = sin(angle).toFloat()
                canvas.drawLine(
                    cx + cosA * tickInner,
                    cy + sinA * tickInner,
                    cx + cosA * tickOuter,
                    cy + sinA * tickOuter,
                    amberPaint
                )
            }

            super.onDraw(canvas)
            drawFolderMiniGrid(canvas, cx, cy, r)
            drawNotificationBadge(canvas, cx, cy, r)
            return
        }

        if (lunaThemeMode) {
            val wave = currentPulseWave()
            val pulseR = r * (0.988f + 0.024f * wave)
            val pulseRect = RectF(cx - pulseR, cy - pulseR, cx + pulseR, cy + pulseR)

            if (isCenterDrawerButton) {
                bgPaint.color = Color.rgb(10, 20, 36)
                bgPaint.alpha = (96 + (34 * wave).toInt()).coerceIn(0, 255)
                canvas.drawCircle(cx, cy, pulseR, bgPaint)
            }

            val lunaCyan = if (customAccentEnabled) customPrimaryColor else Color.parseColor("#00E5FF")
            val lunaViolet = if (customAccentEnabled) customSecondaryColor else Color.parseColor("#8B5CF6")
            val arcColor = when {
                isEditModeActive && !isCenterDrawerButton -> Color.parseColor("#FFB45C")
                isCenterDrawerButton -> lerpColor(lunaCyan, lunaViolet, wave * 0.6f)
                else -> lerpColor(lunaCyan, lunaViolet, wave * 0.72f)
            }

            haloPaint.color = lerpColor(lunaCyan, lunaViolet, wave * 0.6f)
            haloPaint.strokeWidth = 3.6f * density
            haloPaint.alpha = scaledGlowAlpha(
                if (isCenterDrawerButton) 28 + (48 * wave).toInt() else 16 + (34 * wave).toInt()
            )
            if (haloPaint.alpha > 0) {
                canvas.drawArc(pulseRect, 24f, 132f, false, haloPaint)
                canvas.drawArc(pulseRect, 204f, 132f, false, haloPaint)
            }

            cyanPaint.strokeWidth = (if (isEditModeActive) 1.7f else 1.25f) * density
            cyanPaint.color = arcColor
            if (!isEditModeActive) {
                cyanPaint.alpha = if (isCenterDrawerButton) {
                    (185 + (60 * wave).toInt()).coerceIn(0, 255)
                } else {
                    (115 + (80 * wave).toInt()).coerceIn(0, 255)
                }
            }
            canvas.drawArc(pulseRect, 24f, 132f, false, cyanPaint)
            canvas.drawArc(pulseRect, 204f, 132f, false, cyanPaint)

            if (isCenterDrawerButton) {
                val innerR = pulseR * 0.84f
                val innerRect = RectF(cx - innerR, cy - innerR, cx + innerR, cy + innerR)
                amberPaint.color = if (customAccentEnabled) lunaViolet else lerpColor(
                    Color.argb(165, 255, 180, 92),
                    Color.argb(225, 167, 139, 250),
                    wave * 0.35f
                )
                amberPaint.alpha = (165 + (60 * wave).toInt()).coerceIn(0, 255)
                amberPaint.strokeWidth = 1.4f * density
                canvas.drawArc(innerRect, 148f, 34f, false, amberPaint)
                canvas.drawArc(innerRect, 328f, 34f, false, amberPaint)
            }
            super.onDraw(canvas)
            drawFolderMiniGrid(canvas, cx, cy, r)
            drawNotificationBadge(canvas, cx, cy, r)
            return
        }

        if (irisThemeMode) {
            val wave = currentPulseWave()
            val pulseR = r * (0.988f + 0.024f * wave)
            val pulseRect = RectF(cx - pulseR, cy - pulseR, cx + pulseR, cy + pulseR)

            bgPaint.color = Color.rgb(7, 16, 34)
            bgPaint.alpha = if (isCenterDrawerButton) {
                (142 + (36 * wave).toInt()).coerceIn(0, 255)
            } else {
                ((panelOpacityPercent / 100f) * 185f).toInt().coerceIn(72, 195)
            }
            canvas.drawCircle(cx, cy, pulseR, bgPaint)

            val irisCyan = if (customAccentEnabled) customPrimaryColor else Color.parseColor("#22D3EE")
            val irisViolet = Color.parseColor("#8B5CF6")
            val irisCopper = if (customAccentEnabled) customSecondaryColor else Color.parseColor("#FB923C")
            val arcColor = when {
                isEditModeActive && !isCenterDrawerButton -> irisCopper
                else -> lerpColor(irisCyan, irisViolet, wave * 0.58f)
            }

            haloPaint.color = lerpColor(irisCyan, irisViolet, wave * 0.52f)
            haloPaint.strokeWidth = 3.8f * density
            haloPaint.alpha = scaledGlowAlpha(
                if (isCenterDrawerButton) 30 + (48 * wave).toInt() else 18 + (34 * wave).toInt()
            )
            if (haloPaint.alpha > 0) {
                canvas.drawArc(pulseRect, 24f, 132f, false, haloPaint)
                canvas.drawArc(pulseRect, 204f, 132f, false, haloPaint)
            }

            cyanPaint.strokeWidth = (if (isEditModeActive) 1.75f else 1.35f) * density
            cyanPaint.color = arcColor
            if (!isEditModeActive) {
                cyanPaint.alpha = if (isCenterDrawerButton) {
                    (195 + (55 * wave).toInt()).coerceIn(0, 255)
                } else {
                    (132 + (78 * wave).toInt()).coerceIn(0, 255)
                }
            }
            canvas.drawArc(pulseRect, 24f, 132f, false, cyanPaint)
            canvas.drawArc(pulseRect, 204f, 132f, false, cyanPaint)

            val innerR = pulseR * 0.84f
            val innerRect = RectF(cx - innerR, cy - innerR, cx + innerR, cy + innerR)
            amberPaint.color = irisCopper
            amberPaint.alpha = if (isCenterDrawerButton) {
                (180 + (58 * wave).toInt()).coerceIn(0, 255)
            } else {
                (128 + (62 * wave).toInt()).coerceIn(0, 255)
            }
            amberPaint.strokeWidth = 1.4f * density
            canvas.drawArc(innerRect, 148f, 34f, false, amberPaint)
            canvas.drawArc(innerRect, 328f, 34f, false, amberPaint)

            super.onDraw(canvas)
            drawFolderMiniGrid(canvas, cx, cy, r)
            drawNotificationBadge(canvas, cx, cy, r)
            return
        }

        if (mayaThemeMode) {
            val wave = currentPulseWave()
            val pulseR = r * (0.985f + 0.028f * wave)
            val pulseRect = RectF(cx - pulseR, cy - pulseR, cx + pulseR, cy + pulseR)

            val bgAlphaRatio = if (isCenterDrawerButton) 0.94f else (panelOpacityPercent / 100f).coerceAtLeast(0.72f)
            bgPaint.color = Color.rgb(19, 23, 32)
            bgPaint.alpha = (bgAlphaRatio * 255f).toInt().coerceIn(0, 255)
            canvas.drawCircle(cx, cy, pulseR, bgPaint)

            val mayaGold = if (customAccentEnabled) customPrimaryColor else Color.parseColor("#F5B942")
            val mayaBlue = if (customAccentEnabled) customSecondaryColor else Color.parseColor("#38BDF8")

            haloPaint.color = lerpColor(mayaGold, mayaBlue, wave * 0.25f)
            haloPaint.strokeWidth = 4.0f * density
            haloPaint.alpha = scaledGlowAlpha(22 + (48 * wave).toInt())
            if (haloPaint.alpha > 0) {
                canvas.drawArc(pulseRect, 20f, 140f, false, haloPaint)
                canvas.drawArc(pulseRect, 200f, 140f, false, haloPaint)
            }

            cyanPaint.strokeWidth = 1.75f * density
            cyanPaint.color = if (isEditModeActive && !isCenterDrawerButton) {
                Color.parseColor("#C47A48")
            } else {
                mayaGold
            }
            if (!isEditModeActive || isCenterDrawerButton) {
                cyanPaint.alpha = (178 + (76 * wave).toInt()).coerceIn(0, 255)
            }
            canvas.drawArc(pulseRect, 20f, 140f, false, cyanPaint)
            canvas.drawArc(pulseRect, 200f, 140f, false, cyanPaint)

            val innerR = pulseR * 0.84f
            val innerRect = RectF(cx - innerR, cy - innerR, cx + innerR, cy + innerR)
            amberPaint.color = if (customAccentEnabled) mayaBlue else if (isCenterDrawerButton) Color.parseColor("#C47A48") else Color.parseColor("#38BDF8")
            amberPaint.alpha = (165 + (82 * wave).toInt()).coerceIn(0, 255)
            amberPaint.strokeWidth = 1.45f * density
            canvas.drawArc(innerRect, 145f, 40f, false, amberPaint)
            canvas.drawArc(innerRect, 325f, 40f, false, amberPaint)

            super.onDraw(canvas)
            drawFolderMiniGrid(canvas, cx, cy, r)
            drawNotificationBadge(canvas, cx, cy, r)
            return
        }

        val bgAlphaRatio = if (isCenterDrawerButton) {
            0.90f
        } else {
            (panelOpacityPercent / 100f).coerceAtLeast(0.55f)
        }
        bgPaint.color = Color.rgb(8, 14, 23)
        bgPaint.alpha = (bgAlphaRatio * 255f).toInt().coerceIn(0, 255)
        canvas.drawCircle(cx, cy, r, bgPaint)

        val primaryColor = if (customAccentEnabled) customPrimaryColor else Color.parseColor("#22D3EE")
        val secondaryColor = if (customAccentEnabled) customSecondaryColor else innerAccentColor

        if (customAccentEnabled && glowIntensityPercent > 0) {
            haloPaint.color = if (isEditModeActive && !isCenterDrawerButton) Color.parseColor("#F59E0B") else primaryColor
            haloPaint.strokeWidth = 4.0f * density
            haloPaint.alpha = ((glowIntensityPercent / 100f) * 86f).toInt().coerceIn(0, 145)
            canvas.drawArc(outerRect, 20f, 140f, false, haloPaint)
            canvas.drawArc(outerRect, 200f, 140f, false, haloPaint)
        }

        cyanPaint.strokeWidth = 1.8f * density
        cyanPaint.color = if (isEditModeActive && !isCenterDrawerButton) {
            Color.parseColor("#F59E0B")
        } else {
            primaryColor
        }
        canvas.drawArc(outerRect, 20f, 140f, false, cyanPaint)
        canvas.drawArc(outerRect, 200f, 140f, false, cyanPaint)

        val innerR = r * 0.84f
        val innerRect = RectF(cx - innerR, cy - innerR, cx + innerR, cy + innerR)
        amberPaint.color = secondaryColor
        amberPaint.strokeWidth = 1.6f * density
        canvas.drawArc(innerRect, 145f, 40f, false, amberPaint)
        canvas.drawArc(innerRect, 325f, 40f, false, amberPaint)

        super.onDraw(canvas)
        drawFolderMiniGrid(canvas, cx, cy, r)
        drawNotificationBadge(canvas, cx, cy, r)
    }

    override fun dispatchDraw(canvas: Canvas) {
        super.dispatchDraw(canvas)
        if (ignitionStrength <= 0.02f) return
        val cx = width / 2f
        val cy = height / 2f
        val r = min(width, height) / 2f - 3f * density
        if (r > 0f) {
            drawIgnitionOverlay(canvas, cx, cy, r)
        }
    }

    private fun drawIgnitionOverlay(canvas: Canvas, cx: Float, cy: Float, r: Float) {
        val ig = ignitionStrength
        if (ig <= 0.02f) return

        if (floatingDockMode) {
            val haloR = min(width, height) * (0.52f + 0.08f * ig)
            drawFloatingRadialGlow(
                canvas = canvas,
                shader = if (isCenterDrawerButton) centerIdleGlowShader else resolveTouchGlowShader(),
                cx = cx,
                cy = if (drawerSlotCleanMode) cy else cy + 1.5f * density,
                radius = haloR,
                alpha = (95f * ig).toInt().coerceIn(0, 115)
            )
            return
        }

        ignitionGlowPaint.shader = ignitionHaloShader
        ignitionHaloShader?.let { shader ->
            val haloR = r * (1.06f + 0.14f * ig)
            ignitionMatrix.reset()
            ignitionMatrix.setScale(haloR, haloR)
            ignitionMatrix.postTranslate(cx, cy)
            shader.setLocalMatrix(ignitionMatrix)
            ignitionGlowPaint.alpha = (115f * ig).toInt().coerceIn(0, 145)
            canvas.drawCircle(cx, cy, haloR, ignitionGlowPaint)
        }

        val outerR = r * 0.99f
        ignitionFloorRect.set(cx - outerR, cy - outerR, cx + outerR, cy + outerR)
        val pal = iconTouchPalette
        ignitionArcPaint.color = pal.primaryColor
        ignitionArcPaint.strokeWidth = (if (pal.drawSharpRays) 3.2f else 2.2f) * density
        ignitionArcPaint.alpha = ((if (pal.drawSharpRays) 185f else 125f) * ig).toInt().coerceIn(0, 235)
        canvas.drawArc(ignitionFloorRect, 20f, 140f, false, ignitionArcPaint)
        canvas.drawArc(ignitionFloorRect, 200f, 140f, false, ignitionArcPaint)

        ignitionArcPaint.color = pal.ignitionMidColor
        ignitionArcPaint.strokeWidth = 1.4f * density
        ignitionArcPaint.alpha = ((if (pal.drawSharpRays) 235f else 165f) * ig).toInt().coerceIn(0, 255)
        canvas.drawArc(ignitionFloorRect, 20f, 140f, false, ignitionArcPaint)
        canvas.drawArc(ignitionFloorRect, 200f, 140f, false, ignitionArcPaint)

        // Bottom electric reflection ignition bar
        val floorY = cy + r * 0.96f
        val floorHalfW = r * (0.78f + 0.14f * ig)
        ignitionFloorShader?.let { shader ->
            ignitionMatrix.reset()
            ignitionMatrix.setScale(floorHalfW, 1f)
            ignitionMatrix.postTranslate(cx, floorY)
            shader.setLocalMatrix(ignitionMatrix)
            ignitionArcPaint.shader = shader
            ignitionArcPaint.strokeWidth = 2.0f * density
            ignitionArcPaint.alpha = (220f * ig).toInt().coerceIn(0, 255)
            canvas.drawLine(cx - floorHalfW, floorY, cx + floorHalfW, floorY, ignitionArcPaint)
            ignitionArcPaint.shader = null
        }
    }

    private fun drawFolderMiniGrid(canvas: Canvas, cx: Float, cy: Float, r: Float) {
        if (folderIcons.isEmpty() || isCenterDrawerButton) return
        if (floatingDockMode) {
            val cellSize = (r * 0.58f).toInt().coerceAtLeast(10)
            val offset = r * 0.34f
            val positions = arrayOf(
                cx - offset to cy - offset,
                cx + offset to cy - offset,
                cx - offset to cy + offset,
                cx + offset to cy + offset
            )
            val halfCell = cellSize / 2
            for (i in folderIcons.indices) {
                if (i >= 4) break
                val (px, py) = positions[i]
                val drawable = folderIcons[i]
                val ix = px.toInt()
                val iy = py.toInt()
                drawable.setBounds(ix - halfCell, iy - halfCell, ix + halfCell, iy + halfCell)
                drawable.draw(canvas)
            }
            return
        }

        val innerR = r * 0.66f
        canvas.drawCircle(cx, cy, innerR, folderInnerBgPaint)

        folderClipPath.reset()
        folderClipPath.addCircle(cx, cy, innerR, Path.Direction.CW)
        canvas.save()
        canvas.clipPath(folderClipPath)

        val cellSize = (r * 0.52f).toInt().coerceAtLeast(10)
        val offset = r * 0.30f
        val positions = arrayOf(
            cx - offset to cy - offset,
            cx + offset to cy - offset,
            cx - offset to cy + offset,
            cx + offset to cy + offset
        )
        val halfCell = cellSize / 2
        for (i in folderIcons.indices) {
            if (i >= 4) break
            val (px, py) = positions[i]
            val drawable = folderIcons[i]
            val ix = px.toInt()
            val iy = py.toInt()
            drawable.setBounds(ix - halfCell, iy - halfCell, ix + halfCell, iy + halfCell)
            drawable.draw(canvas)
        }
        canvas.restore()
    }

    private fun drawNotificationBadge(canvas: Canvas, cx: Float, cy: Float, r: Float) {
        if (notificationCount <= 0 || isCenterDrawerButton) return
        val label = if (notificationCount > 99) "99+" else notificationCount.toString()
        val accent = when {
            stealthLowPowerMode -> StealthVisualPalette.COLOR_STEALTH_CYAN
            customAccentEnabled -> customSecondaryColor
            hagalelThemeMode -> Color.parseColor("#FF2E2E")
            auraQuartzThemeMode -> Color.parseColor("#F4A2B8")
            floraEtereaThemeMode -> Color.parseColor("#00F59B")
            kintsugiLunarThemeMode -> Color.parseColor("#E6B85C")
            relojoariaAstralThemeMode -> Color.parseColor("#F2D0A9")
            mayaThemeMode -> Color.parseColor("#F5B942")
            irisThemeMode -> Color.parseColor("#FB923C")
            lunaThemeMode -> Color.parseColor("#00E5FF")
            else -> Color.parseColor("#22D3EE")
        }
        val badgeRadius = (7.2f * density).coerceAtLeast(6f)
        val badgeWidth = if (label.length >= 2) badgeRadius * (1.2f + label.length * 0.45f) else badgeRadius * 2f
        val badgeHeight = badgeRadius * 2f
        val bx = (cx + r * 0.62f).coerceAtMost(width - badgeWidth * 0.5f - 1.5f * density)
        val by = (cy - r * 0.62f).coerceAtLeast(badgeHeight * 0.5f + 1.5f * density)

        val rect = RectF(
            bx - badgeWidth * 0.5f,
            by - badgeHeight * 0.5f,
            bx + badgeWidth * 0.5f,
            by + badgeHeight * 0.5f
        )
        notifBgPaint.color = when {
            stealthLowPowerMode -> Color.BLACK
            hagalelThemeMode -> Color.argb(245, 13, 14, 18)
            kintsugiLunarThemeMode -> Color.argb(245, 17, 17, 20)
            relojoariaAstralThemeMode -> Color.argb(245, 11, 19, 43)
            auraQuartzThemeMode -> Color.argb(242, 22, 13, 24)
            floraEtereaThemeMode -> Color.argb(242, 7, 20, 16)
            else -> Color.argb(240, 10, 18, 32)
        }
        canvas.drawRoundRect(rect, badgeRadius, badgeRadius, notifBgPaint)

        notifStrokePaint.color = accent
        notifStrokePaint.alpha = StealthVisualPalette.scaleAlpha(255, stealthLowPowerMode)
        canvas.drawRoundRect(rect, badgeRadius, badgeRadius, notifStrokePaint)

        notifTextPaint.color = when {
            stealthLowPowerMode -> StealthVisualPalette.COLOR_STEALTH_CYAN_SOFT
            hagalelThemeMode -> Color.parseColor("#F4F6F9")
            auraQuartzThemeMode -> Color.parseColor("#FFF0F5")
            floraEtereaThemeMode -> Color.parseColor("#FFF8EE")
            kintsugiLunarThemeMode -> Color.parseColor("#F5F2EB")
            relojoariaAstralThemeMode -> Color.parseColor("#D8E2DC")
            else -> Color.WHITE
        }
        val fm = notifTextPaint.fontMetrics
        val textY = by - (fm.ascent + fm.descent) * 0.5f
        canvas.drawText(label, bx, textY, notifTextPaint)
    }
}
