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
 * Articulated 16x16 mesh + celestial particle renderer exclusively for the KITSUNE ASTRAL skin.
 *
 * Uses the isolated emerald-teal fox, golden halo & fanned-tails artwork
 * (R.drawable.core_skin_kitsune_astral), combining convertBlackToAlpha with a smooth
 * runtime foreground/edge transparency mask (fade-out right below the paws + radial outer
 * edge smoothing) and BlendMode.SRC_OVER / PorterDuff.Mode.SRC_OVER so the Kitsune floats
 * solidly over any wallpaper with zero rocks or rectangular border edges.
 *
 * Motion & reactivity:
 * - 16x16 canvas.drawBitmapMesh keeping face, torso & paws (x in 0.35..0.65) 100% rigid and sharp
 * - Continuous sinusoidal dx/dy breeze undulation on the lateral tail plumes (x < 0.35, x > 0.65)
 *   combined with subtle vertical levitation
 * - Soft pulsing gold-cyan glow (#FFF3B0 -> #00F5D4) on the head halo & chest jewels,
 *   scaling proportionally with voiceAmplitude during voice commands
 * - Slow floating golden stardust microparticles around the Kitsune
 * - "Despertar Celestial" 650ms tap reaction: rapid outward tail expansion, intense gold-emerald
 *   flash on both eyes and head halo, expanding circular stellar shockwave & shower of golden sparks
 */
internal class KitsuneAstralCoreRenderer(context: Context) : CoreRepresentationRenderer {
    override val rendererId: String = CoreRendererIds.KITSUNE_ASTRAL_ENTITY
    override val usesOrbitalSystem: Boolean = false
    override val dimensionSpec: SkinDimensionSpec = SkinDimensionSpec.defaultFor(
        CoreBodyMode.SKIN_PACKAGE,
        CoreSkinCompatibility.GEOMETRY_KITSUNE_ASTRAL_V1
    )

    private data class FloatingGoldDustSeed(
        val xSpread: Float,
        val speed: Float,
        val phase: Float,
        val swayFreq: Float,
        val swayAmp: Float,
        val sizeRatio: Float,
        val isFourPointStar: Boolean,
        val tintKind: Int // 0 = warm gold (#FFF3B0), 1 = rich gold (#FFD166), 2 = cyan-gold accent
    )

    private data class BurstSparkSeed(
        val angleRad: Float,
        val speedRatio: Float,
        val curveOffset: Float,
        val sizeRatio: Float,
        val isStar: Boolean,
        val isGold: Boolean
    )

    private val floatingDust = List(24) { i ->
        val golden = ((i * 0.6180339887f) % 1f) * 2f - 1f
        FloatingGoldDustSeed(
            xSpread = golden * 0.94f,
            speed = 0.095f + (i % 5) * 0.028f,
            phase = (i * 0.149f) % 1f,
            swayFreq = 1.15f + (i % 4) * 0.32f,
            swayAmp = 0.030f + (i % 3) * 0.015f,
            sizeRatio = (i % 6) / 5f,
            isFourPointStar = i % 3 == 0,
            tintKind = when {
                i % 5 == 0 -> 2
                i % 2 == 1 -> 1
                else -> 0
            }
        )
    }

    private val burstSparks = List(20) { i ->
        BurstSparkSeed(
            angleRad = (i * (2.0 * PI / 20.0) + (i % 3) * 0.14).toFloat(),
            speedRatio = 0.66f + (i % 5) * 0.11f,
            curveOffset = ((i % 2) * 2 - 1) * (0.06f + (i % 3) * 0.025f),
            sizeRatio = 0.72f + (i % 4) * 0.24f,
            isStar = i % 3 == 0,
            isGold = i % 4 != 3
        )
    }

    private val appContext: Context = context.applicationContext
    private var processedKitsuneBitmap: Bitmap? = null
    private var processedTargetPx: Int = 0

    // Pre-allocated 16x16 articulated mesh vertex buffer (17 * 17 * 2 = 578 floats, zero per-frame alloc)
    private val meshVerts = FloatArray((MESH_COLS + 1) * (MESH_ROWS + 1) * 2)

    private val kitsuneDestRect = RectF()
    private val auraOvalRect = RectF()
    private val batteryRect = RectF()
    private val starPath = Path()
    private val tailWispPath = Path()
    private val overlayShaderMatrix = Matrix()

    private val kitsuneBitmapPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            blendMode = BlendMode.SRC_OVER
        } else {
            @Suppress("DEPRECATION")
            xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_OVER)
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

    private val haloGlowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            blendMode = BlendMode.SCREEN
        } else {
            @Suppress("DEPRECATION")
            xfermode = PorterDuffXfermode(PorterDuff.Mode.SCREEN)
        }
    }

    private val jewelGlowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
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

    private var cachedGold: Int = 0
    private var cachedCyan: Int = 0

    private var astralAuraShader: RadialGradient? = null
    private var haloGlowShader: RadialGradient? = null
    private var jewelGlowShader: RadialGradient? = null
    private var eyeGlowShader: RadialGradient? = null

    private var lastElapsedMs: Float = -1f
    private var astralPhaseSec: Float = 0f

    init {
        HybridSkinBitmapCache.prewarmAsync(appContext, R.drawable.core_skin_kitsune_astral)
    }

    override fun onSizeChanged(w: Int, h: Int, coreRect: RectF, currentSpec: CoreSkinSpec) {
        val renderMin = max(min(w, h).toFloat(), coreRect.width() / 0.505f)
        val targetPx = (renderMin * 0.92f).toInt().coerceIn(32, 1024)
        ensureProcessedBitmap(targetPx)
    }

    override fun onSpecChanged(spec: CoreSkinSpec, coreRect: RectF) {
        cachedGold = 0
        cachedCyan = 0
        lastElapsedMs = -1f
    }

    override fun onHostPaused() {
        lastElapsedMs = -1f
    }

    override fun getTelemetryAnchor(cx: Float, cy: Float, coreRect: RectF, outPoint: PointF) {
        val coreR = coreRect.width() * 0.50f
        outPoint.set(cx + coreR * 1.20f, cy + coreR * 1.20f)
    }

    override fun getOrbitExclusionRadius(coreRect: RectF): Float {
        return coreRect.width() * 0.88f
    }

    private fun ensureProcessedBitmap(targetPx: Int) {
        if (targetPx <= 0) return
        val existing = processedKitsuneBitmap
        if (existing != null && !existing.isRecycled && processedTargetPx == targetPx) {
            return
        }
        val master = HybridSkinBitmapCache.getOrLoad(
            appContext,
            R.drawable.core_skin_kitsune_astral
        )?.takeIf { !it.isRecycled } ?: return

        val scaled = if (master.width == targetPx && master.height == targetPx) {
            master.copy(Bitmap.Config.ARGB_8888, true)
        } else {
            val rawScaled = Bitmap.createScaledBitmap(master, targetPx, targetPx, true)
            if (rawScaled.isMutable) rawScaled else rawScaled.copy(Bitmap.Config.ARGB_8888, true).also {
                if (rawScaled !== master && !rawScaled.isRecycled) rawScaled.recycle()
            }
        }

        applyKitsuneIsolationAndBodyMask(scaled)

        val prev = processedKitsuneBitmap
        if (prev != null && prev !== master && prev !== scaled && !prev.isRecycled) {
            prev.recycle()
        }
        processedKitsuneBitmap = scaled
        processedTargetPx = targetPx
    }

    /**
     * Combines convertBlackToAlpha with:
     * 1) Solid-fox opacity recovery inside the emerald-teal body/head/ears/paws so the fox stays
     *    vibrant and solid over both dark and bright wallpapers.
     * 2) Smooth runtime transparency mask (gradual fade-out below the paws + radial border fade)
     *    so rocks and rectangular outer edges remain 100% invisible.
     */
    private fun applyKitsuneIsolationAndBodyMask(bitmap: Bitmap) {
        val w = bitmap.width
        val h = bitmap.height
        if (w <= 1 || h <= 1) return

        val total = w * h
        val pixels = IntArray(total)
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

                // 1. Solidify the central emerald-teal fox silhouette (head, torso & paws)
                // Re-scales un-premultiplied RGB by (a0 / newA) to preserve exact dark-teal shading
                var newA = a0.toFloat()
                if (a0 >= 38 && u in 0.405f..0.590f && v in 0.215f..0.892f) {
                    val bodyHalfW = if (v < 0.74f) 0.088f else 0.068f
                    val bx = abs(u - 0.496f) / bodyHalfW
                    val by = when {
                        v < 0.24f -> (0.24f - v) / 0.025f
                        v > 0.875f -> (v - 0.875f) / 0.017f
                        else -> 0f
                    }
                    val bDist = hypot(bx, by)
                    val bodyWeight = (1f - smoothstep(0.68f, 1.05f, bDist)) * smoothstep(38f, 96f, a0.toFloat())
                    if (bodyWeight > 0.001f) {
                        val boostedA = newA + (255f - newA) * bodyWeight
                        val rgbRatio = newA / max(1f, boostedA)
                        r = (r * rgbRatio).toInt().coerceIn(0, 255)
                        g = (g * rgbRatio).toInt().coerceIn(0, 255)
                        b = (b * rgbRatio).toInt().coerceIn(0, 255)
                        newA = boostedA
                    }
                }

                // 2. Smooth gradual fade-out below the paws to erase any rock horizon
                val botTopV: Float
                val botEndV: Float
                when {
                    u < 0.34f -> {
                        botTopV = 0.745f
                        botEndV = 0.805f
                    }
                    u < 0.415f -> {
                        val k = smoothstep(0.34f, 0.415f, u)
                        botTopV = 0.745f + (0.875f - 0.745f) * k
                        botEndV = 0.805f + (0.903f - 0.805f) * k
                    }
                    u <= 0.585f -> {
                        botTopV = 0.875f
                        botEndV = 0.903f
                    }
                    u < 0.66f -> {
                        val k = smoothstep(0.585f, 0.66f, u)
                        botTopV = 0.875f + (0.865f - 0.875f) * k
                        botEndV = 0.903f + (0.915f - 0.903f) * k
                    }
                    u <= 0.82f -> {
                        botTopV = 0.865f
                        botEndV = 0.915f
                    }
                    else -> {
                        val k = smoothstep(0.82f, 0.96f, u)
                        botTopV = 0.865f + (0.765f - 0.865f) * k
                        botEndV = 0.915f + (0.835f - 0.915f) * k
                    }
                }
                val bottomMask = 1f - smoothstep(botTopV, botEndV, v)

                // 3. Radial outer border smoothing (guarantees zero sharp/rectangular edges)
                val rx = (u - 0.50f) / 0.480f
                val ry = (v - 0.48f) / 0.450f
                val radialMask = 1f - smoothstep(0.76f, 1.00f, hypot(rx, ry))

                val finalA = (newA * bottomMask * radialMask).toInt().coerceIn(0, 255)
                pixels[rowOff + px] = if (finalA <= 1) {
                    0
                } else {
                    (finalA shl 24) or (r shl 16) or (g shl 8) or b
                }
            }
        }

        bitmap.setPixels(pixels, 0, w, 0, 0, w, h)
    }

    private fun ensureShaders(gold: Int, cyan: Int) {
        if (astralAuraShader != null &&
            haloGlowShader != null &&
            jewelGlowShader != null &&
            eyeGlowShader != null &&
            cachedGold == gold &&
            cachedCyan == cyan
        ) {
            return
        }
        cachedGold = gold
        cachedCyan = cyan

        astralAuraShader = RadialGradient(
            0f,
            0f,
            100f,
            intArrayOf(
                withColorAlpha(gold, 118),
                withColorAlpha(cyan, 112),
                withColorAlpha(cyan, 34),
                Color.TRANSPARENT
            ),
            floatArrayOf(0f, 0.40f, 0.74f, 1f),
            Shader.TileMode.CLAMP
        )

        haloGlowShader = RadialGradient(
            0f,
            0f,
            100f,
            intArrayOf(
                withColorAlpha(Color.WHITE, 232),
                withColorAlpha(gold, 215),
                withColorAlpha(cyan, 125),
                Color.TRANSPARENT
            ),
            floatArrayOf(0f, 0.30f, 0.68f, 1f),
            Shader.TileMode.CLAMP
        )

        jewelGlowShader = RadialGradient(
            0f,
            0f,
            100f,
            intArrayOf(
                withColorAlpha(Color.WHITE, 215),
                withColorAlpha(cyan, 200),
                withColorAlpha(gold, 122),
                Color.TRANSPARENT
            ),
            floatArrayOf(0f, 0.34f, 0.68f, 1f),
            Shader.TileMode.CLAMP
        )

        eyeGlowShader = RadialGradient(
            0f,
            0f,
            100f,
            intArrayOf(
                withColorAlpha(Color.WHITE, 245),
                withColorAlpha(gold, 220),
                withColorAlpha(cyan, 130),
                Color.TRANSPARENT
            ),
            floatArrayOf(0f, 0.32f, 0.68f, 1f),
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

        val focusDim = state.focusDimension(0.38f)
        val bitmapDim = if (state.isSizeTransitioning && state.targetMinDim > 0f) {
            state.targetFocusDimension(0.38f)
        } else {
            focusDim
        }
        val targetPx = (bitmapDim * 0.92f).toInt().coerceIn(32, 1024)
        if (processedKitsuneBitmap == null || (!state.isSizeTransitioning && processedTargetPx != targetPx)) {
            ensureProcessedBitmap(targetPx)
        }
        val kitsuneBmp = processedKitsuneBitmap ?: return

        val gold = when {
            stealth -> StealthVisualPalette.COLOR_STEALTH_CYAN_SOFT
            state.customAccentEnabled -> lerpRgb(state.customSecondaryColor, COLOR_ASTRAL_GOLD, 0.55f)
            else -> COLOR_ASTRAL_GOLD
        }
        val cyan = when {
            stealth -> StealthVisualPalette.COLOR_STEALTH_CYAN
            state.customAccentEnabled -> state.customPrimaryColor
            else -> lerpRgb(cfg.astralCyanColor, COLOR_ASTRAL_CYAN, 0.5f)
        }

        if (!staticFrame) {
            if (lastElapsedMs < 0f || elapsedMs < lastElapsedMs) {
                lastElapsedMs = elapsedMs
            } else {
                val deltaSec = ((elapsedMs - lastElapsedMs).coerceIn(0f, 100f)) / 1000f
                lastElapsedMs = elapsedMs
                astralPhaseSec = (astralPhaseSec + deltaSec) % 3600f
            }
        }

        val stealthMul = if (stealth) StealthVisualPalette.GLOW_INTENSITY_FACTOR else 1f
        val glowFactor = spec.glowIntensity * state.customGlowFactor * stealthMul
        val voiceAmp = if (stealth) 0f else state.voiceAmplitude.coerceIn(0f, 1f)
        val tSec = astralPhaseSec

        // Fox entity stays crisp and focused over hitBox; outer aurora wisps & stardust expand across renderBounds
        val drawHalf = focusDim * 0.45f
        val drawSize = drawHalf * 2f
        val destLeft = cx - drawHalf
        val destTop = cy - drawHalf
        kitsuneDestRect.set(destLeft, destTop, destLeft + drawSize, destTop + drawSize)

        val boundHalfX = if (state.renderBounds.isEmpty) drawHalf else max(drawHalf, state.renderBounds.width() * 0.48f)
        val boundHalfY = if (state.renderBounds.isEmpty) drawHalf else max(drawHalf, state.renderBounds.height() * 0.48f)
        val boundMinHalf = min(boundHalfX, boundHalfY)
        val expT = state.expansionProgress()

        ensureShaders(gold, cyan)

        // "Despertar Celestial" click reaction: 0f -> 1f over 650ms
        val tapElapsed = state.tapBurstElapsedMs
        val hasTapBurst = !staticFrame && tapElapsed >= 0f && tapElapsed < CLICK_AWAKENING_DURATION_MS
        val clickAnim = if (hasTapBurst) (tapElapsed / CLICK_AWAKENING_DURATION_MS).coerceIn(0f, 1f) else 0f
        // Quick outward tail fan envelope + bright eye/halo flash peaking early (~28%) and settling cleanly
        val tailFlareEnv = if (hasTapBurst) sin(clickAnim * PI.toFloat()).pow(0.72f) else 0f
        val flashBell = if (hasTapBurst) {
            val d = (clickAnim - 0.26f) / 0.20f
            (exp(-d * d) * sin(clickAnim * PI.toFloat()).pow(0.35f)).coerceIn(0f, 1f)
        } else {
            0f
        }

        // Subtle vertical levitation & micro-breathe
        val levPeriodSec = max(1.6f, cfg.levitationPeriodMs / 1000f)
        val levWave = if (staticFrame) 0f else sin((tSec / levPeriodSec) * (2.0 * PI).toFloat())
        val levOffsetY = -levWave * drawHalf * 0.024f - tailFlareEnv * drawHalf * 0.042f

        val breathWave = if (staticFrame) 0f else sin((tSec / max(1.8f, spec.breathPeriodMs / 1000f)) * (2.0 * PI).toFloat())
        val breathScale = 1.0f + 0.011f * breathWave + 0.020f * tailFlareEnv
        val pressScale = if (state.isPressed && !hasTapBurst) 0.965f else 1f
        val totalScale = breathScale * pressScale

        // Compute articulated 16x16 bitmap mesh (center 0.35..0.65 rigid; tails <0.35 / >0.65 flowing)
        updateKitsuneMesh(
            left = destLeft,
            top = destTop,
            drawSize = drawSize,
            staticFrame = staticFrame,
            tSec = tSec,
            tailFlareEnv = tailFlareEnv
        )

        // Normalized feature coordinates measured on the 768x768 isolated artwork
        val haloCx = destLeft + drawSize * HALO_U
        val haloCy = destTop + drawSize * HALO_V
        val leftEyeCx = destLeft + drawSize * LEFT_EYE_U
        val leftEyeCy = destTop + drawSize * LEFT_EYE_V
        val rightEyeCx = destLeft + drawSize * RIGHT_EYE_U
        val rightEyeCy = destTop + drawSize * RIGHT_EYE_V

        // 1. Soft gold-cyan cosmic aura behind the Kitsune expanding cleanly across renderBounds
        val auraAlpha = StealthVisualPalette.scaleAlpha(
            ((48f + 34f * pulse + 125f * voiceAmp + 72f * flashBell) * glowFactor)
                .toInt()
                .coerceIn(12, 235),
            stealth
        )
        if (auraAlpha > 3) {
            val auraMul = 0.88f + 0.06f * pulse + 0.14f * voiceAmp + 0.10f * tailFlareEnv
            val auraRx = min(boundHalfX, max(drawHalf * 1.08f, boundHalfX * 0.94f) * auraMul)
            val auraRy = min(boundHalfY, max(drawHalf * 1.08f, boundHalfY * 0.94f) * auraMul)
            val shiftY = levOffsetY * 0.45f
            overlayShaderMatrix.setScale(max(1f, auraRx) / 100f, max(1f, auraRy) / 100f)
            overlayShaderMatrix.postTranslate(cx, cy + shiftY)
            astralAuraShader?.setLocalMatrix(overlayShaderMatrix)
            auraGlowPaint.shader = astralAuraShader
            auraGlowPaint.alpha = auraAlpha
            auraOvalRect.set(cx - auraRx, cy + shiftY - auraRy, cx + auraRx, cy + shiftY + auraRy)
            canvas.drawOval(auraOvalRect, auraGlowPaint)
            auraGlowPaint.shader = null
        }

        // 1b. Subtle peripheral astral gold-cyan ribbons in EXPANDED / IMMERSIVE modes
        if (expT > 0.04f && !staticFrame) {
            drawExpandedTailRibbons(
                canvas = canvas,
                state = state,
                cx = cx,
                cy = cy + levOffsetY * 0.5f,
                boundHalfX = boundHalfX,
                boundHalfY = boundHalfY,
                expT = expT,
                tSec = tSec,
                gold = gold,
                cyan = cyan,
                tailFlareEnv = tailFlareEnv,
                voiceAmp = voiceAmp,
                glowFactor = glowFactor
            )
        }

        // 2. Floating Articulated Kitsune Entity (16x16 Mesh + Pulsing Halo, Chest Jewels & Eyes)
        canvas.save()
        canvas.translate(0f, levOffsetY)
        canvas.scale(totalScale, totalScale, cx, cy)

        // 2a. Continuous pulsing gold-cyan glow (#FFF3B0 -> #00F5D4) on the head halo (voice-reactive)
        val haloWave = if (staticFrame) 0.4f else 0.5f + 0.5f * sin(tSec * 2.4f)
        val haloBaseAlpha = StealthVisualPalette.scaleAlpha(
            ((86f + 56f * haloWave + 145f * voiceAmp + 135f * flashBell) * glowFactor)
                .toInt()
                .coerceIn(22, 255),
            stealth
        )
        if (haloBaseAlpha > 3) {
            val haloR = max(1f, drawHalf * (0.28f + 0.06f * haloWave + 0.22f * voiceAmp + 0.26f * flashBell))
            overlayShaderMatrix.setScale(haloR / 100f, haloR / 100f)
            overlayShaderMatrix.postTranslate(haloCx, haloCy)
            haloGlowShader?.setLocalMatrix(overlayShaderMatrix)
            haloGlowPaint.shader = haloGlowShader
            haloGlowPaint.alpha = haloBaseAlpha
            canvas.drawCircle(haloCx, haloCy, haloR, haloGlowPaint)
            haloGlowPaint.shader = null
        }

        // 2b. 16x16 Articulated Mesh via BlendMode.SRC_OVER / PorterDuff.Mode.SRC_OVER
        kitsuneBitmapPaint.colorFilter = if (stealth) StealthVisualPalette.STEALTH_ICON_COLOR_FILTER else null
        kitsuneBitmapPaint.alpha = if (stealth) 205 else 255
        canvas.drawBitmapMesh(
            kitsuneBmp,
            MESH_COLS,
            MESH_ROWS,
            meshVerts,
            0,
            null,
            0,
            kitsuneBitmapPaint
        )

        // 2c. Head halo top shimmer & intense celestial flash on tap + voice pulse
        if (haloBaseAlpha > 3) {
            val topHaloAlpha = ((48f + 42f * haloWave + 115f * voiceAmp + 150f * flashBell) * glowFactor)
                .toInt()
                .coerceIn(0, 255)
                .let { StealthVisualPalette.scaleAlpha(it, stealth) }
            if (topHaloAlpha > 3) {
                val innerHaloR = max(1f, drawHalf * (0.17f + 0.04f * haloWave + 0.16f * voiceAmp + 0.22f * flashBell))
                overlayShaderMatrix.setScale(innerHaloR / 100f, innerHaloR / 100f)
                overlayShaderMatrix.postTranslate(haloCx, haloCy)
                haloGlowShader?.setLocalMatrix(overlayShaderMatrix)
                haloGlowPaint.shader = haloGlowShader
                haloGlowPaint.alpha = topHaloAlpha
                canvas.drawCircle(haloCx, haloCy, innerHaloR, haloGlowPaint)
                haloGlowPaint.shader = null
            }

            if (flashBell > 0.04f || voiceAmp > 0.08f) {
                val starR = drawHalf * (0.045f + 0.042f * voiceAmp + 0.075f * flashBell)
                sparkPaint.color = withColorAlpha(
                    lerpRgb(gold, COLOR_ASTRAL_CYAN, 0.35f * haloWave),
                    ((165f * flashBell + 125f * voiceAmp) * glowFactor).toInt().coerceIn(0, 255)
                )
                drawFourPointStar(canvas, haloCx, haloCy, starR, sparkPaint)
            }
        }

        // 2d. Chest jewels pulsing in gold-cyan (#FFF3B0 -> #00F5D4), reacting to voiceAmplitude
        val jewelPulse = if (staticFrame) 0.4f else 0.5f + 0.5f * sin(tSec * 2.9f + 0.8f)
        val jewelAlpha = StealthVisualPalette.scaleAlpha(
            ((66f + 50f * jewelPulse + 148f * voiceAmp + 95f * flashBell) * glowFactor)
                .toInt()
                .coerceIn(18, 250),
            stealth
        )
        if (jewelAlpha > 3) {
            val jScale = 0.82f + 0.20f * jewelPulse + 0.65f * voiceAmp + 0.42f * flashBell
            drawJewelGlow(canvas, destLeft + drawSize * CHEST_JEWEL_U, destTop + drawSize * UPPER_JEWEL_V, drawHalf * 0.078f * jScale, jewelAlpha)
            drawJewelGlow(canvas, destLeft + drawSize * CHEST_JEWEL_U, destTop + drawSize * MID_JEWEL_V, drawHalf * 0.052f * jScale, (jewelAlpha * 0.84f).toInt())
            drawJewelGlow(canvas, destLeft + drawSize * CHEST_JEWEL_U, destTop + drawSize * LOWER_JEWEL_V, drawHalf * 0.064f * jScale, (jewelAlpha * 0.92f).toInt())
        }

        // 2e. Eyes: subtle living luminescence + intense gold-emerald flash during "Despertar Celestial"
        val eyePulse = if (staticFrame) 0.35f else 0.5f + 0.5f * sin(tSec * 2.2f + 1.1f)
        val eyeAlpha = StealthVisualPalette.scaleAlpha(
            ((52f + 32f * eyePulse + 75f * voiceAmp + 215f * flashBell) * glowFactor)
                .toInt()
                .coerceIn(14, 255),
            stealth
        )
        if (eyeAlpha > 3) {
            val eyeScale = 0.72f + 0.14f * eyePulse + 0.32f * voiceAmp + 0.85f * flashBell
            drawEyeGlow(canvas, leftEyeCx, leftEyeCy, drawHalf, eyeScale, eyeAlpha)
            drawEyeGlow(canvas, rightEyeCx, rightEyeCy, drawHalf, eyeScale, eyeAlpha)

            if (flashBell > 0.06f) {
                val eyeStarR = drawHalf * (0.048f * flashBell)
                sparkPaint.color = withColorAlpha(
                    lerpRgb(COLOR_ASTRAL_GOLD, COLOR_ASTRAL_CYAN, 0.42f),
                    (245f * flashBell * min(1.1f, glowFactor)).toInt().coerceIn(0, 255)
                )
                drawFourPointStar(canvas, leftEyeCx, leftEyeCy, eyeStarR, sparkPaint)
                drawFourPointStar(canvas, rightEyeCx, rightEyeCy, eyeStarR, sparkPaint)
            }
        }

        canvas.restore() // end levitation + breath transform

        // 3. Slow floating golden microparticles around the Kitsune across renderBounds
        if (!stealth && spec.particles.enabled && spec.particles.count > 0) {
            drawFloatingGoldenMicroparticles(
                canvas = canvas,
                cx = cx,
                cy = cy + levOffsetY * 0.35f,
                half = drawHalf,
                boundHalfX = boundHalfX,
                boundHalfY = boundHalfY,
                strokeComp = state.strokeCompFactor(),
                tSec = tSec,
                gold = gold,
                cyan = cyan,
                tailFlareEnv = tailFlareEnv,
                voiceAmp = voiceAmp,
                glowFactor = glowFactor
            )
        }

        // 4. "Despertar Celestial" Tap Burst: expanding circular stellar wave + golden spark shower
        if (hasTapBurst) {
            val ease = 1f - (1f - clickAnim).pow(2.15f)
            val fade = (1f - clickAnim).pow(1.25f)
            val maxRingR = max(drawHalf * 1.10f, boundMinHalf * 0.96f)

            val outerRingR = drawHalf * 0.24f + (maxRingR - drawHalf * 0.24f) * ease
            waveRingPaint.strokeWidth = state.scaledStroke(0.018f * (1f - 0.50f * clickAnim), minPx = 1.9f)
            waveRingPaint.color = withColorAlpha(
                lerpRgb(gold, cyan, 0.38f),
                (240f * fade).toInt().coerceIn(0, 255)
            )
            canvas.drawCircle(cx, cy + levOffsetY * 0.3f, outerRingR, waveRingPaint)

            val innerRingR = drawHalf * 0.15f + (maxRingR * 0.74f - drawHalf * 0.15f) * ease
            waveRingPaint.strokeWidth = state.scaledStroke(0.009f, minPx = 1.1f)
            waveRingPaint.color = withColorAlpha(
                lerpRgb(gold, Color.WHITE, 0.42f),
                (215f * fade).toInt().coerceIn(0, 255)
            )
            canvas.drawCircle(cx, cy + levOffsetY * 0.3f, innerRingR, waveRingPaint)

            // Shower of golden sparks bursting outward
            drawCelestialSparkShower(
                canvas = canvas,
                originX = cx,
                originY = cy + levOffsetY * 0.35f - drawHalf * 0.08f,
                half = drawHalf,
                maxRingR = maxRingR,
                strokeComp = state.strokeCompFactor(),
                clickAnim = clickAnim,
                gold = gold,
                cyan = cyan,
                glowFactor = glowFactor
            )
        }

        // 5. Discreet Battery Telemetry Arc
        if (state.isCharging || state.batteryLevelPercent <= 15) {
            val arcR = boundMinHalf * 0.90f
            batteryRect.set(cx - arcR, cy - arcR, cx + arcR, cy + arcR)
            val bColor = when {
                stealth && !state.isCharging -> StealthVisualPalette.COLOR_STEALTH_AMBER
                stealth -> StealthVisualPalette.COLOR_STEALTH_CYAN
                state.isCharging -> spec.telemetry.batteryChargingColor
                else -> spec.telemetry.batteryLowColor
            }
            val sweepDeg = 36f + (state.batteryLevelPercent / 100f) * 68f
            val baseA = if (state.isCharging) 74 + (44 * pulse).toInt() else 66 + (38 * pulse).toInt()
            batteryArcPaint.strokeWidth = state.scaledStroke(0.0085f, minPx = 1.4f)
            batteryArcPaint.color = withColorAlpha(bColor, StealthVisualPalette.scaleAlpha(baseA, stealth))
            canvas.drawArc(batteryRect, 90f - sweepDeg * 0.5f, sweepDeg, false, batteryArcPaint)
        }
    }

    /**
     * Populates the pre-allocated 16x16 vertex grid for canvas.drawBitmapMesh.
     * - Central face, torso & paws (u in 0.35..0.65) remain 100% rigid (dx = 0, dy = 0).
     * - Lateral fanned tail plumes (u < 0.35 and u > 0.65) sway smoothly with continuous sinusoidal
     *   dx & dy proportional to distance from center, and expand outward on tap impulse.
     */
    private fun updateKitsuneMesh(
        left: Float,
        top: Float,
        drawSize: Float,
        staticFrame: Boolean,
        tSec: Float,
        tailFlareEnv: Float
    ) {
        var idx = 0
        for (row in 0..MESH_ROWS) {
            val v = row / MESH_ROWS.toFloat()
            val baseY = top + v * drawSize
            // Damp slight deformation near extreme bottom below tails while keeping top/mid plumes lush
            val vertEnvelope = smoothstep(0.95f, 0.72f, v) * (0.68f + 0.32f * sin(v * PI.toFloat()))
            val upperLiftMask = smoothstep(0.86f, 0.14f, v)

            for (col in 0..MESH_COLS) {
                val u = col / MESH_COLS.toFloat()
                val baseX = left + u * drawSize

                var dx = 0f
                var dy = 0f

                if (!staticFrame && (u < RIGID_CENTER_MIN_U || u > RIGID_CENTER_MAX_U)) {
                    val isLeft = u < RIGID_CENTER_MIN_U
                    val sideSign = if (isLeft) -1f else 1f
                    val distFromRigid = if (isLeft) {
                        (RIGID_CENTER_MIN_U - u) / RIGID_CENTER_MIN_U
                    } else {
                        (u - RIGID_CENTER_MAX_U) / (1f - RIGID_CENTER_MAX_U)
                    }.coerceIn(0f, 1f)

                    val tailWeight = distFromRigid.pow(1.20f) * vertEnvelope
                    val phase = tSec * 2.05f + v * 3.85f + (if (isLeft) 0f else 0.72f)
                    val swayPhase = tSec * 1.55f + u * 4.10f

                    // Gentle continuous breeze undulation proportional to distance from center
                    dx = sideSign * drawSize * 0.020f * tailWeight * (0.28f + 0.72f * sin(phase))
                    dy = drawSize * 0.024f * tailWeight * cos(phase * 0.88f + swayPhase * 0.35f)

                    // Rapid outward tail expansion during "Despertar Celestial" click impulse
                    if (tailFlareEnv > 0.001f) {
                        dx += sideSign * drawSize * 0.072f * tailWeight * tailFlareEnv
                        dy -= drawSize * 0.028f * tailWeight * upperLiftMask * tailFlareEnv
                    }
                }

                meshVerts[idx++] = baseX + dx
                meshVerts[idx++] = baseY + dy
            }
        }
    }

    private fun drawJewelGlow(
        canvas: Canvas,
        jx: Float,
        jy: Float,
        radius: Float,
        alpha: Int
    ) {
        val r = max(1f, radius)
        overlayShaderMatrix.setScale(r / 100f, r / 100f)
        overlayShaderMatrix.postTranslate(jx, jy)
        jewelGlowShader?.setLocalMatrix(overlayShaderMatrix)
        jewelGlowPaint.shader = jewelGlowShader
        jewelGlowPaint.alpha = alpha
        canvas.drawCircle(jx, jy, r, jewelGlowPaint)
        jewelGlowPaint.shader = null
    }

    private fun drawEyeGlow(
        canvas: Canvas,
        eyeCx: Float,
        eyeCy: Float,
        half: Float,
        scale: Float,
        alpha: Int
    ) {
        val eyeRx = max(1f, half * 0.056f * scale)
        val eyeRy = max(1f, half * 0.042f * scale)
        overlayShaderMatrix.setScale(eyeRx / 100f, eyeRy / 100f)
        eyeGlowShader?.setLocalMatrix(overlayShaderMatrix)
        eyeGlowPaint.shader = eyeGlowShader
        eyeGlowPaint.alpha = alpha
        canvas.save()
        canvas.translate(eyeCx, eyeCy)
        auraOvalRect.set(-eyeRx, -eyeRy, eyeRx, eyeRy)
        canvas.drawOval(auraOvalRect, eyeGlowPaint)
        canvas.restore()
        eyeGlowPaint.shader = null
    }

    private fun drawExpandedTailRibbons(
        canvas: Canvas,
        state: CoreRenderState,
        cx: Float,
        cy: Float,
        boundHalfX: Float,
        boundHalfY: Float,
        expT: Float,
        tSec: Float,
        gold: Int,
        cyan: Int,
        tailFlareEnv: Float,
        voiceAmp: Float,
        glowFactor: Float
    ) {
        for (idx in 0 until 2) {
            val wave = sin(tSec * (1.35f + idx * 0.30f) + idx * 1.6f)
            val swayX = wave * boundHalfX * 0.050f
            val swayY = cos(tSec * 1.15f + idx) * boundHalfY * 0.040f
            tailWispPath.reset()
            if (idx == 0) {
                tailWispPath.moveTo(cx - boundHalfX * 0.36f, cy + boundHalfY * 0.08f)
                tailWispPath.cubicTo(
                    cx - boundHalfX * 0.86f + swayX, cy - boundHalfY * 0.22f,
                    cx - boundHalfX * 0.88f - swayX, cy - boundHalfY * 0.66f + swayY,
                    cx - boundHalfX * 0.42f + swayX, cy - boundHalfY * 0.84f
                )
            } else {
                tailWispPath.moveTo(cx + boundHalfX * 0.36f, cy + boundHalfY * 0.14f)
                tailWispPath.cubicTo(
                    cx + boundHalfX * 0.86f - swayX, cy - boundHalfY * 0.18f + swayY,
                    cx + boundHalfX * 0.88f + swayX, cy - boundHalfY * 0.64f,
                    cx + boundHalfX * 0.42f - swayX, cy - boundHalfY * 0.82f
                )
            }
            val color = if (idx == 0) gold else cyan
            val alpha = ((46f + 22f * abs(wave) + 40f * tailFlareEnv + 28f * voiceAmp) * expT * glowFactor)
                .toInt()
                .coerceIn(0, 140)
            if (alpha <= 3) continue
            tailWispPaint.strokeWidth = state.scaledStroke(0.0052f, minPx = 1.1f)
            tailWispPaint.color = withColorAlpha(color, alpha)
            canvas.drawPath(tailWispPath, tailWispPaint)
        }
    }

    private fun drawFloatingGoldenMicroparticles(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        half: Float,
        boundHalfX: Float,
        boundHalfY: Float,
        strokeComp: Float,
        tSec: Float,
        gold: Int,
        cyan: Int,
        tailFlareEnv: Float,
        voiceAmp: Float,
        glowFactor: Float
    ) {
        val riseSpan = max(half * 1.72f, boundHalfY * 1.88f)
        val baseBottom = cy + max(half * 0.84f, boundHalfY * 0.90f)
        val maxLateral = max(half * 0.96f, boundHalfX * 0.94f)
        val softGold = lerpRgb(gold, COLOR_GOLD_WARM, 0.50f)

        for (i in floatingDust.indices) {
            val s = floatingDust[i]
            val progress = (s.phase + tSec * s.speed) % 1f
            val fade = sin(progress * PI.toFloat()).coerceIn(0f, 1f)
            val twinkle = 0.45f + 0.55f * sin(tSec * 2.9f + i * 1.25f)
            val alpha = ((195f * fade * twinkle + 55f * tailFlareEnv + 45f * voiceAmp) * glowFactor)
                .toInt()
                .coerceIn(8, 248)
            if (alpha <= 8) continue

            val px = cx + s.xSpread * maxLateral +
                sin(progress * s.swayFreq * (2f * PI.toFloat()) + i) * boundHalfX * s.swayAmp
            val py = baseBottom - progress * riseSpan
            val rad = max(0.9f, half * (0.009f + 0.012f * s.sizeRatio) * (0.76f + 0.34f * twinkle) * strokeComp)

            val color = when (s.tintKind) {
                1 -> softGold
                2 -> lerpRgb(gold, cyan, 0.45f)
                else -> gold
            }
            sparkPaint.color = withColorAlpha(color, alpha)
            if (s.isFourPointStar) {
                drawFourPointStar(canvas, px, py, rad * 1.65f, sparkPaint)
            } else {
                canvas.drawCircle(px, py, rad, sparkPaint)
            }
        }
    }

    private fun drawCelestialSparkShower(
        canvas: Canvas,
        originX: Float,
        originY: Float,
        half: Float,
        maxRingR: Float,
        strokeComp: Float,
        clickAnim: Float,
        gold: Int,
        cyan: Int,
        glowFactor: Float
    ) {
        val travelEase = 1f - (1f - clickAnim).pow(1.9f)
        val fade = (1f - clickAnim).pow(1.15f)
        if (fade <= 0.02f) return

        for (i in burstSparks.indices) {
            val b = burstSparks[i]
            val dist = half * 0.22f + (maxRingR * 0.96f - half * 0.22f) * travelEase * b.speedRatio
            val angle = b.angleRad + b.curveOffset * travelEase
            val sx = originX + cos(angle) * dist
            val sy = originY + sin(angle) * dist + travelEase * travelEase * half * 0.08f
            val rad = max(1.1f, half * 0.015f * b.sizeRatio * (1f - 0.35f * clickAnim) * strokeComp)
            val color = if (b.isGold) gold else lerpRgb(gold, cyan, 0.55f)
            val alpha = (245f * fade * min(1.15f, glowFactor)).toInt().coerceIn(0, 255)
            sparkPaint.color = withColorAlpha(color, alpha)
            if (b.isStar) {
                drawFourPointStar(canvas, sx, sy, rad * 1.85f, sparkPaint)
            } else {
                canvas.drawCircle(sx, sy, rad, sparkPaint)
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
        private const val MESH_COLS = 16
        private const val MESH_ROWS = 16
        private const val RIGID_CENTER_MIN_U = 0.35f
        private const val RIGID_CENTER_MAX_U = 0.65f
        private const val CLICK_AWAKENING_DURATION_MS = 650f

        private const val COLOR_ASTRAL_GOLD = 0xFFFFF3B0.toInt()
        private const val COLOR_GOLD_WARM = 0xFFFFD166.toInt()
        private const val COLOR_ASTRAL_CYAN = 0xFF00F5D4.toInt()

        // Exact normalized coordinates measured on the 768x768 isolated artwork
        private const val HALO_U = 0.497f
        private const val HALO_V = 0.273f
        private const val LEFT_EYE_U = 0.467f
        private const val LEFT_EYE_V = 0.358f
        private const val RIGHT_EYE_U = 0.523f
        private const val RIGHT_EYE_V = 0.357f
        private const val CHEST_JEWEL_U = 0.496f
        private const val UPPER_JEWEL_V = 0.491f
        private const val MID_JEWEL_V = 0.580f
        private const val LOWER_JEWEL_V = 0.738f
    }
}
