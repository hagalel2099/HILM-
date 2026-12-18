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
import kotlin.math.sqrt

/**
 * Hybrid raster + shader/procedural renderer for the built-in RELÍQUIA ASTRAL skin.
 *
 * - Uses HybridSkinBitmapCache (`convertBlackToAlpha`) + `BlendMode.SRC_OVER` /
 *   `PorterDuff.Mode.SRC_OVER` with diamond-aware outer edge feathering so all 4 golden
 *   diamond tips stay sharp and unclipped over any wallpaper.
 * - Pre-extracts the central spiral galaxy core disc into a feathered circular bitmap so the
 *   blue galaxy rotates smoothly inside the sphere with zero distortion on the golden frame.
 * - Living animations: gentle vertical levitation, rotating central galaxy, pulsing glow on
 *   the 4 vertex orbs of the golden diamond, and violet/gold micro-sparks drifting around the
 *   floating blue crystals.
 * - Tap & voice reactivity: on tap, the golden diamond frame emits a high-energy flash while
 *   violet plasma arcs crackle intensely; during voice commands, the central galaxy core
 *   blooms proportionally to real-time `voiceAmplitude`.
 * - Zero per-frame allocations in `drawBody`; pauses cleanly in `onHostPaused()`.
 */
internal class ReliquiaAstralCoreRenderer(context: Context) : CoreRepresentationRenderer {
    override val rendererId: String = CoreRendererIds.RELIQUIA_ASTRAL_ENTITY
    override val usesOrbitalSystem: Boolean = false
    override val dimensionSpec: SkinDimensionSpec = SkinDimensionSpec.defaultFor(
        CoreBodyMode.SKIN_PACKAGE,
        CoreSkinCompatibility.GEOMETRY_RELIQUIA_ASTRAL_V1
    )

    private data class CrystalSparkSeed(
        val anchorU: Float,
        val anchorV: Float,
        val orbitRadiusRatio: Float,
        val angularSpeed: Float,
        val phase: Float,
        val floatSpeed: Float,
        val sizeRatio: Float,
        val isGold: Boolean,
        val isStar: Boolean
    )

    private data class PlasmaArcSeed(
        val startU: Float,
        val startV: Float,
        val endU: Float,
        val endV: Float,
        val bendSign: Float,
        val freqMul: Float,
        val seedOffset: Float
    )

    private val crystalSparks = List(24) { i ->
        val anchorIdx = i % CRYSTAL_ANCHOR_U.size
        CrystalSparkSeed(
            anchorU = CRYSTAL_ANCHOR_U[anchorIdx],
            anchorV = CRYSTAL_ANCHOR_V[anchorIdx],
            orbitRadiusRatio = 0.032f + (i % 4) * 0.015f,
            angularSpeed = (0.85f + (i % 5) * 0.22f) * (if (i % 2 == 0) 1f else -1f),
            phase = (i * 0.163f) % 1f,
            floatSpeed = 0.18f + (i % 4) * 0.045f,
            sizeRatio = 0.65f + (i % 5) * 0.18f,
            isGold = i % 2 == 0,
            isStar = i % 3 == 0
        )
    }

    private val plasmaArcs = List(6) { i ->
        val angle = i * (2f * PI.toFloat() / 6f) + 0.32f
        val rInner = 0.165f
        val rOuter = 0.315f + (i % 2) * 0.035f
        PlasmaArcSeed(
            startU = GALAXY_CENTER_U + cos(angle) * rInner,
            startV = GALAXY_CENTER_V + sin(angle) * rInner,
            endU = GALAXY_CENTER_U + cos(angle + (if (i % 2 == 0) 0.28f else -0.26f)) * rOuter,
            endV = GALAXY_CENTER_V + sin(angle + (if (i % 2 == 0) 0.28f else -0.26f)) * rOuter,
            bendSign = if (i % 2 == 0) 1f else -1f,
            freqMul = 1.25f + (i % 3) * 0.45f,
            seedOffset = i * 2.17f
        )
    }

    private val appContext: Context = context.applicationContext
    private var processedRelicBitmap: Bitmap? = null
    private var processedGalaxyDiscBitmap: Bitmap? = null
    private var processedTargetPx: Int = 0

    private val relicDestRect = RectF()
    private val galaxyDestRect = RectF()
    private val auraOvalRect = RectF()
    private val diamondPath = Path()
    private val lightningPath = Path()
    private val starPath = Path()
    private val overlayShaderMatrix = Matrix()

    private val relicBitmapPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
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

    private val diamondFlashPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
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

    private val lightningAuraPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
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

    private val lightningCorePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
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

    private val sparkPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            blendMode = BlendMode.SCREEN
        } else {
            @Suppress("DEPRECATION")
            xfermode = PorterDuffXfermode(PorterDuff.Mode.SCREEN)
        }
    }

    private var cachedGold: Int = 0
    private var cachedViolet: Int = 0
    private var cachedGalaxyBlue: Int = 0

    private var relicAuraShader: RadialGradient? = null
    private var orbGlowShader: RadialGradient? = null
    private var galaxyCoreShader: RadialGradient? = null

    private var lastElapsedMs: Float = -1f
    private var relicPhaseSec: Float = 0f

    init {
        HybridSkinBitmapCache.prewarmAsync(appContext, R.drawable.core_skin_reliquia_astral)
    }

    override fun onSizeChanged(w: Int, h: Int, coreRect: RectF, currentSpec: CoreSkinSpec) {
        val renderMin = max(min(w, h).toFloat(), coreRect.width() / 0.505f)
        val targetPx = (renderMin * 0.92f).toInt().coerceIn(32, 1024)
        ensureProcessedBitmaps(targetPx)
    }

    override fun onSpecChanged(spec: CoreSkinSpec, coreRect: RectF) {
        cachedGold = 0
        cachedViolet = 0
        cachedGalaxyBlue = 0
        lastElapsedMs = -1f
    }

    override fun onHostPaused() {
        lastElapsedMs = -1f
    }

    override fun getTelemetryAnchor(cx: Float, cy: Float, coreRect: RectF, outPoint: PointF) {
        val coreR = coreRect.width() * 0.50f
        outPoint.set(cx + coreR * 1.18f, cy + coreR * 1.18f)
    }

    override fun getOrbitExclusionRadius(coreRect: RectF): Float {
        return coreRect.width() * 0.92f
    }

    private fun ensureProcessedBitmaps(targetPx: Int) {
        if (targetPx <= 0) return
        val existing = processedRelicBitmap
        val existingDisc = processedGalaxyDiscBitmap
        if (existing != null &&
            !existing.isRecycled &&
            existingDisc != null &&
            !existingDisc.isRecycled &&
            processedTargetPx == targetPx
        ) {
            return
        }

        val master = HybridSkinBitmapCache.getOrLoad(
            appContext,
            R.drawable.core_skin_reliquia_astral
        )?.takeIf { !it.isRecycled } ?: return

        val scaled = if (master.width == targetPx && master.height == targetPx) {
            master.copy(Bitmap.Config.ARGB_8888, true)
        } else {
            val rawScaled = Bitmap.createScaledBitmap(master, targetPx, targetPx, true)
            if (rawScaled.isMutable) rawScaled else rawScaled.copy(Bitmap.Config.ARGB_8888, true).also {
                if (rawScaled !== master && !rawScaled.isRecycled) rawScaled.recycle()
            }
        }

        val discBmp = extractGalaxyDiscBitmap(scaled)
        applyRelicIsolationMask(scaled)

        val prevRelic = processedRelicBitmap
        if (prevRelic != null && prevRelic !== master && prevRelic !== scaled && !prevRelic.isRecycled) {
            prevRelic.recycle()
        }
        val prevDisc = processedGalaxyDiscBitmap
        if (prevDisc != null && prevDisc !== discBmp && !prevDisc.isRecycled) {
            prevDisc.recycle()
        }
        processedRelicBitmap = scaled
        processedGalaxyDiscBitmap = discBmp
        processedTargetPx = targetPx
    }

    /**
     * Extracts the central circular spiral galaxy disc with smooth edge feathering so it can
     * rotate slowly in real time while leaving the golden diamond frame stationary.
     */
    private fun extractGalaxyDiscBitmap(source: Bitmap): Bitmap {
        val size = source.width
        val discSize = max(16, (size * GALAXY_DISC_DIAMETER_RATIO).toInt())
        val cxPx = size * GALAXY_CENTER_U
        val cyPx = size * GALAXY_CENTER_V
        val radiusPx = discSize * 0.5f

        val left = (cxPx - radiusPx).toInt().coerceIn(0, max(0, size - discSize))
        val top = (cyPx - radiusPx).toInt().coerceIn(0, max(0, size - discSize))
        val w = min(discSize, size - left)
        val h = min(discSize, size - top)

        val disc = Bitmap.createBitmap(source, left, top, w, h)
            .copy(Bitmap.Config.ARGB_8888, true)
        val pixels = IntArray(w * h)
        disc.getPixels(pixels, 0, w, 0, 0, w, h)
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
                if (rNorm >= 0.98f) {
                    pixels[rowOff + x] = 0
                } else {
                    val radialMask = 1f - smoothstep(0.68f, 0.98f, rNorm)
                    val outA = max(a, (242f * (1f - smoothstep(0.35f, 0.85f, rNorm))).toInt())
                    val finalA = (outA * radialMask).toInt().coerceIn(0, 255)
                    pixels[rowOff + x] = (finalA shl 24) or (c and 0x00FFFFFF)
                }
            }
        }
        disc.setPixels(pixels, 0, w, 0, 0, w, h)
        return disc
    }

    /**
     * Preserves solid interior opacity inside the golden diamond frame, 4 vertex orbs,
     * floating blue crystals, and sphere, while applying smooth outer-edge feathering that
     * keeps all 4 golden diamond tips cleanly unclipped and fades stray corner blur.
     */
    private fun applyRelicIsolationMask(bitmap: Bitmap) {
        val w = bitmap.width
        val h = bitmap.height
        if (w <= 1 || h <= 1) return

        val pixels = IntArray(w * h)
        bitmap.getPixels(pixels, 0, w, 0, 0, w, h)
        val invWm1 = 1f / (w - 1).toFloat()
        val invHm1 = 1f / (h - 1).toFloat()

        for (py in 0 until h) {
            val v = py * invHm1
            val rowOff = py * w
            for (px in 0 until w) {
                val u = px * invWm1
                val c = pixels[rowOff + px]
                val a0 = (c ushr 24) and 0xFF
                if (a0 == 0) continue

                var r = (c ushr 16) and 0xFF
                var g = (c ushr 8) and 0xFF
                var b = c and 0xFF
                var newA = a0.toFloat()

                // Distance inside the centered golden diamond (tips sit at |u-0.5| + |v-0.5| ~= 0.455)
                val diamondSpan = abs(u - 0.5f) + abs(v - 0.5f)
                val rCenter = hypot(u - GALAXY_CENTER_U, v - GALAXY_CENTER_V)
                val insideRelicCore = diamondSpan <= 0.465f || rCenter <= 0.305f

                // Recover solid density inside the central sphere & golden frame so light wallpapers never bleed through
                if (insideRelicCore && a0 >= 28) {
                    val bodyWeight = smoothstep(28f, 92f, a0.toFloat())
                    val targetAlpha = if (rCenter <= 0.30f) 246f else 238f
                    if (targetAlpha > newA && bodyWeight > 0.001f) {
                        val boostedA = newA + (targetAlpha - newA) * bodyWeight
                        val rgbRatio = newA / max(1f, boostedA)
                        r = (r * rgbRatio).toInt().coerceIn(0, 255)
                        g = (g * rgbRatio).toInt().coerceIn(0, 255)
                        b = (b * rgbRatio).toInt().coerceIn(0, 255)
                        newA = boostedA
                    }
                }

                // Keep all 4 diamond tips (0.045..0.955) 100% intact while feathering only extreme canvas edges
                val edgeDist = min(min(u, 1f - u), min(v, 1f - v))
                val outerRectFade = smoothstep(0.004f, 0.028f, edgeDist)
                // Gently attenuate blurred foreground corner artifacts outside the diamond boundary
                val outsideDiamondFade = 1f - smoothstep(0.50f, 0.66f, diamondSpan) * 0.88f

                val finalA = (newA * outerRectFade * outsideDiamondFade).toInt().coerceIn(0, 255)
                pixels[rowOff + px] = if (finalA <= 1) {
                    0
                } else {
                    (finalA shl 24) or (r shl 16) or (g shl 8) or b
                }
            }
        }

        bitmap.setPixels(pixels, 0, w, 0, 0, w, h)
    }

    private fun ensureShaders(gold: Int, violet: Int, galaxyBlue: Int) {
        if (relicAuraShader != null &&
            orbGlowShader != null &&
            galaxyCoreShader != null &&
            cachedGold == gold &&
            cachedViolet == violet &&
            cachedGalaxyBlue == galaxyBlue
        ) {
            return
        }
        cachedGold = gold
        cachedViolet = violet
        cachedGalaxyBlue = galaxyBlue

        relicAuraShader = RadialGradient(
            0f,
            0f,
            100f,
            intArrayOf(
                withColorAlpha(violet, 138),
                withColorAlpha(gold, 108),
                withColorAlpha(galaxyBlue, 48),
                Color.TRANSPARENT
            ),
            floatArrayOf(0f, 0.42f, 0.74f, 1f),
            Shader.TileMode.CLAMP
        )

        orbGlowShader = RadialGradient(
            0f,
            0f,
            100f,
            intArrayOf(
                withColorAlpha(Color.WHITE, 235),
                withColorAlpha(violet, 205),
                withColorAlpha(gold, 118),
                Color.TRANSPARENT
            ),
            floatArrayOf(0f, 0.30f, 0.68f, 1f),
            Shader.TileMode.CLAMP
        )

        galaxyCoreShader = RadialGradient(
            0f,
            0f,
            100f,
            intArrayOf(
                withColorAlpha(Color.WHITE, 255),
                withColorAlpha(galaxyBlue, 235),
                withColorAlpha(violet, 145),
                Color.TRANSPARENT
            ),
            floatArrayOf(0f, 0.24f, 0.62f, 1f),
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
        val cfg = spec.reliquiaAstralBodyOrDefault()

        val focusDim = state.focusDimension(0.38f)
        val bitmapDim = if (state.isSizeTransitioning && state.targetMinDim > 0f) {
            state.targetFocusDimension(0.38f)
        } else {
            focusDim
        }
        val targetPx = (bitmapDim * 0.92f).toInt().coerceIn(32, 1024)
        if (processedRelicBitmap == null ||
            processedGalaxyDiscBitmap == null ||
            (!state.isSizeTransitioning && processedTargetPx != targetPx)
        ) {
            ensureProcessedBitmaps(targetPx)
        }
        val relicBmp = processedRelicBitmap ?: return
        val galaxyDiscBmp = processedGalaxyDiscBitmap ?: return

        val gold = when {
            stealth -> StealthVisualPalette.COLOR_STEALTH_AMBER
            state.customAccentEnabled -> lerpRgb(state.customSecondaryColor, cfg.goldColor, 0.45f)
            else -> cfg.goldColor
        }
        val violet = when {
            stealth -> StealthVisualPalette.COLOR_STEALTH_CYAN_DIM
            state.customAccentEnabled -> state.customPrimaryColor
            else -> cfg.plasmaVioletColor
        }
        val galaxyBlue = when {
            stealth -> StealthVisualPalette.COLOR_STEALTH_CYAN
            state.customAccentEnabled -> lerpRgb(state.customPrimaryColor, cfg.galaxyBlueColor, 0.45f)
            else -> cfg.galaxyBlueColor
        }

        if (!staticFrame) {
            if (lastElapsedMs < 0f || elapsedMs < lastElapsedMs) {
                lastElapsedMs = elapsedMs
            } else {
                val deltaSec = ((elapsedMs - lastElapsedMs).coerceIn(0f, 100f)) / 1000f
                lastElapsedMs = elapsedMs
                relicPhaseSec = (relicPhaseSec + deltaSec) % 3600f
            }
        }

        val stealthMul = if (stealth) StealthVisualPalette.GLOW_INTENSITY_FACTOR else 1f
        val glowFactor = spec.glowIntensity * state.customGlowFactor * stealthMul
        val voiceAmp = if (stealth) 0f else state.voiceAmplitude.coerceIn(0f, 1f)
        val tSec = relicPhaseSec

        // Keep centered inside renderBounds so all 4 golden diamond tips stay unclipped during levitation & tap flash
        val boundHalf = if (state.renderBounds.isEmpty) {
            focusDim * 0.46f
        } else {
            min(state.renderBounds.width(), state.renderBounds.height()) * 0.465f
        }
        val drawHalf = min(focusDim * 0.46f, boundHalf)
        val drawSize = drawHalf * 2f
        val destLeft = cx - drawHalf
        val destTop = cy - drawHalf
        relicDestRect.set(destLeft, destTop, destLeft + drawSize, destTop + drawSize)

        ensureShaders(gold, violet, galaxyBlue)

        // Tap burst reaction: 680ms golden frame flash + intense violet plasma arc flicker
        val tapElapsed = state.tapBurstElapsedMs
        val hasTapBurst = !staticFrame && tapElapsed >= 0f && tapElapsed < TAP_FLASH_DURATION_MS
        val tapProgress = if (hasTapBurst) (tapElapsed / TAP_FLASH_DURATION_MS).coerceIn(0f, 1f) else 0f
        val tapEnvelope = if (hasTapBurst) sin(tapProgress * PI.toFloat()).pow(0.72f) else 0f
        val flashBell = if (hasTapBurst) {
            val d = (tapProgress - 0.22f) / 0.18f
            (exp(-d * d) * sin(tapProgress * PI.toFloat()).pow(0.35f)).coerceIn(0f, 1f)
        } else {
            0f
        }

        // Gentle vertical levitation of the entire artifact
        val levPeriodSec = max(1.6f, cfg.levitationPeriodMs / 1000f)
        val levWave = if (staticFrame) 0f else sin((tSec / levPeriodSec) * (2f * PI.toFloat()))
        val levOffsetY = -levWave * drawHalf * 0.024f - tapEnvelope * drawHalf * 0.026f

        val breathWave = if (staticFrame) 0f else sin((tSec / max(1.6f, spec.breathPeriodMs / 1000f)) * (2f * PI.toFloat()))
        val breathScale = 1f + 0.010f * breathWave + 0.022f * tapEnvelope
        val pressScale = if (state.isPressed && !hasTapBurst) 0.965f else 1f
        val totalScale = breathScale * pressScale

        val galaxyCx = destLeft + drawSize * GALAXY_CENTER_U
        val galaxyCy = destTop + drawSize * GALAXY_CENTER_V

        // 1. Ambient gold-violet aura behind the diamond relic
        val auraAlpha = StealthVisualPalette.scaleAlpha(
            ((50f + 34f * pulse + 120f * voiceAmp + 88f * flashBell) * glowFactor)
                .toInt().coerceIn(12, 238),
            stealth
        )
        if (auraAlpha > 3) {
            val auraR = max(1f, drawHalf * (1.04f + 0.06f * pulse + 0.15f * voiceAmp + 0.12f * tapEnvelope))
            overlayShaderMatrix.setScale(auraR / 100f, auraR / 100f)
            overlayShaderMatrix.postTranslate(cx, cy + levOffsetY * 0.5f)
            relicAuraShader?.setLocalMatrix(overlayShaderMatrix)
            screenGlowPaint.shader = relicAuraShader
            screenGlowPaint.alpha = auraAlpha
            auraOvalRect.set(cx - auraR, cy + levOffsetY * 0.5f - auraR, cx + auraR, cy + levOffsetY * 0.5f + auraR)
            canvas.drawOval(auraOvalRect, screenGlowPaint)
            screenGlowPaint.shader = null
        }

        // 2. Floating Astral Relic Transform (Levitation + Subtle Breath Scale)
        canvas.save()
        canvas.translate(0f, levOffsetY)
        canvas.scale(totalScale, totalScale, cx, cy)

        // 2a. Base Relic Bitmap (convertBlackToAlpha + BlendMode.SRC_OVER)
        relicBitmapPaint.colorFilter = if (stealth) StealthVisualPalette.STEALTH_ICON_COLOR_FILTER else null
        relicBitmapPaint.alpha = if (stealth) 208 else 255
        canvas.drawBitmap(relicBmp, null, relicDestRect, relicBitmapPaint)

        // 2b. Slow rotating central blue spiral galaxy disc
        val galaxyHalf = drawSize * GALAXY_DISC_DIAMETER_RATIO * 0.5f
        galaxyDestRect.set(
            galaxyCx - galaxyHalf,
            galaxyCy - galaxyHalf,
            galaxyCx + galaxyHalf,
            galaxyCy + galaxyHalf
        )
        val galaxyRotDeg = if (staticFrame) 0f else (tSec * 12f) % 360f
        canvas.save()
        canvas.rotate(galaxyRotDeg, galaxyCx, galaxyCy)
        canvas.drawBitmap(galaxyDiscBmp, null, galaxyDestRect, relicBitmapPaint)
        canvas.restore()

        // 2c. Voice-reactive luminous central galaxy core
        val voiceCoreStrength = (0.18f + 0.12f * pulse + 0.92f * voiceAmp + 0.45f * flashBell).coerceIn(0f, 1.35f)
        val coreGlowAlpha = StealthVisualPalette.scaleAlpha(
            ((54f + 195f * voiceAmp + 95f * flashBell) * glowFactor).toInt().coerceIn(0, 255),
            stealth
        )
        if (coreGlowAlpha > 3) {
            val coreR = max(1f, drawHalf * (0.12f + 0.18f * voiceAmp + 0.08f * flashBell))
            overlayShaderMatrix.setScale(coreR / 100f, coreR / 100f)
            overlayShaderMatrix.postTranslate(galaxyCx, galaxyCy)
            galaxyCoreShader?.setLocalMatrix(overlayShaderMatrix)
            screenGlowPaint.shader = galaxyCoreShader
            screenGlowPaint.alpha = coreGlowAlpha
            canvas.drawCircle(galaxyCx, galaxyCy, coreR, screenGlowPaint)
            screenGlowPaint.shader = null

            if (voiceAmp > 0.04f || flashBell > 0.05f) {
                sparkPaint.color = withColorAlpha(
                    lerpRgb(galaxyBlue, Color.WHITE, 0.55f),
                    ((165f * voiceAmp + 150f * flashBell) * glowFactor).toInt().coerceIn(0, 255)
                )
                drawFourPointStar(
                    canvas,
                    galaxyCx,
                    galaxyCy,
                    drawHalf * (0.045f + 0.065f * voiceCoreStrength),
                    sparkPaint
                )
            }
        }

        // 2d. Pulsing glow on the 4 golden diamond vertex orbs
        if (!stealth) {
            for (i in VERTEX_ORB_U.indices) {
                val orbPhase = if (staticFrame) 0.5f else 0.5f + 0.5f * sin(tSec * 2.65f + i * 1.57f)
                val orbAlpha = ((68f + 78f * orbPhase + 105f * flashBell + 82f * voiceAmp) * glowFactor)
                    .toInt().coerceIn(14, 245)
                val orbX = destLeft + drawSize * VERTEX_ORB_U[i]
                val orbY = destTop + drawSize * VERTEX_ORB_V[i]
                val orbR = max(1f, drawHalf * (0.095f + 0.032f * orbPhase + 0.045f * flashBell + 0.028f * voiceAmp))

                overlayShaderMatrix.setScale(orbR / 100f, orbR / 100f)
                overlayShaderMatrix.postTranslate(orbX, orbY)
                orbGlowShader?.setLocalMatrix(overlayShaderMatrix)
                screenGlowPaint.shader = orbGlowShader
                screenGlowPaint.alpha = orbAlpha
                canvas.drawCircle(orbX, orbY, orbR, screenGlowPaint)
            }
            screenGlowPaint.shader = null
        }

        // 2e. Dynamic crackling violet plasma arcs (flash intensely on tap)
        if (!stealth) {
            drawVioletPlasmaArcs(
                canvas = canvas,
                destLeft = destLeft,
                destTop = destTop,
                drawSize = drawSize,
                strokeComp = state.strokeCompFactor(),
                tSec = tSec,
                staticFrame = staticFrame,
                hasTapBurst = hasTapBurst,
                flashBell = flashBell,
                voiceAmp = voiceAmp,
                violet = violet,
                glowFactor = glowFactor
            )
        }

        // 2f. Golden diamond frame energy flash on tap
        if (hasTapBurst && flashBell > 0.02f) {
            drawDiamondFrameFlash(
                canvas = canvas,
                destLeft = destLeft,
                destTop = destTop,
                drawSize = drawSize,
                strokeComp = state.strokeCompFactor(),
                tapProgress = tapProgress,
                flashBell = flashBell,
                gold = gold,
                glowFactor = glowFactor
            )
        }

        // 2g. Micro-sparks in violet and gold floating around the blue crystals
        if (!stealth && spec.particles.enabled && spec.particles.count > 0) {
            drawCrystalMicroSparks(
                canvas = canvas,
                destLeft = destLeft,
                destTop = destTop,
                drawSize = drawSize,
                strokeComp = state.strokeCompFactor(),
                tSec = tSec,
                flashBell = flashBell,
                voiceAmp = voiceAmp,
                gold = gold,
                violet = violet,
                glowFactor = glowFactor
            )
        }

        canvas.restore()
    }

    private fun drawVioletPlasmaArcs(
        canvas: Canvas,
        destLeft: Float,
        destTop: Float,
        drawSize: Float,
        strokeComp: Float,
        tSec: Float,
        staticFrame: Boolean,
        hasTapBurst: Boolean,
        flashBell: Float,
        voiceAmp: Float,
        violet: Int,
        glowFactor: Float
    ) {
        val flicker = if (staticFrame) {
            0.35f
        } else if (hasTapBurst) {
            0.55f + 0.45f * abs(sin(tSec * 42f))
        } else {
            0.22f + 0.28f * (0.5f + 0.5f * sin(tSec * 7.5f))
        }

        val intensity = (flicker + flashBell * 1.45f + voiceAmp * 0.55f).coerceIn(0f, 1.85f)
        val auraAlpha = ((65f * intensity + 125f * flashBell) * glowFactor).toInt().coerceIn(0, 245)
        val coreAlpha = ((90f * intensity + 145f * flashBell) * glowFactor).toInt().coerceIn(0, 255)
        if (auraAlpha <= 6 && coreAlpha <= 6) return

        lightningAuraPaint.color = withColorAlpha(violet, auraAlpha)
        lightningAuraPaint.strokeWidth = max(2.2f, drawSize * (0.0085f + 0.007f * flashBell) * strokeComp)
        lightningCorePaint.color = withColorAlpha(Color.WHITE, coreAlpha)
        lightningCorePaint.strokeWidth = max(1.0f, drawSize * (0.0028f + 0.0025f * flashBell) * strokeComp)

        for (i in plasmaArcs.indices) {
            val arc = plasmaArcs[i]
            val sx = destLeft + drawSize * arc.startU
            val sy = destTop + drawSize * arc.startV
            val ex = destLeft + drawSize * arc.endU
            val ey = destTop + drawSize * arc.endV
            val dx = ex - sx
            val dy = ey - sy
            val len = max(1f, hypot(dx, dy))
            val nx = -dy / len
            val ny = dx / len

            lightningPath.reset()
            lightningPath.moveTo(sx, sy)
            val segments = 5
            for (seg in 1 until segments) {
                val frac = seg / segments.toFloat()
                val env = sin(frac * PI.toFloat())
                val jitter = if (staticFrame) {
                    0f
                } else {
                    sin(tSec * (14f * arc.freqMul) + seg * 2.3f + arc.seedOffset)
                }
                val offset = len * (0.09f * arc.bendSign * env + 0.07f * jitter * env)
                lightningPath.lineTo(sx + dx * frac + nx * offset, sy + dy * frac + ny * offset)
            }
            lightningPath.lineTo(ex, ey)

            canvas.drawPath(lightningPath, lightningAuraPaint)
            canvas.drawPath(lightningPath, lightningCorePaint)
        }
    }

    private fun drawDiamondFrameFlash(
        canvas: Canvas,
        destLeft: Float,
        destTop: Float,
        drawSize: Float,
        strokeComp: Float,
        tapProgress: Float,
        flashBell: Float,
        gold: Int,
        glowFactor: Float
    ) {
        val topX = destLeft + drawSize * 0.50f
        val topY = destTop + drawSize * DIAMOND_TIP_MARGIN
        val rightX = destLeft + drawSize * (1f - DIAMOND_TIP_MARGIN)
        val rightY = destTop + drawSize * 0.50f
        val bottomX = topX
        val bottomY = destTop + drawSize * (1f - DIAMOND_TIP_MARGIN)
        val leftX = destLeft + drawSize * DIAMOND_TIP_MARGIN
        val leftY = rightY

        diamondPath.reset()
        diamondPath.moveTo(topX, topY)
        diamondPath.lineTo(rightX, rightY)
        diamondPath.lineTo(bottomX, bottomY)
        diamondPath.lineTo(leftX, leftY)
        diamondPath.close()

        // Outer golden flash stroke along the diamond border
        diamondFlashPaint.color = withColorAlpha(gold, (235f * flashBell * min(1.1f, glowFactor)).toInt().coerceIn(0, 255))
        diamondFlashPaint.strokeWidth = max(2.8f, drawSize * 0.022f * strokeComp)
        canvas.drawPath(diamondPath, diamondFlashPaint)

        // Crisp white-gold inner rim flash
        diamondFlashPaint.color = withColorAlpha(Color.WHITE, (215f * flashBell * min(1.1f, glowFactor)).toInt().coerceIn(0, 255))
        diamondFlashPaint.strokeWidth = max(1.4f, drawSize * 0.008f * strokeComp)
        canvas.drawPath(diamondPath, diamondFlashPaint)

        // Expanding diamond energy wave
        val waveScale = 1f + 0.14f * (1f - (1f - tapProgress).pow(2f))
        val waveAlpha = (180f * (1f - tapProgress).pow(1.25f) * glowFactor).toInt().coerceIn(0, 240)
        if (waveAlpha > 4) {
            canvas.save()
            canvas.scale(waveScale, waveScale, topX, rightY)
            diamondFlashPaint.color = withColorAlpha(gold, waveAlpha)
            diamondFlashPaint.strokeWidth = max(1.5f, drawSize * 0.009f * (1f - tapProgress * 0.5f) * strokeComp)
            canvas.drawPath(diamondPath, diamondFlashPaint)
            canvas.restore()
        }
    }

    private fun drawCrystalMicroSparks(
        canvas: Canvas,
        destLeft: Float,
        destTop: Float,
        drawSize: Float,
        strokeComp: Float,
        tSec: Float,
        flashBell: Float,
        voiceAmp: Float,
        gold: Int,
        violet: Int,
        glowFactor: Float
    ) {
        for (i in crystalSparks.indices) {
            val s = crystalSparks[i]
            val p = (s.phase + tSec * s.floatSpeed) % 1f
            val fade = smoothstep(0f, 0.22f, p) * (1f - smoothstep(0.78f, 1f, p))
            val twinkle = 0.52f + 0.48f * sin(tSec * 4.2f + i * 1.41f)
            val alpha = ((185f * fade * twinkle + 70f * flashBell + 55f * voiceAmp) * glowFactor)
                .toInt().coerceIn(0, 248)
            if (alpha <= 6) continue

            val angle = tSec * s.angularSpeed + i * 1.15f
            val orbitR = drawSize * s.orbitRadiusRatio * (0.75f + 0.35f * sin(p * PI.toFloat()))
            val px = destLeft + drawSize * s.anchorU + cos(angle) * orbitR
            val py = destTop + drawSize * s.anchorV + sin(angle) * orbitR - drawSize * 0.025f * p
            val rad = max(1.0f, drawSize * (0.0045f + 0.0052f * s.sizeRatio) * strokeComp)

            sparkPaint.color = withColorAlpha(if (s.isGold) gold else violet, alpha)
            if (s.isStar) {
                drawFourPointStar(canvas, px, py, rad * 1.75f, sparkPaint)
            } else {
                canvas.drawCircle(px, py, rad, sparkPaint)
            }
        }
    }

    private fun drawFourPointStar(canvas: Canvas, x: Float, y: Float, radius: Float, paint: Paint) {
        val inner = radius * 0.26f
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

    private fun smoothstep(edge0: Float, edge1: Float, x: Float): Float {
        if (edge1 == edge0) return if (x >= edge1) 1f else 0f
        val t = ((x - edge0) / (edge1 - edge0)).coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }

    companion object {
        private const val TAP_FLASH_DURATION_MS = 680f
        private const val GALAXY_CENTER_U = 0.505f
        private const val GALAXY_CENTER_V = 0.505f
        private const val GALAXY_DISC_DIAMETER_RATIO = 0.296f
        private const val DIAMOND_TIP_MARGIN = 0.048f

        private val VERTEX_ORB_U = floatArrayOf(0.500f, 0.870f, 0.500f, 0.130f)
        private val VERTEX_ORB_V = floatArrayOf(0.130f, 0.500f, 0.870f, 0.500f)

        // Normalized coordinates of the floating blue crystals around the sphere
        private val CRYSTAL_ANCHOR_U = floatArrayOf(0.225f, 0.700f, 0.775f, 0.625f, 0.345f, 0.225f)
        private val CRYSTAL_ANCHOR_V = floatArrayOf(0.235f, 0.165f, 0.435f, 0.765f, 0.675f, 0.475f)
    }
}
