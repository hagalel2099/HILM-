package com.nossouniverso.launcher.ui.views

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.os.Build
import android.provider.Settings
import android.util.AttributeSet
import android.view.Choreographer
import android.view.View
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

/**
 * Renders subtle live holographic projection ambiance aligned over Iris in the
 * ÍRIS LUMEN wallpaper: soft horizontal scan sweeps, gentle edge-stability
 * light oscillations, and rising micro-particles without obscuring her face.
 */
class IrisHologramAmbientView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private data class HoloParticle(
        val baseNx: Float,
        val startNy: Float,
        val endNy: Float,
        val speedFactor: Float,
        val phase: Float,
        val driftAmpNx: Float,
        val radiusDp: Float,
        val isCopperAccent: Boolean
    )

    private data class EdgeShimmerSpec(
        val nx: Float,
        val ny: Float,
        val widthRatio: Float,
        val phase: Float,
        val freqMul: Float,
        val isViolet: Boolean
    )

    private val particles = listOf(
        HoloParticle(0.51f, 0.88f, 0.26f, 0.11f, 0.05f, 0.012f, 1.35f, false),
        HoloParticle(0.56f, 0.89f, 0.22f, 0.09f, 0.21f, 0.010f, 1.15f, false),
        HoloParticle(0.61f, 0.87f, 0.28f, 0.13f, 0.38f, 0.014f, 1.50f, true),
        HoloParticle(0.66f, 0.90f, 0.24f, 0.10f, 0.52f, 0.011f, 1.20f, false),
        HoloParticle(0.71f, 0.88f, 0.25f, 0.12f, 0.69f, 0.013f, 1.40f, false),
        HoloParticle(0.76f, 0.87f, 0.30f, 0.08f, 0.84f, 0.012f, 1.10f, true),
        HoloParticle(0.47f, 0.86f, 0.36f, 0.10f, 0.14f, 0.010f, 1.25f, false),
        HoloParticle(0.54f, 0.85f, 0.40f, 0.14f, 0.44f, 0.015f, 1.30f, false),
        HoloParticle(0.69f, 0.86f, 0.34f, 0.11f, 0.77f, 0.011f, 1.35f, false),
        HoloParticle(0.79f, 0.84f, 0.38f, 0.09f, 0.92f, 0.010f, 1.15f, false),
        HoloParticle(0.32f, 0.39f, 0.24f, 0.15f, 0.30f, 0.018f, 1.25f, false),
        HoloParticle(0.28f, 0.38f, 0.25f, 0.13f, 0.63f, 0.016f, 1.15f, true),
        HoloParticle(0.35f, 0.39f, 0.26f, 0.14f, 0.88f, 0.015f, 1.20f, false),
        HoloParticle(0.60f, 0.78f, 0.46f, 0.10f, 0.11f, 0.009f, 1.10f, false),
        HoloParticle(0.64f, 0.82f, 0.48f, 0.12f, 0.58f, 0.012f, 1.25f, false),
        HoloParticle(0.50f, 0.72f, 0.35f, 0.09f, 0.74f, 0.010f, 1.15f, false),
        HoloParticle(0.73f, 0.76f, 0.39f, 0.11f, 0.47f, 0.012f, 1.20f, true),
        HoloParticle(0.58f, 0.88f, 0.56f, 0.13f, 0.26f, 0.014f, 1.45f, false)
    )

    private val edgeShimmers = listOf(
        EdgeShimmerSpec(0.515f, 0.345f, 0.045f, 0.0f, 1.3f, false),
        EdgeShimmerSpec(0.745f, 0.355f, 0.042f, 1.1f, 1.6f, true),
        EdgeShimmerSpec(0.530f, 0.475f, 0.048f, 2.3f, 1.4f, false),
        EdgeShimmerSpec(0.815f, 0.510f, 0.036f, 3.1f, 1.8f, false),
        EdgeShimmerSpec(0.505f, 0.610f, 0.044f, 0.8f, 1.5f, true),
        EdgeShimmerSpec(0.765f, 0.630f, 0.046f, 4.2f, 1.2f, false),
        EdgeShimmerSpec(0.455f, 0.770f, 0.040f, 1.9f, 1.7f, false),
        EdgeShimmerSpec(0.705f, 0.790f, 0.040f, 5.0f, 1.4f, true)
    )

    private var wallpaperIntrinsicW: Int = 768
    private var wallpaperIntrinsicH: Int = 1376

    private val scanBandPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val scanLinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
    }
    private val shimmerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val particlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val palmGlowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
    }
    private val clipPath = Path()
    private val fieldOvalRect = RectF()
    private val shimmerRect = RectF()

    var stealthLowPowerMode: Boolean = false
        set(value) {
            if (field != value) {
                field = value
                syncAnimationState()
                invalidate()
            }
        }

    private var isHostResumed: Boolean = true
    private var isRunning: Boolean = false
    private var lastFrameMs: Double = -1.0
    private var animTimeMs: Double = 0.0

    private val frameCallback = object : Choreographer.FrameCallback {
        override fun doFrame(frameTimeNanos: Long) {
            if (!isRunning) return
            val nowMs = frameTimeNanos / 1_000_000.0
            if (lastFrameMs >= 0.0) {
                animTimeMs += (nowMs - lastFrameMs).coerceIn(0.0, 90.0)
            }
            lastFrameMs = nowMs
            invalidate()
            Choreographer.getInstance().postFrameCallback(this)
        }
    }

    fun setWallpaperIntrinsicSize(intrinsicW: Int, intrinsicH: Int) {
        if (intrinsicW > 0 && intrinsicH > 0 &&
            (wallpaperIntrinsicW != intrinsicW || wallpaperIntrinsicH != intrinsicH)
        ) {
            wallpaperIntrinsicW = intrinsicW
            wallpaperIntrinsicH = intrinsicH
            invalidate()
        }
    }

    fun setHostResumed(resumed: Boolean) {
        isHostResumed = resumed
        syncAnimationState()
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

    private fun shouldRun(): Boolean {
        return isHostResumed &&
            !stealthLowPowerMode &&
            isAttachedToWindow &&
            windowVisibility == VISIBLE &&
            visibility == VISIBLE &&
            isShown &&
            !isReducedMotionEnabled()
    }

    private fun syncAnimationState() {
        if (shouldRun()) {
            if (!isRunning) {
                isRunning = true
                lastFrameMs = -1.0
                Choreographer.getInstance().postFrameCallback(frameCallback)
            }
        } else if (isRunning) {
            isRunning = false
            lastFrameMs = -1.0
            Choreographer.getInstance().removeFrameCallback(frameCallback)
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        syncAnimationState()
    }

    override fun onWindowVisibilityChanged(visibility: Int) {
        super.onWindowVisibilityChanged(visibility)
        syncAnimationState()
    }

    override fun onVisibilityChanged(changedView: View, visibility: Int) {
        super.onVisibilityChanged(changedView, visibility)
        syncAnimationState()
    }

    override fun onDetachedFromWindow() {
        isRunning = false
        lastFrameMs = -1.0
        Choreographer.getInstance().removeFrameCallback(frameCallback)
        super.onDetachedFromWindow()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (stealthLowPowerMode) return
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        val dW = wallpaperIntrinsicW.toFloat()
        val dH = wallpaperIntrinsicH.toFloat()
        val scale = max(w / dW, h / dH)
        val scaledW = dW * scale
        val scaledH = dH * scale
        val dx = (w - scaledW) * 0.5f
        val dy = (h - scaledH) * 0.5f
        val density = resources.displayMetrics.density
        val tSec = if (isReducedMotionEnabled()) 0f else (animTimeMs / 1000.0).toFloat()

        fun mapX(nx: Float) = dx + nx * scaledW
        fun mapY(ny: Float) = dy + ny * scaledH

        // 1. Soft elliptical projection column around Iris so scan sweeps feel volumetric
        val fieldLeft = mapX(0.415f)
        val fieldRight = mapX(0.845f)
        val fieldTop = mapY(0.195f)
        val fieldBottom = mapY(0.895f)
        fieldOvalRect.set(fieldLeft, fieldTop, fieldRight, fieldBottom)

        clipPath.reset()
        clipPath.addOval(fieldOvalRect, Path.Direction.CW)

        canvas.save()
        canvas.clipPath(clipPath)

        // Primary slow downward holographic scanline sweep
        val sweepA = (tSec * 0.16f) % 1f
        val sweepAY = fieldTop + sweepA * (fieldBottom - fieldTop)
        val bandH = 38f * density
        val edgeFadeA = sin(sweepA * PI.toFloat()).coerceIn(0f, 1f)
        if (edgeFadeA > 0.02f) {
            scanBandPaint.shader = LinearGradient(
                0f,
                sweepAY - bandH,
                0f,
                sweepAY + 6f * density,
                intArrayOf(
                    Color.TRANSPARENT,
                    Color.argb((22 * edgeFadeA).toInt(), 34, 211, 238),
                    Color.argb((34 * edgeFadeA).toInt(), 165, 243, 252),
                    Color.TRANSPARENT
                ),
                floatArrayOf(0f, 0.68f, 0.94f, 1f),
                Shader.TileMode.CLAMP
            )
            canvas.drawRect(fieldLeft, sweepAY - bandH, fieldRight, sweepAY + 6f * density, scanBandPaint)

            scanLinePaint.strokeWidth = 1.0f * density
            scanLinePaint.color = Color.argb((42 * edgeFadeA).toInt(), 165, 243, 252)
            canvas.drawLine(fieldLeft, sweepAY, fieldRight, sweepAY, scanLinePaint)
        }

        // Secondary subtle upward scan phase for holographic projector texture
        val sweepB = 1f - ((tSec * 0.105f + 0.45f) % 1f)
        val sweepBY = fieldTop + sweepB * (fieldBottom - fieldTop)
        val edgeFadeB = sin(sweepB * PI.toFloat()).coerceIn(0f, 1f)
        if (edgeFadeB > 0.02f) {
            scanLinePaint.strokeWidth = 0.85f * density
            scanLinePaint.color = Color.argb((26 * edgeFadeB).toInt(), 139, 92, 246)
            canvas.drawLine(fieldLeft, sweepBY, fieldRight, sweepBY, scanLinePaint)
        }
        canvas.restore()

        // 2. Subtle edge stability micro-oscillations along Iris's outer silhouette
        for (spec in edgeShimmers) {
            val wave = 0.5f + 0.5f * sin(tSec * spec.freqMul * 2.1f + spec.phase)
            val flicker = wave * wave
            val alpha = (10 + (34 * flicker)).toInt().coerceIn(0, 64)
            if (alpha <= 4) continue

            val cx = mapX(spec.nx) + sin(tSec * 3.1f + spec.phase) * 1.8f * density
            val cy = mapY(spec.ny) + cos(tSec * 1.9f + spec.phase) * 0.8f * density
            val halfW = spec.widthRatio * scaledW * (0.45f + 0.35f * flicker)
            val halfH = 0.85f * density

            shimmerPaint.color = if (spec.isViolet) {
                Color.argb(alpha, 167, 139, 250)
            } else {
                Color.argb(alpha, 34, 211, 238)
            }
            shimmerRect.set(cx - halfW, cy - halfH, cx + halfW, cy + halfH)
            canvas.drawRoundRect(shimmerRect, halfH, halfH, shimmerPaint)
        }

        // 3. Rising volumetric holographic dust particles from floor platform & palm glow
        for (p in particles) {
            val progress = (p.phase + tSec * p.speedFactor) % 1f
            val ny = p.startNy + (p.endNy - p.startNy) * progress
            val nx = p.baseNx + sin(progress * 2f * PI.toFloat() + p.phase * 6f) * p.driftAmpNx
            val fade = sin(progress * PI.toFloat()).coerceIn(0f, 1f)
            val alpha = ((if (p.isCopperAccent) 115f else 135f) * fade).toInt().coerceIn(0, 180)
            if (alpha <= 4) continue

            particlePaint.color = if (p.isCopperAccent) {
                Color.argb(alpha, 251, 146, 60)
            } else {
                Color.argb(alpha, 103, 232, 249)
            }
            canvas.drawCircle(mapX(nx), mapY(ny), p.radiusDp * density, particlePaint)
        }

        // 4. Gentle holographic cradle ring pulse above open right palm
        val palmCx = mapX(0.3099f)
        val palmCy = mapY(0.2987f)
        val palmWave = 0.5f - 0.5f * cos(tSec * 1.45f)
        val ringR = 0.118f * scaledW * (0.985f + 0.025f * palmWave)
        palmGlowPaint.strokeWidth = 1.4f * density
        palmGlowPaint.shader = RadialGradient(
            palmCx,
            palmCy,
            ringR * 1.25f,
            intArrayOf(
                Color.TRANSPARENT,
                Color.argb((22 + 24 * palmWave).toInt(), 34, 211, 238),
                Color.TRANSPARENT
            ),
            floatArrayOf(0.55f, 0.84f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawCircle(palmCx, palmCy, ringR, palmGlowPaint)
        palmGlowPaint.shader = null
    }
}
