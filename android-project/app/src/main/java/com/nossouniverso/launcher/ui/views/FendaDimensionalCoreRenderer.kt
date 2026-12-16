package com.nossouniverso.launcher.ui.views

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.BlendMode
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PointF
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import com.nossouniverso.launcher.R
import com.nossouniverso.launcher.model.CoreBodyMode
import com.nossouniverso.launcher.model.CoreRendererIds
import com.nossouniverso.launcher.model.CoreSkinCompatibility
import com.nossouniverso.launcher.model.CoreSkinSpec
import com.nossouniverso.launcher.model.SkinDimensionSpec
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Hybrid raster + shader/procedural renderer for the built-in FENDA DIMENSIONAL skin.
 *
 * - Uses HybridSkinBitmapCache (convertBlackToAlpha + un-premultiplied RGB recovery) composited
 *   with BlendMode.SRC_OVER / PorterDuff.Mode.SRC_OVER and a soft outer radial fade so the spiral
 *   energy tunnel floats naturally without hard edges.
 * - Continuous outside-to-inside tunnel depth warp (AGSL RuntimeShader on API 33+ with inward
 *   radial energy rings across all APIs) creating an infinite dimensional portal illusion.
 * - Dynamic central golden-white stellar singularity (#FFF3B0 -> #FF9E00) cleanly centered over the
 *   inner sphere and expanding smoothly with real-time voiceAmplitude.
 * - 6 crackling electric lightning arcs in cyan, violet, and gold racing around the central ring
 *   rim, plus an outward electrical shockwave on tap.
 */
internal class FendaDimensionalCoreRenderer(context: Context) : CoreRepresentationRenderer {
    override val rendererId: String = CoreRendererIds.FENDA_DIMENSIONAL_ENTITY
    override val usesOrbitalSystem: Boolean = false
    override val dimensionSpec: SkinDimensionSpec = SkinDimensionSpec.defaultFor(
        CoreBodyMode.SKIN_PACKAGE,
        CoreSkinCompatibility.GEOMETRY_FENDA_DIMENSIONAL_V1
    )

    private data class LightningArcSeed(
        val baseAngleRad: Float,
        val angularSpeed: Float,
        val arcSpanRad: Float,
        val radiusRatio: Float,
        val colorKind: Int, // 0 = cyan, 1 = violet, 2 = gold
        val jitterSeed: Float
    )

    private data class InwardSparkSeed(
        val baseAngleRad: Float,
        val startRadiusRatio: Float,
        val endRadiusRatio: Float,
        val speed: Float,
        val phase: Float,
        val sizeRatio: Float,
        val colorKind: Int
    )

    private val lightningArcs = List(6) { i ->
        LightningArcSeed(
            baseAngleRad = i * (2f * PI.toFloat() / 6f),
            angularSpeed = (0.72f + (i % 3) * 0.24f) * (if (i % 2 == 0) 1f else -0.85f),
            arcSpanRad = 0.62f + (i % 3) * 0.14f,
            radiusRatio = 0.308f + (i % 3) * 0.012f,
            colorKind = i % 3,
            jitterSeed = i * 1.93f + 0.4f
        )
    }

    private val inwardSparks = List(22) { i ->
        InwardSparkSeed(
            baseAngleRad = i * 2.3999632f,
            startRadiusRatio = 0.84f + (i % 3) * 0.05f,
            endRadiusRatio = 0.18f + (i % 4) * 0.025f,
            speed = 0.34f + (i % 5) * 0.065f,
            phase = (i * 0.141f) % 1f,
            sizeRatio = (i % 5) / 4f,
            colorKind = i % 3
        )
    }

    private val appContext: Context = context.applicationContext
    private var processedRiftBitmap: Bitmap? = null
    private var processedTargetPx: Int = 0
    private var riftBitmapShader: BitmapShader? = null
    private var tunnelShader: Any? = null // RuntimeShader on API 33+

    private val riftDestRect = RectF()
    private val auraRect = RectF()
    private val batteryRect = RectF()
    private val lightningPath = Path()
    private val starPath = Path()
    private val shaderLocalMatrix = Matrix()
    private val overlayShaderMatrix = Matrix()

    private val riftBitmapPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            blendMode = BlendMode.SRC_OVER
        } else {
            @Suppress("DEPRECATION")
            xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_OVER)
        }
    }

    private val screenGlowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            blendMode = BlendMode.SCREEN
        } else {
            @Suppress("DEPRECATION")
            xfermode = PorterDuffXfermode(PorterDuff.Mode.SCREEN)
        }
    }

    private val tunnelRingPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            blendMode = BlendMode.SCREEN
        } else {
            @Suppress("DEPRECATION")
            xfermode = PorterDuffXfermode(PorterDuff.Mode.SCREEN)
        }
    }

    private val lightningAuraPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            blendMode = BlendMode.SCREEN
        } else {
            @Suppress("DEPRECATION")
            xfermode = PorterDuffXfermode(PorterDuff.Mode.SCREEN)
        }
    }

    private val lightningCorePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            blendMode = BlendMode.SCREEN
        } else {
            @Suppress("DEPRECATION")
            xfermode = PorterDuffXfermode(PorterDuff.Mode.SCREEN)
        }
    }

    private val starPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            blendMode = BlendMode.SCREEN
        } else {
            @Suppress("DEPRECATION")
            xfermode = PorterDuffXfermode(PorterDuff.Mode.SCREEN)
        }
    }

    private val batteryArcPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }

    private var cachedViolet: Int = 0
    private var cachedGold: Int = 0
    private var cachedCyan: Int = 0
    private var cachedStarCore: Int = 0

    private var portalAuraShader: RadialGradient? = null
    private var goldenStarShader: RadialGradient? = null

    init {
        HybridSkinBitmapCache.prewarmAsync(appContext, R.drawable.core_skin_fenda_dimensional)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            tunnelShader = try {
                RuntimeShader(AGSL_FENDA_TUNNEL_PULSE)
            } catch (_: Throwable) {
                null
            }
        }
    }

    override fun onSizeChanged(w: Int, h: Int, coreRect: RectF, currentSpec: CoreSkinSpec) {
        val renderMin = max(min(w, h).toFloat(), coreRect.width() / 0.505f)
        val targetPx = (renderMin * 0.88f).toInt().coerceIn(32, 1024)
        ensureProcessedBitmap(targetPx)
    }

    override fun onSpecChanged(spec: CoreSkinSpec, coreRect: RectF) {
        cachedViolet = 0
    }

    override fun getTelemetryAnchor(cx: Float, cy: Float, coreRect: RectF, outPoint: PointF) {
        val coreR = coreRect.width() * 0.50f
        outPoint.set(cx + coreR * 1.20f, cy + coreR * 1.20f)
    }

    override fun getOrbitExclusionRadius(coreRect: RectF): Float {
        return coreRect.width() * 0.90f
    }

    private fun ensureProcessedBitmap(targetPx: Int) {
        if (targetPx <= 0) return
        val existing = processedRiftBitmap
        if (existing != null && !existing.isRecycled && processedTargetPx == targetPx) {
            return
        }
        val master = HybridSkinBitmapCache.getOrLoad(
            appContext,
            R.drawable.core_skin_fenda_dimensional
        )?.takeIf { !it.isRecycled } ?: return

        val scaled = if (master.width == targetPx && master.height == targetPx) {
            master.copy(Bitmap.Config.ARGB_8888, true)
        } else {
            Bitmap.createScaledBitmap(master, targetPx, targetPx, true)
        }

        val w = scaled.width
        val h = scaled.height
        val pixels = IntArray(w * h)
        scaled.getPixels(pixels, 0, w, 0, 0, w, h)
        val invHalfW = 2f / max(1, w - 1)
        val invHalfH = 2f / max(1, h - 1)

        for (y in 0 until h) {
            val ny = y * invHalfH - 1f
            val rowOff = y * w
            for (x in 0 until w) {
                val c = pixels[rowOff + x]
                val a = (c ushr 24) and 0xFF
                if (a == 0) continue

                val nx = x * invHalfW - 1f
                val rNorm = sqrt(nx * nx + ny * ny)
                if (rNorm >= 0.99f) {
                    pixels[rowOff + x] = 0
                    continue
                }
                if (rNorm > 0.78f) {
                    val fade = 1f - smoothstep(0.78f, 0.99f, rNorm)
                    val outA = (a * fade).toInt().coerceIn(0, 255)
                    pixels[rowOff + x] = (outA shl 24) or (c and 0x00FFFFFF)
                }
            }
        }

        val outBitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        outBitmap.setPixels(pixels, 0, w, 0, 0, w, h)
        if (!scaled.isRecycled) {
            scaled.recycle()
        }

        val prev = processedRiftBitmap
        if (prev != null && prev !== master && prev !== outBitmap && !prev.isRecycled) {
            prev.recycle()
        }
        processedRiftBitmap = outBitmap
        processedTargetPx = targetPx
        riftBitmapShader = BitmapShader(outBitmap, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
    }

    private fun ensureShaders(
        violet: Int,
        gold: Int,
        cyan: Int,
        starCore: Int
    ) {
        if (cachedViolet == violet &&
            cachedGold == gold &&
            cachedCyan == cyan &&
            cachedStarCore == starCore &&
            portalAuraShader != null
        ) {
            return
        }
        cachedViolet = violet
        cachedGold = gold
        cachedCyan = cyan
        cachedStarCore = starCore

        portalAuraShader = RadialGradient(
            0f,
            0f,
            100f,
            intArrayOf(
                withColorAlpha(gold, 130),
                withColorAlpha(violet, 128),
                withColorAlpha(cyan, 54),
                Color.TRANSPARENT
            ),
            floatArrayOf(0f, 0.40f, 0.74f, 1f),
            Shader.TileMode.CLAMP
        )

        goldenStarShader = RadialGradient(
            0f,
            0f,
            100f,
            intArrayOf(
                withColorAlpha(Color.WHITE, 255),
                withColorAlpha(starCore, 245),
                withColorAlpha(gold, 198),
                withColorAlpha(gold, 56),
                Color.TRANSPARENT
            ),
            floatArrayOf(0f, 0.22f, 0.48f, 0.78f, 1f),
            Shader.TileMode.CLAMP
        )
    }

    override fun drawBody(canvas: Canvas, state: CoreRenderState, spec: CoreSkinSpec) {
        val minDim = state.minDim
        if (minDim <= 0f) return

        val cx = state.cx
        val cy = state.cy
        val pulse = state.pulse
        val elapsedMs = state.elapsedMs
        val stealth = state.isStealthLowPowerMode
        val staticFrame = state.isReducedMotion || stealth
        val cfg = spec.fendaDimensionalBodyOrDefault()

        val focusDim = state.focusDimension(0.34f)
        val bitmapDim = if (state.isSizeTransitioning && state.targetMinDim > 0f) {
            state.targetFocusDimension(0.34f)
        } else {
            focusDim
        }
        val targetPx = (bitmapDim * 0.88f).toInt().coerceIn(32, 1024)
        if (processedRiftBitmap == null || (!state.isSizeTransitioning && processedTargetPx != targetPx)) {
            ensureProcessedBitmap(targetPx)
        }
        val riftBmp = processedRiftBitmap ?: return

        val violet = when {
            stealth -> StealthVisualPalette.COLOR_STEALTH_CYAN_DIM
            state.customAccentEnabled -> state.customPrimaryColor
            else -> cfg.violetColor
        }
        val gold = when {
            stealth -> StealthVisualPalette.COLOR_STEALTH_CYAN
            state.customAccentEnabled -> state.customSecondaryColor
            else -> cfg.goldColor
        }
        val cyan = when {
            stealth -> StealthVisualPalette.COLOR_STEALTH_CYAN_SOFT
            state.customAccentEnabled -> lerpRgb(state.customPrimaryColor, Color.WHITE, 0.35f)
            else -> cfg.cyanColor
        }
        val starCore = when {
            stealth -> StealthVisualPalette.COLOR_STEALTH_CYAN_SOFT
            state.customAccentEnabled -> lerpRgb(state.customSecondaryColor, Color.WHITE, 0.72f)
            else -> cfg.starCoreColor
        }

        val stealthMul = if (stealth) StealthVisualPalette.GLOW_INTENSITY_FACTOR else 1f
        val glowFactor = spec.glowIntensity * state.customGlowFactor * stealthMul
        val voiceAmp = if (stealth) 0f else state.voiceAmplitude.coerceIn(0f, 1f)
        val tSec = elapsedMs / 1000f

        val drawHalf = focusDim * 0.44f
        val boundHalfX = max(drawHalf, state.renderBounds.width() * 0.50f)
        val boundHalfY = max(drawHalf, state.renderBounds.height() * 0.50f)
        val boundMinHalf = min(boundHalfX, boundHalfY)
        riftDestRect.set(cx - drawHalf, cy - drawHalf, cx + drawHalf, cy + drawHalf)

        ensureShaders(violet, gold, cyan, starCore)

        // Tap reaction: outward electrical shockwave
        val tapElapsed = state.tapBurstElapsedMs
        val tapDurationMs = 860f
        val hasTapBurst = !staticFrame && tapElapsed >= 0f && tapElapsed < tapDurationMs
        val tapP = if (hasTapBurst) (tapElapsed / tapDurationMs).coerceIn(0f, 1f) else 0f
        val shockEnvelope = if (hasTapBurst) sin(tapP * PI.toFloat()).pow(0.75f) else 0f

        val breathWave = if (staticFrame) 0f else sin((tSec / max(1.4f, spec.breathPeriodMs / 1000f)) * (2f * PI.toFloat()))
        val bodyScale = (1f + 0.014f * breathWave + 0.022f * shockEnvelope) *
            (if (state.isPressed && !hasTapBurst) 0.96f else 1f)

        // 1. Ambient outer violet-gold dimensional rift glow expanding across renderBounds
        val auraAlpha = StealthVisualPalette.scaleAlpha(
            ((52f + 36f * pulse + 125f * voiceAmp + 80f * shockEnvelope) * glowFactor)
                .toInt()
                .coerceIn(14, 244),
            stealth
        )
        if (auraAlpha > 3) {
            portalAuraShader?.let { shader ->
                val pulseMul = 0.88f + 0.06f * pulse + 0.20f * voiceAmp + 0.14f * shockEnvelope
                val auraRx = min(boundHalfX * 0.985f, max(drawHalf * 1.15f, boundHalfX * 0.94f) * pulseMul)
                val auraRy = min(boundHalfY * 0.985f, max(drawHalf * 1.15f, boundHalfY * 0.94f) * pulseMul)
                overlayShaderMatrix.setScale(max(1f, auraRx) / 100f, max(1f, auraRy) / 100f)
                overlayShaderMatrix.postTranslate(cx, cy)
                shader.setLocalMatrix(overlayShaderMatrix)
                screenGlowPaint.shader = shader
                screenGlowPaint.alpha = auraAlpha
                auraRect.set(cx - auraRx, cy - auraRy, cx + auraRx, cy + auraRy)
                canvas.drawOval(auraRect, screenGlowPaint)
                screenGlowPaint.shader = null
            }
        }

        // 2. Dimensional Tunnel Base (convertBlackToAlpha + BlendMode.SRC_OVER + AGSL inward tunnel warp)
        canvas.save()
        canvas.scale(bodyScale, bodyScale, cx, cy)

        riftBitmapPaint.colorFilter = if (stealth) StealthVisualPalette.STEALTH_ICON_COLOR_FILTER else null
        riftBitmapPaint.alpha = if (stealth) 205 else 255

        val activeShader = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !staticFrame) {
            tunnelShader as? RuntimeShader
        } else {
            null
        }
        val bmpShader = riftBitmapShader
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && activeShader != null && bmpShader != null) {
            shaderLocalMatrix.setScale(
                riftDestRect.width() / max(1f, riftBmp.width.toFloat()),
                riftDestRect.height() / max(1f, riftBmp.height.toFloat())
            )
            shaderLocalMatrix.postTranslate(riftDestRect.left, riftDestRect.top)
            bmpShader.setLocalMatrix(shaderLocalMatrix)

            activeShader.setInputShader("uTex", bmpShader)
            activeShader.setFloatUniform("uCenter", cx, cy)
            activeShader.setFloatUniform("uHalf", drawHalf)
            activeShader.setFloatUniform("uTime", tSec)
            activeShader.setFloatUniform("uShock", shockEnvelope)

            riftBitmapPaint.shader = activeShader
            canvas.drawRect(riftDestRect, riftBitmapPaint)
            riftBitmapPaint.shader = null
        } else {
            riftBitmapPaint.shader = null
            canvas.drawBitmap(riftBmp, null, riftDestRect, riftBitmapPaint)
        }

        // 2a. Continuous outside-to-inside concentric depth pulse rings spanning renderBounds
        if (!staticFrame) {
            drawInwardTunnelDepthWaves(
                canvas = canvas,
                state = state,
                cx = cx,
                cy = cy,
                drawHalf = drawHalf,
                boundHalfX = boundHalfX,
                boundHalfY = boundHalfY,
                tSec = tSec,
                pulsePeriodSec = max(1.2f, cfg.tunnelPulsePeriodMs / 1000f),
                violet = violet,
                cyan = cyan,
                gold = gold,
                voiceAmp = voiceAmp,
                glowFactor = glowFactor,
                stealth = stealth
            )
        }

        // 2b. 6 Dynamic electrical arcs crackling in cyan, violet, and gold along the central ring rim
        drawRingLightningBolts(
            canvas = canvas,
            state = state,
            cx = cx,
            cy = cy,
            drawHalf = drawHalf,
            tSec = tSec,
            violet = violet,
            gold = gold,
            cyan = cyan,
            starCore = starCore,
            shockEnvelope = shockEnvelope,
            voiceAmp = voiceAmp,
            glowFactor = glowFactor,
            stealth = stealth,
            staticFrame = staticFrame
        )

        // 2c. Bright Golden-White Central Stellar Singularity (#FFF3B0 -> #FF9E00) expanding with voice
        drawCentralGoldenStar(
            canvas = canvas,
            cx = cx,
            cy = cy,
            drawHalf = drawHalf,
            pulse = pulse,
            tSec = tSec,
            gold = gold,
            starCore = starCore,
            voiceAmp = voiceAmp,
            shockEnvelope = shockEnvelope,
            glowFactor = glowFactor,
            stealth = stealth,
            staticFrame = staticFrame
        )

        canvas.restore()

        // 3. Converging energy particles drawn inward from outer renderBounds into the stellar rift
        if (!stealth && spec.particles.enabled && spec.particles.count > 0) {
            drawInwardConvergingSparks(
                canvas = canvas,
                cx = cx,
                cy = cy,
                drawHalf = drawHalf,
                boundHalfX = boundHalfX,
                boundHalfY = boundHalfY,
                strokeComp = state.strokeCompFactor(),
                tSec = tSec,
                violet = violet,
                gold = gold,
                cyan = cyan,
                voiceAmp = voiceAmp,
                shockEnvelope = shockEnvelope,
                glowFactor = glowFactor
            )
        }

        // 4. Tap reaction: Outward electrical shockwave ring from the portal core
        if (hasTapBurst) {
            val ease = 1f - (1f - tapP).pow(2.15f)
            val fade = (1f - tapP).pow(1.30f)
            val maxOuterR = max(drawHalf * 1.08f, boundMinHalf * 0.94f)
            val outerR = drawHalf * 0.24f + (maxOuterR - drawHalf * 0.24f) * ease
            tunnelRingPaint.strokeWidth = state.scaledStroke(0.020f * (1f - 0.50f * tapP), minPx = 2.2f)
            tunnelRingPaint.color = withColorAlpha(
                lerpRgb(violet, cyan, 0.45f),
                (238f * fade).toInt().coerceIn(0, 255)
            )
            canvas.drawCircle(cx, cy, outerR, tunnelRingPaint)

            val maxInnerR = max(drawHalf * 0.78f, boundMinHalf * 0.72f)
            val innerR = drawHalf * 0.16f + (maxInnerR - drawHalf * 0.16f) * ease
            tunnelRingPaint.strokeWidth = state.scaledStroke(0.010f, minPx = 1.2f)
            tunnelRingPaint.color = withColorAlpha(
                lerpRgb(gold, starCore, 0.50f),
                (225f * fade).toInt().coerceIn(0, 255)
            )
            canvas.drawCircle(cx, cy, innerR, tunnelRingPaint)
        }

        // 5. Discreet Battery Telemetry Arc
        if (state.isCharging || state.batteryLevelPercent <= 15) {
            val arcR = focusDim * 0.445f
            batteryRect.set(cx - arcR, cy - arcR, cx + arcR, cy + arcR)
            val bColor = when {
                stealth && !state.isCharging -> StealthVisualPalette.COLOR_STEALTH_AMBER
                stealth -> StealthVisualPalette.COLOR_STEALTH_CYAN
                state.isCharging -> spec.telemetry.batteryChargingColor
                else -> spec.telemetry.batteryLowColor
            }
            val sweepDeg = 36f + (state.batteryLevelPercent / 100f) * 68f
            val baseA = if (state.isCharging) 76 + (44 * pulse).toInt() else 68 + (38 * pulse).toInt()
            batteryArcPaint.strokeWidth = state.scaledStroke(0.0085f, minPx = 1.4f)
            batteryArcPaint.color = withColorAlpha(bColor, StealthVisualPalette.scaleAlpha(baseA, stealth))
            canvas.drawArc(batteryRect, 90f - sweepDeg * 0.5f, sweepDeg, false, batteryArcPaint)
        }
    }

    private fun drawInwardTunnelDepthWaves(
        canvas: Canvas,
        state: CoreRenderState,
        cx: Float,
        cy: Float,
        drawHalf: Float,
        boundHalfX: Float,
        boundHalfY: Float,
        tSec: Float,
        pulsePeriodSec: Float,
        violet: Int,
        cyan: Int,
        gold: Int,
        voiceAmp: Float,
        glowFactor: Float,
        stealth: Boolean
    ) {
        val ringCount = 3
        val startRx = max(drawHalf * 0.86f, boundHalfX * 0.92f)
        val startRy = max(drawHalf * 0.86f, boundHalfY * 0.92f)
        val endR = drawHalf * 0.30f
        for (i in 0 until ringCount) {
            // p goes 0 -> 1 repeatedly while shrinking from outer renderBounds down to inner 0.30
            val p = ((tSec / pulsePeriodSec) + i / ringCount.toFloat()) % 1f
            val easeIn = p.pow(1.32f)
            val rx = startRx + (endR - startRx) * easeIn
            val ry = startRy + (endR - startRy) * easeIn
            val envelope = sin(p * PI.toFloat()).pow(0.85f)
            val alpha = StealthVisualPalette.scaleAlpha(
                ((86f + 56f * voiceAmp) * envelope * glowFactor).toInt().coerceIn(0, 185),
                stealth
            )
            if (alpha <= 5) continue

            val ringColor = when (i % 3) {
                0 -> cyan
                1 -> violet
                else -> gold
            }
            tunnelRingPaint.strokeWidth = state.scaledStroke(0.015f - 0.008f * easeIn, minPx = 1.4f)
            tunnelRingPaint.color = withColorAlpha(ringColor, alpha)
            auraRect.set(cx - rx, cy - ry, cx + rx, cy + ry)
            canvas.drawOval(auraRect, tunnelRingPaint)
        }
    }

    private fun drawRingLightningBolts(
        canvas: Canvas,
        state: CoreRenderState,
        cx: Float,
        cy: Float,
        drawHalf: Float,
        tSec: Float,
        violet: Int,
        gold: Int,
        cyan: Int,
        starCore: Int,
        shockEnvelope: Float,
        voiceAmp: Float,
        glowFactor: Float,
        stealth: Boolean,
        staticFrame: Boolean
    ) {
        val segments = 10
        val crackleTick = if (staticFrame) 0f else (tSec * 14f)

        for (i in lightningArcs.indices) {
            val arc = lightningArcs[i]
            val startAng = arc.baseAngleRad + (if (staticFrame) 0f else tSec * arc.angularSpeed)
            val baseR = drawHalf * arc.radiusRatio
            val jaggedAmp = drawHalf * (0.032f + 0.022f * shockEnvelope + 0.018f * voiceAmp)

            lightningPath.reset()
            for (s in 0..segments) {
                val frac = s.toFloat() / segments
                val ang = startAng + frac * arc.arcSpanRad
                // Taper jitter smoothly to zero at arc endpoints
                val endTaper = sin(frac * PI.toFloat())
                val noise = sin(frac * 19.3f + crackleTick + arc.jitterSeed) *
                    cos(frac * 11.7f - crackleTick * 0.7f + i * 2.1f)
                val r = baseR + noise * jaggedAmp * endTaper
                val px = cx + cos(ang) * r
                val py = cy + sin(ang) * r
                if (s == 0) {
                    lightningPath.moveTo(px, py)
                } else {
                    lightningPath.lineTo(px, py)
                }
            }

            val boltColor = when (arc.colorKind) {
                0 -> cyan
                1 -> violet
                else -> gold
            }
            val intensity = (0.78f + 0.22f * sin(tSec * 7.5f + i) + 0.45f * shockEnvelope + 0.38f * voiceAmp) * glowFactor

            lightningAuraPaint.strokeWidth = state.scaledStroke(0.016f + 0.008f * shockEnvelope, minPx = 2.6f)
            lightningAuraPaint.color = withColorAlpha(
                boltColor,
                StealthVisualPalette.scaleAlpha((175f * intensity).toInt().coerceIn(30, 245), stealth)
            )
            canvas.drawPath(lightningPath, lightningAuraPaint)

            lightningCorePaint.strokeWidth = state.scaledStroke(0.0052f, minPx = 1.0f)
            lightningCorePaint.color = withColorAlpha(
                if (arc.colorKind == 2) starCore else Color.WHITE,
                StealthVisualPalette.scaleAlpha((225f * min(1.2f, intensity)).toInt().coerceIn(50, 255), stealth)
            )
            canvas.drawPath(lightningPath, lightningCorePaint)
        }
    }

    private fun drawCentralGoldenStar(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        drawHalf: Float,
        pulse: Float,
        tSec: Float,
        gold: Int,
        starCore: Int,
        voiceAmp: Float,
        shockEnvelope: Float,
        glowFactor: Float,
        stealth: Boolean,
        staticFrame: Boolean
    ) {
        val twinkle = if (staticFrame) 0.45f else 0.5f + 0.5f * sin(tSec * 3.1f)
        // Voice command makes the golden central star expand visibly in real time
        val voiceExpand = 1.0f + 0.58f * voiceAmp + 0.28f * shockEnvelope
        val starScale = (0.82f + 0.10f * twinkle + 0.08f * pulse) * voiceExpand

        val glowAlpha = StealthVisualPalette.scaleAlpha(
            ((190f + 45f * twinkle + 55f * voiceAmp + 55f * shockEnvelope) * glowFactor)
                .toInt()
                .coerceIn(55, 255),
            stealth
        )

        goldenStarShader?.let { shader ->
            val sr = max(1f, drawHalf * 0.295f * starScale)
            overlayShaderMatrix.setScale(sr / 100f, sr / 100f)
            overlayShaderMatrix.postTranslate(cx, cy)
            shader.setLocalMatrix(overlayShaderMatrix)
            screenGlowPaint.shader = shader
            screenGlowPaint.alpha = glowAlpha
            canvas.drawCircle(cx, cy, sr, screenGlowPaint)
            screenGlowPaint.shader = null
        }

        // Rotating primary + secondary golden-white 4-point star flare
        val rotDeg = if (staticFrame) 0f else (tSec * 22f) % 360f
        val mainRayR = drawHalf * (0.145f + 0.024f * twinkle) * voiceExpand
        val subRayR = mainRayR * 0.72f

        starPaint.color = withColorAlpha(
            starCore,
            StealthVisualPalette.scaleAlpha(235, stealth)
        )
        canvas.save()
        canvas.rotate(rotDeg, cx, cy)
        drawFourPointStar(canvas, cx, cy, mainRayR, starPaint)
        canvas.rotate(45f, cx, cy)
        starPaint.color = withColorAlpha(gold, StealthVisualPalette.scaleAlpha(195, stealth))
        drawFourPointStar(canvas, cx, cy, subRayR, starPaint)
        canvas.restore()

        // Pure luminous center pinpoint
        val coreDotR = drawHalf * (0.046f + 0.010f * pulse + 0.044f * voiceAmp + 0.024f * shockEnvelope)
        starPaint.color = withColorAlpha(Color.WHITE, StealthVisualPalette.scaleAlpha(250, stealth))
        canvas.drawCircle(cx, cy, coreDotR, starPaint)
    }

    private fun drawInwardConvergingSparks(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        drawHalf: Float,
        boundHalfX: Float,
        boundHalfY: Float,
        strokeComp: Float,
        tSec: Float,
        violet: Int,
        gold: Int,
        cyan: Int,
        voiceAmp: Float,
        shockEnvelope: Float,
        glowFactor: Float
    ) {
        val speedBoost = 1f + 0.85f * shockEnvelope + 0.50f * voiceAmp
        val outerSpanX = max(drawHalf, boundHalfX * 0.96f)
        val outerSpanY = max(drawHalf, boundHalfY * 0.96f)
        for (i in inwardSparks.indices) {
            val s = inwardSparks[i]
            val p = (s.phase + tSec * s.speed * speedBoost) % 1f
            val fade = sin(p * PI.toFloat()).coerceIn(0f, 1f)
            val alpha = ((175f * fade + 45f * voiceAmp + 55f * shockEnvelope) * glowFactor)
                .toInt()
                .coerceIn(0, 245)
            if (alpha <= 6) continue

            // Spiral inward from outer renderBounds rim toward the golden central star
            val startRx = outerSpanX * s.startRadiusRatio
            val startRy = outerSpanY * s.startRadiusRatio
            val endR = drawHalf * s.endRadiusRatio
            val rx = startRx + (endR - startRx) * p
            val ry = startRy + (endR - startRy) * p
            val theta = s.baseAngleRad + p * 2.15f + tSec * 0.25f
            val px = cx + cos(theta) * rx
            val py = cy + sin(theta) * ry
            val rad = max(0.85f, drawHalf * (0.008f + 0.011f * s.sizeRatio) * (1.05f - 0.35f * p) * strokeComp)

            val color = when (s.colorKind) {
                0 -> cyan
                1 -> violet
                else -> gold
            }
            starPaint.color = withColorAlpha(color, alpha)
            canvas.drawCircle(px, py, rad, starPaint)
        }
    }

    private fun drawFourPointStar(canvas: Canvas, x: Float, y: Float, radius: Float, paint: Paint) {
        val inner = radius * 0.20f
        starPath.reset()
        starPath.moveTo(x, y - radius)
        starPath.lineTo(x + inner, y - inner)
        starPath.lineTo(x + radius, y)
        starPath.lineTo(x + inner, y + inner)
        starPath.lineTo(x, y + radius)
        starPath.lineTo(x - inner, y + inner)
        starPath.lineTo(x - radius, y)
        starPath.lineTo(x - inner, y - inner)
        starPath.close()
        canvas.drawPath(starPath, paint)
    }

    companion object {
        private fun smoothstep(edge0: Float, edge1: Float, x: Float): Float {
            if (edge1 <= edge0) return if (x >= edge1) 1f else 0f
            val t = ((x - edge0) / (edge1 - edge0)).coerceIn(0f, 1f)
            return t * t * (3f - 2f * t)
        }

        private const val AGSL_FENDA_TUNNEL_PULSE = """
            uniform shader uTex;
            uniform float2 uCenter;
            uniform float uHalf;
            uniform float uTime;
            uniform float uShock;

            half4 main(float2 fragCoord) {
                float2 rel = (fragCoord - uCenter) / max(uHalf, 1.0);
                float r = length(rel);
                float tunnelMask = smoothstep(0.26, 0.36, r) * smoothstep(0.98, 0.72, r);
                float2 dir = r > 0.0001 ? (rel / r) : float2(0.0, 0.0);
                float2 perp = float2(-dir.y, dir.x);

                // Inward-traveling radial depth wave + gentle spiral drift
                float radialCrest = sin(r * 15.0 + uTime * 3.8);
                float swirlWave = sin(r * 7.5 + uTime * 2.1);
                float radialShift = radialCrest * (0.011 + 0.015 * uShock) * tunnelMask;
                float swirlShift = swirlWave * (0.009 + 0.010 * uShock) * tunnelMask;

                float2 samplePos = fragCoord + (dir * radialShift + perp * swirlShift) * uHalf;
                return uTex.eval(samplePos);
            }
        """
    }
}
