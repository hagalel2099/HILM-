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
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Hybrid raster + AGSL RuntimeShader renderer for the built-in SINGULARIDADE ABISSAL core skin.
 *
 * Visual architecture (zero rigid disk rotation):
 * 1. Framing & Border Fusion (100% component width/height):
 *    Draws the high-res reference artwork across 100% of the component footprint inside an
 *    offscreen layer composited with BlendMode.SCREEN / PorterDuff.Mode.SCREEN and masked at the
 *    outer perimeter by a smooth RadialGradient + BlendMode.DST_IN / PorterDuff.Mode.DST_IN so
 *    no oval or square edge is ever visible over any wallpaper.
 * 2. Continuous Spiral Gravitational Suction:
 *    - API 33+: Uses an AGSL RuntimeShader performing seamless dual-phase swirl/suction advection
 *      around the abyss center so golden-copper plasma waves and cosmic nebula wisps continuously
 *      flow inward into the dark center while the outer border stays stationary.
 *    - API < 33 fallback: Keeps the raster artwork smoothly framed without rigid rotation and
 *      layers inward-spiraling procedural plasma currents and accretion streams over the funnel.
 * 3. Fixed & Deep Event Horizon:
 *    Draws an absolute-black (#000000) central ellipse with an incandescent white-gold inner rim
 *    (#FFF3B0 -> #FF9E00) on top of the shader center so the abyss remains sharp, deep, and fixed.
 * 4. Interactive Touch & Voice:
 *    Tap triggers an outward golden gravitational distortion wave and pulses the inner golden rim;
 *    voice commands intensify the golden throat glow proportionally to voiceAmplitude.
 */
internal class SingularidadeAbissalCoreRenderer(context: Context) : CoreRepresentationRenderer {
    override val rendererId: String = CoreRendererIds.SINGULARIDADE_ABISSAL_ENTITY
    override val usesOrbitalSystem: Boolean = false

    private data class StellarParticleSeed(
        val angleRad: Float,
        val radialRatio: Float,
        val orbitSpeedMul: Float,
        val twinkleSpeed: Float,
        val phase: Float,
        val sizeScale: Float,
        val tintKind: Int // 0 = white-gold, 1 = amber, 2 = cosmic cyan
    )

    private val stellarParticles = List(30) { i ->
        StellarParticleSeed(
            angleRad = i * 2.3999632f,
            radialRatio = 0.28f + ((i * 7) % 12) * 0.052f,
            orbitSpeedMul = 0.65f + (i % 5) * 0.18f,
            twinkleSpeed = 1.4f + (i % 4) * 0.5f,
            phase = (i * 0.173f) % 1f,
            sizeScale = 0.65f + (i % 4) * 0.24f,
            tintKind = when {
                i % 3 == 0 -> 2
                i % 2 == 0 -> 0
                else -> 1
            }
        )
    }

    private val sourceBitmap: Bitmap? = decodeSourceArtwork(context)
    private var processedVortexBitmap: Bitmap? = null
    private var processedTargetPx: Int = 0
    private var vortexBitmapShader: BitmapShader? = null
    private var runtimeSuctionShader: Any? = null // RuntimeShader on API 33+

    private val fullLayerRect = RectF()
    private val horizonRect = RectF()
    private val throatRect = RectF()
    private val distortionRect = RectF()
    private val batteryRect = RectF()
    private val spiralPath = Path()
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

    private val particlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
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

    init {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            runtimeSuctionShader = try {
                RuntimeShader(AGSL_GRAVITATIONAL_SUCTION)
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
    }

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

    /**
     * Scales the high-res reference artwork to 100% component size outside onDraw() and removes
     * pure #000000 black background via luminance keying so wallpaper shows cleanly underneath.
     * Outer boundary softness is enforced dynamically via RadialGradient + BlendMode.DST_IN.
     */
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

        // Radial DST_IN mask eliminating any oval or square border at the component extremities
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

        // Deep, sharp #000000 event horizon abyss gradient matching inner funnel
        horizonAbyssShader = RadialGradient(
            horizonCx,
            horizonCy,
            max(1f, horizonRx * 1.05f),
            intArrayOf(
                Color.BLACK,
                Color.BLACK,
                Color.argb(232, 0, 0, 0),
                Color.TRANSPARENT
            ),
            floatArrayOf(0f, 0.72f, 0.88f, 1f),
            Shader.TileMode.CLAMP
        )

        // Dynamic amber-gold glow radiating from the event horizon throat
        throatGlowShader = RadialGradient(
            horizonCx,
            horizonCy,
            max(1f, halfSpan * 0.52f),
            intArrayOf(
                Color.TRANSPARENT,
                withColorAlpha(rimAmber, 180),
                withColorAlpha(rimHighlight, 145),
                withColorAlpha(copperDust, 68),
                Color.TRANSPARENT
            ),
            floatArrayOf(0.24f, 0.48f, 0.68f, 0.86f, 1f),
            Shader.TileMode.CLAMP
        )

        throatRimShader = SweepGradient(
            horizonCx,
            horizonCy,
            intArrayOf(
                withColorAlpha(rimAmber, 195),
                withColorAlpha(rimHighlight, 240),
                withColorAlpha(Color.WHITE, 245),
                withColorAlpha(rimHighlight, 215),
                withColorAlpha(rimAmber, 175),
                withColorAlpha(nebulaCyan, 90),
                withColorAlpha(rimAmber, 195)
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

        // 100% of component width/height
        val halfSpan = minDim * 0.50f
        fullLayerRect.set(cx - halfSpan, cy - halfSpan, cx + halfSpan, cy + halfSpan)

        // Exact coordinates of the dark event horizon & golden throat inside the reference image
        val horizonCx = cx - minDim * 0.021f
        val horizonCy = cy - minDim * 0.055f
        val abyssRx = minDim * 0.100f
        val abyssRy = minDim * 0.082f
        val rimRx = minDim * 0.148f
        val rimRy = minDim * 0.118f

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

        // Tap reaction: gravitational distortion wave + inner golden ring pulse + suction surge
        val tapElapsed = state.tapBurstElapsedMs
        val tapDurationMs = 880f
        val hasTapBurst = !staticFrame && tapElapsed >= 0f && tapElapsed < tapDurationMs
        val tapP = if (hasTapBurst) (tapElapsed / tapDurationMs).coerceIn(0f, 1f) else 0f
        val tapWave = if (hasTapBurst) sin(tapP * PI.toFloat()).pow(0.70f) else 0f

        if (!staticFrame) {
            if (lastElapsedMs < 0f || elapsedMs < lastElapsedMs) {
                lastElapsedMs = elapsedMs
            } else {
                val deltaMs = (elapsedMs - lastElapsedMs).coerceIn(0f, 100f)
                lastElapsedMs = elapsedMs
                val cycleMs = max(2400f, cfg.suctionCyclePeriodMs)
                val speedMul = 1f + 1.85f * tapWave
                suctionPhase = (suctionPhase + (deltaMs / cycleMs) * speedMul) % 1000f
            }
        }

        val stealthMul = if (stealth) StealthVisualPalette.GLOW_INTENSITY_FACTOR else 1f
        val glowFactor = spec.glowIntensity * state.customGlowFactor * stealthMul
        val voiceAmp = if (stealth) 0f else state.voiceAmplitude.coerceIn(0f, 1f)
        val tSec = elapsedMs / 1000f

        // 1. 100% Framed Vortex with BlendMode.SCREEN + RadialGradient BlendMode.DST_IN + Spiral Suction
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
            agsl.setFloatUniform("uTapPulse", tapWave)

            vortexDrawPaint.shader = agsl
            canvas.drawRect(fullLayerRect, vortexDrawPaint)
            vortexDrawPaint.shader = null
        } else {
            // API < 33 fallback: keep base raster artwork stationary (zero rigid disk rotation)
            // and layer continuous inward-spiraling plasma currents flowing into the dark horizon
            vortexDrawPaint.shader = null
            canvas.drawBitmap(vortexBmp, null, fullLayerRect, vortexDrawPaint)

            if (!staticFrame) {
                drawFallbackInwardPlasmaStreams(
                    canvas = canvas,
                    horizonCx = horizonCx,
                    horizonCy = horizonCy,
                    halfSpan = halfSpan,
                    suctionPhase = suctionPhase,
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

        // Smooth RadialGradient DST_IN mask at outer perimeter to eliminate any oval/square edge
        dstInMaskPaint.shader = radialDstInShader
        canvas.drawRect(fullLayerRect, dstInMaskPaint)
        dstInMaskPaint.shader = null
        canvas.restore()

        // 2. Fixed & Deep Black Event Horizon Ellipse (#000000) centered over the abyss
        canvas.save()
        canvas.rotate(-14f, horizonCx, horizonCy)
        horizonRect.set(
            horizonCx - abyssRx,
            horizonCy - abyssRy,
            horizonCx + abyssRx,
            horizonCy + abyssRy
        )
        horizonAbyssPaint.shader = horizonAbyssShader
        canvas.drawOval(horizonRect, horizonAbyssPaint)
        horizonAbyssPaint.shader = null
        horizonAbyssPaint.color = Color.BLACK
        canvas.drawOval(
            horizonCx - abyssRx * 0.78f,
            horizonCy - abyssRy * 0.78f,
            horizonCx + abyssRx * 0.78f,
            horizonCy + abyssRy * 0.78f,
            horizonAbyssPaint
        )
        canvas.restore()

        // 3. Incandescent Golden-White Inner Throat Glow & Rim (#FFF3B0 -> #FF9E00) — Voice & Tap Reactive
        val throatGlowAlpha = StealthVisualPalette.scaleAlpha(
            ((84f + 48f * pulse + 148f * voiceAmp + 82f * tapWave) * glowFactor)
                .toInt()
                .coerceIn(28, 255),
            stealth
        )
        if (throatGlowAlpha > 3) {
            throatHaloPaint.shader = throatGlowShader
            throatHaloPaint.alpha = throatGlowAlpha
            val glowRadius = halfSpan * (0.44f + 0.085f * voiceAmp + 0.045f * pulse + 0.05f * tapWave)
            canvas.drawCircle(horizonCx, horizonCy, glowRadius, throatHaloPaint)
            throatHaloPaint.shader = null
        }

        canvas.save()
        canvas.rotate(-14f, horizonCx, horizonCy)
        val rimPulseExpand = 1f + 0.018f * pulse + 0.058f * voiceAmp + 0.095f * tapWave
        throatRect.set(
            horizonCx - rimRx * rimPulseExpand,
            horizonCy - rimRy * rimPulseExpand,
            horizonCx + rimRx * rimPulseExpand,
            horizonCy + rimRy * rimPulseExpand
        )
        val rimSpinDeg = (suctionPhase * 180f) % 360f
        sweepMatrix.setRotate(rimSpinDeg, horizonCx, horizonCy)
        throatRimShader?.setLocalMatrix(sweepMatrix)
        throatRimPaint.shader = throatRimShader
        throatRimPaint.strokeWidth = max(2.0f, minDim * (0.017f + 0.018f * voiceAmp + 0.014f * tapWave))
        throatRimPaint.alpha = StealthVisualPalette.scaleAlpha(
            ((126f + 56f * pulse + 130f * voiceAmp + 80f * tapWave) * glowFactor)
                .toInt()
                .coerceIn(40, 255),
            stealth
        )
        canvas.drawOval(throatRect, throatRimPaint)
        throatRimPaint.shader = null
        canvas.restore()

        // 4. Stellar Microparticles spiraling softly inward toward the horizon
        if (!stealth && spec.particles.enabled && spec.particles.count > 0) {
            drawInwardStellarParticles(
                canvas = canvas,
                horizonCx = horizonCx,
                horizonCy = horizonCy,
                halfSpan = halfSpan,
                tSec = tSec,
                suctionPhase = suctionPhase,
                rimHighlight = rimHighlight,
                rimAmber = rimAmber,
                nebulaCyan = nebulaCyan,
                tapWave = tapWave,
                voiceAmp = voiceAmp,
                glowFactor = glowFactor
            )
        }

        // 5. Golden Gravitational Distortion Wave pulsing outward from the inner golden ring on tap
        if (hasTapBurst) {
            val ease = 1f - (1f - tapP).pow(2.05f)
            val fade = (1f - tapP).pow(1.26f)
            val waveRx = rimRx * (1.0f + 1.85f * ease)
            val waveRy = rimRy * (1.0f + 1.95f * ease)

            canvas.save()
            canvas.rotate(-14f, horizonCx, horizonCy)
            distortionRect.set(
                horizonCx - waveRx,
                horizonCy - waveRy,
                horizonCx + waveRx,
                horizonCy + waveRy
            )
            wavePaint.strokeWidth = max(2.2f, minDim * 0.019f * (1f - 0.55f * tapP))
            wavePaint.color = withColorAlpha(
                lerpRgb(rimAmber, rimHighlight, 0.52f),
                (242f * fade).toInt().coerceIn(0, 255)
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
            wavePaint.strokeWidth = max(1.1f, minDim * 0.009f)
            wavePaint.color = withColorAlpha(
                lerpRgb(rimHighlight, nebulaCyan, 0.25f),
                (205f * fade).toInt().coerceIn(0, 255)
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

    private fun drawFallbackInwardPlasmaStreams(
        canvas: Canvas,
        horizonCx: Float,
        horizonCy: Float,
        halfSpan: Float,
        suctionPhase: Float,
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
            val startR = halfSpan * (0.76f - streamFlow * 0.34f)
            val endR = halfSpan * (0.28f - streamFlow * 0.06f)

            spiralPath.reset()
            for (s in 0..steps) {
                val u = s / steps.toFloat()
                val r = startR + (endR - startR) * u
                val ang = baseAngle + u * 2.15f
                val px = horizonCx + cos(ang) * r
                val py = horizonCy + sin(ang) * r * 0.84f
                if (s == 0) spiralPath.moveTo(px, py) else spiralPath.lineTo(px, py)
            }

            val color = when (arm % 3) {
                0 -> rimHighlight
                1 -> copperDust
                else -> lerpRgb(rimAmber, nebulaCyan, 0.35f)
            }
            val alpha = ((78f * fade + 42f * tapWave + 36f * voiceAmp) * glowFactor)
                .toInt()
                .coerceIn(0, 175)
            fallbackSpiralPaint.strokeWidth = max(1.3f, halfSpan * (0.016f + 0.010f * tapWave))
            fallbackSpiralPaint.color = withColorAlpha(color, alpha)
            canvas.drawPath(spiralPath, fallbackSpiralPaint)
        }
    }

    private fun drawInwardStellarParticles(
        canvas: Canvas,
        horizonCx: Float,
        horizonCy: Float,
        halfSpan: Float,
        tSec: Float,
        suctionPhase: Float,
        rimHighlight: Int,
        rimAmber: Int,
        nebulaCyan: Int,
        tapWave: Float,
        voiceAmp: Float,
        glowFactor: Float
    ) {
        val baseRad = suctionPhase * (2.0 * PI).toFloat() * 0.45f
        for (i in stellarParticles.indices) {
            val p = stellarParticles[i]
            val suctionProgress = (p.phase + suctionPhase * 0.28f * p.orbitSpeedMul) % 1f
            val sinkFade = sin(suctionProgress * PI.toFloat()).coerceIn(0f, 1f)
            val twinkle = 0.44f + 0.56f * sin(tSec * p.twinkleSpeed + p.phase * 6.283f)
            val alpha = ((195f * sinkFade * twinkle + 52f * tapWave + 42f * voiceAmp) * glowFactor)
                .toInt()
                .coerceIn(12, 248)

            val ang = p.angleRad + baseRad * p.orbitSpeedMul + suctionProgress * 1.35f
            val dist = halfSpan * (p.radialRatio * (1.08f - 0.56f * suctionProgress))
            val px = horizonCx + cos(ang) * dist
            val py = horizonCy + sin(ang) * dist * 0.88f

            val color = when (p.tintKind) {
                2 -> nebulaCyan
                1 -> rimAmber
                else -> rimHighlight
            }
            val rad = max(0.9f, halfSpan * 0.013f * p.sizeScale * (0.80f + 0.40f * twinkle))
            particlePaint.color = withColorAlpha(color, alpha)
            canvas.drawCircle(px, py, rad, particlePaint)
        }
    }

    companion object {
        private const val AGSL_GRAVITATIONAL_SUCTION = """
            uniform shader uTex;
            uniform float2 uCenter;
            uniform float uRadius;
            uniform float uPhase;
            uniform float uTapPulse;

            half4 main(float2 fragCoord) {
                float2 rel = fragCoord - uCenter;
                float dist = length(rel);
                float normR = clamp(dist / max(uRadius, 1.0), 0.0, 1.0);

                // Keep outer boundary completely stationary while funnel & plasma arms flow inward
                float funnelWeight = smoothstep(0.96, 0.22, normR) * smoothstep(0.05, 0.19, normR);

                // Dual-phase seamless advection for infinite inward gravitational suction
                float t0 = fract(uPhase);
                float t1 = fract(uPhase + 0.5);
                float blend = abs(t0 * 2.0 - 1.0);

                float swirlAmt = (0.58 + 0.42 * uTapPulse) * funnelWeight;
                float pullAmt = (0.085 + 0.055 * uTapPulse) * funnelWeight;

                float a0 = (t0 - 0.5) * swirlAmt;
                float s0 = sin(a0);
                float c0 = cos(a0);
                float2 rot0 = float2(rel.x * c0 - rel.y * s0, rel.x * s0 + rel.y * c0);
                float2 uv0 = uCenter + rot0 * (1.0 + t0 * pullAmt);

                float a1 = (t1 - 0.5) * swirlAmt;
                float s1 = sin(a1);
                float c1 = cos(a1);
                float2 rot1 = float2(rel.x * c1 - rel.y * s1, rel.x * s1 + rel.y * c1);
                float2 uv1 = uCenter + rot1 * (1.0 + t1 * pullAmt);

                half4 col0 = uTex.eval(uv0);
                half4 col1 = uTex.eval(uv1);
                return mix(col0, col1, half(blend));
            }
        """
    }
}
