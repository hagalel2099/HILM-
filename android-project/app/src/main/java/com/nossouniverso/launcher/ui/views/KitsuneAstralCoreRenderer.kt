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
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Hybrid raster + shader/procedural renderer for the built-in KITSUNE ASTRAL core skin.
 *
 * Uses the high-resolution reference artwork (R.drawable.core_skin_kitsune_astral) centered
 * across 88% of the component's useful area (with zero circular clipPath), pre-processed with
 * black-background luminance keying and discreet outer-border feathering, composited via
 * BlendMode.SCREEN / PorterDuff.Mode.SCREEN so #000000 disappears cleanly over any wallpaper
 * while keeping the celestial fox's cyan-blue (#72EFDD) and violet (#7B2CBF) ethereal fur intact.
 *
 * Dynamic living overlays:
 * - Smooth sinusoidal vertical levitation and subtle organic aerial drift
 * - Micro-undulation across the ethereal tails region (AGSL RuntimeShader on API 33+,
 *   soft flowing astral tail shimmer fallback on API < 33) while keeping the face sharp
 * - Pulsing stellar glow over the forehead rune and both glowing cyan eyes
 * - Rising and twinkling cosmic starlight microparticles drifting freely around the fox
 * - Tap reaction: gentle upward energy hop + blue-violet cosmic light wave
 * - Voice command reaction: forehead rune and stellar aura glow proportionally to voiceAmplitude
 * - Automatic pause on onPause() via HilmCoreView's Choreographer simulation clock
 */
internal class KitsuneAstralCoreRenderer(context: Context) : CoreRepresentationRenderer {
    override val rendererId: String = CoreRendererIds.KITSUNE_ASTRAL_ENTITY
    override val usesOrbitalSystem: Boolean = false

    private data class RisingStarSeed(
        val xSpread: Float,
        val speed: Float,
        val phase: Float,
        val swayFreq: Float,
        val swayAmp: Float,
        val sizeRatio: Float,
        val isFourPointStar: Boolean,
        val tintKind: Int // 0 = cyan (#72EFDD), 1 = violet (#7B2CBF), 2 = white-cyan
    )

    private val risingStars = List(24) { i ->
        val golden = ((i * 0.6180339887f) % 1f) * 2f - 1f
        RisingStarSeed(
            xSpread = golden * 0.94f,
            speed = 0.16f + (i % 5) * 0.045f,
            phase = (i * 0.149f) % 1f,
            swayFreq = 1.4f + (i % 4) * 0.4f,
            swayAmp = 0.032f + (i % 3) * 0.016f,
            sizeRatio = (i % 6) / 5f,
            isFourPointStar = i % 3 != 1,
            tintKind = when {
                i % 4 == 0 -> 2
                i % 2 == 1 -> 1
                else -> 0
            }
        )
    }

    private val sourceBitmap: Bitmap? = decodeSourceArtwork(context)
    private var processedKitsuneBitmap: Bitmap? = null
    private var processedTargetPx: Int = 0
    private var kitsuneBitmapShader: BitmapShader? = null
    private var tailWaveShader: Any? = null // RuntimeShader on API 33+

    private val kitsuneDestRect = RectF()
    private val batteryRect = RectF()
    private val starPath = Path()
    private val tailWispPath = Path()
    private val shaderLocalMatrix = Matrix()

    private val screenBitmapPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            blendMode = BlendMode.SCREEN
        } else {
            @Suppress("DEPRECATION")
            xfermode = PorterDuffXfermode(PorterDuff.Mode.SCREEN)
        }
    }

    private val auraGlowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            blendMode = BlendMode.SCREEN
        } else {
            @Suppress("DEPRECATION")
            xfermode = PorterDuffXfermode(PorterDuff.Mode.SCREEN)
        }
    }

    private val runeGlowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            blendMode = BlendMode.SCREEN
        } else {
            @Suppress("DEPRECATION")
            xfermode = PorterDuffXfermode(PorterDuff.Mode.SCREEN)
        }
    }

    private val eyeGlowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            blendMode = BlendMode.SCREEN
        } else {
            @Suppress("DEPRECATION")
            xfermode = PorterDuffXfermode(PorterDuff.Mode.SCREEN)
        }
    }

    private val tailWispPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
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

    private var cachedCx: Float = -1f
    private var cachedCy: Float = -1f
    private var cachedHalf: Float = -1f
    private var cachedCyan: Int = 0
    private var cachedViolet: Int = 0
    private var cachedCoreStar: Int = 0

    private var astralAuraShader: RadialGradient? = null
    private var runeGlowShader: RadialGradient? = null
    private var eyeGlowShader: RadialGradient? = null

    init {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            tailWaveShader = try {
                RuntimeShader(AGSL_KITSUNE_TAIL_UNDULATION)
            } catch (_: Throwable) {
                null
            }
        }
    }

    override fun onSizeChanged(w: Int, h: Int, coreRect: RectF, currentSpec: CoreSkinSpec) {
        cachedHalf = -1f
        val targetPx = (min(w, h) * 0.88f).toInt().coerceAtLeast(32)
        ensureProcessedBitmap(targetPx)
    }

    override fun onSpecChanged(spec: CoreSkinSpec, coreRect: RectF) {
        cachedCyan = 0
    }

    override fun getTelemetryAnchor(cx: Float, cy: Float, coreRect: RectF, outPoint: PointF) {
        val coreR = coreRect.width() * 0.50f
        outPoint.set(cx + coreR * 1.20f, cy + coreR * 1.20f)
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
                R.drawable.core_skin_kitsune_astral,
                opts
            )
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Scales the high-res reference artwork outside onDraw() and computes a black-background
     * luminance-key transparency map + discreet outer-border feather mask so #000000 vanishes
     * 100% over any wallpaper while keeping the celestial ears, fur, and flowing tails uncut.
     */
    private fun ensureProcessedBitmap(targetPx: Int) {
        if (targetPx <= 0) return
        val existing = processedKitsuneBitmap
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
        val featherStart = 0.92f
        val featherEnd = 0.996f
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

                val lumAlpha = when {
                    energy <= 0.025f -> 0f
                    energy >= 0.18f -> 1f
                    else -> {
                        val u = (energy - 0.025f) / (0.18f - 0.025f)
                        (u * u * (3f - 2f * u)).pow(0.70f)
                    }
                }

                val finalAlpha = (255f * edgeMask * lumAlpha).toInt().coerceIn(0, 255)
                if (finalAlpha <= 1) {
                    pixels[rowOffset + x] = 0
                } else {
                    val boost = if (lumAlpha in 0.05f..0.99f) {
                        min(1.45f, 1f / lumAlpha.pow(0.30f))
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
        processedKitsuneBitmap?.recycle()
        processedKitsuneBitmap = outBitmap
        processedTargetPx = targetPx
        kitsuneBitmapShader = BitmapShader(outBitmap, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
    }

    private fun ensureShaders(
        cx: Float,
        cy: Float,
        half: Float,
        cyan: Int,
        violet: Int,
        coreStar: Int
    ) {
        if (cachedCx == cx &&
            cachedCy == cy &&
            cachedHalf == half &&
            cachedCyan == cyan &&
            cachedViolet == violet &&
            cachedCoreStar == coreStar
        ) {
            return
        }
        cachedCx = cx
        cachedCy = cy
        cachedHalf = half
        cachedCyan = cyan
        cachedViolet = violet
        cachedCoreStar = coreStar

        astralAuraShader = RadialGradient(
            cx,
            cy,
            max(1f, half * 1.12f),
            intArrayOf(
                withColorAlpha(cyan, 130),
                withColorAlpha(violet, 115),
                withColorAlpha(violet, 42),
                Color.TRANSPARENT
            ),
            floatArrayOf(0f, 0.42f, 0.74f, 1f),
            Shader.TileMode.CLAMP
        )

        runeGlowShader = RadialGradient(
            0f,
            0f,
            max(1f, half * 0.14f),
            intArrayOf(
                withColorAlpha(Color.WHITE, 240),
                withColorAlpha(coreStar, 215),
                withColorAlpha(violet, 118),
                Color.TRANSPARENT
            ),
            floatArrayOf(0f, 0.28f, 0.64f, 1f),
            Shader.TileMode.CLAMP
        )

        eyeGlowShader = RadialGradient(
            0f,
            0f,
            max(1f, half * 0.065f),
            intArrayOf(
                withColorAlpha(Color.WHITE, 230),
                withColorAlpha(cyan, 190),
                withColorAlpha(violet, 68),
                Color.TRANSPARENT
            ),
            floatArrayOf(0f, 0.34f, 0.70f, 1f),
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
        val cfg = spec.kitsuneAstralBodyOrDefault()

        val targetPx = (minDim * 0.88f).toInt().coerceAtLeast(32)
        if (processedKitsuneBitmap == null || processedTargetPx != targetPx) {
            ensureProcessedBitmap(targetPx)
        }
        val kitsuneBmp = processedKitsuneBitmap ?: return

        val cyan = when {
            stealth -> StealthVisualPalette.COLOR_STEALTH_CYAN
            state.customAccentEnabled -> state.customPrimaryColor
            else -> cfg.astralCyanColor
        }
        val violet = when {
            stealth -> StealthVisualPalette.COLOR_STEALTH_CYAN_DIM
            state.customAccentEnabled -> state.customSecondaryColor
            else -> cfg.astralVioletColor
        }
        val coreStar = when {
            stealth -> StealthVisualPalette.COLOR_STEALTH_CYAN_SOFT
            state.customAccentEnabled -> lerpRgb(state.customPrimaryColor, Color.WHITE, 0.55f)
            else -> cfg.runeGlowColor
        }

        val stealthMul = if (stealth) StealthVisualPalette.GLOW_INTENSITY_FACTOR else 1f
        val glowFactor = spec.glowIntensity * state.customGlowFactor * stealthMul
        val voiceAmp = if (stealth) 0f else state.voiceAmplitude.coerceIn(0f, 1f)
        val tSec = elapsedMs / 1000f

        // 88% of component's useful area, zero circular clipPath
        val drawHalf = minDim * 0.44f
        kitsuneDestRect.set(cx - drawHalf, cy - drawHalf, cx + drawHalf, cy + drawHalf)

        ensureShaders(cx, cy, drawHalf, cyan, violet, coreStar)

        // Tap reaction: cosmic blue-violet wave + gentle upward energy hop
        val tapElapsed = state.tapBurstElapsedMs
        val tapDurationMs = 840f
        val hasTapBurst = !staticFrame && tapElapsed >= 0f && tapElapsed < tapDurationMs
        val tapP = if (hasTapBurst) (tapElapsed / tapDurationMs).coerceIn(0f, 1f) else 0f
        val tapHop = if (hasTapBurst) sin(tapP * PI.toFloat()).pow(0.75f) else 0f

        // Smooth sinusoidal vertical levitation & subtle floating tilt
        val levPeriodSec = max(1.4f, cfg.levitationPeriodMs / 1000f)
        val levWave = if (staticFrame) 0f else sin((tSec / levPeriodSec) * (2.0 * PI).toFloat())
        val tiltWave = if (staticFrame) 0f else sin((tSec / (levPeriodSec * 1.38f)) * (2.0 * PI).toFloat() + 0.5f)
        val levOffsetY = -levWave * drawHalf * 0.040f - tapHop * drawHalf * 0.075f
        val tiltDeg = tiltWave * 1.6f + tapHop * 1.5f

        val breathWave = if (staticFrame) 0f else sin((tSec / max(1.8f, spec.breathPeriodMs / 1000f)) * (2.0 * PI).toFloat())
        val breathScale = 1.0f + 0.015f * breathWave + 0.022f * tapHop
        val pressScale = if (state.isPressed && !hasTapBurst) 0.96f else 1f

        // 1. Wide voice-reactive cosmic aura behind the floating Kitsune
        val auraAlpha = StealthVisualPalette.scaleAlpha(
            ((54f + 36f * pulse + 130f * voiceAmp + 65f * tapHop) * glowFactor)
                .toInt()
                .coerceIn(14, 240),
            stealth
        )
        if (auraAlpha > 3) {
            auraGlowPaint.shader = astralAuraShader
            auraGlowPaint.alpha = auraAlpha
            val maxSafeScale = (minDim * 0.492f) / max(1f, drawHalf * 1.12f)
            val auraScale = min(maxSafeScale, 0.88f + 0.06f * pulse + 0.22f * voiceAmp + 0.14f * tapHop)
            canvas.save()
            canvas.translate(0f, levOffsetY * 0.45f)
            canvas.scale(auraScale, auraScale, cx, cy)
            canvas.drawCircle(cx, cy, drawHalf * 1.12f, auraGlowPaint)
            canvas.restore()
            auraGlowPaint.shader = null
        }

        // 2. Floating Kitsune Entity Transform (Levitation + Micro-Undulation + Rune & Eye Glows)
        canvas.save()
        canvas.translate(0f, levOffsetY)
        canvas.rotate(tiltDeg, cx, cy)
        canvas.scale(breathScale * pressScale, breathScale * pressScale, cx, cy)

        screenBitmapPaint.colorFilter = if (stealth) StealthVisualPalette.STEALTH_ICON_COLOR_FILTER else null
        screenBitmapPaint.alpha = if (stealth) 205 else 255

        val tailShader = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !staticFrame) {
            tailWaveShader as? RuntimeShader
        } else {
            null
        }
        val bmpShader = kitsuneBitmapShader
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && tailShader != null && bmpShader != null) {
            shaderLocalMatrix.setScale(
                kitsuneDestRect.width() / max(1f, kitsuneBmp.width.toFloat()),
                kitsuneDestRect.height() / max(1f, kitsuneBmp.height.toFloat())
            )
            shaderLocalMatrix.postTranslate(kitsuneDestRect.left, kitsuneDestRect.top)
            bmpShader.setLocalMatrix(shaderLocalMatrix)

            tailShader.setInputShader("uTex", bmpShader)
            tailShader.setFloatUniform("uCenter", cx, cy)
            tailShader.setFloatUniform("uHalf", drawHalf)
            tailShader.setFloatUniform("uTime", tSec)
            tailShader.setFloatUniform("uTapHop", tapHop)

            screenBitmapPaint.shader = tailShader
            canvas.drawRect(kitsuneDestRect, screenBitmapPaint)
            screenBitmapPaint.shader = null
        } else {
            screenBitmapPaint.shader = null
            canvas.drawBitmap(kitsuneBmp, null, kitsuneDestRect, screenBitmapPaint)

            if (!staticFrame) {
                drawFallbackTailShimmerWisps(
                    canvas = canvas,
                    cx = cx,
                    cy = cy,
                    half = drawHalf,
                    tSec = tSec,
                    cyan = cyan,
                    violet = violet,
                    tapHop = tapHop,
                    voiceAmp = voiceAmp,
                    glowFactor = glowFactor
                )
            }
        }

        // 2a. Pulsing stellar glow on forehead rune & both glowing eyes (voice-reactive)
        val runeCx = cx + drawHalf * 0.235f
        val runeCy = cy - drawHalf * 0.355f
        val runeWave = if (staticFrame) 0.4f else 0.5f + 0.5f * sin(tSec * 2.8f)
        val runeAlpha = StealthVisualPalette.scaleAlpha(
            ((112f + 62f * runeWave + 135f * voiceAmp + 75f * tapHop) * glowFactor)
                .toInt()
                .coerceIn(32, 255),
            stealth
        )
        if (runeAlpha > 3) {
            val runeScale = 0.78f + 0.24f * runeWave + 0.72f * voiceAmp + 0.36f * tapHop
            runeGlowPaint.shader = runeGlowShader
            runeGlowPaint.alpha = runeAlpha
            canvas.save()
            canvas.translate(runeCx, runeCy)
            canvas.scale(runeScale, runeScale)
            canvas.drawCircle(0f, 0f, drawHalf * 0.14f, runeGlowPaint)
            canvas.restore()
            runeGlowPaint.shader = null

            // Delicate 4-point astral sparkle centered on the forehead rune
            val starRadius = drawHalf * (0.044f + 0.016f * runeWave + 0.048f * voiceAmp + 0.022f * tapHop)
            sparkPaint.color = withColorAlpha(Color.WHITE, (runeAlpha * 0.92f).toInt().coerceIn(0, 255))
            drawFourPointStar(canvas, runeCx, runeCy, starRadius, sparkPaint)
        }

        // Left & right glowing fox eyes
        val eyePulse = if (staticFrame) 0.4f else 0.5f + 0.5f * sin(tSec * 2.2f + 0.9f)
        val eyeAlpha = StealthVisualPalette.scaleAlpha(
            ((92f + 46f * eyePulse + 108f * voiceAmp + 55f * tapHop) * glowFactor)
                .toInt()
                .coerceIn(24, 240),
            stealth
        )
        if (eyeAlpha > 3) {
            val eyeScale = 0.72f + 0.16f * eyePulse + 0.36f * voiceAmp + 0.22f * tapHop
            drawEyeGlow(canvas, cx + drawHalf * 0.242f, cy - drawHalf * 0.186f, drawHalf, eyeScale, eyeAlpha)
            drawEyeGlow(canvas, cx + drawHalf * 0.317f, cy - drawHalf * 0.165f, drawHalf, eyeScale, eyeAlpha)
        }

        canvas.restore() // end levitation + tilt transform

        // 3. Cosmic starlight microparticles rising and twinkling freely around the Kitsune
        if (!stealth && spec.particles.enabled && spec.particles.count > 0) {
            drawRisingStarlightParticles(
                canvas = canvas,
                cx = cx,
                cy = cy + levOffsetY * 0.35f,
                half = drawHalf,
                minDim = minDim,
                tSec = tSec,
                cyan = cyan,
                violet = violet,
                coreStar = coreStar,
                tapHop = tapHop,
                voiceAmp = voiceAmp,
                glowFactor = glowFactor
            )
        }

        // 4. Tap reaction: cosmic blue-violet light wave expanding outward
        if (hasTapBurst) {
            val ease = 1f - (1f - tapP).pow(2.10f)
            val fade = (1f - tapP).pow(1.30f)
            val outerRingR = drawHalf * (0.28f + 0.78f * ease)
            waveRingPaint.strokeWidth = max(2.0f, minDim * 0.019f * (1f - 0.52f * tapP))
            waveRingPaint.color = withColorAlpha(
                lerpRgb(cyan, violet, 0.42f),
                (238f * fade).toInt().coerceIn(0, 255)
            )
            canvas.drawCircle(cx, cy, outerRingR, waveRingPaint)

            val innerRingR = drawHalf * (0.18f + 0.56f * ease)
            waveRingPaint.strokeWidth = max(1.1f, minDim * 0.009f)
            waveRingPaint.color = withColorAlpha(
                lerpRgb(cyan, Color.WHITE, 0.35f),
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

    private fun drawEyeGlow(
        canvas: Canvas,
        eyeCx: Float,
        eyeCy: Float,
        half: Float,
        scale: Float,
        alpha: Int
    ) {
        eyeGlowPaint.shader = eyeGlowShader
        eyeGlowPaint.alpha = alpha
        canvas.save()
        canvas.translate(eyeCx, eyeCy)
        canvas.scale(scale, scale * 0.78f)
        canvas.drawCircle(0f, 0f, half * 0.065f, eyeGlowPaint)
        canvas.restore()
        eyeGlowPaint.shader = null
    }

    private fun drawFallbackTailShimmerWisps(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        half: Float,
        tSec: Float,
        cyan: Int,
        violet: Int,
        tapHop: Float,
        voiceAmp: Float,
        glowFactor: Float
    ) {
        // Gentle translucent astral wisps drifting over the upper-left and lower tail curves
        for (idx in 0 until 2) {
            val wave = sin(tSec * (1.85f + idx * 0.45f) + idx * 1.4f)
            val sway = wave * half * 0.028f
            tailWispPath.reset()
            if (idx == 0) {
                tailWispPath.moveTo(cx - half * 0.25f, cy + half * 0.02f)
                tailWispPath.cubicTo(
                    cx - half * 0.55f + sway, cy - half * 0.16f,
                    cx - half * 0.62f - sway, cy - half * 0.46f,
                    cx - half * 0.44f + sway * 0.8f, cy - half * 0.66f
                )
            } else {
                tailWispPath.moveTo(cx - half * 0.16f, cy + half * 0.34f)
                tailWispPath.cubicTo(
                    cx - half * 0.12f - sway, cy + half * 0.62f,
                    cx + half * 0.22f + sway, cy + half * 0.66f,
                    cx + half * 0.44f - sway * 0.7f, cy + half * 0.54f
                )
            }
            val color = if (idx == 0) cyan else violet
            val alpha = ((46f + 22f * abs(wave) + 32f * tapHop + 28f * voiceAmp) * glowFactor)
                .toInt()
                .coerceIn(0, 125)
            tailWispPaint.strokeWidth = max(1.4f, half * 0.020f)
            tailWispPaint.color = withColorAlpha(color, alpha)
            canvas.drawPath(tailWispPath, tailWispPaint)
        }
    }

    private fun drawRisingStarlightParticles(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        half: Float,
        minDim: Float,
        tSec: Float,
        cyan: Int,
        violet: Int,
        coreStar: Int,
        tapHop: Float,
        voiceAmp: Float,
        glowFactor: Float
    ) {
        val riseSpan = half * 1.72f
        val baseBottom = cy + half * 0.84f
        val maxLateral = min(minDim * 0.45f, half * 0.96f)

        for (i in risingStars.indices) {
            val s = risingStars[i]
            val progress = (s.phase + tSec * s.speed) % 1f
            val fade = sin(progress * PI.toFloat()).coerceIn(0f, 1f)
            val twinkle = 0.48f + 0.52f * sin(tSec * 3.8f + i * 1.25f)
            val alpha = ((205f * fade * twinkle + 55f * tapHop + 48f * voiceAmp) * glowFactor)
                .toInt()
                .coerceIn(10, 250)
            if (alpha <= 8) continue

            val px = cx + s.xSpread * maxLateral +
                sin(progress * s.swayFreq * (2f * PI.toFloat()) + i) * half * s.swayAmp
            val py = baseBottom - progress * riseSpan
            val rad = max(0.9f, half * (0.011f + 0.014f * s.sizeRatio) * (0.76f + 0.34f * twinkle))

            val color = when (s.tintKind) {
                1 -> violet
                2 -> coreStar
                else -> cyan
            }
            sparkPaint.color = withColorAlpha(color, alpha)
            if (s.isFourPointStar) {
                drawFourPointStar(canvas, px, py, rad * 1.55f, sparkPaint)
            } else {
                canvas.drawCircle(px, py, rad, sparkPaint)
            }
        }
    }

    private fun drawFourPointStar(canvas: Canvas, x: Float, y: Float, radius: Float, paint: Paint) {
        val inner = radius * 0.28f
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
        private const val AGSL_KITSUNE_TAIL_UNDULATION = """
            uniform shader uTex;
            uniform float2 uCenter;
            uniform float uHalf;
            uniform float uTime;
            uniform float uTapHop;

            half4 main(float2 fragCoord) {
                float2 rel = (fragCoord - uCenter) / max(uHalf, 1.0);
                // Keep fox face, ears, forehead rune & eyes completely crisp and undistorted
                float2 headCenter = float2(0.24, -0.18);
                float headDist = length(rel - headCenter);
                float tailMask = smoothstep(0.26, 0.56, headDist);
                // Fade undulation gently to zero near outer edges so border stays seamless
                float edgeMask = smoothstep(0.98, 0.72, max(abs(rel.x), abs(rel.y)));
                float weight = tailMask * edgeMask;

                float waveAmp = (0.011 + 0.008 * uTapHop) * weight;
                float dx = sin(rel.y * 5.2 - uTime * 2.15 + rel.x * 1.8) * waveAmp;
                float dy = cos(rel.x * 4.4 - uTime * 1.75) * waveAmp * 0.65;

                float2 samplePos = fragCoord + float2(dx, dy) * uHalf;
                return uTex.eval(samplePos);
            }
        """
    }
}
