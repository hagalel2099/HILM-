package com.nossouniverso.launcher.ui.views

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BlendMode
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.PointF
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RadialGradient
import android.graphics.RectF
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
 * Hybrid raster + procedural renderer for the built-in SINGULARIDADE ABISSAL core skin.
 *
 * Uses the high-resolution reference artwork (R.drawable.core_skin_singularidade_abissal)
 * pre-processed with black-background luminance keying and a smooth radial outer alpha feather
 * mask, composited via BlendMode.SCREEN / PorterDuff.Mode.SCREEN across 88% of the component's
 * useful area (with zero circular clipPath), animated with continuous rotation, subtle breathing
 * scale (0.98f <-> 1.02f), dynamic pulsing amber-gold inner throat glow, orbiting stellar
 * microparticles, golden gravitational distortion shockwave on tap, and voice-reactive throat glow.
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

    private val stellarParticles = List(28) { i ->
        StellarParticleSeed(
            angleRad = i * 2.3999632f,
            radialRatio = 0.56f + ((i * 7) % 10) * 0.056f,
            orbitSpeedMul = 0.55f + (i % 5) * 0.16f,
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

    private val vortexDestRect = RectF()
    private val throatRect = RectF()
    private val distortionRect = RectF()
    private val batteryRect = RectF()
    private val sweepMatrix = Matrix()

    private val screenBitmapPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            blendMode = BlendMode.SCREEN
        } else {
            @Suppress("DEPRECATION")
            xfermode = PorterDuffXfermode(PorterDuff.Mode.SCREEN)
        }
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
    private var cachedCyan = 0

    private var throatGlowShader: RadialGradient? = null
    private var throatRimShader: SweepGradient? = null

    private var lastElapsedMs = -1f
    private var vortexSpinDeg = 0f

    override fun onSizeChanged(w: Int, h: Int, coreRect: RectF, currentSpec: CoreSkinSpec) {
        cachedHalf = -1f
        val targetPx = (min(w, h) * 0.88f).toInt().coerceAtLeast(32)
        ensureProcessedBitmap(targetPx)
    }

    override fun onSpecChanged(spec: CoreSkinSpec, coreRect: RectF) {
        cachedAmber = 0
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
                R.drawable.core_skin_singularidade_abissal,
                opts
            )
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Scales the high-res reference artwork outside onDraw() and computes a smooth radial alpha
     * feather mask + black-background transparency map so #000000 disappears cleanly over any
     * wallpaper while keeping the luminous golden vortex and cosmic-blue nebula vivid and uncut.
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
                val energy = max(peak * 0.88f, luma)

                val lumAlpha = when {
                    energy <= 0.032f -> 0f
                    energy >= 0.34f -> 1f
                    else -> {
                        val u = (energy - 0.032f) / (0.34f - 0.032f)
                        (u * u * (3f - 2f * u)).pow(0.76f)
                    }
                }

                val finalAlpha = (255f * radialMask * lumAlpha).toInt().coerceIn(0, 255)
                if (finalAlpha <= 1) {
                    pixels[rowOffset + x] = 0
                } else {
                    // Preserve chroma vibrancy in translucent nebula wisps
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

    private fun ensureThroatShaders(
        throatCx: Float,
        throatCy: Float,
        half: Float,
        rimHighlight: Int,
        rimAmber: Int,
        nebulaCyan: Int
    ) {
        if (cachedCx == throatCx &&
            cachedCy == throatCy &&
            cachedHalf == half &&
            cachedAmber == rimAmber &&
            cachedHighlight == rimHighlight &&
            cachedCyan == nebulaCyan
        ) {
            return
        }
        cachedCx = throatCx
        cachedCy = throatCy
        cachedHalf = half
        cachedAmber = rimAmber
        cachedHighlight = rimHighlight
        cachedCyan = nebulaCyan

        throatGlowShader = RadialGradient(
            throatCx,
            throatCy,
            max(1f, half * 0.56f),
            intArrayOf(
                Color.TRANSPARENT,
                withColorAlpha(rimAmber, 165),
                withColorAlpha(rimHighlight, 130),
                withColorAlpha(rimAmber, 55),
                Color.TRANSPARENT
            ),
            floatArrayOf(0.28f, 0.54f, 0.72f, 0.88f, 1f),
            Shader.TileMode.CLAMP
        )

        throatRimShader = SweepGradient(
            throatCx,
            throatCy,
            intArrayOf(
                withColorAlpha(rimAmber, 175),
                withColorAlpha(rimHighlight, 225),
                withColorAlpha(Color.WHITE, 235),
                withColorAlpha(rimHighlight, 200),
                withColorAlpha(rimAmber, 150),
                withColorAlpha(nebulaCyan, 95),
                withColorAlpha(rimAmber, 175)
            ),
            floatArrayOf(0f, 0.18f, 0.34f, 0.48f, 0.68f, 0.84f, 1f)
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

        val targetPx = (minDim * 0.88f).toInt().coerceAtLeast(32)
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
        val nebulaCyan = when {
            stealth -> StealthVisualPalette.COLOR_STEALTH_CYAN
            state.customAccentEnabled -> state.customSecondaryColor
            else -> cfg.nebulaCyanColor
        }

        // 88% of component's useful area, zero circular clipPath
        val drawHalf = minDim * 0.44f
        vortexDestRect.set(cx - drawHalf, cy - drawHalf, cx + drawHalf, cy + drawHalf)

        // Exact alignment with the tilted inner golden throat of the reference image
        val throatCx = cx - drawHalf * 0.03f
        val throatCy = cy - drawHalf * 0.12f
        val throatRx = drawHalf * 0.38f
        val throatRy = drawHalf * 0.30f

        ensureThroatShaders(throatCx, throatCy, drawHalf, rimHighlight, rimAmber, nebulaCyan)

        // Tap reaction: gravitational distortion shockwave + gentle spin surge
        val tapElapsed = state.tapBurstElapsedMs
        val tapDurationMs = 860f
        val hasTapBurst = !staticFrame && tapElapsed >= 0f && tapElapsed < tapDurationMs
        val tapP = if (hasTapBurst) (tapElapsed / tapDurationMs).coerceIn(0f, 1f) else 0f
        val tapWave = if (hasTapBurst) sin(tapP * PI.toFloat()).pow(0.70f) else 0f

        if (!staticFrame) {
            if (lastElapsedMs < 0f || elapsedMs < lastElapsedMs) {
                lastElapsedMs = elapsedMs
            } else {
                val deltaMs = (elapsedMs - lastElapsedMs).coerceIn(0f, 100f)
                lastElapsedMs = elapsedMs
                val degPerMs = 360f / max(3200f, cfg.rotationPeriodMs)
                val speedFactor = 1f + 1.85f * tapWave
                vortexSpinDeg = (vortexSpinDeg + deltaMs * degPerMs * speedFactor) % 360f
            }
        }

        val stealthMul = if (stealth) StealthVisualPalette.GLOW_INTENSITY_FACTOR else 1f
        val glowFactor = spec.glowIntensity * state.customGlowFactor * stealthMul
        val voiceAmp = if (stealth) 0f else state.voiceAmplitude.coerceIn(0f, 1f)
        val tSec = elapsedMs / 1000f

        // Smooth breathing scale strictly centered between 0.98f <-> 1.02f in idle
        val breathWave = if (staticFrame) {
            0f
        } else {
            sin((elapsedMs / max(1800f, spec.breathPeriodMs)) * (2.0 * PI).toFloat())
        }
        val breathScale = 1.0f + 0.02f * breathWave + 0.018f * tapWave
        val pressScale = if (state.isPressed && !hasTapBurst) 0.965f else 1f

        // 1. Rotating high-res reference Bitmap (88% useful area, black transparent via radial mask + SCREEN)
        canvas.save()
        canvas.scale(breathScale * pressScale, breathScale * pressScale, cx, cy)
        canvas.rotate(vortexSpinDeg, cx, cy)

        screenBitmapPaint.colorFilter = if (stealth) StealthVisualPalette.STEALTH_ICON_COLOR_FILTER else null
        screenBitmapPaint.alpha = if (stealth) 205 else 255
        canvas.drawBitmap(vortexBmp, null, vortexDestRect, screenBitmapPaint)

        // 2. Dynamic Golden/Amber Throat Glow pulsing softly in idle & intensifying with voice volume
        val throatGlowAlpha = StealthVisualPalette.scaleAlpha(
            ((86f + 54f * pulse + 135f * voiceAmp + 75f * tapWave) * glowFactor)
                .toInt()
                .coerceIn(28, 250),
            stealth
        )
        if (throatGlowAlpha > 3) {
            throatHaloPaint.shader = throatGlowShader
            throatHaloPaint.alpha = throatGlowAlpha
            val glowRadius = drawHalf * (0.50f + 0.08f * voiceAmp + 0.06f * pulse)
            canvas.drawCircle(throatCx, throatCy, glowRadius, throatHaloPaint)
            throatHaloPaint.shader = null
        }

        // Dynamic incandescent inner throat rim pulse (voice-reactive)
        canvas.save()
        canvas.rotate(-14f, throatCx, throatCy)
        val rimPulseExpand = 1f + 0.022f * pulse + 0.055f * voiceAmp
        throatRect.set(
            throatCx - throatRx * rimPulseExpand,
            throatCy - throatRy * rimPulseExpand,
            throatCx + throatRx * rimPulseExpand,
            throatCy + throatRy * rimPulseExpand
        )
        sweepMatrix.setRotate(vortexSpinDeg * 0.45f, throatCx, throatCy)
        throatRimShader?.setLocalMatrix(sweepMatrix)
        throatRimPaint.shader = throatRimShader
        throatRimPaint.strokeWidth = max(1.8f, drawHalf * (0.040f + 0.036f * voiceAmp + 0.015f * pulse))
        throatRimPaint.alpha = StealthVisualPalette.scaleAlpha(
            ((115f + 58f * pulse + 125f * voiceAmp + 55f * tapWave) * glowFactor)
                .toInt()
                .coerceIn(35, 250),
            stealth
        )
        canvas.drawOval(throatRect, throatRimPaint)
        throatRimPaint.shader = null
        canvas.restore()

        canvas.restore() // end vortex rotation + breath scale

        // 3. Orbiting Stellar Microparticles around the gravitational vortex
        if (!stealth && spec.particles.enabled && spec.particles.count > 0) {
            drawOrbitingStellarParticles(
                canvas = canvas,
                cx = cx,
                cy = cy,
                half = drawHalf,
                tSec = tSec,
                vortexSpinDeg = vortexSpinDeg,
                rimHighlight = rimHighlight,
                rimAmber = rimAmber,
                nebulaCyan = nebulaCyan,
                tapWave = tapWave,
                voiceAmp = voiceAmp,
                glowFactor = glowFactor
            )
        }

        // 4. Golden Gravitational Distortion Wave expanding outward on tap
        if (hasTapBurst) {
            val ease = 1f - (1f - tapP).pow(2.05f)
            val fade = (1f - tapP).pow(1.28f)
            val waveRx = drawHalf * (0.36f + 0.66f * ease)
            val waveRy = waveRx * (0.80f + 0.18f * ease)

            canvas.save()
            canvas.rotate(vortexSpinDeg - 14f, throatCx, throatCy)
            distortionRect.set(
                throatCx - waveRx,
                throatCy - waveRy,
                throatCx + waveRx,
                throatCy + waveRy
            )
            wavePaint.strokeWidth = max(2.2f, minDim * 0.020f * (1f - 0.55f * tapP))
            wavePaint.color = withColorAlpha(
                lerpRgb(rimAmber, rimHighlight, 0.45f),
                (238f * fade).toInt().coerceIn(0, 255)
            )
            canvas.drawOval(distortionRect, wavePaint)

            val innerWaveRx = waveRx * 0.80f
            val innerWaveRy = waveRy * 0.80f
            distortionRect.set(
                throatCx - innerWaveRx,
                throatCy - innerWaveRy,
                throatCx + innerWaveRx,
                throatCy + innerWaveRy
            )
            wavePaint.strokeWidth = max(1.1f, minDim * 0.009f)
            wavePaint.color = withColorAlpha(
                lerpRgb(rimHighlight, nebulaCyan, 0.30f),
                (195f * fade).toInt().coerceIn(0, 255)
            )
            canvas.drawOval(distortionRect, wavePaint)
            canvas.restore()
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

    private fun drawOrbitingStellarParticles(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        half: Float,
        tSec: Float,
        vortexSpinDeg: Float,
        rimHighlight: Int,
        rimAmber: Int,
        nebulaCyan: Int,
        tapWave: Float,
        voiceAmp: Float,
        glowFactor: Float
    ) {
        val baseRad = Math.toRadians(vortexSpinDeg.toDouble()).toFloat()
        for (i in stellarParticles.indices) {
            val p = stellarParticles[i]
            val twinkle = 0.42f + 0.58f * sin(tSec * p.twinkleSpeed + p.phase * 6.283f)
            val alpha = ((185f * twinkle + 50f * tapWave + 40f * voiceAmp) * glowFactor)
                .toInt()
                .coerceIn(18, 248)

            val ang = p.angleRad + baseRad * p.orbitSpeedMul
            val dist = half * (p.radialRatio + 0.03f * sin(tSec * 1.2f + p.phase * 6.283f))
            val px = cx + cos(ang) * dist
            val py = cy + sin(ang) * dist

            val color = when (p.tintKind) {
                2 -> nebulaCyan
                1 -> rimAmber
                else -> rimHighlight
            }
            val rad = max(0.9f, half * 0.015f * p.sizeScale * (0.85f + 0.35f * twinkle))
            particlePaint.color = withColorAlpha(color, alpha)
            canvas.drawCircle(px, py, rad, particlePaint)
        }
    }
}
