package com.nossouniverso.launcher.ui.drawer

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.os.Build
import android.os.Bundle
import android.util.AttributeSet
import android.view.animation.DecelerateInterpolator
import android.view.animation.LinearInterpolator
import androidx.appcompat.widget.AppCompatEditText
import com.nossouniverso.launcher.ui.views.HilmTransitionAnimator
import com.nossouniverso.launcher.ui.views.StealthVisualPalette
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

/**
 * Custom HUD command/search EditText featuring:
 * - Soft luminous electric-blue halo behind the active cursor while focused
 * - Micro-sparks + vertical laser pulse at the exact caret position on each typed character
 * - 120ms neon brightness wave sweeping across the newly typed text
 * Zero-allocation Canvas drawing inside onDraw() for 60/120fps responsiveness without blocking IME or filtering.
 */
class HilmCommandEditText @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = androidx.appcompat.R.attr.editTextStyle
) : AppCompatEditText(context, attrs, defStyleAttr) {

    var onPrivateCommandListener: ((action: String?, data: Bundle?) -> Boolean)? = null
    var onCharacterTypedListener: (() -> Unit)? = null
    var onTextStartedListener: (() -> Unit)? = null
    var onClearedToEmptyListener: (() -> Unit)? = null

    var stealthLowPowerMode: Boolean = false
        set(value) {
            if (field != value) {
                field = value
                if (value) {
                    stopCursorHaloLoop()
                    cancelTypingBurst()
                } else if (isFocused) {
                    startCursorHaloLoop()
                }
                applyCursorTint()
                invalidate()
            }
        }

    private fun applyCursorTint() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            textCursorDrawable?.mutate()?.colorFilter = if (stealthLowPowerMode) {
                StealthVisualPalette.STEALTH_CURSOR_FILTER
            } else {
                PorterDuffColorFilter(COLOR_ELECTRIC_CYAN, PorterDuff.Mode.SRC_IN)
            }
        }
    }

    private val density: Float
        get() = resources.displayMetrics.density

    private var haloPhase: Float = 0f
    private var cursorHaloAnimator: ValueAnimator? = null

    private var typingBurstAnimator: ValueAnimator? = null
    private var sparkProgress: Float = 1f
    private var shimmerProgress: Float = 1f
    private var isBurstActive: Boolean = false
    private var sparkCursorOffset: Int = 0
    private var shimmerStartOffset: Int = 0
    private var shimmerEndOffset: Int = 0
    private var sparkSeed: Int = 1

    private var cursorHaloShader: RadialGradient? = null
    private var shimmerShader: LinearGradient? = null
    private val shaderMatrix = Matrix()
    private val clipRect = RectF()

    private val cursorHaloPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val shimmerPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val verticalBeamOuterPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        color = COLOR_ELECTRIC_BLUE
    }
    private val verticalBeamCorePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        color = COLOR_WHITE_BLUE
    }
    private val microSparkPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }

    init {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            textCursorDrawable?.mutate()?.colorFilter =
                PorterDuffColorFilter(COLOR_ELECTRIC_CYAN, PorterDuff.Mode.SRC_IN)
        }
    }

    override fun onPrivateIMECommand(action: String?, data: Bundle?): Boolean {
        val handled = onPrivateCommandListener?.invoke(action, data) == true
        return if (handled) true else super.onPrivateIMECommand(action, data)
    }

    override fun onFocusChanged(
        focused: Boolean,
        direction: Int,
        previouslyFocusedRect: android.graphics.Rect?
    ) {
        super.onFocusChanged(focused, direction, previouslyFocusedRect)
        if (focused) {
            startCursorHaloLoop()
        } else {
            stopCursorHaloLoop()
        }
        invalidate()
    }

    override fun onTextChanged(
        text: CharSequence?,
        start: Int,
        lengthBefore: Int,
        lengthAfter: Int
    ) {
        super.onTextChanged(text, start, lengthBefore, lengthAfter)
        if (!isAttachedToWindow) return

        val totalLen = text?.length ?: 0
        if (lengthBefore == 0 && lengthAfter > 0) {
            onTextStartedListener?.invoke()
        }
        if (lengthAfter > lengthBefore) {
            sparkCursorOffset = (start + lengthAfter).coerceIn(0, totalLen)
            shimmerStartOffset = start.coerceIn(0, totalLen)
            shimmerEndOffset = (start + lengthAfter).coerceIn(0, totalLen)
            sparkSeed = sparkSeed * 31 + sparkCursorOffset + totalLen
            triggerTypingSparkAndShimmer()
            onCharacterTypedListener?.invoke()
        } else if (lengthBefore > 0 && totalLen == 0) {
            cancelTypingBurst()
            onClearedToEmptyListener?.invoke()
        } else if (totalLen > 0) {
            onCharacterTypedListener?.invoke()
        }
    }

    private fun startCursorHaloLoop() {
        if (stealthLowPowerMode || HilmTransitionAnimator.isSystemReducedMotionEnabled(context)) {
            haloPhase = 0.5f
            return
        }
        val existing = cursorHaloAnimator
        if (existing != null && existing.isRunning) return
        cursorHaloAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 1350L
            repeatCount = ValueAnimator.INFINITE
            interpolator = LinearInterpolator()
            addUpdateListener { anim ->
                haloPhase = anim.animatedValue as Float
                if (isFocused) invalidate()
            }
            start()
        }
    }

    private fun stopCursorHaloLoop() {
        cursorHaloAnimator?.cancel()
        cursorHaloAnimator = null
    }

    private fun triggerTypingSparkAndShimmer() {
        if (stealthLowPowerMode || HilmTransitionAnimator.isSystemReducedMotionEnabled(context)) {
            isBurstActive = false
            return
        }
        typingBurstAnimator?.cancel()
        isBurstActive = true
        sparkProgress = 0f
        shimmerProgress = 0f
        typingBurstAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = SPARK_TOTAL_DURATION_MS
            interpolator = SPARK_DECEL
            addUpdateListener { anim ->
                val raw = anim.animatedValue as Float
                sparkProgress = raw
                shimmerProgress = (raw * (SPARK_TOTAL_DURATION_MS.toFloat() / SHIMMER_DURATION_MS)).coerceIn(0f, 1f)
                invalidate()
            }
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    isBurstActive = false
                    sparkProgress = 1f
                    shimmerProgress = 1f
                    invalidate()
                }

                override fun onAnimationCancel(animation: Animator) {
                    isBurstActive = false
                    sparkProgress = 1f
                    shimmerProgress = 1f
                }
            })
            start()
        }
        invalidate()
    }

    private fun cancelTypingBurst() {
        typingBurstAnimator?.cancel()
        typingBurstAnimator = null
        isBurstActive = false
        sparkProgress = 1f
        shimmerProgress = 1f
        invalidate()
    }

    override fun onDetachedFromWindow() {
        stopCursorHaloLoop()
        typingBurstAnimator?.cancel()
        typingBurstAnimator = null
        isBurstActive = false
        super.onDetachedFromWindow()
    }

    override fun onDraw(canvas: Canvas) {
        if (stealthLowPowerMode) {
            super.onDraw(canvas)
            return
        }
        ensureShadersInitialized()

        val textLayout = layout
        val curText = text
        val len = curText?.length ?: 0

        // 1) Soft luminous halo behind cursor while focused
        if (isFocused && textLayout != null) {
            val sel = selectionStart.coerceIn(0, len)
            val line = textLayout.getLineForOffset(sel)
            val caretX = compoundPaddingLeft + textLayout.getPrimaryHorizontal(sel) - scrollX
            val lineTop = extendedPaddingTop + textLayout.getLineTop(line) - scrollY
            val lineBottom = extendedPaddingTop + textLayout.getLineBottom(line) - scrollY
            val caretCy = (lineTop + lineBottom) * 0.5f
            val minX = compoundPaddingLeft - 4f * density
            val maxX = width - compoundPaddingRight + 4f * density

            if (caretX in minX..maxX) {
                val wave = 0.5f - 0.5f * cos(haloPhase * TWO_PI)
                val rx = (9.5f + 2.5f * wave) * density
                val ry = (lineBottom - lineTop).toFloat().coerceAtLeast(14f * density) * 0.68f
                cursorHaloShader?.let { shader ->
                    shaderMatrix.reset()
                    shaderMatrix.setScale(rx, ry)
                    shaderMatrix.postTranslate(caretX, caretCy)
                    shader.setLocalMatrix(shaderMatrix)
                    cursorHaloPaint.shader = shader
                    cursorHaloPaint.alpha = (112 + (58 * wave).toInt()).coerceIn(0, 185)
                    clipRect.set(caretX - rx, caretCy - ry, caretX + rx, caretCy + ry)
                    canvas.drawOval(clipRect, cursorHaloPaint)
                }
            }
        }

        super.onDraw(canvas)

        // 2) Typing wave across newly added text (120ms) + vertical laser spark at exact cursor
        if (isBurstActive && textLayout != null) {
            val minX = compoundPaddingLeft.toFloat()
            val maxX = (width - compoundPaddingRight).toFloat().coerceAtLeast(minX)

            if (shimmerProgress < 0.995f && shimmerEndOffset > shimmerStartOffset && len > 0) {
                val sOff = shimmerStartOffset.coerceIn(0, len)
                val eOff = shimmerEndOffset.coerceIn(sOff, len)
                val x0 = compoundPaddingLeft + textLayout.getPrimaryHorizontal(sOff) - scrollX
                val x1 = compoundPaddingLeft + textLayout.getPrimaryHorizontal(eOff) - scrollX
                val spanStart = min(x0, x1) - 10f * density
                val spanEnd = max(x0, x1) + 8f * density
                val line = textLayout.getLineForOffset(eOff)
                val lineTop = (extendedPaddingTop + textLayout.getLineTop(line) - scrollY).toFloat()
                val lineBottom = (extendedPaddingTop + textLayout.getLineBottom(line) - scrollY).toFloat()

                val waveEnvelope = sin(shimmerProgress * PI.toFloat()).coerceIn(0f, 1f)
                val sweepWidth = (22f * density).coerceAtLeast((spanEnd - spanStart) * 0.85f)
                val sweepCenter = spanStart + (spanEnd - spanStart) * shimmerProgress

                shimmerShader?.let { shader ->
                    shaderMatrix.reset()
                    shaderMatrix.setScale(sweepWidth * 0.5f, 1f)
                    shaderMatrix.postTranslate(sweepCenter, 0f)
                    shader.setLocalMatrix(shaderMatrix)
                    shimmerPaint.shader = shader
                    shimmerPaint.alpha = (190f * waveEnvelope).toInt().coerceIn(0, 220)

                    clipRect.set(
                        max(minX - 2f * density, spanStart),
                        lineTop,
                        min(maxX + 4f * density, spanEnd),
                        lineBottom
                    )
                    if (clipRect.width() > 0f && clipRect.height() > 0f) {
                        canvas.save()
                        canvas.clipRect(clipRect)
                        canvas.drawRect(clipRect, shimmerPaint)
                        canvas.restore()
                    }
                }
            }

            if (sparkProgress < 0.995f) {
                val off = sparkCursorOffset.coerceIn(0, len)
                val line = textLayout.getLineForOffset(off)
                val sx = (compoundPaddingLeft + textLayout.getPrimaryHorizontal(off) - scrollX)
                    .coerceIn(minX, maxX + 2f * density)
                val lineTop = (extendedPaddingTop + textLayout.getLineTop(line) - scrollY).toFloat()
                val lineBottom = (extendedPaddingTop + textLayout.getLineBottom(line) - scrollY).toFloat()
                val sCy = (lineTop + lineBottom) * 0.5f
                val lineH = (lineBottom - lineTop).coerceAtLeast(16f * density)

                val fade = (1f - sparkProgress).pow(1.35f).coerceIn(0f, 1f)
                val halfBeam = lineH * (0.56f + 0.28f * sparkProgress)

                verticalBeamOuterPaint.strokeWidth = 3.2f * density
                verticalBeamOuterPaint.alpha = (185f * fade).toInt().coerceIn(0, 225)
                canvas.drawLine(sx, sCy - halfBeam, sx, sCy + halfBeam, verticalBeamOuterPaint)

                verticalBeamCorePaint.strokeWidth = 1.25f * density
                verticalBeamCorePaint.alpha = (245f * fade).toInt().coerceIn(0, 255)
                canvas.drawLine(sx, sCy - halfBeam * 0.85f, sx, sCy + halfBeam * 0.85f, verticalBeamCorePaint)

                // Micro-sparks bursting outward from the caret
                for (i in 0 until MICRO_SPARK_COUNT) {
                    val baseAngle = MICRO_SPARK_ANGLES[i] + ((sparkSeed and 7) - 3.5f) * 0.08f
                    val dist = (3.5f + (10.5f + (i % 2) * 3.5f) * sparkProgress) * density
                    val px = sx + cos(baseAngle) * dist
                    val py = sCy + sin(baseAngle) * dist
                    val r = ((1.65f - 1.15f * sparkProgress) * density).coerceAtLeast(0.45f * density)
                    microSparkPaint.color = if (i % 2 == 0) Color.WHITE else COLOR_ELECTRIC_CYAN
                    microSparkPaint.alpha = (240f * fade).toInt().coerceIn(0, 255)
                    canvas.drawCircle(px, py, r, microSparkPaint)
                }
            }
        }
    }

    private fun ensureShadersInitialized() {
        if (cursorHaloShader == null) {
            cursorHaloShader = RadialGradient(
                0f, 0f, 1f,
                intArrayOf(
                    Color.argb(215, 102, 204, 255),
                    Color.argb(135, 0, 136, 255),
                    Color.TRANSPARENT
                ),
                floatArrayOf(0f, 0.48f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        if (shimmerShader == null) {
            shimmerShader = LinearGradient(
                -1f, 0f, 1f, 0f,
                intArrayOf(
                    Color.TRANSPARENT,
                    Color.argb(115, 0, 136, 255),
                    Color.argb(210, 102, 204, 255),
                    Color.argb(245, 232, 248, 255),
                    Color.argb(210, 102, 204, 255),
                    Color.TRANSPARENT
                ),
                floatArrayOf(0f, 0.22f, 0.42f, 0.50f, 0.65f, 1f),
                Shader.TileMode.CLAMP
            )
        }
    }

    companion object {
        private const val SHIMMER_DURATION_MS = 120L
        private const val SPARK_TOTAL_DURATION_MS = 145L
        private const val TWO_PI = (2.0 * PI).toFloat()
        private const val MICRO_SPARK_COUNT = 6

        private val MICRO_SPARK_ANGLES = floatArrayOf(
            -1.15f, -0.45f, 0.45f, 1.15f, 2.55f, -2.55f
        )

        private val COLOR_ELECTRIC_BLUE = Color.parseColor("#0088FF")
        private val COLOR_ELECTRIC_CYAN = Color.parseColor("#66CCFF")
        private val COLOR_WHITE_BLUE = Color.parseColor("#E6F7FF")

        private val SPARK_DECEL = DecelerateInterpolator(1.5f)
    }
}
