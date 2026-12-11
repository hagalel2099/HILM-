package com.nossouniverso.launcher.ui.views

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Shader
import android.graphics.drawable.Drawable
import android.os.Build
import android.provider.Settings
import android.util.AttributeSet
import android.util.TypedValue
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.animation.LinearInterpolator
import android.view.animation.OvershootInterpolator
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import com.nossouniverso.launcher.R
import com.nossouniverso.launcher.model.HilmTransitionConfig
import kotlin.math.PI
import kotlin.math.cos

/**
 * Chamfered octagonal HUD shortcut plate matching the 4 lower plates in Reference 1.
 */
class HudPlateButton @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : LinearLayout(context, attrs, defStyleAttr) {

    private val density = resources.displayMetrics.density
    private val iconView: ImageView
    private val labelView: TextView

    var isEditModeActive: Boolean = false
        set(value) {
            field = value
            invalidate()
        }

    var isSlotEmpty: Boolean = true
        set(value) {
            field = value
            invalidate()
        }

    var panelOpacityPercent: Int = 78
        set(value) {
            field = value.coerceIn(15, 95)
            invalidate()
        }

    var lunaThemeMode: Boolean = false
        set(value) {
            if (field != value) {
                field = value
                updateLabelThemeStyle()
                updatePulseAnimatorState()
                invalidate()
            }
        }

    var mayaThemeMode: Boolean = false
        set(value) {
            if (field != value) {
                field = value
                updateLabelThemeStyle()
                updatePulseAnimatorState()
                invalidate()
            }
        }

    var hagalelThemeMode: Boolean = false
        set(value) {
            if (field != value) {
                field = value
                updateLabelThemeStyle()
                updatePulseAnimatorState()
                invalidate()
            }
        }

    var auraQuartzThemeMode: Boolean = false
        set(value) {
            if (field != value) {
                field = value
                updateLabelThemeStyle()
                updatePulseAnimatorState()
                invalidate()
            }
        }

    var floraEtereaThemeMode: Boolean = false
        set(value) {
            if (field != value) {
                field = value
                updateLabelThemeStyle()
                updatePulseAnimatorState()
                invalidate()
            }
        }

    var kintsugiLunarThemeMode: Boolean = false
        set(value) {
            if (field != value) {
                field = value
                updateLabelThemeStyle()
                updatePulseAnimatorState()
                invalidate()
            }
        }

    var relojoariaAstralThemeMode: Boolean = false
        set(value) {
            if (field != value) {
                field = value
                updateLabelThemeStyle()
                updatePulseAnimatorState()
                invalidate()
            }
        }

    var pulsePhaseOffsetFraction: Float = 0f

    private var pulsePhase: Float = 0f
    private var pulseAnimator: ValueAnimator? = null

    private fun updateLabelThemeStyle() {
        val textColorRes = when {
            hagalelThemeMode -> R.color.hagalel_titanium_white
            auraQuartzThemeMode -> R.color.aura_quartz_pearl_white
            floraEtereaThemeMode -> R.color.flora_ivory_petal
            kintsugiLunarThemeMode -> R.color.kintsugi_ivory_lunar
            relojoariaAstralThemeMode -> R.color.relojoaria_lunar_silver
            lunaThemeMode -> R.color.luna_white_blue
            mayaThemeMode -> R.color.maya_gold_light
            else -> R.color.hud_text_primary
        }
        labelView.setTextColor(ContextCompat.getColor(context, textColorRes))
        labelView.setShadowLayer(
            if ((lunaThemeMode || mayaThemeMode || auraQuartzThemeMode || floraEtereaThemeMode) && !hagalelThemeMode && !kintsugiLunarThemeMode && !relojoariaAstralThemeMode) 5f else 0f,
            0f,
            1.5f,
            Color.parseColor("#E605070B")
        )
    }

    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(8, 14, 24)
        style = Paint.Style.FILL
    }

    private val cyanStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#22D3EE")
        style = Paint.Style.STROKE
        strokeWidth = 1.6f * density
    }

    private val silverStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#94A3B8")
        style = Paint.Style.STROKE
        strokeWidth = 1.1f * density
    }

    private val amberAccentPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#F59E0B")
        style = Paint.Style.STROKE
        strokeWidth = 2f * density
    }

    private val haloStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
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
        val shouldAnimate = (lunaThemeMode || mayaThemeMode || auraQuartzThemeMode || floraEtereaThemeMode) &&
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

        val targetDuration = if (lunaThemeMode || auraQuartzThemeMode || floraEtereaThemeMode) 5200L else 4200L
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

    private fun currentPulseWave(): Float {
        if (!lunaThemeMode && !mayaThemeMode && !auraQuartzThemeMode && !floraEtereaThemeMode) return 0f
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

    init {
        orientation = HORIZONTAL
        gravity = Gravity.CENTER
        setWillNotDraw(false)
        val padH = (14 * density).toInt()
        val padV = (8 * density).toInt()
        setPadding(padH, padV, padH, padV)

        iconView = ImageView(context).apply {
            val size = (24 * density).toInt()
            layoutParams = LayoutParams(size, size).apply {
                marginEnd = (8 * density).toInt()
            }
            scaleType = ImageView.ScaleType.FIT_CENTER
        }

        labelView = TextView(context).apply {
            setTextColor(ContextCompat.getColor(context, R.color.hud_text_primary))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            isSingleLine = true
            letterSpacing = 0.08f
        }

        addView(iconView)
        addView(labelView)
    }

    fun getPortalOriginView(): View = if (iconView.visibility == VISIBLE) iconView else this

    fun getPortalIconDrawable(): Drawable? = if (iconView.visibility == VISIBLE) iconView.drawable else null

    fun triggerPortalLaunchReaction(config: HilmTransitionConfig = HilmTransitionConfig()) {
        HilmTransitionAnimator.animateIconTapReaction(iconView, config)
    }

    fun bindShortcut(label: String, icon: Drawable?, empty: Boolean) {
        isSlotEmpty = empty
        labelView.text = label.uppercase()
        if (icon != null && !empty) {
            iconView.visibility = VISIBLE
            iconView.setImageDrawable(icon)
            labelView.alpha = 1f
        } else {
            iconView.visibility = GONE
            labelView.alpha = 0.65f
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                animate().cancel()
                animate()
                    .scaleX(0.92f)
                    .scaleY(0.92f)
                    .setDuration(90L)
                    .start()
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                animate().cancel()
                animate()
                    .scaleX(1f)
                    .scaleY(1f)
                    .setDuration(220L)
                    .setInterpolator(OvershootInterpolator(1.6f))
                    .start()
            }
        }
        return super.onTouchEvent(event)
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        if (hagalelThemeMode) {
            drawHagalelTacticalPlate(canvas, w, h)
            super.onDraw(canvas)
            return
        }
        if (auraQuartzThemeMode) {
            drawAuraQuartzPlate(canvas, w, h)
            super.onDraw(canvas)
            return
        }
        if (floraEtereaThemeMode) {
            drawFloraBotanicalPlate(canvas, w, h)
            super.onDraw(canvas)
            return
        }
        if (kintsugiLunarThemeMode) {
            drawKintsugiLunarPlate(canvas, w, h)
            super.onDraw(canvas)
            return
        }
        if (relojoariaAstralThemeMode) {
            drawRelojoariaAstralPlate(canvas, w, h)
            super.onDraw(canvas)
            return
        }
        if (lunaThemeMode) {
            drawLunaHoloPlate(canvas, w, h)
            super.onDraw(canvas)
            return
        }
        if (mayaThemeMode) {
            drawMayaCeramicPlate(canvas, w, h)
            super.onDraw(canvas)
            return
        }

        val inset = 3f * density
        val chamfer = 11f * density
        val path = Path().apply {
            moveTo(inset + chamfer, inset)
            lineTo(w - inset - chamfer, inset)
            lineTo(w - inset, inset + chamfer)
            lineTo(w - inset, h - inset - chamfer)
            lineTo(w - inset - chamfer, h - inset)
            lineTo(inset + chamfer, h - inset)
            lineTo(inset, h - inset - chamfer)
            lineTo(inset, inset + chamfer)
            close()
        }

        val fillAlphaRatio = if (isSlotEmpty) {
            ((panelOpacityPercent / 100f) * 0.23f).coerceIn(0.15f, 0.20f)
        } else {
            (panelOpacityPercent / 100f).coerceIn(0.18f, 0.90f)
        }
        fillPaint.alpha = (fillAlphaRatio * 255f).toInt().coerceIn(0, 255)
        canvas.drawPath(path, fillPaint)

        cyanStrokePaint.color = if (isEditModeActive) {
            Color.parseColor("#F59E0B")
        } else if (isSlotEmpty) {
            Color.parseColor("#6622D3EE")
        } else {
            Color.parseColor("#22D3EE")
        }
        canvas.drawPath(path, cyanStrokePaint)

        // Outer silver corner brackets
        val innerOffset = 1f * density
        canvas.drawLine(innerOffset, h * 0.32f, innerOffset, h * 0.68f, silverStrokePaint)
        canvas.drawLine(w - innerOffset, h * 0.32f, w - innerOffset, h * 0.68f, silverStrokePaint)

        // Amber top/bottom micro accents
        canvas.drawLine(w * 0.25f, inset, w * 0.38f, inset, amberAccentPaint)
        canvas.drawLine(w * 0.62f, h - inset, w * 0.75f, h - inset, amberAccentPaint)

        super.onDraw(canvas)
    }

    private fun drawLunaHoloPlate(canvas: Canvas, w: Float, h: Float) {
        val wave = currentPulseWave()
        val edge = 4f * density
        val cornerR = 10f * density
        val maxAlpha = if (isSlotEmpty) 42 else ((panelOpacityPercent / 100f) * 115f).toInt().coerceIn(28, 120)
        fillPaint.shader = LinearGradient(
            0f,
            0f,
            0f,
            h,
            Color.argb((maxAlpha * 0.28f).toInt(), 5, 7, 11),
            Color.argb(maxAlpha, 10, 20, 36),
            Shader.TileMode.CLAMP
        )
        canvas.drawRoundRect(edge, 2f * density, w - edge, h - 3f * density, cornerR, cornerR, fillPaint)
        fillPaint.shader = null

        val lunaCyan = Color.parseColor("#00E5FF")
        val lunaViolet = Color.parseColor("#8B5CF6")
        val borderGlowColor = lerpColor(lunaCyan, lunaViolet, wave * 0.65f)

        if (!isEditModeActive) {
            haloStrokePaint.color = borderGlowColor
            haloStrokePaint.strokeWidth = 2.6f * density
            haloStrokePaint.alpha = if (isSlotEmpty) {
                (14 + (24 * wave).toInt()).coerceIn(0, 255)
            } else {
                (22 + (40 * wave).toInt()).coerceIn(0, 255)
            }
            canvas.drawRoundRect(edge, 2f * density, w - edge, h - 3f * density, cornerR, cornerR, haloStrokePaint)

            haloStrokePaint.strokeWidth = 1.0f * density
            haloStrokePaint.alpha = if (isSlotEmpty) {
                (38 + (38 * wave).toInt()).coerceIn(0, 255)
            } else {
                (64 + (62 * wave).toInt()).coerceIn(0, 255)
            }
            canvas.drawRoundRect(edge, 2f * density, w - edge, h - 3f * density, cornerR, cornerR, haloStrokePaint)
        }

        val lineY = h - 3f * density
        cyanStrokePaint.strokeWidth = (if (isEditModeActive) 1.7f else 1.25f) * density
        cyanStrokePaint.color = if (isEditModeActive) {
            Color.parseColor("#FFB45C")
        } else if (isSlotEmpty) {
            lerpColor(Color.argb(82, 0, 229, 255), Color.argb(128, 139, 92, 246), wave)
        } else {
            lerpColor(Color.argb(165, 0, 229, 255), Color.argb(235, 167, 139, 250), wave)
        }
        canvas.drawLine(edge + 6f * density, lineY, w - edge - 6f * density, lineY, cyanStrokePaint)

        // Delicate top-left blue-violet accent tick (no solid card box)
        silverStrokePaint.color = if (isSlotEmpty) {
            Color.argb((58 + (42 * wave).toInt()).coerceIn(0, 255), 57, 139, 255)
        } else {
            Color.argb((125 + (75 * wave).toInt()).coerceIn(0, 255), 139, 92, 246)
        }
        silverStrokePaint.strokeWidth = 1.0f * density
        canvas.drawLine(edge, 5f * density, edge + 10f * density, 5f * density, silverStrokePaint)
    }

    private fun drawMayaCeramicPlate(canvas: Canvas, w: Float, h: Float) {
        val wave = currentPulseWave()
        val inset = 3f * density
        val chamfer = 11f * density
        val path = Path().apply {
            moveTo(inset + chamfer, inset)
            lineTo(w - inset - chamfer, inset)
            lineTo(w - inset, inset + chamfer)
            lineTo(w - inset, h - inset - chamfer)
            lineTo(w - inset - chamfer, h - inset)
            lineTo(inset + chamfer, h - inset)
            lineTo(inset, h - inset - chamfer)
            lineTo(inset, inset + chamfer)
            close()
        }

        val alphaRatio = if (isSlotEmpty) {
            0.62f
        } else {
            (panelOpacityPercent / 100f).coerceIn(0.68f, 0.94f)
        }
        val baseAlpha = (alphaRatio * 255f).toInt().coerceIn(135, 245)
        fillPaint.shader = LinearGradient(
            0f,
            0f,
            w,
            h,
            Color.argb(baseAlpha, 30, 36, 49),
            Color.argb(baseAlpha, 14, 18, 26),
            Shader.TileMode.CLAMP
        )
        canvas.drawPath(path, fillPaint)
        fillPaint.shader = null

        if (!isEditModeActive) {
            haloStrokePaint.color = Color.parseColor("#F5B942")
            haloStrokePaint.strokeWidth = 3.2f * density
            haloStrokePaint.alpha = if (isSlotEmpty) {
                (14 + (28 * wave).toInt()).coerceIn(0, 255)
            } else {
                (22 + (46 * wave).toInt()).coerceIn(0, 255)
            }
            canvas.drawPath(path, haloStrokePaint)
        }

        cyanStrokePaint.strokeWidth = (if (isEditModeActive) 1.8f else 1.45f) * density
        cyanStrokePaint.color = when {
            isEditModeActive -> Color.parseColor("#C47A48")
            isSlotEmpty -> Color.argb((118 + (65 * wave).toInt()).coerceIn(0, 255), 245, 185, 66)
            else -> Color.argb((178 + (74 * wave).toInt()).coerceIn(0, 255), 245, 185, 66)
        }
        canvas.drawPath(path, cyanStrokePaint)

        // Copper side chamfer brackets
        silverStrokePaint.color = Color.parseColor("#C47A48")
        silverStrokePaint.strokeWidth = 1.3f * density
        silverStrokePaint.alpha = (165 + (75 * wave).toInt()).coerceIn(0, 255)
        val innerOffset = 1f * density
        canvas.drawLine(innerOffset, h * 0.30f, innerOffset, h * 0.70f, silverStrokePaint)
        canvas.drawLine(w - innerOffset, h * 0.30f, w - innerOffset, h * 0.70f, silverStrokePaint)

        // Electric blue micro-circuit accent along lower edge (pulses softly in span + glow)
        val trimHalfSpan = w * (0.22f + 0.06f * wave)
        amberAccentPaint.color = lerpColor(Color.parseColor("#38BDF8"), Color.parseColor("#FFE49E"), wave * 0.35f)
        amberAccentPaint.strokeWidth = 1.6f * density
        amberAccentPaint.alpha = (145 + (100 * wave).toInt()).coerceIn(0, 255)
        canvas.drawLine(w * 0.5f - trimHalfSpan, h - inset - 1.2f * density, w * 0.5f + trimHalfSpan, h - inset - 1.2f * density, amberAccentPaint)
    }

    private fun drawHagalelTacticalPlate(canvas: Canvas, w: Float, h: Float) {
        val inset = 3f * density
        val chamfer = 10f * density
        val path = Path().apply {
            moveTo(inset + chamfer, inset)
            lineTo(w - inset - chamfer, inset)
            lineTo(w - inset, inset + chamfer)
            lineTo(w - inset, h - inset - chamfer)
            lineTo(w - inset - chamfer, h - inset)
            lineTo(inset + chamfer, h - inset)
            lineTo(inset, h - inset - chamfer)
            lineTo(inset, inset + chamfer)
            close()
        }

        val alphaRatio = if (isSlotEmpty) 0.70f else (panelOpacityPercent / 100f).coerceIn(0.75f, 0.94f)
        fillPaint.shader = null
        fillPaint.color = Color.argb((alphaRatio * 255f).toInt().coerceIn(150, 240), 13, 14, 18)
        canvas.drawPath(path, fillPaint)

        cyanStrokePaint.strokeWidth = (if (isEditModeActive) 1.7f else 1.35f) * density
        cyanStrokePaint.color = when {
            isEditModeActive -> Color.parseColor("#FF2E2E")
            isSlotEmpty -> Color.argb(145, 255, 107, 0)
            else -> Color.parseColor("#FF6B00")
        }
        canvas.drawPath(path, cyanStrokePaint)

        // Tactical Red corner accents (zero glow)
        amberAccentPaint.color = Color.parseColor("#FF2E2E")
        amberAccentPaint.alpha = 228
        amberAccentPaint.strokeWidth = 1.6f * density
        canvas.drawLine(inset + chamfer, inset, inset, inset + chamfer, amberAccentPaint)
        canvas.drawLine(w - inset, h - inset - chamfer, w - inset - chamfer, h - inset, amberAccentPaint)
    }

    private fun drawAuraQuartzPlate(canvas: Canvas, w: Float, h: Float) {
        val wave = currentPulseWave()
        val inset = 3f * density
        val facet = 10f * density
        val path = Path().apply {
            moveTo(inset + facet, inset)
            lineTo(w - inset - facet, inset)
            lineTo(w - inset, inset + facet)
            lineTo(w - inset, h - inset - facet)
            lineTo(w - inset - facet, h - inset)
            lineTo(inset + facet, h - inset)
            lineTo(inset, h - inset - facet)
            lineTo(inset, inset + facet)
            close()
        }

        val alphaRatio = if (isSlotEmpty) {
            0.52f
        } else {
            (panelOpacityPercent / 100f).coerceIn(0.62f, 0.92f)
        }
        val baseAlpha = (alphaRatio * 255f).toInt().coerceIn(110, 238)
        fillPaint.shader = LinearGradient(
            0f,
            0f,
            w,
            h,
            Color.argb(baseAlpha, 42, 23, 49),
            Color.argb(baseAlpha, 22, 13, 24),
            Shader.TileMode.CLAMP
        )
        canvas.drawPath(path, fillPaint)
        fillPaint.shader = null

        val roseGold = Color.parseColor("#F4A2B8")
        val lavender = Color.parseColor("#E0AAFF")
        val pearlWhite = Color.parseColor("#FFF0F5")

        if (!isEditModeActive) {
            haloStrokePaint.color = lerpColor(roseGold, lavender, wave * 0.5f)
            haloStrokePaint.strokeWidth = 2.8f * density
            haloStrokePaint.alpha = if (isSlotEmpty) {
                (16 + (26 * wave).toInt()).coerceIn(0, 255)
            } else {
                (26 + (40 * wave).toInt()).coerceIn(0, 255)
            }
            canvas.drawPath(path, haloStrokePaint)
        }

        cyanStrokePaint.strokeWidth = (if (isEditModeActive) 1.65f else 1.25f) * density
        cyanStrokePaint.color = when {
            isEditModeActive -> lavender
            isSlotEmpty -> Color.argb((125 + (60 * wave).toInt()).coerceIn(0, 255), 244, 162, 184)
            else -> lerpColor(Color.argb(215, 244, 162, 184), Color.argb(235, 224, 170, 255), wave * 0.35f)
        }
        canvas.drawPath(path, cyanStrokePaint)

        // Subtle Pearl White inner facet shimmer
        silverStrokePaint.color = pearlWhite
        silverStrokePaint.strokeWidth = 1.0f * density
        silverStrokePaint.alpha = (130 + (65 * wave).toInt()).coerceIn(0, 255)
        canvas.drawLine(inset + facet, inset, inset, inset + facet, silverStrokePaint)
        canvas.drawLine(w - inset, h - inset - facet, w - inset - facet, h - inset, silverStrokePaint)

        val trimHalfSpan = w * (0.20f + 0.05f * wave)
        amberAccentPaint.color = lerpColor(lavender, pearlWhite, wave * 0.35f)
        amberAccentPaint.strokeWidth = 1.3f * density
        amberAccentPaint.alpha = (135 + (80 * wave).toInt()).coerceIn(0, 255)
        canvas.drawLine(w * 0.5f - trimHalfSpan, h - inset - 1.2f * density, w * 0.5f + trimHalfSpan, h - inset - 1.2f * density, amberAccentPaint)
    }

    private fun drawFloraBotanicalPlate(canvas: Canvas, w: Float, h: Float) {
        val wave = currentPulseWave()
        val inset = 3f * density
        val majorR = 14f * density
        val minorR = 7f * density
        val path = Path().apply {
            moveTo(inset + majorR, inset)
            lineTo(w - inset - minorR, inset)
            quadTo(w - inset, inset, w - inset, inset + minorR)
            lineTo(w - inset, h - inset - majorR)
            quadTo(w - inset, h - inset, w - inset - majorR, h - inset)
            lineTo(inset + minorR, h - inset)
            quadTo(inset, h - inset, inset, h - inset - minorR)
            lineTo(inset, inset + majorR)
            quadTo(inset, inset, inset + majorR, inset)
            close()
        }

        val alphaRatio = if (isSlotEmpty) {
            0.52f
        } else {
            (panelOpacityPercent / 100f).coerceIn(0.62f, 0.92f)
        }
        val baseAlpha = (alphaRatio * 255f).toInt().coerceIn(110, 238)
        fillPaint.shader = LinearGradient(
            0f,
            0f,
            w,
            h,
            Color.argb(baseAlpha, 13, 34, 27),
            Color.argb(baseAlpha, 7, 20, 16),
            Shader.TileMode.CLAMP
        )
        canvas.drawPath(path, fillPaint)
        fillPaint.shader = null

        val emerald = Color.parseColor("#00F59B")
        val coral = Color.parseColor("#FF8A7A")
        val ivoryPetal = Color.parseColor("#FFF8EE")

        if (!isEditModeActive) {
            haloStrokePaint.color = lerpColor(emerald, coral, wave * 0.28f)
            haloStrokePaint.strokeWidth = 2.8f * density
            haloStrokePaint.alpha = if (isSlotEmpty) {
                (16 + (26 * wave).toInt()).coerceIn(0, 255)
            } else {
                (26 + (40 * wave).toInt()).coerceIn(0, 255)
            }
            canvas.drawPath(path, haloStrokePaint)
        }

        cyanStrokePaint.strokeWidth = (if (isEditModeActive) 1.65f else 1.25f) * density
        cyanStrokePaint.color = when {
            isEditModeActive -> coral
            isSlotEmpty -> Color.argb((125 + (60 * wave).toInt()).coerceIn(0, 255), 0, 245, 155)
            else -> lerpColor(Color.argb(215, 0, 245, 155), Color.argb(235, 255, 138, 122), wave * 0.25f)
        }
        canvas.drawPath(path, cyanStrokePaint)

        // Subtle coral leaf-vein lower trim
        val trimHalfSpan = w * (0.20f + 0.05f * wave)
        amberAccentPaint.color = lerpColor(coral, ivoryPetal, wave * 0.30f)
        amberAccentPaint.strokeWidth = 1.3f * density
        amberAccentPaint.alpha = (140 + (75 * wave).toInt()).coerceIn(0, 255)
        canvas.drawLine(w * 0.5f - trimHalfSpan, h - inset - 1.2f * density, w * 0.5f + trimHalfSpan, h - inset - 1.2f * density, amberAccentPaint)
    }

    private fun drawKintsugiLunarPlate(canvas: Canvas, w: Float, h: Float) {
        val inset = 3f * density
        val chamfer = 10f * density
        val path = Path().apply {
            moveTo(inset + chamfer, inset)
            lineTo(w - inset - chamfer, inset)
            lineTo(w - inset, inset + chamfer)
            lineTo(w - inset, h - inset - chamfer)
            lineTo(w - inset - chamfer, h - inset)
            lineTo(inset + chamfer, h - inset)
            lineTo(inset, h - inset - chamfer)
            lineTo(inset, inset + chamfer)
            close()
        }

        val alphaRatio = if (isSlotEmpty) 0.68f else (panelOpacityPercent / 100f).coerceIn(0.72f, 0.94f)
        fillPaint.shader = null
        fillPaint.color = Color.argb((alphaRatio * 255f).toInt().coerceIn(145, 238), 17, 17, 20)
        canvas.drawPath(path, fillPaint)

        val liquidGold = Color.parseColor("#E6B85C")
        val lunarIvory = Color.parseColor("#F5F2EB")
        cyanStrokePaint.strokeWidth = (if (isEditModeActive) 1.6f else 1.2f) * density
        cyanStrokePaint.color = when {
            isEditModeActive -> lunarIvory
            isSlotEmpty -> Color.argb(145, 230, 184, 92)
            else -> liquidGold
        }
        canvas.drawPath(path, cyanStrokePaint)

        // Artisanal metallic corner joinery seams (no diffuse glow)
        amberAccentPaint.color = lunarIvory
        amberAccentPaint.alpha = 215
        amberAccentPaint.strokeWidth = 1.2f * density
        canvas.drawLine(inset + chamfer, inset, inset, inset + chamfer, amberAccentPaint)
        canvas.drawLine(w - inset, h - inset - chamfer, w - inset - chamfer, h - inset, amberAccentPaint)

        // Crisp subtle gold bottom joinery bar
        silverStrokePaint.color = liquidGold
        silverStrokePaint.alpha = 185
        silverStrokePaint.strokeWidth = 1.1f * density
        canvas.drawLine(w * 0.28f, h - inset - 1.2f * density, w * 0.72f, h - inset - 1.2f * density, silverStrokePaint)
    }

    private fun drawRelojoariaAstralPlate(canvas: Canvas, w: Float, h: Float) {
        val inset = 3f * density
        val chamfer = 10f * density
        val path = Path().apply {
            moveTo(inset + chamfer, inset)
            lineTo(w - inset - chamfer, inset)
            lineTo(w - inset, inset + chamfer)
            lineTo(w - inset, h - inset - chamfer)
            lineTo(w - inset - chamfer, h - inset)
            lineTo(inset + chamfer, h - inset)
            lineTo(inset, h - inset - chamfer)
            lineTo(inset, inset + chamfer)
            close()
        }

        val alphaRatio = if (isSlotEmpty) 0.68f else (panelOpacityPercent / 100f).coerceIn(0.72f, 0.94f)
        fillPaint.shader = null
        fillPaint.color = Color.argb((alphaRatio * 255f).toInt().coerceIn(145, 238), 11, 19, 43)
        canvas.drawPath(path, fillPaint)

        val champagneGold = Color.parseColor("#F2D0A9")
        val lunarSilver = Color.parseColor("#D8E2DC")
        cyanStrokePaint.strokeWidth = (if (isEditModeActive) 1.45f else 1.05f) * density
        cyanStrokePaint.color = when {
            isEditModeActive -> lunarSilver
            isSlotEmpty -> Color.argb(145, 242, 208, 169)
            else -> champagneGold
        }
        canvas.drawPath(path, cyanStrokePaint)

        // Precision astronomical degree corner ticks in Lunar Silver (no diffuse glow)
        amberAccentPaint.color = lunarSilver
        amberAccentPaint.alpha = 210
        amberAccentPaint.strokeWidth = 0.95f * density
        canvas.drawLine(inset + chamfer, inset, inset, inset + chamfer, amberAccentPaint)
        canvas.drawLine(w - inset, h - inset - chamfer, w - inset - chamfer, h - inset, amberAccentPaint)

        silverStrokePaint.color = champagneGold
        silverStrokePaint.alpha = 185
        silverStrokePaint.strokeWidth = 0.9f * density
        canvas.drawLine(w * 0.30f, h - inset - 1.2f * density, w * 0.70f, h - inset - 1.2f * density, silverStrokePaint)
    }
}
