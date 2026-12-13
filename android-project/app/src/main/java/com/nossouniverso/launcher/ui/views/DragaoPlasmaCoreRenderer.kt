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
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Hybrid raster + procedural renderer for the built-in DRAGÃO BEBÊ DE PLASMA core skin.
 *
 * Uses the high-resolution reference artwork (R.drawable.core_skin_dragao_plasma) centered
 * across 88% of the component's useful area (with zero circular clipPath), pre-processed with
 * black-background luminance keying and smooth outer-border feathering, composited via
 * BlendMode.SCREEN / PorterDuff.Mode.SCREEN so #000000 disappears cleanly over any wallpaper
 * while keeping obsidian scales, translucent wings, and cyan/violet veins crisp and intact.
 *
 * Dynamic living overlays:
 * - Smooth sinusoidal vertical levitation and subtle organic flight micro-tilt
 * - Pulsing cyan (#00F5D4) & violet (#9D4EDD) plasma energy aura aligned directly over
 *   the sphere cradled between the dragon's claws
 * - Floating cyan/violet stellar sparks around the dragon
 * - Tap reaction: upward jump + cyan-violet luminous pulse radiating from the held plasma sphere
 * - Voice command reaction: held sphere glow pulses proportionally to voiceAmplitude
 * - Automatic pause on onPause() via HilmCoreView's Choreographer simulation clock
 */
internal class DragaoPlasmaCoreRenderer(context: Context) : CoreRepresentationRenderer {
    override val rendererId: String = CoreRendererIds.DRAGAO_PLASMA_ENTITY
    override val usesOrbitalSystem: Boolean = false

    private data class StellarSparkSeed(
        val angleRad: Float,
        val radialRatio: Float,
        val driftSpeed: Float,
        val twinkleSpeed: Float,
        val phase: Float,
        val sizeScale: Float,
        val tintKind: Int // 0 = cyan, 1 = violet, 2 = white-cyan
    )

    private val stellarSparks = List(22) { i ->
        StellarSparkSeed(
            angleRad = i * 2.3999632f,
            radialRatio = 0.48f + ((i * 5) % 11) * 0.048f,
            driftSpeed = 0.24f + (i % 5) * 0.08f,
            twinkleSpeed = 1.5f + (i % 4) * 0.55f,
            phase = (i * 0.157f) % 1f,
            sizeScale = 0.65f + (i % 4) * 0.22f,
            tintKind = when {
                i % 4 == 0 -> 2
                i % 2 == 1 -> 1
                else -> 0
            }
        )
    }

    private val sourceBitmap: Bitmap? = decodeSourceArtwork(context)
    private var processedDragonBitmap: Bitmap? = null
    private var processedTargetPx: Int = 0

    private val dragonDestRect = RectF()
    private val batteryRect = RectF()

    private val screenBitmapPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            blendMode = BlendMode.SCREEN
        } else {
            @Suppress("DEPRECATION")
            xfermode = PorterDuffXfermode(PorterDuff.Mode.SCREEN)
        }
    }

    private val orbHaloPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            blendMode = BlendMode.SCREEN
        } else {
            @Suppress("DEPRECATION")
            xfermode = PorterDuffXfermode(PorterDuff.Mode.SCREEN)
        }
    }

    private val orbCorePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            blendMode = BlendMode.SCREEN
        } else {
            @Suppress("DEPRECATION")
            xfermode = PorterDuffXfermode(PorterDuff.Mode.SCREEN)
        }
    }

    private val pulseRingPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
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

    private var cachedOrbCx: Float = -1f
    private var cachedOrbCy: Float = -1f
    private var cachedOrbR: Float = -1f
    private var cachedCyan: Int = 0
    private var cachedViolet: Int = 0

    private var plasmaAuraShader: RadialGradient? = null
    private var plasmaCoreShader: RadialGradient? = null

    private var lastElapsedMs: Float = -1f
    private var flightPhaseSec: Float = 0f

    override fun onSizeChanged(w: Int, h: Int, coreRect: RectF, currentSpec: CoreSkinSpec) {
        cachedOrbR = -1f
        val targetPx = (min(w, h) * 0.88f).toInt().coerceAtLeast(32)
        ensureProcessedBitmap(targetPx)
    }

    override fun onSpecChanged(spec: CoreSkinSpec, coreRect: RectF) {
        cachedCyan = 0
        lastElapsedMs = -1f
    }

    override fun getTelemetryAnchor(cx: Float, cy: Float, coreRect: RectF, outPoint: PointF) {
        // coreRect is ~0.505 * minDim, whereas the 88% dragon half-span is ~0.87 * coreRect.width()
        val coreR = coreRect.width() * 0.50f
        outPoint.set(cx + coreR * 1.18f, cy + coreR * 1.18f)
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
                R.drawable.core_skin_dragao_plasma,
                opts
            )
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Scales the high-res reference artwork outside onDraw() and computes a black-background
     * luminance-key transparency map + gentle outer-border feather mask so #000000 vanishes over
     * any wallpaper while keeping obsidian scales, translucent wings, and plasma veins intact.
     */
    private fun ensureProcessedBitmap(targetPx: Int) {
        if (targetPx <= 0) return
        val existing = processedDragonBitmap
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
        val featherStart = 0.935f
        val featherEnd = 0.998f
        val featherSpan = featherEnd - featherStart

        for (y in 0 until targetPx) {
            val dy = (y - center) * invHalf
            val absDy = abs(dy)
            val rowOffset = y * targetPx
            for (x in 0 until targetPx) {
                val dx = (x - center) * invHalf
                val absDx = abs(dx)
                val boxEdge = max(absDx, absDy)
                val radial = sqrt(dx * dx + dy * dy)
                val edgeMetric = max(boxEdge, radial * 0.88f)

                val edgeMask = when {
                    edgeMetric >= featherEnd -> 0f
                    edgeMetric <= featherStart -> 1f
                    else -> {
                        val t = (edgeMetric - featherStart) / featherSpan
                        0.5f + 0.5f * cos(t * PI.toFloat())
                    }
                }

                if (edgeMask <= 0.002f) {
                    pixels[rowOffset + x] = 0
                    continue
                }

                val c = pixels[rowOffset + x]
                val r = (c ushr 16) and 0xFF
                val g = (c ushr 8) and 0xFF
                val b = c and 0xFF

                val peak = max(r, max(g, b)) / 255f
                val luma = (0.299f * r + 0.587f * g + 0.114f * b) / 255f
                val energy = max(peak * 0.92f, luma)

                // Remove pure black (#000000) cleanly while rapidly restoring dark obsidian scales
                val lumAlpha = when {
                    energy <= 0.024f -> 0f
                    energy >= 0.145f -> 1f
                    else -> {
                        val u = (energy - 0.024f) / (0.145f - 0.024f)
                        (u * u * (3f - 2f * u)).pow(0.68f)
                    }
                }

                val finalAlpha = (255f * edgeMask * lumAlpha).toInt().coerceIn(0, 255)
                if (finalAlpha <= 1) {
                    pixels[rowOffset + x] = 0
                } else {
                    val boost = if (lumAlpha in 0.05f..0.99f) {
                        min(1.42f, 1f / lumAlpha.pow(0.28f))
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
        processedDragonBitmap?.recycle()
        processedDragonBitmap = outBitmap
        processedTargetPx = targetPx
    }

    private fun ensurePlasmaShaders(
        orbCx: Float,
        orbCy: Float,
        orbR: Float,
        cyan: Int,
        violet: Int
    ) {
        if (cachedOrbCx == orbCx &&
            cachedOrbCy == orbCy &&
            cachedOrbR == orbR &&
            cachedCyan == cyan &&
            cachedViolet == violet
        ) {
            return
        }
        cachedOrbCx = orbCx
        cachedOrbCy = orbCy
        cachedOrbR = orbR
        cachedCyan = cyan
        cachedViolet = violet

        plasmaAuraShader = RadialGradient(
            orbCx,
            orbCy,
            max(1f, orbR * 2.55f),
            intArrayOf(
                withColorAlpha(Color.WHITE, 195),
                withColorAlpha(cyan, 190),
                withColorAlpha(violet, 140),
                withColorAlpha(violet, 45),
                Color.TRANSPARENT
            ),
            floatArrayOf(0f, 0.24f, 0.52f, 0.78f, 1f),
            Shader.TileMode.CLAMP
        )

        plasmaCoreShader = RadialGradient(
            orbCx,
            orbCy,
            max(1f, orbR * 1.15f),
            intArrayOf(
                withColorAlpha(Color.WHITE, 235),
                withColorAlpha(cyan, 200),
                withColorAlpha(violet, 115),
                Color.TRANSPARENT
            ),
            floatArrayOf(0f, 0.38f, 0.74f, 1f),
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
        val cfg = spec.dragaoPlasmaBodyOrDefault()

        val targetPx = (minDim * 0.88f).toInt().coerceAtLeast(32)
        if (processedDragonBitmap == null || processedTargetPx != targetPx) {
            ensureProcessedBitmap(targetPx)
        }
        val dragonBmp = processedDragonBitmap ?: return

        val cyan = when {
            stealth -> StealthVisualPalette.COLOR_STEALTH_CYAN
            state.customAccentEnabled -> state.customPrimaryColor
            else -> cfg.plasmaCyanColor
        }
        val violet = when {
            stealth -> StealthVisualPalette.COLOR_STEALTH_CYAN_DIM
            state.customAccentEnabled -> state.customSecondaryColor
            else -> cfg.plasmaVioletColor
        }

        val isLowBattery = state.batteryLevelPercent < 20 && !state.isCharging
        val motionSpeedMul = if (isLowBattery) 0.45f else 1.0f
        val energyBatteryMul = if (isLowBattery) 0.55f else 1.0f

        if (!staticFrame) {
            if (lastElapsedMs < 0f || elapsedMs < lastElapsedMs) {
                lastElapsedMs = elapsedMs
            } else {
                val deltaSec = ((elapsedMs - lastElapsedMs).coerceIn(0f, 100f)) / 1000f
                lastElapsedMs = elapsedMs
                flightPhaseSec = (flightPhaseSec + deltaSec * motionSpeedMul) % 3600f
            }
        }

        val stealthMul = if (stealth) StealthVisualPalette.GLOW_INTENSITY_FACTOR else 1f
        val glowFactor = spec.glowIntensity * state.customGlowFactor * stealthMul * energyBatteryMul
        val voiceAmp = if (stealth) 0f else state.voiceAmplitude.coerceIn(0f, 1f)
        val tSec = elapsedMs / 1000f

        // 88% of component's useful area, zero circular clipPath
        val drawHalf = minDim * 0.44f
        dragonDestRect.set(cx - drawHalf, cy - drawHalf, cx + drawHalf, cy + drawHalf)

        // Exact coordinates of the plasma sphere held between the baby dragon's claws
        val orbCx = cx - drawHalf * 0.193f
        val orbCy = cy + drawHalf * 0.194f
        val orbR = drawHalf * 0.195f

        ensurePlasmaShaders(orbCx, orbCy, orbR, cyan, violet)

        // Tap reaction: playful upward jump + luminous cyan-violet pulse radiating from the claws' sphere
        val tapElapsed = state.tapBurstElapsedMs
        val tapDurationMs = 820f
        val hasTapBurst = !staticFrame && tapElapsed >= 0f && tapElapsed < tapDurationMs
        val tapP = if (hasTapBurst) (tapElapsed / tapDurationMs).coerceIn(0f, 1f) else 0f
        val tapJump = if (hasTapBurst) sin(tapP * PI.toFloat()).pow(0.75f) else 0f

        // Smooth sinusoidal levitation & organic flight micro-tilt
        val levPeriodSec = max(1.4f, cfg.levitationPeriodMs / 1000f)
        val levWave = if (staticFrame) 0f else sin((flightPhaseSec / levPeriodSec) * (2.0 * PI).toFloat())
        val tiltWave = if (staticFrame) 0f else sin((flightPhaseSec / (levPeriodSec * 1.32f)) * (2.0 * PI).toFloat() + 0.65f)
        val levOffsetY = -levWave * drawHalf * 0.042f - tapJump * drawHalf * 0.088f
        val tiltDeg = tiltWave * 2.4f + tapJump * 2.2f

        val breathWave = if (staticFrame) 0f else sin((flightPhaseSec / max(1.8f, spec.breathPeriodMs / 1000f)) * (2.0 * PI).toFloat())
        val breathScale = 1.0f + 0.016f * breathWave + 0.025f * tapJump
        val pressScale = if (state.isPressed && !hasTapBurst) 0.96f else 1f

        // 1. Floating Dragon Transform (Levitation + Organic Flight Tilt + Breathing)
        canvas.save()
        canvas.translate(0f, levOffsetY)
        canvas.rotate(tiltDeg, cx, cy)
        canvas.scale(breathScale * pressScale, breathScale * pressScale, cx, cy)

        // 1a. Soft back-glow anchored behind the held plasma sphere
        val backGlowAlpha = StealthVisualPalette.scaleAlpha(
            ((82f + 46f * pulse + 125f * voiceAmp + 85f * tapJump) * glowFactor)
                .toInt()
                .coerceIn(24, 245),
            stealth
        )
        if (backGlowAlpha > 3) {
            orbHaloPaint.shader = plasmaAuraShader
            orbHaloPaint.alpha = backGlowAlpha
            val haloR = orbR * (2.05f + 0.35f * pulse + 0.65f * voiceAmp + 0.55f * tapJump)
            canvas.drawCircle(orbCx, orbCy, haloR, orbHaloPaint)
            orbHaloPaint.shader = null
        }

        // 1b. High-res reference artwork rendered via BlendMode.SCREEN / PorterDuff.Mode.SCREEN
        screenBitmapPaint.colorFilter = if (stealth) StealthVisualPalette.STEALTH_ICON_COLOR_FILTER else null
        screenBitmapPaint.alpha = if (stealth) 205 else 255
        canvas.drawBitmap(dragonBmp, null, dragonDestRect, screenBitmapPaint)

        // 1c. Dynamic cyan & violet energy aura pulsing directly over the claws' plasma sphere
        val coreGlowAlpha = StealthVisualPalette.scaleAlpha(
            ((78f + 56f * pulse + 145f * voiceAmp + 100f * tapJump) * glowFactor)
                .toInt()
                .coerceIn(20, 255),
            stealth
        )
        if (coreGlowAlpha > 3) {
            orbCorePaint.shader = plasmaCoreShader
            orbCorePaint.alpha = coreGlowAlpha
            val coreGlowR = orbR * (0.98f + 0.14f * pulse + 0.36f * voiceAmp + 0.32f * tapJump)
            canvas.drawCircle(orbCx, orbCy, coreGlowR, orbCorePaint)
            orbCorePaint.shader = null
        }

        // 1d. Luminous cyan-violet pulse radiating outward from the sphere in claws on tap
        if (hasTapBurst) {
            val ease = 1f - (1f - tapP).pow(2.15f)
            val fade = (1f - tapP).pow(1.32f)
            val outerRingR = orbR * (0.95f + 3.15f * ease)
            pulseRingPaint.strokeWidth = max(2.0f, minDim * 0.018f * (1f - 0.55f * tapP))
            pulseRingPaint.color = withColorAlpha(
                lerpRgb(cyan, violet, 0.45f),
                (242f * fade).toInt().coerceIn(0, 255)
            )
            canvas.drawCircle(orbCx, orbCy, outerRingR, pulseRingPaint)

            val innerRingR = orbR * (0.72f + 2.25f * ease)
            pulseRingPaint.strokeWidth = max(1.1f, minDim * 0.009f)
            pulseRingPaint.color = withColorAlpha(
                lerpRgb(cyan, Color.WHITE, 0.35f),
                (215f * fade).toInt().coerceIn(0, 255)
            )
            canvas.drawCircle(orbCx, orbCy, innerRingR, pulseRingPaint)
        }

        canvas.restore() // end levitation + flight tilt transform

        // 2. Floating cyan & violet stellar sparks around the dragon
        if (!stealth && spec.particles.enabled && spec.particles.count > 0) {
            drawFloatingStellarSparks(
                canvas = canvas,
                cx = cx,
                cy = cy + levOffsetY * 0.45f,
                half = drawHalf,
                tSec = tSec,
                cyan = cyan,
                violet = violet,
                tapJump = tapJump,
                voiceAmp = voiceAmp,
                glowFactor = glowFactor
            )
        }

        // 3. Discreet Battery Telemetry Arc
        if (state.isCharging || isLowBattery) {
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

    private fun drawFloatingStellarSparks(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        half: Float,
        tSec: Float,
        cyan: Int,
        violet: Int,
        tapJump: Float,
        voiceAmp: Float,
        glowFactor: Float
    ) {
        for (i in stellarSparks.indices) {
            val s = stellarSparks[i]
            val cycle = (s.phase + tSec * s.driftSpeed) % 1f
            val riseFade = sin(cycle * PI.toFloat()).coerceIn(0f, 1f)
            val twinkle = 0.45f + 0.55f * sin(tSec * s.twinkleSpeed + s.phase * 6.283f)
            val alpha = ((185f * riseFade * twinkle + 48f * tapJump + 36f * voiceAmp) * glowFactor)
                .toInt()
                .coerceIn(12, 248)

            val ang = s.angleRad + tSec * 0.18f * (if (i % 2 == 0) 1f else -1f)
            val dist = half * (s.radialRatio + 0.045f * sin(tSec * 1.1f + s.phase * 6.283f))
            val px = cx + cos(ang) * dist
            val py = cy + sin(ang) * dist - cycle * half * 0.10f

            val color = when (s.tintKind) {
                1 -> violet
                2 -> lerpRgb(cyan, Color.WHITE, 0.55f)
                else -> cyan
            }
            val rad = max(0.9f, half * 0.015f * s.sizeScale * (0.82f + 0.36f * twinkle))
            sparkPaint.color = withColorAlpha(color, alpha)
            canvas.drawCircle(px, py, rad, sparkPaint)
        }
    }
}
