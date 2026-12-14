package com.nossouniverso.launcher.ui.views

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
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
import android.graphics.SweepGradient
import android.os.Build
import com.nossouniverso.launcher.R
import com.nossouniverso.launcher.model.CoreRendererIds
import com.nossouniverso.launcher.model.CoreSkinSpec
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Cinematic, interactive hybrid raster + Polar AGSL RuntimeShader renderer for
 * SINGULARIDADE ABISSAL.
 *
 * Architecture & Physics:
 * 1. State Machine (Adormecido <-> Desperto):
 *    - `threatLevel` (0.0f..1.0f) starts at 0.0f (hypnotic/slow asleep state).
 *    - Consecutive taps immediately surge `threatLevel` upward (accumulating to 1.0f)
 *      and voice input dynamically elevates threat.
 *    - After 3–4 seconds without interaction, `threatLevel` decays smoothly back to 0.0f.
 * 2. Static Nebula Base + Border Fusion:
 *    - Never rotates the base artwork as a rigid disk (zero `canvas.rotate` on bitmap).
 *    - Composited via BlendMode.SCREEN with a smooth RadialGradient BlendMode.DST_IN mask.
 * 3. Polar AGSL Gravitational Lensing & Suction (API 33+) + API < 33 Fallback:
 *    - Polar (r, theta) shader bends spacetime near the photon ring and pulls golden/cyan
 *      plasma smoothly inward at speeds governed by `threatLevel`.
 * 4. Event Horizon & Unstable Photon Ring:
 *    - Deep #000000 elliptical abyss surrounded by a thin incandescent photon ring
 *      (#FFF3B0 -> #FF9E00) with micro-tremors and gravitational lensing ripples.
 * 5. 48 Procedural Exponentially-Accelerating Filaments:
 *    - Gold (#FFB45C) and cosmic cyan-blue (#4CC9F0) filaments spawn in slow outer orbits
 *      and accelerate exponentially inward until swallowed by the central abyss.
 */
internal class SingularidadeAbissalCoreRenderer(context: Context) : CoreRepresentationRenderer {
    override val rendererId: String = CoreRendererIds.SINGULARIDADE_ABISSAL_ENTITY
    override val usesOrbitalSystem: Boolean = false

    private data class FilamentParticleSeed(
        val angleRad: Float,
        val outerRadialRatio: Float,
        val orbitSpeedMul: Float,
        val twinkleSpeed: Float,
        val phase: Float,
        val sizeScale: Float,
        val isCyan: Boolean
    )

    private val filamentParticles = List(PARTICLE_COUNT) { i ->
        FilamentParticleSeed(
            angleRad = i * 2.3999632f,
            outerRadialRatio = 0.56f + ((i * 11) % 15) * 0.025f,
            orbitSpeedMul = 0.62f + (i % 7) * 0.14f,
            twinkleSpeed = 1.3f + (i % 5) * 0.45f,
            phase = (i * 0.1371f) % 1f,
            sizeScale = 0.70f + (i % 4) * 0.22f,
            isCyan = (i % 3 == 0)
        )
    }

    private val sourceBitmap: Bitmap? = decodeSourceArtwork(context)
    private var processedVortexBitmap: Bitmap? = null
    private var processedTargetPx: Int = 0
    private var vortexBitmapShader: BitmapShader? = null
    private var runtimeSuctionShader: Any? = null // RuntimeShader on API 33+

    private val fullLayerRect = RectF()
    private val horizonRect = RectF()
    private val distortionRect = RectF()
    private val batteryRect = RectF()
    private val spiralPath = Path()
    private val photonRingPath = Path()
    private val shaderLocalMatrix = Matrix()
    private val sweepMatrix = Matrix()

    private val screenLayerPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            blendMode = BlendMode.SCREEN
        } else {
            @Suppress("DEPRECATION")
            xfermode = PorterDuffXfermode(PorterDuff.Mode.SCREEN)
        }
    }

    private val vortexDrawPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

    private val dstInMaskPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            blendMode = BlendMode.DST_IN
        } else {
            @Suppress("DEPRECATION")
            xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN)
        }
    }

    private val fallbackSpiralPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            blendMode = BlendMode.SCREEN
        } else {
            @Suppress("DEPRECATION")
            xfermode = PorterDuffXfermode(PorterDuff.Mode.SCREEN)
        }
    }

    private val horizonAbyssPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }

    private val throatHaloPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            blendMode = BlendMode.SCREEN
        } else {
            @Suppress("DEPRECATION")
            xfermode = PorterDuffXfermode(PorterDuff.Mode.SCREEN)
        }
    }

    private val throatRimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeJoin = Paint.Join.ROUND
        strokeCap = Paint.Cap.ROUND
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            blendMode = BlendMode.SCREEN
        } else {
            @Suppress("DEPRECATION")
            xfermode = PorterDuffXfermode(PorterDuff.Mode.SCREEN)
        }
    }

    private val wavePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            blendMode = BlendMode.SCREEN
        } else {
            @Suppress("DEPRECATION")
            xfermode = PorterDuffXfermode(PorterDuff.Mode.SCREEN)
        }
    }

    private val filamentPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            blendMode = BlendMode.SCREEN
        } else {
            @Suppress("DEPRECATION")
            xfermode = PorterDuffXfermode(PorterDuff.Mode.SCREEN)
        }
    }

    private val particleCorePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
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

    private var cachedCx = -1f
    private var cachedCy = -1f
    private var cachedHalf = -1f
    private var cachedAmber = 0
    private var cachedHighlight = 0
    private var cachedCopper = 0
    private var cachedCyan = 0

    private var radialDstInShader: RadialGradient? = null
    private var horizonAbyssShader: RadialGradient? = null
    private var throatGlowShader: RadialGradient? = null
    private var throatRimShader: SweepGradient? = null

    private var lastElapsedMs = -1f
    private var suctionPhase = 0f
    private var threatLevel = 0f
    private var lastObservedTapCount = -1
    private var shockwaveAgeSec = 99f

    init {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            runtimeSuctionShader = try {
                RuntimeShader(AGSL_POLAR_SINGULARITY)
            } catch (_: Throwable) {
                null
            }
        }
    }

    override fun onSizeChanged(w: Int, h: Int, coreRect: RectF, currentSpec: CoreSkinSpec) {
        cachedHalf = -1f
        val targetPx = min(w, h).coerceAtLeast(32)
        ensureProcessedBitmap(targetPx)
    }

    override fun onSpecChanged(spec: CoreSkinSpec, coreRect: RectF) {
        cachedAmber = 0
        lastElapsedMs = -1f
        threatLevel = 0f
        shockwaveAgeSec = 99f
    }

    override fun onHostPaused() {
        lastElapsedMs = -1f
        threatLevel = 0f
        shockwaveAgeSec = 99f
    }

    override fun getThreatLevel(): Float = threatLevel

    override fun getShockwaveLevel(): Float = currentShockwaveFactor()

    override fun getAbyssCenterOffsetX(minDim: Float): Float = -minDim * 0.021f

    override fun getAbyssCenterOffsetY(minDim: Float): Float = -minDim * 0.055f

    override fun getTelemetryAnchor(cx: Float, cy: Float, coreRect: RectF, outPoint: PointF) {
        val coreR = coreRect.width() * 0.50f
        outPoint.set(cx + coreR * 1.30f, cy + coreR * 1.30f)
    }

    override fun getOrbitExclusionRadius(coreRect: RectF): Float {
        return coreRect.width() * 0.96f
    }

    private fun decodeSourceArtwork(context: Context): Bitmap? {
        return try {
            val opts = BitmapFactory.Options().apply {
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            BitmapFactory.decodeResource(
                context.resources,
                R.drawable.core_skin_singularidade_abissal,
                opts
            )
        } catch (_: Exception) {
            null
        }
    }

    private fun ensureProcessedBitmap(targetPx: Int) {
        if (targetPx <= 0) return
        val existing = processedVortexBitmap
        if (existing != null && !existing.isRecycled && processedTargetPx == targetPx) {
            return
        }
        val src = sourceBitmap?.takeIf { !it.isRecycled } ?: return
        val scaled = Bitmap.createScaledBitmap(src, targetPx, targetPx, true)
        val total = targetPx * targetPx
        val pixels = IntArray(total)
        scaled.getPixels(pixels, 0, targetPx, 0, 0, targetPx, targetPx)

        val center = (targetPx - 1) * 0.5f
        val invHalf = 1f / max(1f, targetPx * 0.5f)
        val featherStart = 0.72f
        val featherEnd = 0.995f
        val featherSpan = featherEnd - featherStart

        for (y in 0 until targetPx) {
            val dy = (y - center) * invHalf
            val rowOffset = y * targetPx
            for (x in 0 until targetPx) {
                val dx = (x - center) * invHalf
                val dist = sqrt(dx * dx + dy * dy)

                val radialMask = when {
                    dist >= featherEnd -> 0f
                    dist <= featherStart -> 1f
                    else -> {
                        val t = (dist - featherStart) / featherSpan
                        0.5f + 0.5f * cos(t * PI.toFloat())
                    }
                }

                if (radialMask <= 0.002f) {
                    pixels[rowOffset + x] = 0
                    continue
                }

                val c = pixels[rowOffset + x]
                val r = (c ushr 16) and 0xFF
                val g = (c ushr 8) and 0xFF
                val b = c and 0xFF

                val peak = max(r, max(g, b)) / 255f
                val luma = (0.299f * r + 0.587f * g + 0.114f * b) / 255f
                val energy = max(peak * 0.88f, luma)

                val lumAlpha = when {
                    energy <= 0.032f -> 0f
                    energy >= 0.32f -> 1f
                    else -> {
                        val u = (energy - 0.032f) / (0.32f - 0.032f)
                        (u * u * (3f - 2f * u)).pow(0.76f)
                    }
                }

                val finalAlpha = (255f * radialMask * lumAlpha).toInt().coerceIn(0, 255)
                if (finalAlpha <= 1) {
                    pixels[rowOffset + x] = 0
                } else {
                    val boost = if (lumAlpha in 0.05f..0.99f) {
                        min(1.55f, 1f / lumAlpha.pow(0.32f))
                    } else {
                        1f
                    }
                    val outR = (r * boost).toInt().coerceIn(0, 255)
                    val outG = (g * boost).toInt().coerceIn(0, 255)
                    val outB = (b * boost).toInt().coerceIn(0, 255)
                    pixels[rowOffset + x] = (finalAlpha shl 24) or (outR shl 16) or (outG shl 8) or outB
                }
            }
        }

        val outBitmap = Bitmap.createBitmap(targetPx, targetPx, Bitmap.Config.ARGB_8888)
        outBitmap.setPixels(pixels, 0, targetPx, 0, 0, targetPx, targetPx)
        if (scaled !== src) {
            scaled.recycle()
        }
        processedVortexBitmap?.recycle()
        processedVortexBitmap = outBitmap
        processedTargetPx = targetPx
        vortexBitmapShader = BitmapShader(outBitmap, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
    }

    private fun ensureShaders(
        cx: Float,
        cy: Float,
        horizonCx: Float,
        horizonCy: Float,
        halfSpan: Float,
        horizonRx: Float,
        rimHighlight: Int,
        rimAmber: Int,
        copperDust: Int,
        nebulaCyan: Int
    ) {
        if (cachedCx == cx &&
            cachedCy == cy &&
            cachedHalf == halfSpan &&
            cachedAmber == rimAmber &&
            cachedHighlight == rimHighlight &&
            cachedCopper == copperDust &&
            cachedCyan == nebulaCyan
        ) {
            return
        }
        cachedCx = cx
        cachedCy = cy
        cachedHalf = halfSpan
        cachedAmber = rimAmber
        cachedHighlight = rimHighlight
        cachedCopper = copperDust
        cachedCyan = nebulaCyan

        radialDstInShader = RadialGradient(
            cx,
            cy,
            max(1f, halfSpan * 0.99f),
            intArrayOf(
                Color.WHITE,
                Color.WHITE,
                Color.argb(185, 255, 255, 255),
                Color.argb(65, 255, 255, 255),
                Color.TRANSPARENT
            ),
            floatArrayOf(0f, 0.56f, 0.76f, 0.90f, 1f),
            Shader.TileMode.CLAMP
        )

        horizonAbyssShader = RadialGradient(
            horizonCx,
            horizonCy,
            max(1f, horizonRx * 1.08f),
            intArrayOf(
                Color.BLACK,
                Color.BLACK,
                Color.argb(238, 0, 0, 0),
                Color.TRANSPARENT
            ),
            floatArrayOf(0f, 0.72f, 0.89f, 1f),
            Shader.TileMode.CLAMP
        )

        throatGlowShader = RadialGradient(
            horizonCx,
            horizonCy,
            max(1f, halfSpan * 0.56f),
            intArrayOf(
                Color.TRANSPARENT,
                withColorAlpha(rimAmber, 185),
                withColorAlpha(rimHighlight, 150),
                withColorAlpha(copperDust, 70),
                Color.TRANSPARENT
            ),
            floatArrayOf(0.22f, 0.45f, 0.66f, 0.85f, 1f),
            Shader.TileMode.CLAMP
        )

        throatRimShader = SweepGradient(
            horizonCx,
            horizonCy,
            intArrayOf(
                withColorAlpha(rimAmber, 185),
                withColorAlpha(rimHighlight, 240),
                withColorAlpha(Color.WHITE, 250),
                withColorAlpha(rimHighlight, 215),
                withColorAlpha(rimAmber, 170),
                withColorAlpha(nebulaCyan, 96),
                withColorAlpha(rimAmber, 185)
            ),
            floatArrayOf(0f, 0.16f, 0.34f, 0.50f, 0.68f, 0.84f, 1f)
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
        val cfg = spec.singularidadeAbissalBodyOrDefault()

        val targetPx = minDim.toInt().coerceAtLeast(32)
        if (processedVortexBitmap == null || processedTargetPx != targetPx) {
            ensureProcessedBitmap(targetPx)
        }
        val vortexBmp = processedVortexBitmap ?: return

        val rimHighlight = when {
            stealth -> StealthVisualPalette.COLOR_STEALTH_CYAN_SOFT
            state.customAccentEnabled -> lerpRgb(state.customPrimaryColor, Color.WHITE, 0.72f)
            else -> cfg.rimHighlightColor
        }
        val rimAmber = when {
            stealth -> StealthVisualPalette.COLOR_STEALTH_CYAN
            state.customAccentEnabled -> state.customPrimaryColor
            else -> cfg.rimAmberColor
        }
        val copperDust = when {
            stealth -> StealthVisualPalette.COLOR_STEALTH_CYAN_DIM
            state.customAccentEnabled -> lerpRgb(state.customPrimaryColor, state.customSecondaryColor, 0.30f)
            else -> cfg.copperDustColor
        }
        val nebulaCyan = when {
            stealth -> StealthVisualPalette.COLOR_STEALTH_CYAN
            state.customAccentEnabled -> state.customSecondaryColor
            else -> cfg.nebulaCyanColor
        }

        val halfSpan = minDim * 0.50f
        fullLayerRect.set(cx - halfSpan, cy - halfSpan, cx + halfSpan, cy + halfSpan)

        // Exact coordinates of the elliptical abyss & photon ring inside the reference artwork
        val horizonCx = cx - minDim * 0.021f
        val horizonCy = cy - minDim * 0.055f
        val abyssRx = minDim * 0.100f
        val abyssRy = minDim * 0.082f
        val rimRx = minDim * 0.146f
        val rimRy = minDim * 0.116f

        ensureShaders(
            cx = cx,
            cy = cy,
            horizonCx = horizonCx,
            horizonCy = horizonCy,
            halfSpan = halfSpan,
            horizonRx = abyssRx,
            rimHighlight = rimHighlight,
            rimAmber = rimAmber,
            copperDust = copperDust,
            nebulaCyan = nebulaCyan
        )

        val stealthMul = if (stealth) StealthVisualPalette.GLOW_INTENSITY_FACTOR else 1f
        val glowFactor = spec.glowIntensity * state.customGlowFactor * stealthMul
        val voiceAmp = if (stealth) 0f else state.voiceAmplitude.coerceIn(0f, 1f)
        val tSec = elapsedMs / 1000f

        // --- State Machine: Adormecido (0.0f) <-> Desperto (1.0f) ---
        if (staticFrame) {
            threatLevel = 0f
            shockwaveAgeSec = 99f
            lastObservedTapCount = state.tapSequenceCount
            lastElapsedMs = -1f
        } else {
            if (lastObservedTapCount < 0) {
                lastObservedTapCount = state.tapSequenceCount
            } else if (state.tapSequenceCount > lastObservedTapCount) {
                lastObservedTapCount = state.tapSequenceCount
                threatLevel = (threatLevel + 0.36f).coerceIn(0f, 1f)
                shockwaveAgeSec = 0f
            }

            if (voiceAmp > 0.05f) {
                threatLevel = max(threatLevel, (voiceAmp * 0.85f).coerceIn(0f, 1f))
            }

            if (lastElapsedMs < 0f || elapsedMs < lastElapsedMs) {
                lastElapsedMs = elapsedMs
            } else {
                val deltaMs = (elapsedMs - lastElapsedMs).coerceIn(0f, 100f)
                val deltaSec = deltaMs / 1000f
                lastElapsedMs = elapsedMs

                // Smoothly decay back to 0.0f after ~3.5 seconds without interaction
                if (threatLevel > 0f) {
                    threatLevel *= exp(-deltaSec / THREAT_DECAY_TAU_SEC)
                    if (threatLevel < 0.004f) {
                        threatLevel = 0f
                    }
                }
                if (shockwaveAgeSec < SHOCKWAVE_DURATION_SEC) {
                    shockwaveAgeSec += deltaSec
                }

                // Hypnotic slow drift when Adormecido (0.0), violent suction when Desperto (1.0)
                val cycleMs = max(2400f, cfg.suctionCyclePeriodMs)
                val activeWave = currentShockwaveFactor()
                val speedMul = 0.42f + 2.85f * threatLevel.pow(1.15f) + 1.45f * activeWave
                suctionPhase = (suctionPhase + (deltaMs / cycleMs) * speedMul) % 1000f
            }
        }

        val activeThreat = if (staticFrame) 0f else threatLevel
        val tapWave = if (staticFrame) 0f else currentShockwaveFactor()

        // 1. Static 100%-Framed Nebula Base + Polar AGSL Gravitational Distortion + Soft Edge Fusion
        screenLayerPaint.alpha = if (stealth) 205 else 255
        canvas.saveLayer(fullLayerRect, screenLayerPaint)

        vortexDrawPaint.colorFilter = if (stealth) StealthVisualPalette.STEALTH_ICON_COLOR_FILTER else null
        val agsl = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !staticFrame) {
            runtimeSuctionShader as? RuntimeShader
        } else {
            null
        }
        val bmpShader = vortexBitmapShader
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && agsl != null && bmpShader != null) {
            shaderLocalMatrix.setScale(
                fullLayerRect.width() / max(1f, vortexBmp.width.toFloat()),
                fullLayerRect.height() / max(1f, vortexBmp.height.toFloat())
            )
            shaderLocalMatrix.postTranslate(fullLayerRect.left, fullLayerRect.top)
            bmpShader.setLocalMatrix(shaderLocalMatrix)

            agsl.setInputShader("uTex", bmpShader)
            agsl.setFloatUniform("uCenter", horizonCx, horizonCy)
            agsl.setFloatUniform("uRadius", halfSpan)
            agsl.setFloatUniform("uPhase", suctionPhase)
            agsl.setFloatUniform("uThreatLevel", activeThreat)
            agsl.setFloatUniform("uTapPulse", tapWave)

            vortexDrawPaint.shader = agsl
            canvas.drawRect(fullLayerRect, vortexDrawPaint)
            vortexDrawPaint.shader = null
        } else {
            // Static base image (no canvas.rotate on base bitmap) + procedural inward currents
            vortexDrawPaint.shader = null
            canvas.drawBitmap(vortexBmp, null, fullLayerRect, vortexDrawPaint)

            if (!staticFrame) {
                drawFallbackInwardPlasmaStreams(
                    canvas = canvas,
                    horizonCx = horizonCx,
                    horizonCy = horizonCy,
                    halfSpan = halfSpan,
                    suctionPhase = suctionPhase,
                    threatLevel = activeThreat,
                    rimHighlight = rimHighlight,
                    rimAmber = rimAmber,
                    copperDust = copperDust,
                    nebulaCyan = nebulaCyan,
                    tapWave = tapWave,
                    voiceAmp = voiceAmp,
                    glowFactor = glowFactor
                )
            }
        }

        // Smooth RadialGradient DST_IN perimeter mask so edges dissolve completely
        dstInMaskPaint.shader = radialDstInShader
        canvas.drawRect(fullLayerRect, dstInMaskPaint)
        dstInMaskPaint.shader = null
        canvas.restore()

        // 2. Deep #000000 Elliptical Abyss (subtle dilation contraction during high threat)
        val abyssContract = 1f - 0.045f * activeThreat + 0.035f * tapWave
        canvas.save()
        canvas.rotate(-14f, horizonCx, horizonCy)
        horizonRect.set(
            horizonCx - abyssRx * abyssContract,
            horizonCy - abyssRy * abyssContract,
            horizonCx + abyssRx * abyssContract,
            horizonCy + abyssRy * abyssContract
        )
        horizonAbyssPaint.shader = horizonAbyssShader
        canvas.drawOval(horizonRect, horizonAbyssPaint)
        horizonAbyssPaint.shader = null
        horizonAbyssPaint.color = Color.BLACK
        canvas.drawOval(
            horizonCx - abyssRx * abyssContract * 0.78f,
            horizonCy - abyssRy * abyssContract * 0.78f,
            horizonCx + abyssRx * abyssContract * 0.78f,
            horizonCy + abyssRy * abyssContract * 0.78f,
            horizonAbyssPaint
        )
        canvas.restore()

        // 3. Incandescent Unstable Photon Ring (#FFF3B0 -> #FF9E00) with Micro-Tremors & Lensing
        val throatGlowAlpha = StealthVisualPalette.scaleAlpha(
            ((78f + 42f * pulse + 92f * activeThreat + 115f * voiceAmp + 70f * tapWave) * glowFactor)
                .toInt()
                .coerceIn(28, 255),
            stealth
        )
        if (throatGlowAlpha > 3) {
            throatHaloPaint.shader = throatGlowShader
            throatHaloPaint.alpha = throatGlowAlpha
            val glowRadius = halfSpan * (0.43f + 0.06f * activeThreat + 0.075f * voiceAmp + 0.04f * pulse + 0.05f * tapWave)
            canvas.drawCircle(horizonCx, horizonCy, glowRadius, throatHaloPaint)
            throatHaloPaint.shader = null
        }

        drawUnstablePhotonRing(
            canvas = canvas,
            horizonCx = horizonCx,
            horizonCy = horizonCy,
            rimRx = rimRx,
            rimRy = rimRy,
            minDim = minDim,
            tSec = tSec,
            pulse = pulse,
            threatLevel = activeThreat,
            tapWave = tapWave,
            voiceAmp = voiceAmp,
            suctionPhase = suctionPhase,
            glowFactor = glowFactor,
            stealth = stealth,
            staticFrame = staticFrame,
            rimHighlight = rimHighlight
        )

        // 4. 48 Exponentially-Accelerating Stellar Filaments (#FFB45C gold & #4CC9F0 cyan)
        if (!stealth) {
            drawAcceleratingFilamentParticles(
                canvas = canvas,
                horizonCx = horizonCx,
                horizonCy = horizonCy,
                halfSpan = halfSpan,
                abyssRx = abyssRx,
                tSec = tSec,
                suctionPhase = suctionPhase,
                threatLevel = activeThreat,
                tapWave = tapWave,
                voiceAmp = voiceAmp,
                glowFactor = glowFactor
            )
        }

        // 5. Violent Gravitational Shockwave Expanding from the Photon Ring on Tap
        if (!staticFrame && shockwaveAgeSec < SHOCKWAVE_DURATION_SEC) {
            val p = (shockwaveAgeSec / SHOCKWAVE_DURATION_SEC).coerceIn(0f, 1f)
            val ease = 1f - (1f - p).pow(2.35f)
            val fade = (1f - p).pow(1.22f)
            val ampBoost = 0.75f + 0.65f * activeThreat
            val waveRx = rimRx * (1.0f + (1.75f + 0.65f * activeThreat) * ease)
            val waveRy = rimRy * (1.0f + (1.85f + 0.70f * activeThreat) * ease)

            canvas.save()
            canvas.rotate(-14f, horizonCx, horizonCy)
            distortionRect.set(
                horizonCx - waveRx,
                horizonCy - waveRy,
                horizonCx + waveRx,
                horizonCy + waveRy
            )
            wavePaint.strokeWidth = max(2.2f, minDim * (0.017f + 0.012f * activeThreat) * (1f - 0.58f * p))
            wavePaint.color = withColorAlpha(
                lerpRgb(rimAmber, rimHighlight, 0.55f),
                (245f * fade * ampBoost.coerceAtMost(1.1f)).toInt().coerceIn(0, 255)
            )
            canvas.drawOval(distortionRect, wavePaint)

            val innerWaveRx = waveRx * 0.78f
            val innerWaveRy = waveRy * 0.78f
            distortionRect.set(
                horizonCx - innerWaveRx,
                horizonCy - innerWaveRy,
                horizonCx + innerWaveRx,
                horizonCy + innerWaveRy
            )
            wavePaint.strokeWidth = max(1.1f, minDim * (0.0085f + 0.0045f * activeThreat))
            wavePaint.color = withColorAlpha(
                lerpRgb(rimHighlight, Color.parseColor("#4CC9F0"), 0.28f),
                (212f * fade).toInt().coerceIn(0, 255)
            )
            canvas.drawOval(distortionRect, wavePaint)
            canvas.restore()
        }

        // 6. Discreet Battery Telemetry Arc
        if (state.isCharging || state.batteryLevelPercent <= 15) {
            val arcR = minDim * 0.455f
            batteryRect.set(cx - arcR, cy - arcR, cx + arcR, cy + arcR)
            val bColor = when {
                stealth && !state.isCharging -> StealthVisualPalette.COLOR_STEALTH_AMBER
                stealth -> StealthVisualPalette.COLOR_STEALTH_CYAN
                state.isCharging -> spec.telemetry.batteryChargingColor
                else -> spec.telemetry.batteryLowColor
            }
            val sweepDeg = 36f + (state.batteryLevelPercent / 100f) * 68f
            val baseA = if (state.isCharging) 74 + (44 * pulse).toInt() else 66 + (38 * pulse).toInt()
            batteryArcPaint.strokeWidth = max(1.4f, minDim * 0.0085f)
            batteryArcPaint.color = withColorAlpha(bColor, StealthVisualPalette.scaleAlpha(baseA, stealth))
            canvas.drawArc(batteryRect, 90f - sweepDeg * 0.5f, sweepDeg, false, batteryArcPaint)
        }
    }

    private fun currentShockwaveFactor(): Float {
        if (shockwaveAgeSec < 0f || shockwaveAgeSec >= SHOCKWAVE_DURATION_SEC) return 0f
        val p = (shockwaveAgeSec / SHOCKWAVE_DURATION_SEC).coerceIn(0f, 1f)
        return sin(p * PI.toFloat()).pow(0.68f) * (1f - p * 0.35f)
    }

    private fun drawUnstablePhotonRing(
        canvas: Canvas,
        horizonCx: Float,
        horizonCy: Float,
        rimRx: Float,
        rimRy: Float,
        minDim: Float,
        tSec: Float,
        pulse: Float,
        threatLevel: Float,
        tapWave: Float,
        voiceAmp: Float,
        suctionPhase: Float,
        glowFactor: Float,
        stealth: Boolean,
        staticFrame: Boolean,
        rimHighlight: Int
    ) {
        val expand = 1f + 0.015f * pulse + 0.032f * threatLevel + 0.055f * voiceAmp + 0.088f * tapWave
        val rx = rimRx * expand
        val ry = rimRy * expand
        val tremorAmp = if (staticFrame) 0f else (0.012f + 0.048f * threatLevel + 0.035f * tapWave)
        val freqTime = tSec * (2.6f + 7.5f * threatLevel)

        photonRingPath.reset()
        val steps = 64
        for (s in 0..steps) {
            val ang = (s / steps.toFloat()) * (2.0 * PI).toFloat()
            val tremor = if (tremorAmp > 0f) {
                val h1 = sin(ang * 5f + freqTime)
                val h2 = cos(ang * 9f - freqTime * 1.37f)
                val h3 = sin(ang * 14f + freqTime * 2.1f)
                1f + tremorAmp * (0.52f * h1 + 0.33f * h2 + 0.15f * h3)
            } else {
                1f
            }
            val px = horizonCx + cos(ang) * rx * tremor
            val py = horizonCy + sin(ang) * ry * tremor
            if (s == 0) photonRingPath.moveTo(px, py) else photonRingPath.lineTo(px, py)
        }
        photonRingPath.close()

        canvas.save()
        canvas.rotate(-14f, horizonCx, horizonCy)

        val rimSpinDeg = (suctionPhase * 220f) % 360f
        sweepMatrix.setRotate(rimSpinDeg, horizonCx, horizonCy)
        throatRimShader?.setLocalMatrix(sweepMatrix)

        // Outer soft photon halo
        throatRimPaint.shader = throatRimShader
        throatRimPaint.strokeWidth = max(2.2f, minDim * (0.014f + 0.014f * threatLevel + 0.012f * voiceAmp + 0.012f * tapWave))
        throatRimPaint.alpha = StealthVisualPalette.scaleAlpha(
            ((108f + 46f * pulse + 92f * threatLevel + 100f * voiceAmp + 65f * tapWave) * glowFactor)
                .toInt()
                .coerceIn(36, 255),
            stealth
        )
        canvas.drawPath(photonRingPath, throatRimPaint)

        // Razor-thin unstable incandescent photon core (#FFF3B0)
        throatRimPaint.shader = null
        throatRimPaint.color = withColorAlpha(
            lerpRgb(rimHighlight, Color.WHITE, 0.35f + 0.45f * threatLevel),
            StealthVisualPalette.scaleAlpha(
                ((138f + 98f * threatLevel + 72f * tapWave) * glowFactor).toInt().coerceIn(60, 255),
                stealth
            )
        )
        throatRimPaint.strokeWidth = max(1.1f, minDim * (0.0055f + 0.0045f * threatLevel + 0.005f * tapWave))
        canvas.drawPath(photonRingPath, throatRimPaint)

        canvas.restore()
    }

    private fun drawFallbackInwardPlasmaStreams(
        canvas: Canvas,
        horizonCx: Float,
        horizonCy: Float,
        halfSpan: Float,
        suctionPhase: Float,
        threatLevel: Float,
        rimHighlight: Int,
        rimAmber: Int,
        copperDust: Int,
        nebulaCyan: Int,
        tapWave: Float,
        voiceAmp: Float,
        glowFactor: Float
    ) {
        val streamCount = 6
        val steps = 16
        for (arm in 0 until streamCount) {
            val streamFlow = (suctionPhase * 0.55f + arm / streamCount.toFloat()) % 1f
            val fade = sin(streamFlow * PI.toFloat()).coerceIn(0f, 1f)
            val baseAngle = arm * ((2.0 * PI) / streamCount).toFloat() + suctionPhase * 1.45f
            val startR = halfSpan * (0.78f - streamFlow * 0.36f)
            val endR = halfSpan * (0.27f - streamFlow * 0.06f)

            spiralPath.reset()
            for (s in 0..steps) {
                val u = s / steps.toFloat()
                val r = startR + (endR - startR) * u
                val ang = baseAngle + u * (2.05f + 1.15f * threatLevel)
                val px = horizonCx + cos(ang) * r
                val py = horizonCy + sin(ang) * r * 0.84f
                if (s == 0) spiralPath.moveTo(px, py) else spiralPath.lineTo(px, py)
            }

            val color = when (arm % 3) {
                0 -> rimHighlight
                1 -> copperDust
                else -> lerpRgb(rimAmber, nebulaCyan, 0.35f)
            }
            val alpha = ((68f * fade + 46f * threatLevel * fade + 42f * tapWave + 36f * voiceAmp) * glowFactor)
                .toInt()
                .coerceIn(0, 195)
            fallbackSpiralPaint.strokeWidth = max(1.3f, halfSpan * (0.015f + 0.008f * threatLevel + 0.010f * tapWave))
            fallbackSpiralPaint.color = withColorAlpha(color, alpha)
            canvas.drawPath(spiralPath, fallbackSpiralPaint)
        }
    }

    /**
     * Renders 48 procedural stellar filaments (#FFB45C gold & #4CC9F0 cyan) that orbit lazily
     * near the outer rim and accelerate exponentially along an inward spiral until swallowed.
     */
    private fun drawAcceleratingFilamentParticles(
        canvas: Canvas,
        horizonCx: Float,
        horizonCy: Float,
        halfSpan: Float,
        abyssRx: Float,
        tSec: Float,
        suctionPhase: Float,
        threatLevel: Float,
        tapWave: Float,
        voiceAmp: Float,
        glowFactor: Float
    ) {
        val goldFilament = Color.parseColor("#FFB45C")
        val cyanFilament = Color.parseColor("#4CC9F0")
        val baseFlowRate = 0.24f + 0.56f * threatLevel + 0.22f * tapWave
        val captureRadius = abyssRx * 0.92f

        for (i in filamentParticles.indices) {
            val p = filamentParticles[i]
            val progress = (p.phase + suctionPhase * baseFlowRate * p.orbitSpeedMul) % 1f

            // Fade smoothly in at outer spawn rim, brighten during acceleration, vanish inside abyss
            val spawnFade = (progress / 0.14f).coerceIn(0f, 1f)
            val swallowFade = ((1f - progress) / 0.14f).coerceIn(0f, 1f)
            val envelope = spawnFade * swallowFade
            if (envelope <= 0.01f) continue

            // Slow outer orbit -> exponential inward radial drop + accelerating angular velocity
            val rOuter = halfSpan * p.outerRadialRatio
            val rNow = captureRadius + (rOuter - captureRadius) * (1f - progress.pow(1.62f))
            val accelBoost = (exp(progress * 2.45f) - 1f) * (1.25f + 1.65f * threatLevel)
            val angNow = p.angleRad + suctionPhase * 1.15f * p.orbitSpeedMul + accelBoost

            // Trailing point slightly behind along the spiral trajectory so particle streaks as a filament
            val trailDelta = 0.032f + 0.055f * progress + 0.042f * threatLevel
            val prevProgress = (progress - trailDelta).coerceAtLeast(0f)
            val rPrev = captureRadius + (rOuter - captureRadius) * (1f - prevProgress.pow(1.62f))
            val prevAccel = (exp(prevProgress * 2.45f) - 1f) * (1.25f + 1.65f * threatLevel)
            val angPrev = p.angleRad + suctionPhase * 1.15f * p.orbitSpeedMul + prevAccel

            val x1 = horizonCx + cos(angNow) * rNow
            val y1 = horizonCy + sin(angNow) * rNow * 0.86f
            val x0 = horizonCx + cos(angPrev) * rPrev
            val y0 = horizonCy + sin(angPrev) * rPrev * 0.86f

            val twinkle = 0.58f + 0.42f * sin(tSec * p.twinkleSpeed + p.phase * 6.283f)
            val alpha = ((175f * envelope * twinkle + 55f * threatLevel * envelope + 40f * tapWave + 32f * voiceAmp) * glowFactor)
                .toInt()
                .coerceIn(0, 250)
            if (alpha <= 4) continue

            val baseColor = if (p.isCyan) cyanFilament else goldFilament
            val strokeW = max(0.85f, halfSpan * 0.0085f * p.sizeScale * (0.75f + 0.65f * progress + 0.35f * threatLevel))

            filamentPaint.strokeWidth = strokeW
            filamentPaint.color = withColorAlpha(baseColor, (alpha * 0.82f).toInt().coerceIn(0, 255))
            canvas.drawLine(x0, y0, x1, y1, filamentPaint)

            particleCorePaint.color = withColorAlpha(lerpRgb(baseColor, Color.WHITE, 0.45f), alpha)
            canvas.drawCircle(x1, y1, strokeW * 0.72f, particleCorePaint)
        }
    }

    companion object {
        private const val PARTICLE_COUNT = 48
        private const val THREAT_DECAY_TAU_SEC = 1.62f
        private const val SHOCKWAVE_DURATION_SEC = 0.88f

        private const val AGSL_POLAR_SINGULARITY = """
            uniform shader uTex;
            uniform float2 uCenter;
            uniform float uRadius;
            uniform float uPhase;
            uniform float uThreatLevel;
            uniform float uTapPulse;

            half4 main(float2 fragCoord) {
                float2 rel = fragCoord - uCenter;
                float r = length(rel);
                float theta = atan(rel.y, rel.x);
                float normR = clamp(r / max(uRadius, 1.0), 0.0, 1.0);

                // Keep outer edges completely static while plasma & dust flow into the throat
                float funnelWeight = smoothstep(0.95, 0.21, normR) * smoothstep(0.05, 0.19, normR);

                // Gravitational lensing bend around the photon ring (amplified as threat rises)
                float lensBand = smoothstep(0.62, 0.16, normR) * smoothstep(0.06, 0.16, normR);
                float lensStrength = (0.032 + 0.078 * uThreatLevel + 0.065 * uTapPulse) * lensBand;
                float lensedR = r * (1.0 - lensStrength);

                // Dual-phase polar inward spiral advection
                float t0 = fract(uPhase);
                float t1 = fract(uPhase + 0.5);
                float blend = abs(t0 * 2.0 - 1.0);

                float swirlAmt = (0.50 + 0.62 * uThreatLevel + 0.45 * uTapPulse) * funnelWeight;
                float pullAmt = (0.075 + 0.085 * uThreatLevel + 0.060 * uTapPulse) * funnelWeight;

                float theta0 = theta + (t0 - 0.5) * swirlAmt;
                float r0 = lensedR * (1.0 + t0 * pullAmt);
                float2 uv0 = uCenter + float2(cos(theta0), sin(theta0)) * r0;

                float theta1 = theta + (t1 - 0.5) * swirlAmt;
                float r1 = lensedR * (1.0 + t1 * pullAmt);
                float2 uv1 = uCenter + float2(cos(theta1), sin(theta1)) * r1;

                half4 col0 = uTex.eval(uv0);
                half4 col1 = uTex.eval(uv1);
                return mix(col0, col1, half(blend));
            }
        """
    }
}
