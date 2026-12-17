package com.nossouniverso.launcher.ui.views

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BlendMode
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.PointF
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.PorterDuffXfermode
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.os.Build
import com.nossouniverso.launcher.R
import com.nossouniverso.launcher.model.CoreBodyMode
import com.nossouniverso.launcher.model.CoreRendererIds
import com.nossouniverso.launcher.model.CoreSkinCompatibility
import com.nossouniverso.launcher.model.CoreSkinSpec
import com.nossouniverso.launcher.model.HologramAnimationPreset
import com.nossouniverso.launcher.model.HologramPortraitBodyConfig
import com.nossouniverso.launcher.model.SkinDimensionSpec
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

/**
 * Animated holographic portrait renderer for stylized 3D character skins (e.g. "Amore Holográfica").
 *
 * Key architecture & visual behavior:
 * - Zero generic orbital rings (`usesOrbitalSystem = false`).
 * - Extensible preset support (`HologramAnimationPreset.PLAYFUL_3D` and future character presets)
 *   plus dynamic drawable resolution from `HologramPortraitBodyConfig`.
 * - True Luma-to-Alpha background removal via `HybridSkinBitmapCache` + interior body/outfit
 *   opacity recovery + soft outer border smoothing so no rectangular box ever shows over any wallpaper.
 * - Fixed bottom anchor inside `renderBounds` (never levitates vertically).
 * - `drawBitmapMesh` (18x22) drives subtle shoulder/waist sway, fluid lateral curl wave, and
 *   rigid neck-pivoted head micro-tilt while keeping the face, pink glasses & wink crisp and sharp.
 * - Continuous bottom-to-top cyan scanlines masked strictly inside the portrait silhouette via
 *   `SRC_ATOP`, rising cyan/magenta-pink particles, occasional contour micro-glitches, elastic
 *   ~1.04x tap pulse, and voice-amplitude neon glow reactivity.
 */
internal class HologramPortraitCoreRenderer(
    context: Context,
    private val defaultPreset: HologramAnimationPreset = HologramAnimationPreset.PLAYFUL_3D,
    private val defaultDrawableResId: Int = R.drawable.skin_hologram_amore
) : CoreRepresentationRenderer {

    override val rendererId: String = CoreRendererIds.HOLOGRAM_PORTRAIT_V1
    override val usesOrbitalSystem: Boolean = false
    override val dimensionSpec: SkinDimensionSpec = SkinDimensionSpec.defaultFor(
        CoreBodyMode.SKIN_PACKAGE,
        CoreSkinCompatibility.GEOMETRY_HOLOGRAM_PORTRAIT_V1
    )

    private data class HoloParticleSeed(
        val xNorm: Float,
        val speed: Float,
        val phase: Float,
        val swayFreq: Float,
        val swayAmp: Float,
        val sizeRatio: Float,
        val isPink: Boolean,
        val isPixelSquare: Boolean
    )

    private data class TapBurstParticleSeed(
        val angleRad: Float,
        val xSpread: Float,
        val speedRatio: Float,
        val riseRatio: Float,
        val sizeRatio: Float,
        val isPink: Boolean,
        val isPixelSquare: Boolean
    )

    private val appContext: Context = context.applicationContext
    private var activeDrawableResId: Int = defaultDrawableResId
    private var processedBitmap: Bitmap? = null
    private var processedW: Int = 0
    private var processedH: Int = 0
    private var processedDrawableResId: Int = 0

    // Pre-allocated 18x22 mesh vertex buffer (19 * 23 * 2 = 874 floats, zero per-frame alloc)
    private val meshVerts = FloatArray((MESH_COLS + 1) * (MESH_ROWS + 1) * 2)

    private val ambientParticles = List(26) { i ->
        val golden = ((i * 0.6180339887f) % 1f) * 2f - 1f
        HoloParticleSeed(
            xNorm = golden * 0.46f,
            speed = 0.14f + (i % 5) * 0.036f,
            phase = (i * 0.173f) % 1f,
            swayFreq = 1.4f + (i % 4) * 0.45f,
            swayAmp = 0.018f + (i % 3) * 0.010f,
            sizeRatio = (i % 6) / 5f,
            isPink = i % 3 == 0 || i % 7 == 0,
            isPixelSquare = i % 2 == 0
        )
    }

    private val tapBurstParticles = List(22) { i ->
        TapBurstParticleSeed(
            angleRad = (-PI * 0.90 + (i / 21.0) * PI * 0.80).toFloat(),
            xSpread = ((i % 2) * 2 - 1) * (0.14f + ((i * 0.37f) % 0.86f)),
            speedRatio = 0.62f + (i % 5) * 0.12f,
            riseRatio = 0.72f + (i % 4) * 0.16f,
            sizeRatio = 0.75f + (i % 4) * 0.25f,
            isPink = i % 2 == 0,
            isPixelSquare = i % 3 != 0
        )
    }

    private val destRect = RectF()
    private val layerBounds = RectF()
    private val auraOvalRect = RectF()
    private val baseLineRect = RectF()
    private val particleRect = RectF()
    private val glitchSrcRect = Rect()
    private val glitchDstRect = RectF()
    private val overlayMatrix = Matrix()

    private val portraitPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            blendMode = BlendMode.SRC_OVER
        } else {
            @Suppress("DEPRECATION")
            xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_OVER)
        }
    }

    private val scanlineAtopPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            blendMode = BlendMode.SRC_ATOP
        } else {
            @Suppress("DEPRECATION")
            xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_ATOP)
        }
    }

    private val scanlineRibPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            blendMode = BlendMode.SRC_ATOP
        } else {
            @Suppress("DEPRECATION")
            xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_ATOP)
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

    private val glitchPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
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

    private var cachedCyan: Int = 0
    private var cachedPink: Int = 0
    private var cyanAuraShader: RadialGradient? = null
    private var pinkAuraShader: RadialGradient? = null
    private var scanBeamShader: LinearGradient? = null
    private var baseEmitterShader: LinearGradient? = null
    private var cyanGlitchFilter: PorterDuffColorFilter? = null
    private var pinkGlitchFilter: PorterDuffColorFilter? = null

    private var lastElapsedMs: Float = -1f
    private var holoPhaseSec: Float = 0f

    init {
        HybridSkinBitmapCache.prewarmAsync(appContext, defaultDrawableResId)
    }

    private fun resolveDrawableResId(bodyCfg: HologramPortraitBodyConfig): Int {
        return when (bodyCfg.drawableName.trim().lowercase()) {
            "", HologramPortraitBodyConfig.DEFAULT_DRAWABLE_NAME -> R.drawable.skin_hologram_amore
            else -> {
                val id = appContext.resources.getIdentifier(
                    bodyCfg.drawableName.trim(),
                    "drawable",
                    appContext.packageName
                )
                if (id != 0) id else defaultDrawableResId
            }
        }
    }

    override fun onSizeChanged(w: Int, h: Int, coreRect: RectF, currentSpec: CoreSkinSpec) {
        activeDrawableResId = resolveDrawableResId(currentSpec.hologramPortraitBodyOrDefault())
        val refW = max(min(w, h).toFloat(), coreRect.width() / 0.505f)
        val targetW = (refW * 0.92f).toInt().coerceIn(48, 768)
        val targetH = (targetW / PORTRAIT_ASPECT_RATIO).toInt().coerceIn(64, 1024)
        ensureProcessedBitmap(activeDrawableResId, targetW, targetH)
    }

    override fun onSpecChanged(spec: CoreSkinSpec, coreRect: RectF) {
        val nextRes = resolveDrawableResId(spec.hologramPortraitBodyOrDefault())
        if (nextRes != activeDrawableResId) {
            activeDrawableResId = nextRes
            HybridSkinBitmapCache.prewarmAsync(appContext, nextRes)
        }
        cachedCyan = 0
        cachedPink = 0
        lastElapsedMs = -1f
    }

    override fun onHostPaused() {
        lastElapsedMs = -1f
    }

    override fun getTelemetryAnchor(cx: Float, cy: Float, coreRect: RectF, outPoint: PointF) {
        val halfW = if (destRect.isEmpty) coreRect.width() * 0.50f else destRect.width() * 0.44f
        val halfH = if (destRect.isEmpty) coreRect.height() * 0.50f else destRect.height() * 0.42f
        outPoint.set(cx + halfW, cy + halfH)
    }

    override fun getOrbitExclusionRadius(coreRect: RectF): Float {
        return coreRect.width() * 0.85f
    }

    private fun ensureProcessedBitmap(resId: Int, targetW: Int, targetH: Int) {
        if (targetW <= 0 || targetH <= 0) return
        val existing = processedBitmap
        if (existing != null &&
            !existing.isRecycled &&
            processedDrawableResId == resId &&
            processedW == targetW &&
            processedH == targetH
        ) {
            return
        }

        val master = HybridSkinBitmapCache.getOrLoad(appContext, resId)
            ?.takeIf { !it.isRecycled } ?: return

        val scaled = if (master.width == targetW && master.height == targetH) {
            master.copy(Bitmap.Config.ARGB_8888, true)
        } else {
            val rawScaled = Bitmap.createScaledBitmap(master, targetW, targetH, true)
            if (rawScaled.isMutable) rawScaled else rawScaled.copy(Bitmap.Config.ARGB_8888, true).also {
                if (rawScaled !== master && !rawScaled.isRecycled) rawScaled.recycle()
            }
        }

        applyPortraitHoloIsolationMask(scaled)

        val prev = processedBitmap
        if (prev != null && prev !== master && prev !== scaled && !prev.isRecycled) {
            prev.recycle()
        }
        processedBitmap = scaled
        processedW = targetW
        processedH = targetH
        processedDrawableResId = resId
    }

    /**
     * Refines Luma-to-Alpha bitmap over any wallpaper:
     * 1) Recovers solid holographic opacity inside the dark T-shirt torso, face & hair core
     *    so light wallpapers don't punch holes in dark fabric while preserving arm-waist gaps.
     * 2) Applies smooth outer border edge feathering (top/sides + ultra-soft bottom seam).
     */
    private fun applyPortraitHoloIsolationMask(bitmap: Bitmap) {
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

                // Keep inner character body & dark shirt opaque-translucent over bright wallpapers
                val inHeadInterior = u in 0.23f..0.75f && v in 0.13f..0.58f &&
                    hypot((u - 0.49f) / 0.25f, (v - 0.35f) / 0.22f) <= 1.05f
                val inTorsoShirt = u in 0.28f..0.72f && v in 0.59f..0.98f

                if ((inHeadInterior || inTorsoShirt) && a0 >= 28) {
                    val bodyWeight = smoothstep(28f, 92f, a0.toFloat())
                    val targetAlpha = if (inTorsoShirt) 232f else 245f
                    if (targetAlpha > newA && bodyWeight > 0.001f) {
                        val boostedA = newA + (targetAlpha - newA) * bodyWeight
                        val rgbRatio = newA / max(1f, boostedA)
                        r = (r * rgbRatio).toInt().coerceIn(0, 255)
                        g = (g * rgbRatio).toInt().coerceIn(0, 255)
                        b = (b * rgbRatio).toInt().coerceIn(0, 255)
                        newA = boostedA
                    }
                }

                // Soft outer vignette fade to eliminate any residual halo noise near frame borders
                val sideFade = smoothstep(0.015f, 0.065f, u) * (1f - smoothstep(0.935f, 0.985f, u))
                val topFade = smoothstep(0.030f, 0.075f, v)
                // Keep bottom projection solid up to v=0.965, then ultra-subtle feather at final 3.5%
                val bottomFeather = 1f - smoothstep(0.965f, 0.998f, v) * 0.45f

                val finalA = (newA * sideFade * topFade * bottomFeather).toInt().coerceIn(0, 255)
                pixels[rowOff + px] = if (finalA <= 1) {
                    0
                } else {
                    (finalA shl 24) or (r shl 16) or (g shl 8) or b
                }
            }
        }

        bitmap.setPixels(pixels, 0, w, 0, 0, w, h)
    }

    private fun ensureShaders(cyan: Int, pink: Int) {
        if (cyanAuraShader != null &&
            pinkAuraShader != null &&
            scanBeamShader != null &&
            baseEmitterShader != null &&
            cachedCyan == cyan &&
            cachedPink == pink
        ) {
            return
        }
        cachedCyan = cyan
        cachedPink = pink

        cyanAuraShader = RadialGradient(
            0f,
            0f,
            100f,
            intArrayOf(
                withColorAlpha(cyan, 155),
                withColorAlpha(cyan, 56),
                Color.TRANSPARENT
            ),
            floatArrayOf(0f, 0.56f, 1f),
            Shader.TileMode.CLAMP
        )

        pinkAuraShader = RadialGradient(
            0f,
            0f,
            100f,
            intArrayOf(
                withColorAlpha(pink, 168),
                withColorAlpha(pink, 62),
                Color.TRANSPARENT
            ),
            floatArrayOf(0f, 0.54f, 1f),
            Shader.TileMode.CLAMP
        )

        scanBeamShader = LinearGradient(
            0f,
            0f,
            0f,
            100f,
            intArrayOf(
                Color.TRANSPARENT,
                withColorAlpha(cyan, 95),
                withColorAlpha(Color.WHITE, 195),
                withColorAlpha(cyan, 115),
                Color.TRANSPARENT
            ),
            floatArrayOf(0f, 0.34f, 0.50f, 0.68f, 1f),
            Shader.TileMode.CLAMP
        )

        baseEmitterShader = LinearGradient(
            0f,
            0f,
            100f,
            0f,
            intArrayOf(
                Color.TRANSPARENT,
                withColorAlpha(cyan, 190),
                withColorAlpha(Color.WHITE, 235),
                withColorAlpha(pink, 200),
                Color.TRANSPARENT
            ),
            floatArrayOf(0f, 0.24f, 0.50f, 0.76f, 1f),
            Shader.TileMode.CLAMP
        )

        cyanGlitchFilter = PorterDuffColorFilter(cyan, PorterDuff.Mode.SRC_ATOP)
        pinkGlitchFilter = PorterDuffColorFilter(pink, PorterDuff.Mode.SRC_ATOP)
    }

    override fun drawBody(canvas: Canvas, state: CoreRenderState, spec: CoreSkinSpec) {
        val minDim = state.minDim
        if (minDim <= 0f) return

        val bodyCfg = spec.hologramPortraitBodyOrDefault()
        val preset = bodyCfg.animationPreset
        val resId = resolveDrawableResId(bodyCfg)
        if (resId != activeDrawableResId) {
            activeDrawableResId = resId
        }

        val elapsedMs = state.elapsedMs
        val stealth = state.isStealthLowPowerMode
        val staticFrame = state.isReducedMotion || stealth

        // Fit 3:4 portrait neatly inside renderBounds, anchored strictly to renderBounds.bottom (NO levitation)
        val boundsW = if (state.renderBounds.isEmpty) minDim * 0.75f else state.renderBounds.width()
        val boundsH = if (state.renderBounds.isEmpty) minDim else state.renderBounds.height()
        val boundsCx = if (state.renderBounds.isEmpty) state.cx else state.renderBounds.centerX()
        val boundsBottom = if (state.renderBounds.isEmpty) state.cy + boundsH * 0.5f else state.renderBounds.bottom

        val portraitH = min(boundsH, boundsW / PORTRAIT_ASPECT_RATIO)
        val portraitW = portraitH * PORTRAIT_ASPECT_RATIO
        val baseLeft = boundsCx - portraitW * 0.5f
        val baseTop = boundsBottom - portraitH
        destRect.set(baseLeft, baseTop, baseLeft + portraitW, boundsBottom)

        val targetBmpW = if (state.isSizeTransitioning && state.targetMinDim > 0f) {
            (state.targetMinDim * 0.96f).toInt().coerceIn(48, 768)
        } else {
            (portraitW * 1.05f).toInt().coerceIn(48, 768)
        }
        val targetBmpH = (targetBmpW / PORTRAIT_ASPECT_RATIO).toInt().coerceIn(64, 1024)
        if (processedBitmap == null ||
            processedDrawableResId != resId ||
            (!state.isSizeTransitioning && (processedW != targetBmpW || processedH != targetBmpH))
        ) {
            ensureProcessedBitmap(resId, targetBmpW, targetBmpH)
        }
        val bmp = processedBitmap ?: return

        val cyan = when {
            stealth -> StealthVisualPalette.COLOR_STEALTH_CYAN
            state.customAccentEnabled -> state.customPrimaryColor
            else -> bodyCfg.neonCyanColor
        }
        val pink = when {
            stealth -> StealthVisualPalette.COLOR_STEALTH_AMBER
            state.customAccentEnabled -> state.customSecondaryColor
            else -> bodyCfg.neonPinkColor
        }

        if (!staticFrame) {
            if (lastElapsedMs < 0f || elapsedMs < lastElapsedMs) {
                lastElapsedMs = elapsedMs
            } else {
                val deltaSec = ((elapsedMs - lastElapsedMs).coerceIn(0f, 100f)) / 1000f
                lastElapsedMs = elapsedMs
                holoPhaseSec = (holoPhaseSec + deltaSec) % 3600f
            }
        }

        val stealthMul = if (stealth) StealthVisualPalette.GLOW_INTENSITY_FACTOR else 1f
        val glowFactor = spec.glowIntensity * state.customGlowFactor * stealthMul
        val voiceAmp = if (stealth) 0f else state.voiceAmplitude.coerceIn(0f, 1f)
        val tSec = holoPhaseSec

        ensureShaders(cyan, pink)

        // Tap elastic spring (~1.04x peak around fixed bottom center, returning smoothly)
        val tapElapsed = state.tapBurstElapsedMs
        val hasTapBurst = !staticFrame && tapElapsed >= 0f && tapElapsed < TAP_PULSE_DURATION_MS
        val tapProgress = if (hasTapBurst) (tapElapsed / TAP_PULSE_DURATION_MS).coerceIn(0f, 1f) else 0f
        val elasticPulse = if (hasTapBurst) {
            val env = sin(tapProgress * PI.toFloat()).pow(0.75f)
            val spring = cos(tapProgress * PI.toFloat() * 1.45f)
            (0.042f * env * (0.65f + 0.35f * spring)).coerceAtLeast(-0.008f)
        } else {
            0f
        }
        val pressScale = if (state.isPressed && !hasTapBurst) 0.975f else 1f
        val totalScale = (1f + elasticPulse) * pressScale

        // 1. Voice-reactive & ambient cyan + magenta-pink neon hologram aura behind portrait
        val baseAuraAlpha = ((52f + 22f * state.pulse + 148f * voiceAmp + 82f * max(0f, elasticPulse) * 20f) * glowFactor)
            .toInt()
            .coerceIn(10, 245)
            .let { StealthVisualPalette.scaleAlpha(it, stealth) }
        if (baseAuraAlpha > 3) {
            val rx = portraitW * (0.52f + 0.10f * voiceAmp)
            val ry = portraitH * (0.48f + 0.08f * voiceAmp)
            val auraCenterY = boundsBottom - portraitH * 0.52f

            // Cyan aura offset slightly upper-left
            val cyanCx = boundsCx - portraitW * 0.08f
            val cyanCy = auraCenterY - portraitH * 0.06f
            overlayMatrix.setScale(max(1f, rx) / 100f, max(1f, ry) / 100f)
            overlayMatrix.postTranslate(cyanCx, cyanCy)
            cyanAuraShader?.setLocalMatrix(overlayMatrix)
            auraGlowPaint.shader = cyanAuraShader
            auraGlowPaint.alpha = baseAuraAlpha
            auraOvalRect.set(cyanCx - rx, cyanCy - ry, cyanCx + rx, cyanCy + ry)
            canvas.drawOval(auraOvalRect, auraGlowPaint)

            // Magenta-pink neon aura boosted strongly on voice & glasses/shirt highlights
            val pinkAlpha = ((44f + 165f * voiceAmp + 70f * max(0f, elasticPulse) * 20f) * glowFactor)
                .toInt()
                .coerceIn(8, 250)
                .let { StealthVisualPalette.scaleAlpha(it, stealth) }
            val pinkCx = boundsCx + portraitW * 0.07f
            val pinkCy = auraCenterY + portraitH * 0.04f
            val pinkRx = rx * (0.88f + 0.14f * voiceAmp)
            val pinkRy = ry * (0.86f + 0.12f * voiceAmp)
            overlayMatrix.setScale(max(1f, pinkRx) / 100f, max(1f, pinkRy) / 100f)
            overlayMatrix.postTranslate(pinkCx, pinkCy)
            pinkAuraShader?.setLocalMatrix(overlayMatrix)
            auraGlowPaint.shader = pinkAuraShader
            auraGlowPaint.alpha = pinkAlpha
            auraOvalRect.set(pinkCx - pinkRx, pinkCy - pinkRy, pinkCx + pinkRx, pinkCy + pinkRy)
            canvas.drawOval(auraOvalRect, auraGlowPaint)
            auraGlowPaint.shader = null
        }

        // 2. Grounded Hologram Projection Base Line at destRect.bottom (fixed, never levitates)
        if (!stealth) {
            val emitterW = portraitW * (0.76f + 0.12f * voiceAmp + 1.8f * max(0f, elasticPulse))
            val emitterH = max(2f, portraitW * 0.012f)
            val emitterLeft = boundsCx - emitterW * 0.5f
            val emitterTop = boundsBottom - emitterH * 0.7f
            overlayMatrix.setScale(max(1f, emitterW) / 100f, 1f)
            overlayMatrix.postTranslate(emitterLeft, emitterTop)
            baseEmitterShader?.setLocalMatrix(overlayMatrix)
            auraGlowPaint.shader = baseEmitterShader
            auraGlowPaint.alpha = ((110f + 45f * state.pulse + 95f * voiceAmp) * glowFactor)
                .toInt().coerceIn(24, 240)
            baseLineRect.set(emitterLeft, emitterTop, emitterLeft + emitterW, emitterTop + emitterH)
            canvas.drawOval(baseLineRect, auraGlowPaint)
            auraGlowPaint.shader = null
        }

        // 3. Populate articulated 18x22 mesh anchored firmly at destRect.bottom
        updatePortraitMesh(
            preset = preset,
            left = baseLeft,
            top = baseTop,
            width = portraitW,
            height = portraitH,
            staticFrame = staticFrame,
            tSec = tSec
        )

        // 4. Render Portrait Mesh + Silhouette-Scoped Cyan Scanlines + Voice Rim Boost inside Layer
        canvas.save()
        // Anchor scale strictly at (boundsCx, boundsBottom) so bottom base never floats upward
        canvas.scale(totalScale, totalScale, boundsCx, boundsBottom)

        val pad = portraitW * 0.06f
        layerBounds.set(baseLeft - pad, baseTop - pad, baseLeft + portraitW + pad, boundsBottom + 4f)
        val saveCount = canvas.saveLayer(layerBounds, null)

        portraitPaint.colorFilter = if (stealth) StealthVisualPalette.STEALTH_ICON_COLOR_FILTER else null
        portraitPaint.alpha = if (stealth) 205 else 248
        canvas.drawBitmapMesh(
            bmp,
            MESH_COLS,
            MESH_ROWS,
            meshVerts,
            0,
            null,
            0,
            portraitPaint
        )

        if (!stealth) {
            drawSilhouetteScanlines(
                canvas = canvas,
                left = baseLeft - pad,
                top = baseTop,
                width = portraitW + pad * 2f,
                height = portraitH,
                tSec = tSec,
                staticFrame = staticFrame,
                scanlineBaseAlpha = bodyCfg.scanlineAlpha,
                cyan = cyan,
                voiceAmp = voiceAmp,
                glowFactor = glowFactor
            )
        }

        canvas.restoreToCount(saveCount)

        // 5. Occasional crisp holographic contour micro-glitches (sliced horizontal shimmer)
        if (!staticFrame) {
            drawOccasionalContourGlitch(
                canvas = canvas,
                bmp = bmp,
                destLeft = baseLeft,
                destTop = baseTop,
                destW = portraitW,
                destH = portraitH,
                tSec = tSec,
                voiceAmp = voiceAmp,
                glowFactor = glowFactor
            )
        }

        canvas.restore() // end fixed-bottom elastic scale

        // 6. Rising luminous cyan & magenta-pink holographic particles
        if (!stealth) {
            drawRisingHoloParticles(
                canvas = canvas,
                cx = boundsCx,
                bottom = boundsBottom,
                portraitW = portraitW,
                portraitH = portraitH,
                strokeComp = state.strokeCompFactor(),
                tSec = tSec,
                cyan = cyan,
                pink = pink,
                voiceAmp = voiceAmp,
                glowFactor = glowFactor
            )
        }

        // 7. Tap burst particles (magenta-pink & cyan)
        if (hasTapBurst) {
            drawTapBurstParticles(
                canvas = canvas,
                cx = boundsCx,
                bottom = boundsBottom,
                portraitW = portraitW,
                portraitH = portraitH,
                strokeComp = state.strokeCompFactor(),
                tapProgress = tapProgress,
                cyan = cyan,
                pink = pink,
                glowFactor = glowFactor
            )
        }
    }

    /**
     * Populates the pre-allocated 18x22 vertex grid:
     * - Bottom base rows (v >= 0.94) are locked at dx = 0, dy = 0 (fixed base, no levitation).
     * - Shoulders & waist sway rhythmically with gentle breathing posture shift.
     * - Head applies a uniform rigid micro-rotation around the neck pivot (0.49, 0.57) so the
     *   face, pink glasses, and winking eye stay 100% undistorted and sharp.
     * - Lateral hair curls (u < 0.24 and u > 0.75) ripple smoothly with a fluid wave.
     */
    private fun updatePortraitMesh(
        preset: HologramAnimationPreset,
        left: Float,
        top: Float,
        width: Float,
        height: Float,
        staticFrame: Boolean,
        tSec: Float
    ) {
        val pivotX = left + width * NECK_PIVOT_U
        val pivotY = top + height * NECK_PIVOT_V

        val swayAmp = when (preset) {
            HologramAnimationPreset.PLAYFUL_3D -> 1.0f
        }

        val swayWave = if (staticFrame) 0f else sin(tSec * 1.95f) * swayAmp
        val torsoBreathe = if (staticFrame) 0f else sin(tSec * 2.55f + 0.4f) * swayAmp
        val headTiltRad = if (staticFrame) 0f else sin(tSec * 1.55f + 0.2f) * 0.024f * swayAmp
        val cosTilt = cos(headTiltRad)
        val sinTilt = sin(headTiltRad)
        val neckShiftX = width * 0.0085f * swayWave

        var idx = 0
        for (row in 0..MESH_ROWS) {
            val v = row / MESH_ROWS.toFloat()
            val baseY = top + v * height

            // Base stays 100% grounded at bottom (0.98 -> 0.85)
            val baseAnchorMask = smoothstep(0.98f, 0.84f, v)
            // Neck-to-head rigid blend (0 at waist/torso, 1 across full head & hair)
            val headWeight = smoothstep(0.61f, 0.50f, v)
            val torsoSwayMask = baseAnchorMask * smoothstep(0.56f, 0.72f, v)

            for (col in 0..MESH_COLS) {
                val u = col / MESH_COLS.toFloat()
                val baseX = left + u * width

                var targetX = baseX
                var targetY = baseY

                if (!staticFrame) {
                    // 1. Rigid micro-tilt for head + face + pink glasses (zero distortion inside face oval)
                    if (headWeight > 0.001f) {
                        val relX = baseX - pivotX
                        val relY = baseY - pivotY
                        val rotX = pivotX + relX * cosTilt - relY * sinTilt + neckShiftX
                        val rotY = pivotY + relX * sinTilt + relY * cosTilt
                        targetX = baseX + (rotX - baseX) * headWeight
                        targetY = baseY + (rotY - baseY) * headWeight
                    }

                    // 2. Subtle rhythmic sway on shoulders & waist (anchored cleanly at bottom)
                    if (torsoSwayMask > 0.001f) {
                        val shoulderBias = 0.55f + 0.45f * smoothstep(0.90f, 0.62f, v)
                        targetX += width * 0.0075f * swayWave * torsoSwayMask * shoulderBias
                        targetY -= height * 0.0032f * torsoBreathe * torsoSwayMask * shoulderBias
                    }

                    // 3. Fluid wave exclusively on lateral hair curls outside central face/glasses zone
                    if ((u < CURL_LEFT_U || u > CURL_RIGHT_U) && v in 0.14f..0.80f) {
                        val isLeft = u < CURL_LEFT_U
                        val distFromFace = if (isLeft) {
                            (CURL_LEFT_U - u) / CURL_LEFT_U
                        } else {
                            (u - CURL_RIGHT_U) / (1f - CURL_RIGHT_U)
                        }.coerceIn(0f, 1f)
                        val curlVertMask = smoothstep(0.14f, 0.28f, v) * smoothstep(0.80f, 0.62f, v)
                        val curlPhase = tSec * 2.75f + v * 5.6f + (if (isLeft) 0f else 0.85f)
                        val curlWeight = distFromFace.pow(1.15f) * curlVertMask
                        targetX += (if (isLeft) -1f else 1f) * width * 0.011f * curlWeight * sin(curlPhase)
                        targetY += height * 0.008f * curlWeight * cos(curlPhase * 0.9f)
                    }
                }

                meshVerts[idx++] = targetX
                meshVerts[idx++] = targetY
            }
        }
    }

    /**
     * Draws fine horizontal scanlines and a continuous bottom-to-top cyan holographic sweep
     * strictly masked by SRC_ATOP onto the portrait silhouette pixels.
     */
    private fun drawSilhouetteScanlines(
        canvas: Canvas,
        left: Float,
        top: Float,
        width: Float,
        height: Float,
        tSec: Float,
        staticFrame: Boolean,
        scanlineBaseAlpha: Float,
        cyan: Int,
        voiceAmp: Float,
        glowFactor: Float
    ) {
        val right = left + width
        val bottom = top + height

        // Subtle horizontal holographic scanline ribs across silhouette
        val ribStep = max(3.2f, height / 78f)
        val ribOffset = if (staticFrame) 0f else (tSec * 26f) % ribStep
        val ribAlpha = ((34f + 55f * scanlineBaseAlpha + 48f * voiceAmp) * glowFactor)
            .toInt().coerceIn(8, 115)
        scanlineRibPaint.color = withColorAlpha(cyan, ribAlpha)
        scanlineRibPaint.strokeWidth = max(0.8f, ribStep * 0.24f)

        var y = bottom - ribOffset
        while (y >= top) {
            canvas.drawLine(left, y, right, y, scanlineRibPaint)
            y -= ribStep
        }

        // Primary continuous cyan scanline sweep traveling bottom -> top
        val sweepProgress = if (staticFrame) 0.42f else (tSec * 0.42f) % 1f
        val beamH = max(12f, height * 0.14f)
        val beamTop = bottom - sweepProgress * (height + beamH)
        overlayMatrix.setScale(1f, beamH / 100f)
        overlayMatrix.postTranslate(left, beamTop)
        scanBeamShader?.setLocalMatrix(overlayMatrix)
        scanlineAtopPaint.shader = scanBeamShader
        scanlineAtopPaint.alpha = ((92f + 95f * voiceAmp) * glowFactor).toInt().coerceIn(18, 220)
        canvas.drawRect(left, beamTop, right, beamTop + beamH, scanlineAtopPaint)
        scanlineAtopPaint.shader = null
    }

    /**
     * Triggers brief horizontal contour micro-glitch slices every ~3.8 seconds for an authentic
     * holographic projection feel without distorting the face continuously.
     */
    private fun drawOccasionalContourGlitch(
        canvas: Canvas,
        bmp: Bitmap,
        destLeft: Float,
        destTop: Float,
        destW: Float,
        destH: Float,
        tSec: Float,
        voiceAmp: Float,
        glowFactor: Float
    ) {
        val cycleSec = 3.85f
        val local = tSec % cycleSec
        val windowSec = 0.16f
        if (local > windowSec) return

        val burst = sin((local / windowSec) * PI.toFloat()).coerceIn(0f, 1f)
        if (burst <= 0.05f) return

        val bmpW = bmp.width
        val bmpH = bmp.height
        val sliceSpecs = intArrayOf(0, 1, 2)
        val sliceV = floatArrayOf(0.24f, 0.56f, 0.77f)
        val sliceHNorm = floatArrayOf(0.024f, 0.028f, 0.030f)
        val sliceShiftDir = floatArrayOf(-1f, 1f, -1f)

        val jitter = sin(tSec * 92f)
        for (i in sliceSpecs.indices) {
            val vStart = sliceV[i]
            val vEnd = (vStart + sliceHNorm[i]).coerceAtMost(0.96f)
            val srcTop = (vStart * bmpH).toInt().coerceIn(0, bmpH - 2)
            val srcBottom = (vEnd * bmpH).toInt().coerceIn(srcTop + 1, bmpH)
            glitchSrcRect.set(0, srcTop, bmpW, srcBottom)

            val dx = sliceShiftDir[i] * destW * (0.014f + 0.010f * voiceAmp) * burst * (0.65f + 0.35f * jitter)
            val dstTop = destTop + vStart * destH
            val dstBottom = destTop + vEnd * destH
            glitchDstRect.set(destLeft + dx, dstTop, destLeft + destW + dx, dstBottom)

            glitchPaint.colorFilter = if (i % 2 == 0) cyanGlitchFilter else pinkGlitchFilter
            glitchPaint.alpha = ((105f + 75f * voiceAmp) * burst * glowFactor).toInt().coerceIn(0, 210)
            canvas.drawBitmap(bmp, glitchSrcRect, glitchDstRect, glitchPaint)
        }
        glitchPaint.colorFilter = null
    }

    private fun drawRisingHoloParticles(
        canvas: Canvas,
        cx: Float,
        bottom: Float,
        portraitW: Float,
        portraitH: Float,
        strokeComp: Float,
        tSec: Float,
        cyan: Int,
        pink: Int,
        voiceAmp: Float,
        glowFactor: Float
    ) {
        val riseSpan = portraitH * 0.98f
        val latSpan = portraitW * 0.98f

        for (i in ambientParticles.indices) {
            val p = ambientParticles[i]
            val progress = (p.phase + tSec * p.speed) % 1f
            val fade = sin(progress * PI.toFloat()).coerceIn(0f, 1f)
            val twinkle = 0.52f + 0.48f * sin(tSec * 3.6f + i * 1.37f)
            val alpha = ((175f * fade * twinkle + 65f * voiceAmp) * glowFactor)
                .toInt().coerceIn(0, 240)
            if (alpha <= 6) continue

            val px = cx + p.xNorm * latSpan +
                sin(progress * p.swayFreq * (2f * PI.toFloat()) + i) * portraitW * p.swayAmp
            val py = bottom - portraitH * 0.03f - progress * riseSpan
            val rad = max(1.0f, portraitW * (0.0065f + 0.0095f * p.sizeRatio) * strokeComp)

            particlePaint.color = withColorAlpha(if (p.isPink) pink else cyan, alpha)
            if (p.isPixelSquare) {
                particleRect.set(px - rad, py - rad, px + rad, py + rad)
                canvas.drawRect(particleRect, particlePaint)
            } else {
                canvas.drawCircle(px, py, rad, particlePaint)
            }
        }
    }

    private fun drawTapBurstParticles(
        canvas: Canvas,
        cx: Float,
        bottom: Float,
        portraitW: Float,
        portraitH: Float,
        strokeComp: Float,
        tapProgress: Float,
        cyan: Int,
        pink: Int,
        glowFactor: Float
    ) {
        val ease = 1f - (1f - tapProgress).pow(2.0f)
        val fade = (1f - tapProgress).pow(1.1f)
        if (fade <= 0.02f) return

        val originY = bottom - portraitH * 0.34f
        for (i in tapBurstParticles.indices) {
            val b = tapBurstParticles[i]
            val spreadX = b.xSpread * portraitW * (0.28f + 0.44f * ease * b.speedRatio)
            val riseY = portraitH * 0.56f * ease * b.riseRatio +
                abs(cos(b.angleRad)) * portraitH * 0.08f * ease
            val px = cx + spreadX
            val py = originY - riseY
            val rad = max(1.2f, portraitW * 0.011f * b.sizeRatio * (1f - 0.30f * tapProgress) * strokeComp)
            val alpha = (245f * fade * min(1.15f, glowFactor)).toInt().coerceIn(0, 255)
            particlePaint.color = withColorAlpha(if (b.isPink) pink else cyan, alpha)
            if (b.isPixelSquare) {
                particleRect.set(px - rad, py - rad, px + rad, py + rad)
                canvas.drawRect(particleRect, particlePaint)
            } else {
                canvas.drawCircle(px, py, rad, particlePaint)
            }
        }
    }

    private fun smoothstep(edge0: Float, edge1: Float, x: Float): Float {
        if (edge1 == edge0) return if (x >= edge1) 1f else 0f
        val t = ((x - edge0) / (edge1 - edge0)).coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }

    companion object {
        private const val PORTRAIT_ASPECT_RATIO = 0.75f // 864 x 1152
        private const val MESH_COLS = 18
        private const val MESH_ROWS = 22
        private const val TAP_PULSE_DURATION_MS = 460f

        // Neck pivot and rigid face-region bounds measured on skin_hologram_amore (864x1152)
        private const val NECK_PIVOT_U = 0.49f
        private const val NECK_PIVOT_V = 0.57f
        private const val CURL_LEFT_U = 0.24f
        private const val CURL_RIGHT_U = 0.75f
    }
}
