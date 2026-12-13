package com.nossouniverso.launcher.ui.views

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BlendMode
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PointF
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RadialGradient
import android.graphics.RectF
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
 * Hybrid raster + procedural renderer for the built-in VÓRTICE NEBULOSA core skin.
 *
 * Uses the high-resolution reference artwork (R.drawable.core_skin_vortice_nebulosa) centered
 * across 88% of the component's useful area (with zero circular clipPath), pre-processed with
 * black-background luminance keying and a smooth radial outer alpha feather mask, composited via
 * BlendMode.SCREEN / PorterDuff.Mode.SCREEN so #000000 disappears cleanly over any wallpaper
 * while keeping the luminous violet, magenta, and cyan-blue spiral arms vivid and intact.
 *
 * Dynamic living overlays:
 * - Continuous smooth rotation (canvas.rotate) and subtle breathing pulsation (0.98f <-> 1.02f)
 * - Deep-blue stellar core (#00B4D8 -> #4CC9F0) pulsing softly in the dark center of the spiral
 * - Orbiting cyan & magenta microparticles drifting around the vortex
 * - Tap reaction: brief vortex spin acceleration + purple-cyan shockwave ring
 * - Voice command reaction: central blue stellar point expands and brightens with voiceAmplitude
 * - Automatic pause on onPause() via HilmCoreView's Choreographer simulation clock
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
        val tintKind: Int // 0 = cyan, 1 = magenta, 2 = stellar sky blue
    )

    private val cosmicParticles = List(30) { i ->
        NebulaParticleSeed(
            angleRad = i * 2.3999632f,
            radialRatio = 0.52f + ((i * 7) % 10) * 0.054f,
            orbitSpeedMul = 0.62f + (i % 5) * 0.16f,
            twinkleSpeed = 1.5f + (i % 4) * 0.55f,
            phase = (i * 0.163f) % 1f,
            sizeScale = 0.68f + (i % 4) * 0.24f,
            tintKind = when {
                i % 5 == 0 -> 2
                i % 2 == 0 -> 0
                else -> 1
            }
        )
    }

    private val sourceBitmap: Bitmap? = decodeSourceArtwork(context)
    private var processedVortexBitmap: Bitmap? = null
    private var processedTargetPx: Int = 0

    private val vortexDestRect = RectF()
    private val batteryRect = RectF()

    private val screenBitmapPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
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

    private var stellarCoreShader: RadialGradient? = null

    private var lastElapsedMs = -1f
    private var vortexSpinDeg = 0f

    override fun onSizeChanged(w: Int, h: Int, coreRect: RectF, currentSpec: CoreSkinSpec) {
        cachedHalf = -1f
        val targetPx = (min(w, h) * 0.88f).toInt().coerceAtLeast(32)
        ensureProcessedBitmap(targetPx)
    }

    override fun onSpecChanged(spec: CoreSkinSpec, coreRect: RectF) {
        cachedStellarOuter = 0
        lastElapsedMs = -1f
    }

    override fun getTelemetryAnchor(cx: Float, cy: Float, coreRect: RectF, outPoint: PointF) {
        // coreRect is ~0.505 * minDim, whereas the 88% vortex half-span is ~0.87 * coreRect.width()
        val coreR = coreRect.width() * 0.50f
        outPoint.set(cx + coreR * 1.24f, cy + coreR * 1.24f)
    }

    override fun getOrbitExclusionRadius(coreRect: RectF): Float {
        return coreRect.width() * 0.88f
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
     * Scales the high-res reference artwork outside onDraw() and computes a smooth radial alpha
     * feather mask + black-background transparency map so #000000 disappears cleanly over any
     * wallpaper while keeping the violet, magenta, and cyan-blue spiral wisps bright and uncut.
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
        val featherStart = 0.66f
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
    }

    private fun ensureStellarShader(
        cx: Float,
        cy: Float,
        half: Float,
        stellarInner: Int,
        stellarOuter: Int
    ) {
        if (cachedCx == cx &&
            cachedCy == cy &&
            cachedHalf == half &&
            cachedStellarInner == stellarInner &&
            cachedStellarOuter == stellarOuter
        ) {
            return
        }
        cachedCx = cx
        cachedCy = cy
        cachedHalf = half
        cachedStellarInner = stellarInner
        cachedStellarOuter = stellarOuter

        stellarCoreShader = RadialGradient(
            cx,
            cy,
            max(1f, half * 0.28f),
            intArrayOf(
                withColorAlpha(Color.WHITE, 235),
                withColorAlpha(stellarInner, 225),
                withColorAlpha(stellarOuter, 175),
                withColorAlpha(stellarOuter, 58),
                Color.TRANSPARENT
            ),
            floatArrayOf(0f, 0.20f, 0.48f, 0.78f, 1f),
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

        val targetPx = (minDim * 0.88f).toInt().coerceAtLeast(32)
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

        // 88% of component's useful area, zero circular clipPath
        val drawHalf = minDim * 0.44f
        vortexDestRect.set(cx - drawHalf, cy - drawHalf, cx + drawHalf, cy + drawHalf)

        ensureStellarShader(cx, cy, drawHalf, stellarInner, stellarOuter)

        // Tap burst: briefly accelerates vortex rotation & expands purple-cyan shockwave ring
        val tapElapsed = state.tapBurstElapsedMs
        val tapDurationMs = 820f
        val hasTapBurst = !staticFrame && tapElapsed >= 0f && tapElapsed < tapDurationMs
        val tapP = if (hasTapBurst) (tapElapsed / tapDurationMs).coerceIn(0f, 1f) else 0f
        val tapIntensity = if (hasTapBurst) sin(tapP * PI.toFloat()).pow(0.70f) else 0f

        if (!staticFrame) {
            if (lastElapsedMs < 0f || elapsedMs < lastElapsedMs) {
                lastElapsedMs = elapsedMs
            } else {
                val deltaMs = (elapsedMs - lastElapsedMs).coerceIn(0f, 100f)
                lastElapsedMs = elapsedMs
                val degPerMs = 360f / max(2200f, cfg.rotationPeriodMs)
                val spinBoostMul = 1f + 3.2f * tapIntensity
                vortexSpinDeg = (vortexSpinDeg + deltaMs * degPerMs * spinBoostMul) % 360f
            }
        }

        val stealthMul = if (stealth) StealthVisualPalette.GLOW_INTENSITY_FACTOR else 1f
        val glowFactor = spec.glowIntensity * state.customGlowFactor * stealthMul
        val voiceAmp = if (stealth) 0f else state.voiceAmplitude.coerceIn(0f, 1f)
        val tSec = elapsedMs / 1000f

        // Smooth scale pulsation strictly centered between 0.98f <-> 1.02f in idle
        val breathWave = if (staticFrame) {
            0f
        } else {
            sin((elapsedMs / max(1800f, spec.breathPeriodMs)) * (2.0 * PI).toFloat())
        }
        val breathScale = 1.0f + 0.02f * breathWave + 0.018f * tapIntensity
        val pressScale = if (state.isPressed && !hasTapBurst) 0.96f else 1f

        // 1. Rotating high-res reference Bitmap (88% useful area, black transparent via radial mask + SCREEN)
        canvas.save()
        canvas.scale(breathScale * pressScale, breathScale * pressScale, cx, cy)
        canvas.rotate(vortexSpinDeg, cx, cy)

        screenBitmapPaint.colorFilter = if (stealth) StealthVisualPalette.STEALTH_ICON_COLOR_FILTER else null
        screenBitmapPaint.alpha = if (stealth) 205 else 255
        canvas.drawBitmap(vortexBmp, null, vortexDestRect, screenBitmapPaint)
        canvas.restore()

        // 2. Deep-blue stellar core (#00B4D8 -> #4CC9F0) pulsing softly in center & expanding with voice
        val corePulsePeriod = max(1200f, cfg.corePulsePeriodMs)
        val coreWave = if (staticFrame) {
            0f
        } else {
            0.5f + 0.5f * sin((elapsedMs / corePulsePeriod) * (2.0 * PI).toFloat())
        }
        val starRadius = drawHalf * (0.20f + 0.045f * coreWave + 0.14f * voiceAmp + 0.06f * tapIntensity)
        val starAlpha = StealthVisualPalette.scaleAlpha(
            ((115f + 55f * coreWave + 135f * voiceAmp + 70f * tapIntensity) * glowFactor)
                .toInt()
                .coerceIn(40, 255),
            stealth
        )
        if (starAlpha > 3) {
            stellarCorePaint.shader = stellarCoreShader
            stellarCorePaint.alpha = starAlpha
            canvas.save()
            val starScale = starRadius / max(1f, drawHalf * 0.28f)
            canvas.scale(starScale, starScale, cx, cy)
            canvas.drawCircle(cx, cy, drawHalf * 0.28f, stellarCorePaint)
            canvas.restore()
            stellarCorePaint.shader = null
        }

        // Crisp radiant blue-white inner star highlight responding to voice volume
        val pinAlpha = StealthVisualPalette.scaleAlpha(
            ((130f + 55f * coreWave + 125f * voiceAmp) * glowFactor).toInt().coerceIn(50, 255),
            stealth
        )
        particlePaint.color = withColorAlpha(Color.WHITE, pinAlpha)
        canvas.drawCircle(cx, cy, max(2f, drawHalf * (0.022f + 0.020f * voiceAmp + 0.008f * coreWave)), particlePaint)

        // 3. Orbiting cyan & magenta microparticles around the nebula vortex
        if (!stealth && spec.particles.enabled && spec.particles.count > 0) {
            drawOrbitingNebulaParticles(
                canvas = canvas,
                cx = cx,
                cy = cy,
                half = drawHalf,
                tSec = tSec,
                vortexSpinDeg = vortexSpinDeg,
                cyan = cyan,
                magenta = magenta,
                stellarInner = stellarInner,
                tapIntensity = tapIntensity,
                voiceAmp = voiceAmp,
                glowFactor = glowFactor
            )
        }

        // 4. Purple-cyan shockwave ring on tap
        if (hasTapBurst) {
            val ease = 1f - (1f - tapP).pow(2.15f)
            val fade = (1f - tapP).pow(1.30f)
            val outerRingR = drawHalf * (0.26f + 0.72f * ease)
            waveRingPaint.strokeWidth = max(2.2f, minDim * 0.020f * (1f - 0.55f * tapP))
            waveRingPaint.color = withColorAlpha(
                lerpRgb(violet, cyan, 0.45f),
                (238f * fade).toInt().coerceIn(0, 255)
            )
            canvas.drawCircle(cx, cy, outerRingR, waveRingPaint)

            val innerRingR = drawHalf * (0.18f + 0.54f * ease)
            waveRingPaint.strokeWidth = max(1.1f, minDim * 0.009f)
            waveRingPaint.color = withColorAlpha(
                lerpRgb(magenta, cyan, 0.55f),
                (205f * fade).toInt().coerceIn(0, 255)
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

    private fun drawOrbitingNebulaParticles(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        half: Float,
        tSec: Float,
        vortexSpinDeg: Float,
        cyan: Int,
        magenta: Int,
        stellarInner: Int,
        tapIntensity: Float,
        voiceAmp: Float,
        glowFactor: Float
    ) {
        val baseRad = Math.toRadians(vortexSpinDeg.toDouble()).toFloat()
        for (i in cosmicParticles.indices) {
            val p = cosmicParticles[i]
            val twinkle = 0.44f + 0.56f * sin(tSec * p.twinkleSpeed + p.phase * 6.283f)
            val alpha = ((188f * twinkle + 52f * tapIntensity + 36f * voiceAmp) * glowFactor)
                .toInt()
                .coerceIn(16, 248)

            val ang = p.angleRad + baseRad * p.orbitSpeedMul
            val dist = half * (p.radialRatio + 0.032f * sin(tSec * 1.25f + p.phase * 6.283f))
            val px = cx + cos(ang) * dist
            val py = cy + sin(ang) * dist

            val color = when (p.tintKind) {
                1 -> magenta
                2 -> stellarInner
                else -> cyan
            }
            val rad = max(0.9f, half * 0.015f * p.sizeScale * (0.85f + 0.35f * twinkle))
            particlePaint.color = withColorAlpha(color, alpha)
            canvas.drawCircle(px, py, rad, particlePaint)
        }
    }

    companion object {
        private val STELLAR_DEEP_BLUE = Color.parseColor("#00B4D8")
        private val STELLAR_BRIGHT_CYAN = Color.parseColor("#4CC9F0")
    }
}
