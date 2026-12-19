package com.nossouniverso.launcher.ui.views

import android.content.Context
import android.graphics.Bitmap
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
import android.graphics.Shader
import android.os.Build
import com.nossouniverso.launcher.R
import com.nossouniverso.launcher.model.CoreBodyMode
import com.nossouniverso.launcher.model.CoreRendererIds
import com.nossouniverso.launcher.model.CoreSkinCompatibility
import com.nossouniverso.launcher.model.CoreSkinSpec
import com.nossouniverso.launcher.model.SkinDimensionSpec
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

/**
 * Hybrid raster + procedural renderer for the built-in RUNA CIBERNÉTICA skin.
 *
 * - Processes `core_skin_runa_cibernetica` through `HybridSkinBitmapCache` (`convertBlackToAlpha`)
 *   and draws centered with `BlendMode.SRC_OVER` so the iridescent metallic frame stays solid over
 *   any wallpaper without clipping the 4 cardinal diamond tips.
 * - Softens the inner watermark zone during bitmap preparation and layers an intense pulsing
 *   crimson radial reactor glow (`#FF1E56`) directly over the central core.
 * - Continuous subtle levitation, rhythmic crimson reactor breathing, and traveling red/violet
 *   electric current beams running along the outer metallic bezel & spire vertices.
 * - Tap triggers a crimson reactor overload flash + crackling red/violet discharges (paired with
 *   a dry crisp haptic tick from `HilmCoreView`).
 * - Voice commands (`voiceAmplitude`) pulse the central rune like a tactical HUD visor reticle.
 * - Zero per-frame allocations inside `drawBody`; pauses cleanly in `onHostPaused()`.
 */
internal class RunaCiberneticaCoreRenderer(context: Context) : CoreRepresentationRenderer {
    override val rendererId: String = CoreRendererIds.RUNA_CIBERNETICA_ENTITY
    override val usesOrbitalSystem: Boolean = false
    override val dimensionSpec: SkinDimensionSpec = SkinDimensionSpec.defaultFor(
        CoreBodyMode.SKIN_PACKAGE,
        CoreSkinCompatibility.GEOMETRY_RUNA_CIBERNETICA_V1
    )

    private data class EdgeBoltSeed(
        val startU: Float,
        val startV: Float,
        val endU: Float,
        val endV: Float,
        val speed: Float,
        val phase: Float,
        val isCrimson: Boolean
    )

    private data class SparkSeed(
        val angleRad: Float,
        val radialRatio: Float,
        val angularSpeed: Float,
        val phase: Float,
        val sizeRatio: Float,
        val isCrimson: Boolean
    )

    // 8 metallic perimeter edge segments tracing the diamond seal & cardinal tips
    private val perimeterBolts = arrayOf(
        EdgeBoltSeed(0.50f, 0.11f, 0.72f, 0.30f, 0.85f, 0.00f, true),
        EdgeBoltSeed(0.72f, 0.30f, 0.89f, 0.50f, 0.92f, 0.25f, false),
        EdgeBoltSeed(0.89f, 0.50f, 0.72f, 0.70f, 0.88f, 0.50f, true),
        EdgeBoltSeed(0.72f, 0.70f, 0.50f, 0.89f, 0.96f, 0.75f, false),
        EdgeBoltSeed(0.50f, 0.89f, 0.28f, 0.70f, 0.82f, 0.12f, true),
        EdgeBoltSeed(0.28f, 0.70f, 0.11f, 0.50f, 0.94f, 0.38f, false),
        EdgeBoltSeed(0.11f, 0.50f, 0.28f, 0.30f, 0.86f, 0.62f, true),
        EdgeBoltSeed(0.28f, 0.30f, 0.50f, 0.11f, 0.90f, 0.88f, false)
    )

    // 4 burst arcs radiating outward from the diamond points on tap overload
    private val overloadArcs = arrayOf(
        EdgeBoltSeed(0.50f, 0.13f, 0.56f, 0.02f, 1.4f, 0.4f, true),
        EdgeBoltSeed(0.87f, 0.50f, 0.98f, 0.44f, 1.6f, 1.9f, false),
        EdgeBoltSeed(0.50f, 0.87f, 0.44f, 0.98f, 1.5f, 3.3f, true),
        EdgeBoltSeed(0.13f, 0.50f, 0.02f, 0.56f, 1.7f, 4.7f, false)
    )

    private val sparks = Array(26) { i ->
        SparkSeed(
            angleRad = i * 2.3999632f,
            radialRatio = 0.26f + (i % 5) * 0.045f,
            angularSpeed = (0.48f + (i % 4) * 0.14f) * (if (i % 2 == 0) 1f else -1f),
            phase = (i * 0.193f) % 1f,
            sizeRatio = 0.65f + (i % 4) * 0.20f,
            isCrimson = i % 2 == 0
        )
    }

    private val appContext: Context = context.applicationContext
    private var processedBitmap: Bitmap? = null
    private var processedTargetPx: Int = 0

    private val destRect = RectF()
    private val visorRect = RectF()
    private val batteryRect = RectF()
    private val currentPath = Path()
    private val diamondPath = Path()
    private val shaderMatrix = Matrix()

    private val bodyBitmapPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            blendMode = BlendMode.SRC_OVER
        } else {
            @Suppress("DEPRECATION")
            xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_OVER)
        }
    }

    private val centerCoverPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }

    private val screenGlowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            blendMode = BlendMode.SCREEN
        } else {
            @Suppress("DEPRECATION")
            xfermode = PorterDuffXfermode(PorterDuff.Mode.SCREEN)
        }
    }

    private val boltAuraPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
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

    private val boltCorePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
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

    private val visorStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            blendMode = BlendMode.SCREEN
        } else {
            @Suppress("DEPRECATION")
            xfermode = PorterDuffXfermode(PorterDuff.Mode.SCREEN)
        }
    }

    private val sparkPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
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

    private var cachedCrimson: Int = 0
    private var cachedViolet: Int = 0
    private var cachedCyan: Int = 0

    private var ambientAuraShader: RadialGradient? = null
    private var reactorCoreShader: RadialGradient? = null
    private var centerSoftMaskShader: RadialGradient? = null

    private var lastElapsedMs: Float = -1f
    private var animTimeSec: Float = 0f

    init {
        HybridSkinBitmapCache.prewarmAsync(appContext, R.drawable.core_skin_runa_cibernetica)
    }

    override fun onSizeChanged(w: Int, h: Int, coreRect: RectF, currentSpec: CoreSkinSpec) {
        val compW = max(min(w, h).toFloat(), coreRect.width() / 0.505f)
        val targetPx = (compW * 0.90f).toInt().coerceIn(32, 1024)
        ensureProcessedBitmap(targetPx)
    }

    override fun onSpecChanged(spec: CoreSkinSpec, coreRect: RectF) {
        cachedCrimson = 0
        cachedViolet = 0
        cachedCyan = 0
        lastElapsedMs = -1f
    }

    override fun onHostPaused() {
        lastElapsedMs = -1f
    }

    override fun getTelemetryAnchor(cx: Float, cy: Float, coreRect: RectF, outPoint: PointF) {
        val coreR = coreRect.width() * 0.50f
        outPoint.set(cx + coreR * 1.15f, cy + coreR * 1.15f)
    }

    override fun getOrbitExclusionRadius(coreRect: RectF): Float {
        return coreRect.width() * 0.90f
    }

    private fun ensureProcessedBitmap(targetPx: Int) {
        if (targetPx <= 0) return
        val existing = processedBitmap
        if (existing != null && !existing.isRecycled && processedTargetPx == targetPx) {
            return
        }

        val master = HybridSkinBitmapCache.getOrLoad(
            appContext,
            R.drawable.core_skin_runa_cibernetica
        )?.takeIf { !it.isRecycled } ?: return

        val scaled = if (master.width == targetPx && master.height == targetPx) {
            master.copy(Bitmap.Config.ARGB_8888, true)
        } else {
            val rawScaled = Bitmap.createScaledBitmap(master, targetPx, targetPx, true)
            if (rawScaled.isMutable) {
                rawScaled
            } else {
                rawScaled.copy(Bitmap.Config.ARGB_8888, true).also {
                    if (rawScaled !== master && !rawScaled.isRecycled) rawScaled.recycle()
                }
            }
        }

        applyRuneIsolationMask(scaled)

        val prev = processedBitmap
        if (prev != null && prev !== master && prev !== scaled && !prev.isRecycled) {
            prev.recycle()
        }
        processedBitmap = scaled
        processedTargetPx = targetPx
    }

    /**
     * Preserves the crisp iridescent metallic diamond seal and nearby neon arcs,
     * smoothly feathers extreme corners/background bars, and softens the central horizontal
     * band inside the crimson reactor core so no source watermark peeks through.
     */
    private fun applyRuneIsolationMask(bitmap: Bitmap) {
        val w = bitmap.width
        val h = bitmap.height
        if (w <= 1 || h <= 1) return

        val pixels = IntArray(w * h)
        bitmap.getPixels(pixels, 0, w, 0, 0, w, h)
        val invWm1 = 1f / (w - 1).toFloat()
        val invHm1 = 1f / (h - 1).toFloat()

        for (py in 0 until h) {
            val v = py * invHm1
            val dv = abs(v - CENTER_V)
            val rowOff = py * w
            for (px in 0 until w) {
                val u = px * invWm1
                val du = abs(u - CENTER_U)
                val c = pixels[rowOff + px]
                val a0 = (c ushr 24) and 0xFF
                if (a0 == 0) continue

                var r = (c ushr 16) and 0xFF
                var g = (c ushr 8) and 0xFF
                var b = c and 0xFF
                var newA = a0.toFloat()

                // Diamond L1 distance matches the seal silhouette
                val diamondDist = du + dv

                // Solidify the iridescent metallic frame & inner rune over bright wallpapers
                if (diamondDist <= 0.415f && a0 >= 18) {
                    val sealWeight = if (diamondDist <= 0.34f) {
                        1f
                    } else {
                        1f - smoothstep(0.34f, 0.415f, diamondDist)
                    }
                    val alphaRamp = smoothstep(18f, 76f, a0.toFloat())
                    val targetAlpha = 224f + 30f * sealWeight
                    if (targetAlpha > newA && alphaRamp > 0.001f) {
                        val boostedA = newA + (targetAlpha - newA) * alphaRamp * (0.62f + 0.38f * sealWeight)
                        val ratio = newA / max(1f, boostedA)
                        r = (r * ratio).toInt().coerceIn(0, 255)
                        g = (g * ratio).toInt().coerceIn(0, 255)
                        b = (b * ratio).toInt().coerceIn(0, 255)
                        newA = boostedA
                    }
                }

                // Softly blend the central watermark band into warm crimson energy while keeping outer rune crisp
                if (du < 0.21f && dv < 0.052f) {
                    val hMask = (1f - smoothstep(0.08f, 0.21f, du)) * (1f - smoothstep(0.018f, 0.052f, dv))
                    val lum = (r * 0.299f + g * 0.587f + b * 0.114f)
                    if (lum > 90f && r > b * 0.85f) {
                        val blend = hMask * 0.42f
                        r = (r * (1f - blend) + 255f * blend).toInt().coerceIn(0, 255)
                        g = (g * (1f - blend) + 34f * blend).toInt().coerceIn(0, 255)
                        b = (b * (1f - blend) + 92f * blend).toInt().coerceIn(0, 255)
                    }
                }

                // Trim distant corner bars/blur beyond the metallic spires & inner lightning halo
                val outerFade = 1f - smoothstep(0.415f, 0.545f, diamondDist)
                val edgeX = smoothstep(0.006f, 0.045f, min(u, 1f - u))
                val edgeY = smoothstep(0.006f, 0.045f, min(v, 1f - v))
                val finalA = (newA * (0.28f + 0.72f * outerFade) * edgeX * edgeY)
                    .toInt().coerceIn(0, 255)

                pixels[rowOff + px] = if (finalA <= 2) {
                    0
                } else {
                    (finalA shl 24) or (r shl 16) or (g shl 8) or b
                }
            }
        }

        bitmap.setPixels(pixels, 0, w, 0, 0, w, h)
    }

    private fun ensureShaders(crimson: Int, violet: Int, cyan: Int) {
        if (ambientAuraShader != null &&
            reactorCoreShader != null &&
            centerSoftMaskShader != null &&
            cachedCrimson == crimson &&
            cachedViolet == violet &&
            cachedCyan == cyan
        ) {
            return
        }
        cachedCrimson = crimson
        cachedViolet = violet
        cachedCyan = cyan

        ambientAuraShader = RadialGradient(
            0f,
            0f,
            100f,
            intArrayOf(
                withColorAlpha(crimson, 152),
                withColorAlpha(violet, 108),
                withColorAlpha(cyan, 36),
                Color.TRANSPARENT
            ),
            floatArrayOf(0f, 0.40f, 0.74f, 1f),
            Shader.TileMode.CLAMP
        )

        // Intense pulsing crimson radial reactor (#FF1E56) smoothing center area cleanly
        reactorCoreShader = RadialGradient(
            0f,
            0f,
            100f,
            intArrayOf(
                withColorAlpha(Color.WHITE, 232),
                withColorAlpha(Color.parseColor("#FF7A9C"), 228),
                withColorAlpha(crimson, 198),
                withColorAlpha(violet, 72),
                Color.TRANSPARENT
            ),
            floatArrayOf(0f, 0.16f, 0.42f, 0.74f, 1f),
            Shader.TileMode.CLAMP
        )

        // Subtle opaque-ish core veil drawn in SRC_OVER to softly mask any center watermark lines
        centerSoftMaskShader = RadialGradient(
            0f,
            0f,
            100f,
            intArrayOf(
                withColorAlpha(crimson, 138),
                withColorAlpha(crimson, 88),
                Color.TRANSPARENT
            ),
            floatArrayOf(0f, 0.46f, 1f),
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
        val cfg = spec.runaCiberneticaBodyOrDefault()

        val compW = if (state.renderBounds.isEmpty) minDim else state.renderBounds.width()
        val compH = if (state.renderBounds.isEmpty) minDim else state.renderBounds.height()
        val drawSize = min(compW * 0.90f, compH * 0.92f)
        val drawHalf = drawSize * 0.5f

        val bitmapRefWidth = if (state.isSizeTransitioning && state.targetMinDim > 0f) {
            state.targetMinDim
        } else {
            compW
        }
        val targetPx = (bitmapRefWidth * 0.90f).toInt().coerceIn(32, 1024)
        if (processedBitmap == null || (!state.isSizeTransitioning && processedTargetPx != targetPx)) {
            ensureProcessedBitmap(targetPx)
        }
        val bmp = processedBitmap ?: return

        val crimson = when {
            stealth -> StealthVisualPalette.COLOR_STEALTH_AMBER
            state.customAccentEnabled -> state.customPrimaryColor
            else -> cfg.crimsonCoreColor
        }
        val violet = when {
            stealth -> StealthVisualPalette.COLOR_STEALTH_CYAN_DIM
            state.customAccentEnabled -> state.customSecondaryColor
            else -> cfg.electricVioletColor
        }
        val cyan = when {
            stealth -> StealthVisualPalette.COLOR_STEALTH_CYAN
            else -> cfg.prismCyanColor
        }

        if (!staticFrame) {
            if (lastElapsedMs < 0f || elapsedMs < lastElapsedMs) {
                lastElapsedMs = elapsedMs
            } else {
                val deltaSec = ((elapsedMs - lastElapsedMs).coerceIn(0f, 100f)) / 1000f
                lastElapsedMs = elapsedMs
                animTimeSec = (animTimeSec + deltaSec) % 3600f
            }
        }

        val stealthMul = if (stealth) StealthVisualPalette.GLOW_INTENSITY_FACTOR else 1f
        val glowFactor = spec.glowIntensity * state.customGlowFactor * stealthMul
        val voiceAmp = if (stealth) 0f else state.voiceAmplitude.coerceIn(0f, 1f)
        val tSec = animTimeSec

        ensureShaders(crimson, violet, cyan)

        // Subtle vertical levitation of the entire cybernetic seal
        val levPeriodSec = max(1.8f, cfg.levitationPeriodMs / 1000f)
        val levY = if (staticFrame) 0f else sin((tSec / levPeriodSec) * (2f * PI.toFloat())) * (drawSize * 0.017f)

        // Tap overload reaction (680ms crimson surge & high-frequency dry discharge)
        val tapElapsed = state.tapBurstElapsedMs
        val hasTapBurst = !staticFrame && tapElapsed >= 0f && tapElapsed < TAP_OVERLOAD_DURATION_MS
        val tapP = if (hasTapBurst) (tapElapsed / TAP_OVERLOAD_DURATION_MS).coerceIn(0f, 1f) else 0f
        val overloadEnvelope = if (hasTapBurst) sin(tapP * PI.toFloat()).pow(0.62f) else 0f
        val overloadFlash = if (hasTapBurst) {
            val d = (tapP - 0.16f) / 0.17f
            (exp(-d * d) * (1f - tapP * 0.35f)).coerceIn(0f, 1f)
        } else {
            0f
        }
        val pressScale = if (state.isPressed && !hasTapBurst) 0.96f else 1f
        val breathScale = (if (staticFrame) 1f else 1f + 0.016f * sin(tSec * 2.3f)) + 0.032f * overloadFlash

        // Micro-jolt on sharp crimson tap overload
        val shakeX = if (hasTapBurst && tapP < 0.32f) {
            sin(tapP * 95f) * (1f - tapP / 0.32f) * drawSize * 0.012f
        } else {
            0f
        }

        val effCx = cx + shakeX
        val effCy = cy + levY
        val destLeft = effCx - drawHalf
        val destTop = effCy - drawHalf
        destRect.set(destLeft, destTop, destLeft + drawSize, destTop + drawSize)

        val coreCx = destLeft + drawSize * CENTER_U
        val coreCy = destTop + drawSize * CENTER_V
        val coreR = drawSize * REACTOR_RADIUS_RATIO

        // 1. Ambient crimson/violet aura behind the metallic seal
        val auraAlpha = StealthVisualPalette.scaleAlpha(
            ((52f + 36f * pulse + 128f * voiceAmp + 115f * overloadFlash) * glowFactor)
                .toInt().coerceIn(14, 245),
            stealth
        )
        if (auraAlpha > 3) {
            val auraR = max(1f, drawHalf * (0.96f + 0.04f * pulse + 0.11f * voiceAmp + 0.10f * overloadEnvelope))
            shaderMatrix.setScale(auraR / 100f, auraR / 100f)
            shaderMatrix.postTranslate(coreCx, coreCy)
            ambientAuraShader?.setLocalMatrix(shaderMatrix)
            screenGlowPaint.shader = ambientAuraShader
            screenGlowPaint.alpha = auraAlpha
            canvas.drawCircle(coreCx, coreCy, auraR, screenGlowPaint)
            screenGlowPaint.shader = null
        }

        // 2. Hybrid SRC_OVER raster seal + central reactor glow + edge electric beams
        canvas.save()
        val totalScale = breathScale * pressScale
        canvas.scale(totalScale, totalScale, effCx, effCy)

        bodyBitmapPaint.colorFilter = if (stealth) StealthVisualPalette.STEALTH_ICON_COLOR_FILTER else null
        bodyBitmapPaint.alpha = if (stealth) 210 else 255
        canvas.drawBitmap(bmp, null, destRect, bodyBitmapPaint)

        // 2a. Soft crimson veil over central core band to keep watermark hidden on all wallpapers
        if (!stealth) {
            val maskRx = drawSize * 0.205f
            val maskRy = drawSize * 0.135f
            shaderMatrix.setScale(maskRx / 100f, maskRy / 100f)
            shaderMatrix.postTranslate(coreCx, coreCy)
            centerSoftMaskShader?.setLocalMatrix(shaderMatrix)
            centerCoverPaint.shader = centerSoftMaskShader
            centerCoverPaint.alpha = (165 + (45 * pulse).toInt() + (45 * voiceAmp).toInt()).coerceIn(120, 235)
            canvas.drawCircle(coreCx, coreCy, maskRx, centerCoverPaint)
            centerCoverPaint.shader = null
        }

        // 2b. Intense pulsing crimson radial reactor bloom (#FF1E56)
        val heartbeat = if (staticFrame) 0.5f else 0.5f + 0.5f * sin(tSec * 3.1f)
        val reactorR = max(
            1f,
            coreR * (1.28f + 0.18f * heartbeat + 0.42f * voiceAmp + 0.52f * overloadFlash)
        )
        val reactorAlpha = StealthVisualPalette.scaleAlpha(
            ((128f + 62f * heartbeat + 110f * voiceAmp + 125f * overloadFlash) * glowFactor)
                .toInt().coerceIn(28, 250),
            stealth
        )
        shaderMatrix.setScale(reactorR / 100f, reactorR / 100f)
        shaderMatrix.postTranslate(coreCx, coreCy)
        reactorCoreShader?.setLocalMatrix(shaderMatrix)
        screenGlowPaint.shader = reactorCoreShader
        screenGlowPaint.alpha = reactorAlpha
        canvas.drawCircle(coreCx, coreCy, reactorR, screenGlowPaint)
        screenGlowPaint.shader = null

        // 2c. Tactical HUD visor reticle reacting to voice commands (voiceAmp)
        if (!stealth) {
            drawTacticalVoiceVisor(
                canvas = canvas,
                coreCx = coreCx,
                coreCy = coreCy,
                coreR = coreR,
                tSec = tSec,
                voiceAmp = voiceAmp,
                overloadFlash = overloadFlash,
                strokeComp = state.strokeCompFactor(),
                crimson = crimson,
                cyan = cyan,
                glowFactor = glowFactor
            )
        }

        // 2d. Continuous red & violet electric currents crawling along the metallic diamond perimeter
        drawPerimeterCurrentBeams(
            canvas = canvas,
            destLeft = destLeft,
            destTop = destTop,
            drawSize = drawSize,
            tSec = tSec,
            staticFrame = staticFrame,
            overloadFlash = overloadFlash,
            voiceAmp = voiceAmp,
            strokeComp = state.strokeCompFactor(),
            crimson = crimson,
            violet = violet,
            glowFactor = glowFactor
        )

        // 2e. Tap overload outward discharges from the 4 spire vertices
        if (hasTapBurst && !stealth) {
            drawOverloadDischarges(
                canvas = canvas,
                destLeft = destLeft,
                destTop = destTop,
                drawSize = drawSize,
                tSec = tSec,
                overloadFlash = overloadFlash,
                strokeComp = state.strokeCompFactor(),
                crimson = crimson,
                violet = violet,
                glowFactor = glowFactor
            )
        }

        // 2f. Orbiting crimson & violet micro-sparks
        if (!stealth && spec.particles.enabled && spec.particles.count > 0) {
            drawNeonSparks(
                canvas = canvas,
                coreCx = coreCx,
                coreCy = coreCy,
                drawSize = drawSize,
                tSec = tSec,
                overloadFlash = overloadFlash,
                voiceAmp = voiceAmp,
                strokeComp = state.strokeCompFactor(),
                crimson = crimson,
                violet = violet,
                glowFactor = glowFactor
            )
        }

        canvas.restore()

        // 3. Expanding crimson shockwave diamond on tap overload
        if (hasTapBurst && !stealth) {
            val ease = 1f - (1f - tapP).pow(2.2f)
            val fade = (1f - tapP).pow(1.3f)
            val halfSpan = coreR * 0.9f + (drawHalf * 1.02f - coreR * 0.9f) * ease
            diamondPath.reset()
            diamondPath.moveTo(coreCx, coreCy - halfSpan)
            diamondPath.lineTo(coreCx + halfSpan, coreCy)
            diamondPath.lineTo(coreCx, coreCy + halfSpan)
            diamondPath.lineTo(coreCx - halfSpan, coreCy)
            diamondPath.close()

            visorStrokePaint.strokeWidth = state.scaledStroke(0.015f * (1f - 0.4f * tapP), minPx = 1.6f)
            visorStrokePaint.color = withColorAlpha(crimson, (235f * fade * min(1.1f, glowFactor)).toInt().coerceIn(0, 245))
            canvas.drawPath(diamondPath, visorStrokePaint)
        }

        // 4. Discreet Battery Telemetry Arc
        if (state.isCharging || state.batteryLevelPercent <= 15) {
            val arcR = drawHalf * 0.72f
            batteryRect.set(coreCx - arcR, coreCy - arcR, coreCx + arcR, coreCy + arcR)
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

    private fun drawTacticalVoiceVisor(
        canvas: Canvas,
        coreCx: Float,
        coreCy: Float,
        coreR: Float,
        tSec: Float,
        voiceAmp: Float,
        overloadFlash: Float,
        strokeComp: Float,
        crimson: Int,
        cyan: Int,
        glowFactor: Float
    ) {
        val baseR = coreR * (0.94f + 0.16f * voiceAmp + 0.12f * overloadFlash)
        val alpha = ((64f + 168f * voiceAmp + 110f * overloadFlash) * glowFactor).toInt().coerceIn(0, 245)
        if (alpha <= 5) return

        val ringColor = if (voiceAmp > 0.25f) lerpRgb(crimson, cyan, 0.35f) else crimson
        visorStrokePaint.color = withColorAlpha(ringColor, alpha)
        visorStrokePaint.strokeWidth = max(1.1f, coreR * (0.018f + 0.020f * voiceAmp) * strokeComp)

        // Two counter-rotating segmented tactical arcs
        val rot = (tSec * (28f + 95f * voiceAmp)) % 360f
        visorRect.set(coreCx - baseR, coreCy - baseR, coreCx + baseR, coreCy + baseR)
        canvas.drawArc(visorRect, rot, 68f, false, visorStrokePaint)
        canvas.drawArc(visorRect, rot + 180f, 68f, false, visorStrokePaint)

        // Voice-reactive inner reticle brackets
        if (voiceAmp > 0.04f) {
            val tickR1 = baseR * 0.62f
            val tickR2 = baseR * (0.78f + 0.24f * voiceAmp)
            visorStrokePaint.color = withColorAlpha(Color.WHITE, (200f * voiceAmp * glowFactor).toInt().coerceIn(0, 240))
            visorStrokePaint.strokeWidth = max(1.0f, coreR * 0.015f * strokeComp)
            canvas.drawLine(coreCx - tickR2, coreCy, coreCx - tickR1, coreCy, visorStrokePaint)
            canvas.drawLine(coreCx + tickR1, coreCy, coreCx + tickR2, coreCy, visorStrokePaint)
            canvas.drawLine(coreCx, coreCy - tickR2, coreCx, coreCy - tickR1, visorStrokePaint)
            canvas.drawLine(coreCx, coreCy + tickR1, coreCx, coreCy + tickR2, visorStrokePaint)
        }
    }

    private fun drawPerimeterCurrentBeams(
        canvas: Canvas,
        destLeft: Float,
        destTop: Float,
        drawSize: Float,
        tSec: Float,
        staticFrame: Boolean,
        overloadFlash: Float,
        voiceAmp: Float,
        strokeComp: Float,
        crimson: Int,
        violet: Int,
        glowFactor: Float
    ) {
        val baseIntensity = if (staticFrame) 0.45f else 0.70f + 0.30f * sin(tSec * 4.2f)
        val surge = 1f + 0.85f * overloadFlash + 0.45f * voiceAmp
        val auraAlpha = ((148f * baseIntensity * surge) * glowFactor).toInt().coerceIn(20, 245)
        val coreAlpha = ((175f * baseIntensity * surge) * glowFactor).toInt().coerceIn(24, 255)

        for (i in perimeterBolts.indices) {
            val b = perimeterBolts[i]
            val sx = destLeft + drawSize * b.startU
            val sy = destTop + drawSize * b.startV
            val ex = destLeft + drawSize * b.endU
            val ey = destTop + drawSize * b.endV
            val dx = ex - sx
            val dy = ey - sy
            val len = max(1f, hypot(dx, dy))
            val nx = -dy / len
            val ny = dx / len

            // Sliding pulse head travelling along the edge
            val head = if (staticFrame) 0.5f else (tSec * b.speed + b.phase) % 1f
            val segStart = max(0f, head - 0.30f)
            val segEnd = min(1f, head + 0.16f)

            currentPath.reset()
            val steps = 4
            for (s in 0..steps) {
                val frac = segStart + (segEnd - segStart) * (s / steps.toFloat())
                val jitter = if (staticFrame || s == 0 || s == steps) {
                    0f
                } else {
                    sin(tSec * 18f + i * 2.1f + s * 3.3f) * (drawSize * 0.011f * (1f + 0.9f * overloadFlash))
                }
                val px = sx + dx * frac + nx * jitter
                val py = sy + dy * frac + ny * jitter
                if (s == 0) currentPath.moveTo(px, py) else currentPath.lineTo(px, py)
            }

            boltAuraPaint.color = withColorAlpha(if (b.isCrimson) crimson else violet, auraAlpha)
            boltAuraPaint.strokeWidth = max(1.8f, drawSize * (0.0085f + 0.0045f * overloadFlash) * strokeComp)
            canvas.drawPath(currentPath, boltAuraPaint)

            boltCorePaint.color = withColorAlpha(Color.WHITE, coreAlpha)
            boltCorePaint.strokeWidth = max(0.8f, drawSize * 0.0026f * strokeComp)
            canvas.drawPath(currentPath, boltCorePaint)
        }
    }

    private fun drawOverloadDischarges(
        canvas: Canvas,
        destLeft: Float,
        destTop: Float,
        drawSize: Float,
        tSec: Float,
        overloadFlash: Float,
        strokeComp: Float,
        crimson: Int,
        violet: Int,
        glowFactor: Float
    ) {
        val flicker = 0.55f + 0.45f * abs(sin(tSec * 52f))
        val auraAlpha = (210f * overloadFlash * flicker * glowFactor).toInt().coerceIn(0, 248)
        val coreAlpha = (240f * overloadFlash * flicker * glowFactor).toInt().coerceIn(0, 255)
        if (auraAlpha <= 6) return

        for (i in overloadArcs.indices) {
            val arc = overloadArcs[i]
            val sx = destLeft + drawSize * arc.startU
            val sy = destTop + drawSize * arc.startV
            val ex = destLeft + drawSize * arc.endU
            val ey = destTop + drawSize * arc.endV
            val dx = ex - sx
            val dy = ey - sy
            val len = max(1f, hypot(dx, dy))
            val nx = -dy / len
            val ny = dx / len

            currentPath.reset()
            currentPath.moveTo(sx, sy)
            val steps = 4
            for (s in 1 until steps) {
                val frac = s / steps.toFloat()
                val jitter = sin(tSec * 28f * arc.speed + s * 2.9f + arc.phase) * len * 0.18f
                currentPath.lineTo(sx + dx * frac + nx * jitter, sy + dy * frac + ny * jitter)
            }
            currentPath.lineTo(ex, ey)

            boltAuraPaint.color = withColorAlpha(if (arc.isCrimson) crimson else violet, auraAlpha)
            boltAuraPaint.strokeWidth = max(2.2f, drawSize * 0.012f * strokeComp)
            canvas.drawPath(currentPath, boltAuraPaint)

            boltCorePaint.color = withColorAlpha(Color.WHITE, coreAlpha)
            boltCorePaint.strokeWidth = max(1.0f, drawSize * 0.0036f * strokeComp)
            canvas.drawPath(currentPath, boltCorePaint)
        }
    }

    private fun drawNeonSparks(
        canvas: Canvas,
        coreCx: Float,
        coreCy: Float,
        drawSize: Float,
        tSec: Float,
        overloadFlash: Float,
        voiceAmp: Float,
        strokeComp: Float,
        crimson: Int,
        violet: Int,
        glowFactor: Float
    ) {
        val speedMul = 1f + 0.85f * overloadFlash + 0.45f * voiceAmp
        for (i in sparks.indices) {
            val s = sparks[i]
            val angle = s.angleRad + tSec * s.angularSpeed * speedMul
            val twinkle = 0.45f + 0.55f * sin(tSec * 4.1f + s.phase * 6.283f)
            val alpha = ((175f * twinkle + 72f * overloadFlash + 52f * voiceAmp) * glowFactor)
                .toInt().coerceIn(0, 248)
            if (alpha <= 6) continue

            val dist = drawSize * s.radialRatio * (1f + 0.06f * sin(tSec * 2.1f + s.phase * 5f))
            val px = coreCx + cos(angle) * dist
            val py = coreCy + sin(angle) * dist
            val rad = max(1.0f, drawSize * (0.0036f + 0.0040f * s.sizeRatio) * strokeComp)
            sparkPaint.color = withColorAlpha(if (s.isCrimson) crimson else violet, alpha)
            canvas.drawCircle(px, py, rad, sparkPaint)
        }
    }

    private fun smoothstep(edge0: Float, edge1: Float, x: Float): Float {
        if (edge1 <= edge0) return if (x >= edge1) 1f else 0f
        val t = ((x - edge0) / (edge1 - edge0)).coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }

    companion object {
        private const val TAP_OVERLOAD_DURATION_MS = 680f
        private const val CENTER_U = 0.500f
        private const val CENTER_V = 0.496f
        private const val REACTOR_RADIUS_RATIO = 0.145f
    }
}
