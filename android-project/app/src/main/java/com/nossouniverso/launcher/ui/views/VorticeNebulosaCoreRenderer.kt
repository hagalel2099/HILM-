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
 * Hybrid raster + AGSL RuntimeShader renderer for the built-in VÓRTICE NEBULOSA core skin.
 *
 * Visual architecture (fluid cosmic whirlpool, zero rigid plate rotation):
 * 1. Smooth Edge Fusion:
 *    Draws the high-res reference artwork inside an offscreen BlendMode.SCREEN layer masked at
 *    the outer perimeter by a wide RadialGradient with BlendMode.DST_IN / PorterDuff.Mode.DST_IN,
 *    dissolving the purple, magenta, and cyan spiral tips seamlessly into any wallpaper.
 * 2. Fluid Spiral Swirl (RuntimeShader AGSL with non-rotating fallback):
 *    - API 33+: Uses an AGSL RuntimeShader performing continuous dual-phase vortex swirl & inward
 *      filament advection so magenta (#FF007F), violet (#9D4EDD), and cyan (#00F5D4) streams
 *      twist and flow smoothly toward the stellar center while outer borders remain anchored.
 *    - API < 33 fallback: Keeps the raster base stationary (no rigid disk rotation) and layers
 *      continuous inward-twisting procedural spiral filaments in magenta, violet, and cyan.
 * 3. Living Central Stellar Core (#4CC9F0):
 *    Fixed in the dark center of the spiral with organic multi-harmonic glow pulsing, delicate
 *    4- and 8-point stellar diffraction rays, and cosmic microparticles orbiting at varied speeds.
 * 4. Interactive Touch & Voice:
 *    Tap dispatches a radial magenta-cyan shockwave and momentarily accelerates the spiral flow;
 *    voice commands expand the central stellar point and its rays proportionally to voiceAmplitude.
 */
internal class VorticeNebulosaCoreRenderer(context: Context) : CoreRepresentationRenderer {
    override val rendererId: String = CoreRendererIds.VORTICE_NEBULOSA_ENTITY
    override val usesOrbitalSystem: Boolean = false

    private data class NebulaParticleSeed(
        val angleRad: Float,
        val radialRatio: Float,
        val orbitSpeedMul: Float,
        val twinkleSpeed: Float,
        val phase: Float,
        val sizeScale: Float,
        val tintKind: Int // 0 = cyan (#00F5D4), 1 = magenta (#FF007F), 2 = stellar (#4CC9F0), 3 = violet (#9D4EDD)
    )

    private val cosmicParticles = List(34) { i ->
        val radial = 0.26f + ((i * 7) % 13) * 0.048f
        // Inner particles orbit faster than outer wisps for authentic vortex shear
        val keplerianBias = 1.65f - radial * 0.95f
        val speedJitter = 0.72f + (i % 5) * 0.18f
        NebulaParticleSeed(
            angleRad = i * 2.3999632f,
            radialRatio = radial,
            orbitSpeedMul = (keplerianBias * speedJitter).coerceIn(0.45f, 2.05f),
            twinkleSpeed = 1.45f + (i % 4) * 0.55f,
            phase = (i * 0.157f) % 1f,
            sizeScale = 0.64f + (i % 4) * 0.24f,
            tintKind = when {
                i % 6 == 0 -> 2
                i % 4 == 1 -> 3
                i % 2 == 0 -> 0
                else -> 1
            }
        )
    }

    private val sourceBitmap: Bitmap? = decodeSourceArtwork(context)
    private var processedVortexBitmap: Bitmap? = null
    private var processedTargetPx: Int = 0
    private var vortexBitmapShader: BitmapShader? = null
    private var runtimeSwirlShader: Any? = null // RuntimeShader on API 33+

    private val vortexDestRect = RectF()
    private val batteryRect = RectF()
    private val spiralPath = Path()
    private val rayPath = Path()
    private val shaderLocalMatrix = Matrix()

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

    private val stellarCorePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            blendMode = BlendMode.SCREEN
        } else {
            @Suppress("DEPRECATION")
            xfermode = PorterDuffXfermode(PorterDuff.Mode.SCREEN)
        }
    }

    private val stellarRayPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            blendMode = BlendMode.SCREEN
        } else {
            @Suppress("DEPRECATION")
            xfermode = PorterDuffXfermode(PorterDuff.Mode.SCREEN)
        }
    }

    private val waveRingPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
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
    private var cachedStellarInner = 0
    private var cachedStellarOuter = 0

    private var radialDstInShader: RadialGradient? = null
    private var stellarCoreShader: RadialGradient? = null
    private var stellarRayShader: RadialGradient? = null

    private var lastElapsedMs = -1f
    private var flowPhase = 0f

    init {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            runtimeSwirlShader = try {
                RuntimeShader(AGSL_NEBULA_VORTEX_SWIRL)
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
        cachedStellarOuter = 0
        lastElapsedMs = -1f
    }

    override fun getTelemetryAnchor(cx: Float, cy: Float, coreRect: RectF, outPoint: PointF) {
        val coreR = coreRect.width() * 0.50f
        outPoint.set(cx + coreR * 1.26f, cy + coreR * 1.26f)
    }

    override fun getOrbitExclusionRadius(coreRect: RectF): Float {
        return coreRect.width() * 0.92f
    }

    private fun decodeSourceArtwork(context: Context): Bitmap? {
        return try {
            val opts = BitmapFactory.Options().apply {
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            BitmapFactory.decodeResource(
                context.resources,
                R.drawable.core_skin_vortice_nebulosa,
                opts
            )
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Scales the high-res reference artwork outside onDraw() and computes luminance keying so
     * pure #000000 disappears cleanly over any wallpaper while keeping violet, magenta, and cyan
     * filaments vivid. Outer perimeter smoothness is reinforced dynamically via DST_IN RadialGradient.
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
        val featherStart = 0.64f
        val featherEnd = 0.99f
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
                val energy = max(peak * 0.90f, luma)

                val lumAlpha = when {
                    energy <= 0.030f -> 0f
                    energy >= 0.30f -> 1f
                    else -> {
                        val u = (energy - 0.030f) / (0.30f - 0.030f)
                        (u * u * (3f - 2f * u)).pow(0.74f)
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
        halfSpan: Float,
        stellarInner: Int,
        stellarOuter: Int
    ) {
        if (cachedCx == cx &&
            cachedCy == cy &&
            cachedHalf == halfSpan &&
            cachedStellarInner == stellarInner &&
            cachedStellarOuter == stellarOuter
        ) {
            return
        }
        cachedCx = cx
        cachedCy = cy
        cachedHalf = halfSpan
        cachedStellarInner = stellarInner
        cachedStellarOuter = stellarOuter

        // Ultra-smooth RadialGradient DST_IN mask dissolving outer purple/cyan arm tips cleanly
        radialDstInShader = RadialGradient(
            cx,
            cy,
            max(1f, halfSpan * 0.99f),
            intArrayOf(
                Color.WHITE,
                Color.WHITE,
                Color.argb(200, 255, 255, 255),
                Color.argb(98, 255, 255, 255),
                Color.argb(24, 255, 255, 255),
                Color.TRANSPARENT
            ),
            floatArrayOf(0f, 0.46f, 0.68f, 0.84f, 0.94f, 1f),
            Shader.TileMode.CLAMP
        )

        stellarCoreShader = RadialGradient(
            cx,
            cy,
            max(1f, halfSpan * 0.28f),
            intArrayOf(
                withColorAlpha(Color.WHITE, 240),
                withColorAlpha(stellarInner, 232),
                withColorAlpha(stellarOuter, 178),
                withColorAlpha(stellarOuter, 56),
                Color.TRANSPARENT
            ),
            floatArrayOf(0f, 0.20f, 0.48f, 0.78f, 1f),
            Shader.TileMode.CLAMP
        )

        stellarRayShader = RadialGradient(
            cx,
            cy,
            max(1f, halfSpan * 0.30f),
            intArrayOf(
                withColorAlpha(Color.WHITE, 230),
                withColorAlpha(stellarInner, 185),
                withColorAlpha(stellarOuter, 85),
                Color.TRANSPARENT
            ),
            floatArrayOf(0f, 0.22f, 0.58f, 1f),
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
        val cfg = spec.vorticeNebulosaBodyOrDefault()

        val targetPx = minDim.toInt().coerceAtLeast(32)
        if (processedVortexBitmap == null || processedTargetPx != targetPx) {
            ensureProcessedBitmap(targetPx)
        }
        val vortexBmp = processedVortexBitmap ?: return

        val violet = when {
            stealth -> StealthVisualPalette.COLOR_STEALTH_CYAN_DIM
            state.customAccentEnabled -> state.customPrimaryColor
            else -> cfg.violetColor
        }
        val magenta = when {
            stealth -> StealthVisualPalette.COLOR_STEALTH_CYAN
            state.customAccentEnabled -> state.customSecondaryColor
            else -> cfg.magentaColor
        }
        val cyan = when {
            stealth -> StealthVisualPalette.COLOR_STEALTH_CYAN_SOFT
            state.customAccentEnabled -> lerpRgb(state.customPrimaryColor, Color.WHITE, 0.35f)
            else -> cfg.cyanSparkColor
        }

        val stellarOuter = when {
            stealth -> StealthVisualPalette.COLOR_STEALTH_CYAN
            state.customAccentEnabled -> lerpRgb(state.customPrimaryColor, state.customSecondaryColor, 0.35f)
            else -> STELLAR_DEEP_BLUE
        }
        val stellarInner = when {
            stealth -> StealthVisualPalette.COLOR_STEALTH_CYAN_SOFT
            state.customAccentEnabled -> lerpRgb(state.customPrimaryColor, Color.WHITE, 0.55f)
            else -> STELLAR_BRIGHT_CYAN
        }

        // Full component area paired with wide RadialGradient DST_IN dissolution for zero hard limits
        val halfSpan = minDim * 0.50f
        vortexDestRect.set(cx - halfSpan, cy - halfSpan, cx + halfSpan, cy + halfSpan)

        ensureShaders(cx, cy, halfSpan, stellarInner, stellarOuter)

        // Tap burst: momentarily accelerates spiral vortex flow & emits a magenta-cyan shockwave
        val tapElapsed = state.tapBurstElapsedMs
        val tapDurationMs = 860f
        val hasTapBurst = !staticFrame && tapElapsed >= 0f && tapElapsed < tapDurationMs
        val tapP = if (hasTapBurst) (tapElapsed / tapDurationMs).coerceIn(0f, 1f) else 0f
        val tapIntensity = if (hasTapBurst) sin(tapP * PI.toFloat()).pow(0.70f) else 0f

        if (!staticFrame) {
            if (lastElapsedMs < 0f || elapsedMs < lastElapsedMs) {
                lastElapsedMs = elapsedMs
            } else {
                val deltaMs = (elapsedMs - lastElapsedMs).coerceIn(0f, 100f)
                lastElapsedMs = elapsedMs
                val flowCycleMs = max(2400f, cfg.rotationPeriodMs * 0.68f)
                val speedBoostMul = 1f + 2.65f * tapIntensity
                flowPhase = (flowPhase + (deltaMs / flowCycleMs) * speedBoostMul) % 1000f
            }
        }

        val stealthMul = if (stealth) StealthVisualPalette.GLOW_INTENSITY_FACTOR else 1f
        val glowFactor = spec.glowIntensity * state.customGlowFactor * stealthMul
        val voiceAmp = if (stealth) 0f else state.voiceAmplitude.coerceIn(0f, 1f)
        val tSec = elapsedMs / 1000f

        // Smooth organic breathing scale (no rigid 2D plate rotation)
        val breathWave = if (staticFrame) {
            0f
        } else {
            sin((elapsedMs / max(1800f, spec.breathPeriodMs)) * (2.0 * PI).toFloat())
        }
        val breathScale = 1.0f + 0.018f * breathWave + 0.016f * tapIntensity
        val pressScale = if (state.isPressed && !hasTapBurst) 0.96f else 1f

        // 1. Fluid Spiral Vortex Layer (BlendMode.SCREEN + RadialGradient BlendMode.DST_IN + Swirl Shader)
        screenLayerPaint.alpha = if (stealth) 205 else 255
        canvas.saveLayer(vortexDestRect, screenLayerPaint)
        canvas.save()
        canvas.scale(breathScale * pressScale, breathScale * pressScale, cx, cy)

        vortexDrawPaint.colorFilter = if (stealth) StealthVisualPalette.STEALTH_ICON_COLOR_FILTER else null
        val agsl = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !staticFrame) {
            runtimeSwirlShader as? RuntimeShader
        } else {
            null
        }
        val bmpShader = vortexBitmapShader
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && agsl != null && bmpShader != null) {
            shaderLocalMatrix.setScale(
                vortexDestRect.width() / max(1f, vortexBmp.width.toFloat()),
                vortexDestRect.height() / max(1f, vortexBmp.height.toFloat())
            )
            shaderLocalMatrix.postTranslate(vortexDestRect.left, vortexDestRect.top)
            bmpShader.setLocalMatrix(shaderLocalMatrix)

            agsl.setInputShader("uTex", bmpShader)
            agsl.setFloatUniform("uCenter", cx, cy)
            agsl.setFloatUniform("uRadius", halfSpan)
            agsl.setFloatUniform("uPhase", flowPhase)
            agsl.setFloatUniform("uTapPulse", tapIntensity)

            vortexDrawPaint.shader = agsl
            canvas.drawRect(vortexDestRect, vortexDrawPaint)
            vortexDrawPaint.shader = null
        } else {
            // API < 33 fallback: keep base artwork stationary (zero rigid plate rotation) and
            // layer continuous inward-twisting spiral filaments in magenta, violet & cyan
            vortexDrawPaint.shader = null
            canvas.drawBitmap(vortexBmp, null, vortexDestRect, vortexDrawPaint)

            if (!staticFrame) {
                drawFallbackFluidSpiralFilaments(
                    canvas = canvas,
                    cx = cx,
                    cy = cy,
                    halfSpan = halfSpan,
                    flowPhase = flowPhase,
                    magenta = magenta,
                    violet = violet,
                    cyan = cyan,
                    tapIntensity = tapIntensity,
                    voiceAmp = voiceAmp,
                    glowFactor = glowFactor
                )
            }
        }
        canvas.restore()

        // Smooth RadialGradient DST_IN mask at outer perimeter for zero visible rotation edge
        dstInMaskPaint.shader = radialDstInShader
        canvas.drawRect(vortexDestRect, dstInMaskPaint)
        dstInMaskPaint.shader = null
        canvas.restore()

        // 2. Living Central Stellar Point (#4CC9F0) fixed in dark center with organic glow & stellar rays
        val corePulsePeriod = max(1200f, cfg.corePulsePeriodMs)
        val coreWave = if (staticFrame) {
            0.35f
        } else {
            val primary = sin((elapsedMs / corePulsePeriod) * (2.0 * PI).toFloat())
            val harmonic = sin((elapsedMs / (corePulsePeriod * 0.43f)) * (2.0 * PI).toFloat() + 0.9f)
            (0.50f + 0.34f * primary + 0.16f * harmonic).coerceIn(0f, 1f)
        }

        val voiceExpand = 0.20f * voiceAmp
        val starRadius = halfSpan * (0.18f + 0.048f * coreWave + voiceExpand + 0.055f * tapIntensity)
        val starAlpha = StealthVisualPalette.scaleAlpha(
            ((118f + 62f * coreWave + 135f * voiceAmp + 68f * tapIntensity) * glowFactor)
                .toInt()
                .coerceIn(45, 255),
            stealth
        )
        if (starAlpha > 3) {
            stellarCorePaint.shader = stellarCoreShader
            stellarCorePaint.alpha = starAlpha
            canvas.save()
            val starScale = starRadius / max(1f, halfSpan * 0.28f)
            canvas.scale(starScale, starScale, cx, cy)
            canvas.drawCircle(cx, cy, halfSpan * 0.28f, stellarCorePaint)
            canvas.restore()
            stellarCorePaint.shader = null
        }

        // Subtle stellar diffraction rays radiating from fixed #4CC9F0 center (voice & pulse reactive)
        drawCentralStellarRays(
            canvas = canvas,
            cx = cx,
            cy = cy,
            halfSpan = halfSpan,
            coreWave = coreWave,
            voiceAmp = voiceAmp,
            tapIntensity = tapIntensity,
            glowFactor = glowFactor,
            stealth = stealth,
            tSec = tSec,
            staticFrame = staticFrame
        )

        // Crisp radiant blue-white inner stellar core responding smoothly to voice volume
        val pinAlpha = StealthVisualPalette.scaleAlpha(
            ((140f + 58f * coreWave + 115f * voiceAmp) * glowFactor).toInt().coerceIn(55, 255),
            stealth
        )
        particlePaint.color = withColorAlpha(Color.WHITE, pinAlpha)
        canvas.drawCircle(
            cx,
            cy,
            max(2f, halfSpan * (0.020f + 0.026f * voiceAmp + 0.009f * coreWave)),
            particlePaint
        )

        // 3. Cosmic Microparticles orbiting at varied speeds around the spiral
        if (!stealth && spec.particles.enabled && spec.particles.count > 0) {
            drawOrbitingNebulaParticles(
                canvas = canvas,
                cx = cx,
                cy = cy,
                halfSpan = halfSpan,
                tSec = tSec,
                flowPhase = flowPhase,
                cyan = cyan,
                magenta = magenta,
                violet = violet,
                stellarInner = stellarInner,
                tapIntensity = tapIntensity,
                voiceAmp = voiceAmp,
                glowFactor = glowFactor
            )
        }

        // 4. Radial Magenta-Cyan Shockwave on Tap
        if (hasTapBurst) {
            val ease = 1f - (1f - tapP).pow(2.10f)
            val fade = (1f - tapP).pow(1.28f)
            val outerRingR = halfSpan * (0.18f + 0.72f * ease)
            waveRingPaint.strokeWidth = max(2.2f, minDim * 0.020f * (1f - 0.52f * tapP))
            waveRingPaint.color = withColorAlpha(
                lerpRgb(magenta, cyan, 0.38f),
                (240f * fade).toInt().coerceIn(0, 255)
            )
            canvas.drawCircle(cx, cy, outerRingR, waveRingPaint)

            val innerRingR = halfSpan * (0.12f + 0.56f * ease)
            waveRingPaint.strokeWidth = max(1.2f, minDim * 0.010f)
            waveRingPaint.color = withColorAlpha(
                lerpRgb(cyan, magenta, 0.28f),
                (210f * fade).toInt().coerceIn(0, 255)
            )
            canvas.drawCircle(cx, cy, innerRingR, waveRingPaint)
        }

        // 5. Discreet Battery Telemetry Arc
        if (state.isCharging || state.batteryLevelPercent <= 15) {
            val arcR = minDim * 0.445f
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

    private fun drawCentralStellarRays(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        halfSpan: Float,
        coreWave: Float,
        voiceAmp: Float,
        tapIntensity: Float,
        glowFactor: Float,
        stealth: Boolean,
        tSec: Float,
        staticFrame: Boolean
    ) {
        val rayAlpha = StealthVisualPalette.scaleAlpha(
            ((86f + 56f * coreWave + 122f * voiceAmp + 52f * tapIntensity) * glowFactor)
                .toInt()
                .coerceIn(24, 245),
            stealth
        )
        if (rayAlpha <= 4) return

        val baseLen = halfSpan * (0.145f + 0.042f * coreWave + 0.135f * voiceAmp + 0.038f * tapIntensity)
        val rayThickness = max(1.4f, halfSpan * (0.011f + 0.009f * voiceAmp + 0.003f * coreWave))
        val subtleShimmerDeg = if (staticFrame) 0f else sin(tSec * 0.85f) * 3.5f

        stellarRayPaint.shader = stellarRayShader
        stellarRayPaint.alpha = rayAlpha

        // Primary 4 slender diffraction spikes
        canvas.save()
        canvas.rotate(subtleShimmerDeg, cx, cy)
        buildFourRayStarPath(cx, cy, baseLen, rayThickness)
        canvas.drawPath(rayPath, stellarRayPaint)

        // Secondary 4 diagonal softer spikes
        canvas.rotate(45f, cx, cy)
        stellarRayPaint.alpha = (rayAlpha * 0.56f).toInt().coerceIn(0, 255)
        buildFourRayStarPath(cx, cy, baseLen * 0.64f, rayThickness * 0.78f)
        canvas.drawPath(rayPath, stellarRayPaint)
        canvas.restore()

        stellarRayPaint.shader = null
    }

    private fun buildFourRayStarPath(cx: Float, cy: Float, armLen: Float, waist: Float) {
        rayPath.reset()
        rayPath.moveTo(cx, cy - armLen)
        rayPath.lineTo(cx + waist, cy - waist)
        rayPath.lineTo(cx + armLen, cy)
        rayPath.lineTo(cx + waist, cy + waist)
        rayPath.lineTo(cx, cy + armLen)
        rayPath.lineTo(cx - waist, cy + waist)
        rayPath.lineTo(cx - armLen, cy)
        rayPath.lineTo(cx - waist, cy - waist)
        rayPath.close()
    }

    private fun drawFallbackFluidSpiralFilaments(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        halfSpan: Float,
        flowPhase: Float,
        magenta: Int,
        violet: Int,
        cyan: Int,
        tapIntensity: Float,
        voiceAmp: Float,
        glowFactor: Float
    ) {
        val streamCount = 8
        val steps = 16
        for (arm in 0 until streamCount) {
            val streamFlow = (flowPhase * 0.52f + arm / streamCount.toFloat()) % 1f
            val fade = sin(streamFlow * PI.toFloat()).coerceIn(0f, 1f)
            val baseAngle = arm * ((2.0 * PI) / streamCount).toFloat() + flowPhase * 1.65f
            val startR = halfSpan * (0.76f - streamFlow * 0.34f)
            val endR = halfSpan * (0.24f - streamFlow * 0.06f)

            spiralPath.reset()
            for (s in 0..steps) {
                val u = s / steps.toFloat()
                val r = startR + (endR - startR) * u
                val ang = baseAngle + u * 2.25f
                val px = cx + cos(ang) * r
                val py = cy + sin(ang) * r
                if (s == 0) spiralPath.moveTo(px, py) else spiralPath.lineTo(px, py)
            }

            val color = when (arm % 3) {
                0 -> magenta
                1 -> violet
                else -> cyan
            }
            val alpha = ((74f * fade + 44f * tapIntensity + 34f * voiceAmp) * glowFactor)
                .toInt()
                .coerceIn(0, 175)
            fallbackSpiralPaint.strokeWidth = max(1.3f, halfSpan * (0.015f + 0.010f * tapIntensity))
            fallbackSpiralPaint.color = withColorAlpha(color, alpha)
            canvas.drawPath(spiralPath, fallbackSpiralPaint)
        }
    }

    private fun drawOrbitingNebulaParticles(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        halfSpan: Float,
        tSec: Float,
        flowPhase: Float,
        cyan: Int,
        magenta: Int,
        violet: Int,
        stellarInner: Int,
        tapIntensity: Float,
        voiceAmp: Float,
        glowFactor: Float
    ) {
        val baseRad = flowPhase * (2.0 * PI).toFloat() * 0.42f
        for (i in cosmicParticles.indices) {
            val p = cosmicParticles[i]
            val twinkle = 0.42f + 0.58f * sin(tSec * p.twinkleSpeed + p.phase * 6.283f)
            val alpha = ((190f * twinkle + 56f * tapIntensity + 40f * voiceAmp) * glowFactor)
                .toInt()
                .coerceIn(14, 248)

            val ang = p.angleRad + baseRad * p.orbitSpeedMul
            val radialBreath = 0.028f * sin(tSec * 1.15f + p.phase * 6.283f)
            val dist = halfSpan * (p.radialRatio + radialBreath)
            val px = cx + cos(ang) * dist
            val py = cy + sin(ang) * dist

            val color = when (p.tintKind) {
                1 -> magenta
                2 -> stellarInner
                3 -> violet
                else -> cyan
            }
            val rad = max(0.9f, halfSpan * 0.014f * p.sizeScale * (0.84f + 0.36f * twinkle))
            particlePaint.color = withColorAlpha(color, alpha)
            canvas.drawCircle(px, py, rad, particlePaint)
        }
    }

    companion object {
        private val STELLAR_DEEP_BLUE = Color.parseColor("#00B4D8")
        private val STELLAR_BRIGHT_CYAN = Color.parseColor("#4CC9F0")

        private const val AGSL_NEBULA_VORTEX_SWIRL = """
            uniform shader uTex;
            uniform float2 uCenter;
            uniform float uRadius;
            uniform float uPhase;
            uniform float uTapPulse;

            half4 main(float2 fragCoord) {
                float2 rel = fragCoord - uCenter;
                float dist = length(rel);
                float normR = clamp(dist / max(uRadius, 1.0), 0.0, 1.0);

                // Keep outer spiral tips anchored while twisting and drawing inner filaments toward the center
                float vortexWeight = smoothstep(0.95, 0.24, normR) * smoothstep(0.03, 0.14, normR);

                // Dual-phase seamless advection for infinite fluid swirl without plate rotation
                float t0 = fract(uPhase);
                float t1 = fract(uPhase + 0.5);
                float blend = abs(t0 * 2.0 - 1.0);

                // Stronger angular shear near the bright ring than outer wisps -> true liquid whirlpool
                float shearProfile = 1.32 - 0.52 * normR;
                float swirlAmt = (0.72 + 0.50 * uTapPulse) * vortexWeight * shearProfile;
                float pullAmt = (0.095 + 0.065 * uTapPulse) * vortexWeight;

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
