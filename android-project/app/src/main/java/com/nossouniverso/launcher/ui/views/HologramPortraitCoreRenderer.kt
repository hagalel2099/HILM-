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
 * Animated holographic portrait renderer for character skins:
 * - "Amore Holográfica" (`HologramAnimationPreset.PLAYFUL_3D`)
 * - "Íris — Presença Holográfica" (`HologramAnimationPreset.ORGANIC_IRIS`)
 * - "Maya — Presença Holográfica" (`HologramAnimationPreset.MAYA_INTERACTIVE`)
 * - "Luna — Presença Holográfica" (`HologramAnimationPreset.LUNA_EXPRESSIVE`)
 * - "Hagalel — Comandante do Núcleo" (`HologramAnimationPreset.HAGALEL_TACTICAL`)
 *
 * Key architecture & visual behavior:
 * - Zero generic orbital rings (`usesOrbitalSystem = false`).
 * - True Luma-to-Alpha background removal via `HybridSkinBitmapCache` + preset-calibrated
 *   interior opacity recovery + soft outer border smoothing so no rectangular box ever shows.
 * - Fixed bottom anchor inside `renderBounds` (never levitates vertically).
 * - `drawBitmapMesh` (18x22) drives per-preset articulated motion while keeping facial features,
 *   orbital necklaces, and emitter bases rigid and crisp.
 * - Silhouette-scoped scanlines (`SRC_ATOP`), occasional contour micro-glitches, rising holo
 *   particles, and preset-specific tap/voice reactivity.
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
    private var processedPreset: HologramAnimationPreset = defaultPreset

    // Pre-allocated 12x16 mesh vertex buffers (13 * 17 * 2 = 442 floats, zero per-frame alloc)
    private val baseVerts = FloatArray((MESH_COLS + 1) * (MESH_ROWS + 1) * 2)
    private val meshVerts = FloatArray((MESH_COLS + 1) * (MESH_ROWS + 1) * 2)
    private var lastMeshLeft: Float = Float.NaN
    private var lastMeshTop: Float = Float.NaN
    private var lastMeshW: Float = Float.NaN
    private var lastMeshH: Float = Float.NaN

    // 12 pre-allocated rising holographic microparticles
    private val ambientParticles = List(12) { i ->
        val golden = ((i * 0.6180339887f) % 1f) * 2f - 1f
        HoloParticleSeed(
            xNorm = golden * 0.44f,
            speed = 0.14f + (i % 5) * 0.036f,
            phase = (i * 0.173f) % 1f,
            swayFreq = 1.35f + (i % 4) * 0.42f,
            swayAmp = 0.016f + (i % 3) * 0.009f,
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

    private data class BaseToHandParticleSeed(
        val phase: Float,
        val speed: Float,
        val startOffsetU: Float,
        val endOffsetU: Float,
        val endOffsetV: Float,
        val curveAmp: Float,
        val sizeRatio: Float,
        val isAccent: Boolean,
        val isPixelSquare: Boolean
    )

    private val mayaBaseToHandParticles = List(20) { i ->
        val signed = if (i % 2 == 0) 1f else -1f
        val norm = ((i * 0.6180339887f) % 1f)
        BaseToHandParticleSeed(
            phase = (i * 0.137f) % 1f,
            speed = 0.28f + (i % 5) * 0.055f,
            startOffsetU = (norm - 0.5f) * 0.32f,
            endOffsetU = signed * (0.02f + (i % 4) * 0.032f),
            endOffsetV = ((i % 3) - 1) * 0.045f,
            curveAmp = signed * (0.022f + (i % 3) * 0.014f),
            sizeRatio = 0.70f + (i % 4) * 0.22f,
            isAccent = i % 3 == 0,
            isPixelSquare = i % 5 != 0
        )
    }

    private val destRect = RectF()
    private val layerBounds = RectF()
    private val auraOvalRect = RectF()
    private val baseLineRect = RectF()
    private val particleRect = RectF()
    private val glitchSrcRect = Rect()
    private val glitchDstRect = RectF()
    private val commArcRect = RectF()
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

    private val handRingPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            blendMode = BlendMode.SCREEN
        } else {
            @Suppress("DEPRECATION")
            xfermode = PorterDuffXfermode(PorterDuff.Mode.SCREEN)
        }
    }

    private val commArcPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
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
            HologramPortraitBodyConfig.IRIS_DRAWABLE_NAME -> R.drawable.skin_hologram_iris
            HologramPortraitBodyConfig.MAYA_DRAWABLE_NAME -> R.drawable.skin_hologram_maya
            HologramPortraitBodyConfig.LUNA_DRAWABLE_NAME -> R.drawable.skin_hologram_luna
            HologramPortraitBodyConfig.HAGALEL_DRAWABLE_NAME -> R.drawable.hagalel_hologram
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

    private fun resolvePresetAspectRatio(preset: HologramAnimationPreset, bmp: Bitmap? = null): Float {
        if (bmp != null && !bmp.isRecycled && bmp.width > 0 && bmp.height > 0) {
            return (bmp.width.toFloat() / bmp.height.toFloat()).coerceIn(0.45f, 1.5f)
        }
        return when (preset) {
            HologramAnimationPreset.ORGANIC_IRIS -> IRIS_PORTRAIT_ASPECT_RATIO
            HologramAnimationPreset.MAYA_INTERACTIVE -> MAYA_PORTRAIT_ASPECT_RATIO
            HologramAnimationPreset.LUNA_EXPRESSIVE -> LUNA_PORTRAIT_ASPECT_RATIO
            HologramAnimationPreset.HAGALEL_TACTICAL -> HAGALEL_PORTRAIT_ASPECT_RATIO
            HologramAnimationPreset.PLAYFUL_3D -> AMORE_PORTRAIT_ASPECT_RATIO
        }
    }

    override fun onSizeChanged(w: Int, h: Int, coreRect: RectF, currentSpec: CoreSkinSpec) {
        val bodyCfg = currentSpec.hologramPortraitBodyOrDefault()
        activeDrawableResId = resolveDrawableResId(bodyCfg)
        val aspect = resolvePresetAspectRatio(bodyCfg.animationPreset)
        val refW = max(min(w, h).toFloat(), coreRect.width() / 0.505f)
        val targetW = (refW * 0.92f).toInt().coerceIn(48, 768)
        val targetH = (targetW / aspect).toInt().coerceIn(64, 1024)
        ensureProcessedBitmap(activeDrawableResId, targetW, targetH, bodyCfg.animationPreset)
    }

    override fun onSpecChanged(spec: CoreSkinSpec, coreRect: RectF) {
        val bodyCfg = spec.hologramPortraitBodyOrDefault()
        val nextRes = resolveDrawableResId(bodyCfg)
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

    private fun ensureProcessedBitmap(
        resId: Int,
        targetW: Int,
        targetH: Int,
        preset: HologramAnimationPreset
    ) {
        if (targetW <= 0 || targetH <= 0) return
        val existing = processedBitmap
        if (existing != null &&
            !existing.isRecycled &&
            processedDrawableResId == resId &&
            processedPreset == preset &&
            processedW == targetW &&
            processedH == targetH
        ) {
            return
        }

        val master = HybridSkinBitmapCache.getOrLoad(appContext, resId)
            ?.takeIf { !it.isRecycled } ?: return

        val actualAspect = resolvePresetAspectRatio(preset, master)
        val alignedH = (targetW / actualAspect).toInt().coerceIn(64, 1024)

        val scaled = if (master.width == targetW && master.height == alignedH) {
            master.copy(Bitmap.Config.ARGB_8888, true)
        } else {
            val rawScaled = Bitmap.createScaledBitmap(master, targetW, alignedH, true)
            if (rawScaled.isMutable) rawScaled else rawScaled.copy(Bitmap.Config.ARGB_8888, true).also {
                if (rawScaled !== master && !rawScaled.isRecycled) rawScaled.recycle()
            }
        }

        applyPortraitHoloIsolationMask(scaled, preset)

        val prev = processedBitmap
        if (prev != null && prev !== master && prev !== scaled && !prev.isRecycled) {
            prev.recycle()
        }
        processedBitmap = scaled
        processedW = targetW
        processedH = alignedH
        processedDrawableResId = resId
        processedPreset = preset
    }

    /**
     * Refines Luma-to-Alpha bitmap over any wallpaper:
     * 1) Recovers solid holographic opacity inside dark clothing/hair core
     *    so light wallpapers don't punch holes while preserving background transparency.
     * 2) Applies preset-appropriate outer border feathering while keeping the anchored bottom clean.
     */
    private fun applyPortraitHoloIsolationMask(bitmap: Bitmap, preset: HologramAnimationPreset) {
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

                if (preset == HologramAnimationPreset.LUNA_EXPRESSIVE) {
                    val inHeadCore = u in 0.34f..0.78f && v in 0.06f..0.41f &&
                        hypot((u - LUNA_FACE_U) / 0.22f, (v - LUNA_FACE_V) / 0.17f) <= 1.08f
                    val inTorsoTop = u in 0.16f..0.86f && v in 0.40f..0.95f
                    val threshold = if (inTorsoTop) 30 else 26

                    if ((inHeadCore || inTorsoTop) && a0 >= threshold) {
                        val bodyWeight = smoothstep(threshold.toFloat(), threshold + 58f, a0.toFloat())
                        val targetAlpha = if (inTorsoTop) 238f else 246f
                        if (targetAlpha > newA && bodyWeight > 0.001f) {
                            val boostedA = newA + (targetAlpha - newA) * bodyWeight
                            val rgbRatio = newA / max(1f, boostedA)
                            r = (r * rgbRatio).toInt().coerceIn(0, 255)
                            g = (g * rgbRatio).toInt().coerceIn(0, 255)
                            b = (b * rgbRatio).toInt().coerceIn(0, 255)
                            newA = boostedA
                        }
                    }

                    // Keep bottom light emitter cleanly anchored down to renderBounds.bottom
                    val sideFade = smoothstep(0.008f, 0.036f, u) * (1f - smoothstep(0.964f, 0.992f, u))
                    val topFade = smoothstep(0.006f, 0.034f, v)
                    val finalA = (newA * sideFade * topFade).toInt().coerceIn(0, 255)
                    pixels[rowOff + px] = if (finalA <= 1) {
                        0
                    } else {
                        (finalA shl 24) or (r shl 16) or (g shl 8) or b
                    }
                } else if (preset == HologramAnimationPreset.MAYA_INTERACTIVE) {
                    val inHeadCore = u in 0.29f..0.75f && v in 0.05f..0.37f &&
                        hypot((u - MAYA_FACE_U) / 0.22f, (v - MAYA_FACE_V) / 0.16f) <= 1.05f
                    val inTorsoTop = u in 0.24f..0.81f && v in 0.39f..0.89f
                    val threshold = if (inTorsoTop) 32 else 26

                    if ((inHeadCore || inTorsoTop) && a0 >= threshold) {
                        val bodyWeight = smoothstep(threshold.toFloat(), threshold + 58f, a0.toFloat())
                        val targetAlpha = if (inTorsoTop) 236f else 246f
                        if (targetAlpha > newA && bodyWeight > 0.001f) {
                            val boostedA = newA + (targetAlpha - newA) * bodyWeight
                            val rgbRatio = newA / max(1f, boostedA)
                            r = (r * rgbRatio).toInt().coerceIn(0, 255)
                            g = (g * rgbRatio).toInt().coerceIn(0, 255)
                            b = (b * rgbRatio).toInt().coerceIn(0, 255)
                            newA = boostedA
                        }
                    }

                    // Keep circular emitter base crisp and unclipped down to renderBounds.bottom
                    val sideFade = smoothstep(0.006f, 0.030f, u) * (1f - smoothstep(0.970f, 0.994f, u))
                    val topFade = smoothstep(0.006f, 0.032f, v)
                    val finalA = (newA * sideFade * topFade).toInt().coerceIn(0, 255)
                    pixels[rowOff + px] = if (finalA <= 1) {
                        0
                    } else {
                        (finalA shl 24) or (r shl 16) or (g shl 8) or b
                    }
                } else if (preset == HologramAnimationPreset.ORGANIC_IRIS) {
                    val inHeadCore = u in 0.25f..0.75f && v in 0.03f..0.38f &&
                        hypot((u - IRIS_FACE_U) / 0.24f, (v - IRIS_FACE_V) / 0.175f) <= 1.08f
                    val inTorsoTank = u in 0.22f..0.78f && v in 0.39f..0.74f
                    val threshold = if (inTorsoTank) 28 else 26

                    if ((inHeadCore || inTorsoTank) && a0 >= threshold) {
                        val bodyWeight = smoothstep(threshold.toFloat(), threshold + 58f, a0.toFloat())
                        val targetAlpha = if (inTorsoTank) 236f else 246f
                        if (targetAlpha > newA && bodyWeight > 0.001f) {
                            val boostedA = newA + (targetAlpha - newA) * bodyWeight
                            val rgbRatio = newA / max(1f, boostedA)
                            r = (r * rgbRatio).toInt().coerceIn(0, 255)
                            g = (g * rgbRatio).toInt().coerceIn(0, 255)
                            b = (b * rgbRatio).toInt().coerceIn(0, 255)
                            newA = boostedA
                        }
                    }

                    val sideFade = smoothstep(0.004f, 0.024f, u) * (1f - smoothstep(0.976f, 0.996f, u))
                    val topFade = smoothstep(0.000f, 0.012f, v)
                    // Soft alpha fade-out across the bottom 4% of the bitmap for natural background blend
                    val bottomFade = 1f - smoothstep(0.96f, 1.00f, v)
                    val finalA = (newA * sideFade * topFade * bottomFade).toInt().coerceIn(0, 255)
                    pixels[rowOff + px] = if (finalA <= 1) {
                        0
                    } else {
                        (finalA shl 24) or (r shl 16) or (g shl 8) or b
                    }
                } else if (preset == HologramAnimationPreset.HAGALEL_TACTICAL) {
                    val inHelmetCore = u in 0.34f..0.70f && v in 0.06f..0.38f &&
                        hypot((u - 0.52f) / 0.18f, (v - 0.22f) / 0.16f) <= 1.06f
                    val inArmoredTorso = u in 0.12f..0.88f && v in 0.36f..0.98f
                    val threshold = if (inHelmetCore) 24 else 28

                    if ((inHelmetCore || inArmoredTorso) && a0 >= threshold) {
                        val bodyWeight = smoothstep(threshold.toFloat(), threshold + 54f, a0.toFloat())
                        val targetAlpha = if (inHelmetCore) 246f else 238f
                        if (targetAlpha > newA && bodyWeight > 0.001f) {
                            val boostedA = newA + (targetAlpha - newA) * bodyWeight
                            val rgbRatio = newA / max(1f, boostedA)
                            r = (r * rgbRatio).toInt().coerceIn(0, 255)
                            g = (g * rgbRatio).toInt().coerceIn(0, 255)
                            b = (b * rgbRatio).toInt().coerceIn(0, 255)
                            newA = boostedA
                        }
                    }

                    val sideFade = smoothstep(0.006f, 0.032f, u) * (1f - smoothstep(0.968f, 0.994f, u))
                    val topFade = smoothstep(0.006f, 0.028f, v)
                    val bottomFade = 1f - smoothstep(0.96f, 1.00f, v)
                    val finalA = (newA * sideFade * topFade * bottomFade).toInt().coerceIn(0, 255)
                    pixels[rowOff + px] = if (finalA <= 1) {
                        0
                    } else {
                        (finalA shl 24) or (r shl 16) or (g shl 8) or b
                    }
                } else {
                    // PLAYFUL_3D (Amore)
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

                    val sideFade = smoothstep(0.015f, 0.065f, u) * (1f - smoothstep(0.935f, 0.985f, u))
                    val topFade = smoothstep(0.030f, 0.075f, v)
                    val bottomFeather = 1f - smoothstep(0.965f, 0.998f, v) * 0.45f

                    val finalA = (newA * sideFade * topFade * bottomFeather).toInt().coerceIn(0, 255)
                    pixels[rowOff + px] = if (finalA <= 1) {
                        0
                    } else {
                        (finalA shl 24) or (r shl 16) or (g shl 8) or b
                    }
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
                withColorAlpha(cyan, 42),
                withColorAlpha(cyan, 118),
                withColorAlpha(Color.WHITE, 210),
                Color.TRANSPARENT
            ),
            floatArrayOf(0f, 0.25f, 0.74f, 0.94f, 1f),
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

        val boundsW = if (state.renderBounds.isEmpty) minDim * 0.75f else state.renderBounds.width()
        val boundsH = if (state.renderBounds.isEmpty) minDim else state.renderBounds.height()
        val boundsCx = if (state.renderBounds.isEmpty) state.cx else state.renderBounds.centerX()
        val boundsBottom = if (state.renderBounds.isEmpty) state.cy + boundsH * 0.5f else state.renderBounds.bottom

        val previewAspect = resolvePresetAspectRatio(preset, processedBitmap)
        val previewW = min(boundsH * previewAspect, boundsW)
        val targetBmpW = if (state.isSizeTransitioning && state.targetMinDim > 0f) {
            (state.targetMinDim * 0.96f).toInt().coerceIn(48, 768)
        } else {
            (previewW * 1.05f).toInt().coerceIn(48, 768)
        }
        val targetBmpH = (targetBmpW / previewAspect).toInt().coerceIn(64, 1024)
        if (processedBitmap == null ||
            processedDrawableResId != resId ||
            processedPreset != preset ||
            (!state.isSizeTransitioning && (processedW != targetBmpW || processedH != targetBmpH))
        ) {
            ensureProcessedBitmap(resId, targetBmpW, targetBmpH, preset)
        }
        val bmp = processedBitmap ?: return

        val actualAspect = resolvePresetAspectRatio(preset, bmp)
        val verticalHeadroom = if (preset == HologramAnimationPreset.ORGANIC_IRIS) 0.96f else 1f
        val portraitH = min(boundsH * verticalHeadroom, boundsW / actualAspect)
        val portraitW = portraitH * actualAspect
        val baseLeft = boundsCx - portraitW * 0.5f
        val baseTop = boundsBottom - portraitH
        destRect.set(baseLeft, baseTop, baseLeft + portraitW, boundsBottom)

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

        // Tap elastic spring (anchored at fixed bottom center so base never floats upward)
        val tapDurationMs = when (preset) {
            HologramAnimationPreset.ORGANIC_IRIS,
            HologramAnimationPreset.MAYA_INTERACTIVE,
            HologramAnimationPreset.LUNA_EXPRESSIVE,
            HologramAnimationPreset.HAGALEL_TACTICAL -> IRIS_TAP_PULSE_DURATION_MS
            HologramAnimationPreset.PLAYFUL_3D -> TAP_PULSE_DURATION_MS
        }
        val tapElapsed = state.tapBurstElapsedMs
        val hasTapBurst = !staticFrame && tapElapsed >= 0f && tapElapsed < tapDurationMs
        val tapProgress = if (hasTapBurst) (tapElapsed / tapDurationMs).coerceIn(0f, 1f) else 0f
        val elasticAmp = when (preset) {
            HologramAnimationPreset.ORGANIC_IRIS -> 0.018f
            HologramAnimationPreset.MAYA_INTERACTIVE -> 0.020f
            HologramAnimationPreset.LUNA_EXPRESSIVE -> 0.020f
            HologramAnimationPreset.HAGALEL_TACTICAL -> 0.016f
            HologramAnimationPreset.PLAYFUL_3D -> 0.042f
        }
        val elasticPulse = if (hasTapBurst) {
            val env = sin(tapProgress * PI.toFloat()).pow(0.75f)
            val spring = cos(tapProgress * PI.toFloat() * 1.45f)
            (elasticAmp * env * (0.65f + 0.35f * spring)).coerceAtLeast(-0.006f)
        } else {
            0f
        }
        val pressScale = if (state.isPressed && !hasTapBurst) 0.978f else 1f
        val totalScale = (1f + elasticPulse) * pressScale

        // 1. Voice-reactive & ambient aura behind portrait
        val voiceBoost = when (preset) {
            HologramAnimationPreset.ORGANIC_IRIS -> 185f
            HologramAnimationPreset.MAYA_INTERACTIVE -> 192f
            HologramAnimationPreset.LUNA_EXPRESSIVE -> 195f
            HologramAnimationPreset.HAGALEL_TACTICAL -> 190f
            HologramAnimationPreset.PLAYFUL_3D -> 148f
        }
        val baseAuraAlpha = ((52f + 22f * state.pulse + voiceBoost * voiceAmp + 82f * max(0f, elasticPulse) * 20f) * glowFactor)
            .toInt()
            .coerceIn(10, 248)
            .let { StealthVisualPalette.scaleAlpha(it, stealth) }
        if (baseAuraAlpha > 3) {
            val rx = portraitW * (0.52f + 0.12f * voiceAmp)
            val ry = portraitH * (0.48f + 0.10f * voiceAmp)
            val auraCenterY = boundsBottom - portraitH * 0.52f

            val cyanCx = boundsCx - portraitW * 0.08f
            val cyanCy = auraCenterY - portraitH * 0.06f
            overlayMatrix.setScale(max(1f, rx) / 100f, max(1f, ry) / 100f)
            overlayMatrix.postTranslate(cyanCx, cyanCy)
            cyanAuraShader?.setLocalMatrix(overlayMatrix)
            auraGlowPaint.shader = cyanAuraShader
            auraGlowPaint.alpha = baseAuraAlpha
            auraOvalRect.set(cyanCx - rx, cyanCy - ry, cyanCx + rx, cyanCy + ry)
            canvas.drawOval(auraOvalRect, auraGlowPaint)

            val secAlphaBoost = when (preset) {
                HologramAnimationPreset.ORGANIC_IRIS -> 195f
                HologramAnimationPreset.MAYA_INTERACTIVE -> 200f
                HologramAnimationPreset.LUNA_EXPRESSIVE -> 205f
                HologramAnimationPreset.HAGALEL_TACTICAL -> 200f
                HologramAnimationPreset.PLAYFUL_3D -> 165f
            }
            val pinkAlpha = ((48f + secAlphaBoost * voiceAmp + 70f * max(0f, elasticPulse) * 20f) * glowFactor)
                .toInt()
                .coerceIn(8, 250)
                .let { StealthVisualPalette.scaleAlpha(it, stealth) }
            val pinkCx = boundsCx + portraitW * 0.07f
            val pinkCy = auraCenterY + portraitH * 0.04f
            val pinkRx = rx * (0.90f + 0.16f * voiceAmp)
            val pinkRy = ry * (0.88f + 0.14f * voiceAmp)
            overlayMatrix.setScale(max(1f, pinkRx) / 100f, max(1f, pinkRy) / 100f)
            overlayMatrix.postTranslate(pinkCx, pinkCy)
            pinkAuraShader?.setLocalMatrix(overlayMatrix)
            auraGlowPaint.shader = pinkAuraShader
            auraGlowPaint.alpha = pinkAlpha
            auraOvalRect.set(pinkCx - pinkRx, pinkCy - pinkRy, pinkCx + pinkRx, pinkCy + pinkRy)
            canvas.drawOval(auraOvalRect, auraGlowPaint)
            auraGlowPaint.shader = null
        }

        // 2. Grounded Hologram Projection Base Line (skipped for ORGANIC_IRIS to keep base clean without procedural bars)
        if (!stealth && preset != HologramAnimationPreset.ORGANIC_IRIS) {
            val emitterW = portraitW * (0.78f + 0.12f * voiceAmp + 1.8f * max(0f, elasticPulse))
            val emitterH = max(2f, portraitW * (if (preset == HologramAnimationPreset.PLAYFUL_3D) 0.012f else 0.015f))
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

            when (preset) {
                HologramAnimationPreset.MAYA_INTERACTIVE -> {
                    drawMayaBaseEmitterCore(
                        canvas = canvas,
                        baseLeft = baseLeft,
                        baseTop = baseTop,
                        portraitW = portraitW,
                        portraitH = portraitH,
                        strokeComp = state.strokeCompFactor(),
                        tSec = tSec,
                        staticFrame = staticFrame,
                        hasTapBurst = hasTapBurst,
                        tapProgress = tapProgress,
                        voiceAmp = voiceAmp,
                        cyan = cyan,
                        electricBlue = pink,
                        glowFactor = glowFactor
                    )
                }
                HologramAnimationPreset.LUNA_EXPRESSIVE -> {
                    drawLunaBaseEmitterFocus(
                        canvas = canvas,
                        baseLeft = baseLeft,
                        baseTop = baseTop,
                        boundsCx = boundsCx,
                        boundsBottom = boundsBottom,
                        portraitW = portraitW,
                        portraitH = portraitH,
                        strokeComp = state.strokeCompFactor(),
                        tSec = tSec,
                        staticFrame = staticFrame,
                        hasTapBurst = hasTapBurst,
                        tapProgress = tapProgress,
                        voiceAmp = voiceAmp,
                        cyan = cyan,
                        sapphireBlue = pink,
                        glowFactor = glowFactor
                    )
                }
                HologramAnimationPreset.ORGANIC_IRIS,
                HologramAnimationPreset.HAGALEL_TACTICAL,
                HologramAnimationPreset.PLAYFUL_3D -> Unit
            }
        }

        val touchPulse = if (hasTapBurst) {
            sin(tapProgress * PI.toFloat()).pow(0.75f).coerceIn(0f, 1f)
        } else {
            0f
        }

        // 3. Populate articulated 12x16 mesh anchored firmly at destRect.bottom
        updatePortraitMesh(
            preset = preset,
            left = baseLeft,
            top = baseTop,
            width = portraitW,
            height = portraitH,
            staticFrame = staticFrame,
            tSec = tSec,
            voiceAmp = voiceAmp,
            touchPulse = touchPulse
        )

        // 4. Render Portrait Mesh + Silhouette-Scoped Scanlines inside Layer
        canvas.save()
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
                voiceAmp = when (preset) {
                    HologramAnimationPreset.MAYA_INTERACTIVE -> (voiceAmp * 1.25f).coerceIn(0f, 1f)
                    HologramAnimationPreset.LUNA_EXPRESSIVE -> (voiceAmp * 1.28f).coerceIn(0f, 1f)
                    HologramAnimationPreset.HAGALEL_TACTICAL -> (voiceAmp * 1.22f).coerceIn(0f, 1f)
                    else -> voiceAmp
                },
                glowFactor = glowFactor
            )
        }

        canvas.restoreToCount(saveCount)

        // 5. Occasional crisp holographic contour micro-glitches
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

        // 6. Preset-specific hand & necklace reactivity
        if (!stealth && preset == HologramAnimationPreset.ORGANIC_IRIS && (hasTapBurst || voiceAmp > 0.02f)) {
            drawOrbitalNecklaceVoiceGlow(
                canvas = canvas,
                baseLeft = baseLeft,
                baseTop = baseTop,
                portraitW = portraitW,
                portraitH = portraitH,
                neckU = IRIS_NECKLACE_U,
                neckV = IRIS_NECKLACE_V,
                strokeComp = state.strokeCompFactor(),
                tSec = tSec,
                voiceAmp = voiceAmp,
                tapProgress = tapProgress,
                hasTapBurst = hasTapBurst,
                cyan = cyan,
                electricBlue = pink,
                glowFactor = glowFactor
            )
        } else if (!stealth && preset == HologramAnimationPreset.MAYA_INTERACTIVE) {
            if (hasTapBurst) {
                drawHandCobaltPulse(
                    canvas = canvas,
                    baseLeft = baseLeft,
                    baseTop = baseTop,
                    portraitW = portraitW,
                    portraitH = portraitH,
                    handU = MAYA_HAND_U,
                    handV = MAYA_HAND_V,
                    strokeComp = state.strokeCompFactor(),
                    tSec = tSec,
                    hasTapBurst = true,
                    tapProgress = tapProgress,
                    voiceAmp = voiceAmp,
                    cobaltBright = cyan,
                    cobaltDeep = pink,
                    glowFactor = glowFactor
                )
            }
            if (voiceAmp > 0.02f || hasTapBurst) {
                drawOrbitalNecklaceVoiceGlow(
                    canvas = canvas,
                    baseLeft = baseLeft,
                    baseTop = baseTop,
                    portraitW = portraitW,
                    portraitH = portraitH,
                    neckU = MAYA_NECKLACE_U,
                    neckV = MAYA_NECKLACE_V,
                    strokeComp = state.strokeCompFactor(),
                    tSec = tSec,
                    voiceAmp = voiceAmp,
                    tapProgress = tapProgress,
                    hasTapBurst = hasTapBurst,
                    cyan = cyan,
                    electricBlue = pink,
                    glowFactor = glowFactor
                )
            }
        } else if (!stealth && preset == HologramAnimationPreset.LUNA_EXPRESSIVE) {
            if (voiceAmp > 0.02f || hasTapBurst) {
                drawOrbitalNecklaceVoiceGlow(
                    canvas = canvas,
                    baseLeft = baseLeft,
                    baseTop = baseTop,
                    portraitW = portraitW,
                    portraitH = portraitH,
                    neckU = LUNA_NECKLACE_U,
                    neckV = LUNA_NECKLACE_V,
                    strokeComp = state.strokeCompFactor(),
                    tSec = tSec,
                    voiceAmp = voiceAmp,
                    tapProgress = tapProgress,
                    hasTapBurst = hasTapBurst,
                    cyan = cyan,
                    electricBlue = pink,
                    glowFactor = glowFactor
                )
            }
        } else if (!stealth && preset == HologramAnimationPreset.HAGALEL_TACTICAL) {
            drawHagalelTacticalTransmissionEffects(
                canvas = canvas,
                baseLeft = baseLeft,
                baseTop = baseTop,
                portraitW = portraitW,
                portraitH = portraitH,
                strokeComp = state.strokeCompFactor(),
                tSec = tSec,
                staticFrame = staticFrame,
                hasTapBurst = hasTapBurst,
                tapProgress = tapProgress,
                touchPulse = touchPulse,
                voiceAmp = voiceAmp,
                cyan = cyan,
                amber = pink,
                glowFactor = glowFactor
            )
        }

        canvas.restore() // end fixed-bottom elastic scale

        // 7. Rising luminous holographic particles
        if (!stealth) {
            if (preset == HologramAnimationPreset.MAYA_INTERACTIVE) {
                drawMayaBaseToHandParticles(
                    canvas = canvas,
                    baseLeft = baseLeft,
                    baseTop = baseTop,
                    portraitW = portraitW,
                    portraitH = portraitH,
                    strokeComp = state.strokeCompFactor(),
                    tSec = tSec,
                    hasTapBurst = hasTapBurst,
                    tapProgress = tapProgress,
                    cyan = cyan,
                    electricBlue = pink,
                    voiceAmp = voiceAmp,
                    glowFactor = glowFactor
                )
            }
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

        // 8. Tap burst particles
        if (hasTapBurst) {
            val burstCx = when (preset) {
                HologramAnimationPreset.ORGANIC_IRIS -> baseLeft + portraitW * IRIS_EMITTER_U
                HologramAnimationPreset.MAYA_INTERACTIVE -> baseLeft + portraitW * MAYA_HAND_U
                HologramAnimationPreset.LUNA_EXPRESSIVE -> baseLeft + portraitW * LUNA_EMITTER_U
                HologramAnimationPreset.HAGALEL_TACTICAL -> baseLeft + portraitW * HAGALEL_COMM_U
                HologramAnimationPreset.PLAYFUL_3D -> boundsCx
            }
            val burstOriginY = when (preset) {
                HologramAnimationPreset.ORGANIC_IRIS -> baseTop + portraitH * IRIS_EMITTER_V
                HologramAnimationPreset.MAYA_INTERACTIVE -> baseTop + portraitH * MAYA_HAND_V
                HologramAnimationPreset.LUNA_EXPRESSIVE -> baseTop + portraitH * LUNA_EMITTER_V
                HologramAnimationPreset.HAGALEL_TACTICAL -> baseTop + portraitH * HAGALEL_COMM_V
                HologramAnimationPreset.PLAYFUL_3D -> boundsBottom - portraitH * 0.34f
            }
            drawTapBurstParticles(
                canvas = canvas,
                originX = burstCx,
                originY = burstOriginY,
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

    private fun ensureBaseVerts(left: Float, top: Float, width: Float, height: Float) {
        if (lastMeshLeft == left && lastMeshTop == top && lastMeshW == width && lastMeshH == height) {
            return
        }
        lastMeshLeft = left
        lastMeshTop = top
        lastMeshW = width
        lastMeshH = height
        var idx = 0
        for (row in 0..MESH_ROWS) {
            val v = row / MESH_ROWS.toFloat()
            val baseY = top + v * height
            for (col in 0..MESH_COLS) {
                val u = col / MESH_COLS.toFloat()
                baseVerts[idx++] = left + u * width
                baseVerts[idx++] = baseY
            }
        }
    }

    /**
     * Populates the pre-allocated 12x16 vertex grid anchored firmly at destRect.bottom.
     */
    private fun updatePortraitMesh(
        preset: HologramAnimationPreset,
        left: Float,
        top: Float,
        width: Float,
        height: Float,
        staticFrame: Boolean,
        tSec: Float,
        voiceAmp: Float,
        touchPulse: Float
    ) {
        ensureBaseVerts(left, top, width, height)
        if (preset == HologramAnimationPreset.LUNA_EXPRESSIVE) {
            val pivotX = left + width * LUNA_HEAD_PIVOT_U
            val pivotY = top + height * LUNA_HEAD_PIVOT_V
            val breathWave = if (staticFrame) 0f else sin(tSec * 1.42f)
            val headTiltRad = if (staticFrame) 0f else sin(tSec * 1.25f) * 0.014f
            val cosTilt = cos(headTiltRad)
            val sinTilt = sin(headTiltRad)

            var idx = 0
            for (row in 0..MESH_ROWS) {
                val v = row / MESH_ROWS.toFloat()
                val baseY = top + v * height

                // Bottom emitter focus & base row (v >= 0.91) strictly anchored at renderBounds.bottom
                val baseAnchorMask = smoothstep(0.91f, 0.77f, v)
                // Rigid head + wink + resting hand block rotates strictly as one unit around chin/wrist pivot
                val headVertMask = smoothstep(0.45f, 0.37f, v)
                val chestBreathMask = baseAnchorMask * smoothstep(0.41f, 0.50f, v) * smoothstep(0.85f, 0.68f, v)
                val hairVertMask = smoothstep(0.08f, 0.20f, v) * smoothstep(0.89f, 0.70f, v)

                for (col in 0..MESH_COLS) {
                    val u = col / MESH_COLS.toFloat()
                    val baseX = left + u * width

                    var targetX = baseX
                    var targetY = baseY

                    if (!staticFrame && baseAnchorMask > 0.001f) {
                        // Protect face oval (wink + smile) & hand resting on face from any local warp
                        val faceHandDist = hypot((u - 0.595f) / 0.175f, (v - 0.245f) / 0.150f)
                        val faceHandFreedom = smoothstep(0.95f, 1.32f, faceHandDist)

                        // Protect orbital planet necklace from any warp
                        val necklaceDist = hypot((u - LUNA_NECKLACE_U) / 0.085f, (v - LUNA_NECKLACE_V) / 0.068f)
                        val necklaceFreedom = smoothstep(0.85f, 1.25f, necklaceDist)

                        // 1. Subtle natural micro-tilt on the head + resting hand as a rigid unit
                        val headHorizMask = smoothstep(0.30f, 0.41f, u) * (1f - smoothstep(0.74f, 0.85f, u))
                        val rigidHeadWeight = headVertMask * headHorizMask
                        if (rigidHeadWeight > 0.001f) {
                            val relX = baseX - pivotX
                            val relY = baseY - pivotY
                            val rotX = pivotX + relX * cosTilt - relY * sinTilt
                            val rotY = pivotY + relX * sinTilt + relY * cosTilt
                            targetX += (rotX - baseX) * rigidHeadWeight
                            targetY += (rotY - baseY) * rigidHeadWeight
                        }

                        // 2. Subtle breathing on shoulders & translucent jacket
                        val rigidBodyFreedom = faceHandFreedom * necklaceFreedom
                        if (chestBreathMask > 0.001f && rigidBodyFreedom > 0.001f) {
                            val wMask = chestBreathMask * rigidBodyFreedom
                            targetY -= height * 0.0044f * breathWave * wMask
                            targetX += width * 0.0038f * breathWave * wMask * ((u - 0.54f) * 2f)
                        }

                        // 3. Fluid, airy wave on outer sides & tips of voluminous curly hair
                        val leftBoundary = if (v > 0.45f) LUNA_LOWER_HAIR_LEFT_U else LUNA_HAIR_LEFT_U
                        val rightBoundary = LUNA_HAIR_RIGHT_U
                        if ((u < leftBoundary || (u > rightBoundary && v < 0.72f)) &&
                            hairVertMask > 0.001f &&
                            rigidBodyFreedom > 0.001f
                        ) {
                            val isLeft = u < leftBoundary
                            val distFromCore = if (isLeft) {
                                (leftBoundary - u) / leftBoundary
                            } else {
                                (u - rightBoundary) / (1f - rightBoundary)
                            }.coerceIn(0f, 1f)
                            val hairPhase = tSec * 1.95f + v * 5.2f + (if (isLeft) 0f else 1.1f)
                            val hairWeight = distFromCore.pow(1.10f) * hairVertMask * rigidBodyFreedom * baseAnchorMask
                            targetX += (if (isLeft) -1f else 1f) * width * 0.0098f * hairWeight * sin(hairPhase)
                            targetY += height * 0.0052f * hairWeight * cos(hairPhase * 0.85f)
                        }
                    }

                    meshVerts[idx++] = targetX
                    meshVerts[idx++] = targetY
                }
            }
            return
        }

        if (preset == HologramAnimationPreset.MAYA_INTERACTIVE) {
            val breathWave = if (staticFrame) 0f else sin(tSec * 1.48f)
            val handWave = if (staticFrame) 0f else sin(tSec * 1.75f - 0.25f)
            val handMicro = if (staticFrame) 0f else cos(tSec * 2.40f)

            var idx = 0
            for (row in 0..MESH_ROWS) {
                val v = row / MESH_ROWS.toFloat()
                val baseY = top + v * height

                // Circular base emitter & lower rings (v >= 0.895) stay 100% rigid and anchored at bottom
                val baseAnchorMask = smoothstep(0.895f, 0.775f, v)
                val chestBreathMask = baseAnchorMask * smoothstep(0.39f, 0.48f, v) * smoothstep(0.88f, 0.68f, v)
                val hairVertMask = smoothstep(0.08f, 0.20f, v) * smoothstep(0.62f, 0.44f, v)

                for (col in 0..MESH_COLS) {
                    val u = col / MESH_COLS.toFloat()
                    val baseX = left + u * width

                    var targetX = baseX
                    var targetY = baseY

                    if (!staticFrame && baseAnchorMask > 0.001f) {
                        // Keep face oval AND orbital planet necklace 100% rigid and distortion-free
                        val faceDist = hypot((u - MAYA_FACE_U) / 0.165f, (v - MAYA_FACE_V) / 0.130f)
                        val faceFreedom = smoothstep(0.92f, 1.32f, faceDist)

                        val necklaceDist = hypot((u - MAYA_NECKLACE_U) / 0.085f, (v - MAYA_NECKLACE_V) / 0.065f)
                        val necklaceFreedom = smoothstep(0.85f, 1.25f, necklaceDist)

                        val rigidFreedom = faceFreedom * necklaceFreedom

                        // 1. Smooth breathing on shoulders & chest
                        if (chestBreathMask > 0.001f && rigidFreedom > 0.001f) {
                            val wMask = chestBreathMask * rigidFreedom
                            targetY -= height * 0.0046f * breathWave * wMask
                            targetX += width * 0.0038f * breathWave * wMask * ((u - 0.52f) * 2f)
                        }

                        // 2. Gentle natural wave on curly hair tips
                        if ((u < MAYA_HAIR_LEFT_U || u > MAYA_HAIR_RIGHT_U) &&
                            hairVertMask > 0.001f &&
                            rigidFreedom > 0.001f
                        ) {
                            val isLeft = u < MAYA_HAIR_LEFT_U
                            val distFromFace = if (isLeft) {
                                (MAYA_HAIR_LEFT_U - u) / MAYA_HAIR_LEFT_U
                            } else {
                                (u - MAYA_HAIR_RIGHT_U) / (1f - MAYA_HAIR_RIGHT_U)
                            }.coerceIn(0f, 1f)
                            val hairPhase = tSec * 2.05f + v * 5.1f + (if (isLeft) 0f else 1.15f)
                            val hairWeight = distFromFace.pow(1.12f) * hairVertMask * rigidFreedom * baseAnchorMask
                            targetX += (if (isLeft) -1f else 1f) * width * 0.0092f * hairWeight * sin(hairPhase)
                            targetY += height * 0.0048f * hairWeight * cos(hairPhase * 0.85f)
                        }

                        // 3. Subtle organic micro-movement on outstretched foreground hand
                        val handDist = hypot((u - MAYA_HAND_U) / 0.175f, (v - MAYA_HAND_V) / 0.135f)
                        if (handDist < 1.05f) {
                            val handMask = (1f - smoothstep(0.20f, 1.05f, handDist)) * baseAnchorMask * rigidFreedom
                            if (handMask > 0.001f) {
                                targetY -= height * (0.0068f * handWave + 0.0020f * handMicro) * handMask
                                targetX += width * 0.0032f * cos(tSec * 1.40f) * handMask
                            }
                        }
                    }

                    meshVerts[idx++] = targetX
                    meshVerts[idx++] = targetY
                }
            }
            return
        }

        if (preset == HologramAnimationPreset.ORGANIC_IRIS) {
            val pivotX = left + width * 0.5f
            val pivotY = top + height * 0.42f
            val breathWave = if (staticFrame) 0f else sin(tSec * (2f * PI.toFloat() / 3.8f))
            val breathAmp = 1f + 0.85f * voiceAmp
            val headTiltRad = if (staticFrame) 0f else sin(tSec * 1.15f) * Math.toRadians(2.2).toFloat()
            val cosTilt = cos(headTiltRad)
            val sinTilt = sin(headTiltRad)
            val rippleEnergy = if (staticFrame) 0f else (touchPulse * 1.15f + voiceAmp * 0.85f).coerceIn(0f, 1.5f)
            val ripplePhase = tSec * 9.5f

            var idx = 0
            for (row in 0..MESH_ROWS) {
                val v = row / MESH_ROWS.toFloat()
                // Bottom anchor (v >= 0.85f): zero displacement (weight = 0f)
                val baseAnchorMask = if (v >= 0.85f) 0f else smoothstep(0.85f, 0.76f, v)
                val chestBreathMask = if (v in 0.40f..0.78f) {
                    baseAnchorMask * smoothstep(0.40f, 0.47f, v) * smoothstep(0.78f, 0.70f, v)
                } else {
                    0f
                }
                val headWeight = if (v < 0.42f) smoothstep(0.42f, 0.34f, v) else 0f
                val hairVertMask = if (v < 0.52f) {
                    smoothstep(0.02f, 0.14f, v) * smoothstep(0.52f, 0.36f, v)
                } else {
                    0f
                }
                val rippleWave = if (rippleEnergy > 0.005f && baseAnchorMask > 0.001f) {
                    sin(v * PI.toFloat() * 4f - ripplePhase)
                } else {
                    0f
                }

                for (col in 0..MESH_COLS) {
                    val u = col / MESH_COLS.toFloat()
                    val baseX = baseVerts[idx]
                    val baseY = baseVerts[idx + 1]

                    var targetX = baseX
                    var targetY = baseY

                    if (!staticFrame && baseAnchorMask > 0.001f) {
                        // 1. Pendulum angular head tilt (±2.2°) around neck pivot (0.5f, 0.42f) for v < 0.42f
                        if (headWeight > 0.001f) {
                            val relX = baseX - pivotX
                            val relY = baseY - pivotY
                            val rotX = pivotX + relX * cosTilt - relY * sinTilt
                            val rotY = pivotY + relX * sinTilt + relY * cosTilt
                            targetX += (rotX - baseX) * headWeight
                            targetY += (rotY - baseY) * headWeight
                        }

                        // 2. Desynchronized sinusoidal micro-sway on lateral hair/curls (|u - 0.5f| > 0.22f)
                        val lateralOffset = abs(u - 0.5f)
                        if (lateralOffset > 0.22f && hairVertMask > 0.001f) {
                            val isLeft = u < 0.5f
                            val hairDist = ((lateralOffset - 0.22f) / 0.28f).coerceIn(0f, 1f)
                            val hairPhase = tSec * 2.15f + v * 5.4f + (if (isLeft) 0f else 1.35f)
                            val hairWeight = hairDist.pow(1.10f) * hairVertMask * baseAnchorMask
                            targetX += (if (isLeft) -1f else 1f) * width * 0.0105f * hairWeight * sin(hairPhase)
                            targetY += height * 0.0055f * hairWeight * cos(hairPhase * 0.87f)
                        }

                        // 3. Shoulder & torso breathing (v in 0.40f..0.78f, ~3.8s cycle), amplified by voiceAmp
                        if (chestBreathMask > 0.001f) {
                            targetX += width * 0.0048f * breathWave * breathAmp * chestBreathMask * ((u - 0.5f) * 2f)
                            targetY -= height * 0.0052f * breathWave * breathAmp * chestBreathMask
                        }

                        // 4. Touch & voice horizontal holographic ripple wave
                        if (rippleEnergy > 0.005f) {
                            targetX += width * 0.016f * rippleEnergy * rippleWave * baseAnchorMask
                        }
                    }

                    meshVerts[idx++] = targetX
                    meshVerts[idx++] = targetY
                }
            }
            return
        }

        if (preset == HologramAnimationPreset.HAGALEL_TACTICAL) {
            val pivotX = left + width * HAGALEL_HEAD_PIVOT_U
            val pivotY = top + height * HAGALEL_HEAD_PIVOT_V
            val breathWave = if (staticFrame) 0f else sin(tSec * (2f * PI.toFloat() / 4.0f))
            val breathBoost = 1f + 0.45f * voiceAmp
            val hairSway = 0f
            val headTiltRad = if (staticFrame) {
                0f
            } else {
                sin(tSec * 1.10f) * Math.toRadians(1.2).toFloat()
            }
            val cosTilt = cos(headTiltRad)
            val sinTilt = sin(headTiltRad)

            var idx = 0
            for (row in 0..MESH_ROWS) {
                val v = row / MESH_ROWS.toFloat()
                // Bottom anchor (v >= 0.85f): zero displacement
                val baseAnchorMask = if (v >= 0.85f) 0f else smoothstep(0.85f, 0.76f, v)
                // Firm thoracic breathing on armored chest (v in 0.42f..0.75f)
                val chestBreathMask = if (v in 0.42f..0.75f) {
                    baseAnchorMask * smoothstep(0.42f, 0.48f, v) * smoothstep(0.75f, 0.68f, v)
                } else {
                    0f
                }
                val headVertMask = if (v < 0.39f) smoothstep(0.39f, 0.30f, v) else 0f

                for (col in 0..MESH_COLS) {
                    val u = col / MESH_COLS.toFloat()
                    val baseX = baseVerts[idx]
                    val baseY = baseVerts[idx + 1]

                    var targetX = baseX
                    var targetY = baseY

                    if (!staticFrame && baseAnchorMask > 0.001f) {
                        // Zero lateral hair sway for armored commander
                        targetX += hairSway

                        // 1. Subtle tactical micro-tilt on helmet (±1.2°) as a rigid block
                        val helmetWeight = headVertMask * smoothstep(0.24f, 0.36f, u) * (1f - smoothstep(0.70f, 0.80f, u))
                        if (helmetWeight > 0.001f) {
                            val relX = baseX - pivotX
                            val relY = baseY - pivotY
                            val rotX = pivotX + relX * cosTilt - relY * sinTilt
                            val rotY = pivotY + relX * sinTilt + relY * cosTilt
                            targetX += (rotX - baseX) * helmetWeight
                            targetY += (rotY - baseY) * helmetWeight
                        }

                        // 2. Firm armored thoracic breathing (v in 0.42f..0.75f)
                        if (chestBreathMask > 0.001f) {
                            targetY -= height * 0.0038f * breathWave * breathBoost * chestBreathMask
                            targetX += width * 0.0030f * breathWave * breathBoost * chestBreathMask * ((u - 0.50f) * 2f)
                        }
                    }

                    meshVerts[idx++] = targetX
                    meshVerts[idx++] = targetY
                }
            }
            return
        }

        // PLAYFUL_3D (Amore)
        val pivotX = left + width * NECK_PIVOT_U
        val pivotY = top + height * NECK_PIVOT_V

        val swayAmp = 1.0f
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

            val baseAnchorMask = smoothstep(0.98f, 0.84f, v)
            val headWeight = smoothstep(0.61f, 0.50f, v)
            val torsoSwayMask = baseAnchorMask * smoothstep(0.56f, 0.72f, v)

            for (col in 0..MESH_COLS) {
                val u = col / MESH_COLS.toFloat()
                val baseX = left + u * width

                var targetX = baseX
                var targetY = baseY

                if (!staticFrame) {
                    if (headWeight > 0.001f) {
                        val relX = baseX - pivotX
                        val relY = baseY - pivotY
                        val rotX = pivotX + relX * cosTilt - relY * sinTilt + neckShiftX
                        val rotY = pivotY + relX * sinTilt + relY * cosTilt
                        targetX = baseX + (rotX - baseX) * headWeight
                        targetY = baseY + (rotY - baseY) * headWeight
                    }

                    if (torsoSwayMask > 0.001f) {
                        val shoulderBias = 0.55f + 0.45f * smoothstep(0.90f, 0.62f, v)
                        targetX += width * 0.0075f * swayWave * torsoSwayMask * shoulderBias
                        targetY -= height * 0.0032f * torsoBreathe * torsoSwayMask * shoulderBias
                    }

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
     * Pulsing luminous energy core at the center of Maya's circular hologram emitter base,
     * plus expanding cyan-blue light wave rings on tap or voice activity.
     */
    private fun drawMayaBaseEmitterCore(
        canvas: Canvas,
        baseLeft: Float,
        baseTop: Float,
        portraitW: Float,
        portraitH: Float,
        strokeComp: Float,
        tSec: Float,
        staticFrame: Boolean,
        hasTapBurst: Boolean,
        tapProgress: Float,
        voiceAmp: Float,
        cyan: Int,
        electricBlue: Int,
        glowFactor: Float
    ) {
        val emitterX = baseLeft + portraitW * MAYA_EMITTER_U
        val emitterY = baseTop + portraitH * MAYA_EMITTER_V
        val idlePulse = if (staticFrame) 0.55f else 0.5f + 0.5f * sin(tSec * 3.1f)
        val tapStrength = if (hasTapBurst) sin(tapProgress * PI.toFloat()).pow(0.65f).coerceIn(0f, 1f) else 0f
        val strength = max(idlePulse * 0.42f, max(voiceAmp * 1.15f, tapStrength)).coerceIn(0f, 1.15f)

        // Core radial flare flattened in Y to match emitter perspective
        val rx = portraitW * (0.19f + 0.14f * strength)
        val ry = rx * 0.34f
        cyanAuraShader?.let { shader ->
            overlayMatrix.setScale(max(1f, rx) / 100f, max(1f, ry) / 100f)
            overlayMatrix.postTranslate(emitterX, emitterY)
            shader.setLocalMatrix(overlayMatrix)
            auraGlowPaint.shader = shader
            auraGlowPaint.alpha = ((115f + 130f * strength) * glowFactor).toInt().coerceIn(0, 250)
            auraOvalRect.set(emitterX - rx, emitterY - ry, emitterX + rx, emitterY + ry)
            canvas.drawOval(auraOvalRect, auraGlowPaint)
        }
        pinkAuraShader?.let { shader ->
            val rxOuter = rx * 1.55f
            val ryOuter = ry * 1.45f
            overlayMatrix.setScale(max(1f, rxOuter) / 100f, max(1f, ryOuter) / 100f)
            overlayMatrix.postTranslate(emitterX, emitterY)
            shader.setLocalMatrix(overlayMatrix)
            auraGlowPaint.shader = shader
            auraGlowPaint.alpha = ((80f + 115f * strength) * glowFactor).toInt().coerceIn(0, 235)
            auraOvalRect.set(emitterX - rxOuter, emitterY - ryOuter, emitterX + rxOuter, emitterY + ryOuter)
            canvas.drawOval(auraOvalRect, auraGlowPaint)
        }
        auraGlowPaint.shader = null

        // Expanding light waves from circular base emitter on tap
        if (hasTapBurst) {
            for (wave in 0..1) {
                val localP = ((tapProgress - wave * 0.16f) / 0.84f).coerceIn(0f, 1f)
                if (localP <= 0f || localP >= 1f) continue
                val ease = 1f - (1f - localP).pow(2f)
                val ringRx = portraitW * (0.09f + 0.38f * ease)
                val ringRy = ringRx * 0.28f
                val ringAlpha = ((225f * (1f - localP).pow(1.2f)) * glowFactor).toInt().coerceIn(0, 245)
                handRingPaint.color = withColorAlpha(if (wave == 0) cyan else electricBlue, ringAlpha)
                handRingPaint.strokeWidth = max(1.4f, portraitW * (0.011f - 0.005f * localP) * strokeComp)
                auraOvalRect.set(emitterX - ringRx, emitterY - ringRy, emitterX + ringRx, emitterY + ringRy)
                canvas.drawOval(auraOvalRect, handRingPaint)
            }
        }

        // Speech-reactive expanding ellipse across emitter disk
        if (!staticFrame && voiceAmp > 0.03f) {
            val phase = (tSec * 2.15f) % 1f
            val ringRx = portraitW * (0.11f + (0.24f + 0.14f * voiceAmp) * phase)
            val ringRy = ringRx * 0.28f
            val ringAlpha = ((175f * voiceAmp * (1f - phase)) * glowFactor).toInt().coerceIn(0, 225)
            handRingPaint.color = withColorAlpha(cyan, ringAlpha)
            handRingPaint.strokeWidth = max(1.2f, portraitW * 0.008f * strokeComp)
            auraOvalRect.set(emitterX - ringRx, emitterY - ringRy, emitterX + ringRx, emitterY + ringRy)
            canvas.drawOval(auraOvalRect, handRingPaint)
        }
    }

    /**
     * Soft pulsing light focus at Luna's lower emitter + ascending luminous pulse wave sweeping up
     * along the outer aura on tap + speech-synchronized bottom emitter intensity (`voiceAmp > 0`).
     */
    private fun drawLunaBaseEmitterFocus(
        canvas: Canvas,
        baseLeft: Float,
        baseTop: Float,
        boundsCx: Float,
        boundsBottom: Float,
        portraitW: Float,
        portraitH: Float,
        strokeComp: Float,
        tSec: Float,
        staticFrame: Boolean,
        hasTapBurst: Boolean,
        tapProgress: Float,
        voiceAmp: Float,
        cyan: Int,
        sapphireBlue: Int,
        glowFactor: Float
    ) {
        val emitterX = baseLeft + portraitW * LUNA_EMITTER_U
        val emitterY = baseTop + portraitH * LUNA_EMITTER_V
        val idlePulse = if (staticFrame) 0.55f else 0.5f + 0.5f * sin(tSec * 2.95f)
        val tapFlare = if (hasTapBurst) sin(tapProgress * PI.toFloat()).pow(0.60f).coerceIn(0f, 1f) else 0f
        val strength = max(idlePulse * 0.48f, max(voiceAmp * 1.18f, tapFlare)).coerceIn(0f, 1.18f)

        // 1. Soft pulsing light focus at central bottom emitter
        val rx = portraitW * (0.20f + 0.14f * strength)
        val ry = rx * 0.42f
        cyanAuraShader?.let { shader ->
            overlayMatrix.setScale(max(1f, rx) / 100f, max(1f, ry) / 100f)
            overlayMatrix.postTranslate(emitterX, emitterY)
            shader.setLocalMatrix(overlayMatrix)
            auraGlowPaint.shader = shader
            auraGlowPaint.alpha = ((120f + 130f * strength) * glowFactor).toInt().coerceIn(0, 250)
            auraOvalRect.set(emitterX - rx, emitterY - ry, emitterX + rx, emitterY + ry)
            canvas.drawOval(auraOvalRect, auraGlowPaint)
        }
        pinkAuraShader?.let { shader ->
            val rxOuter = rx * 1.65f
            val ryOuter = ry * 1.55f
            overlayMatrix.setScale(max(1f, rxOuter) / 100f, max(1f, ryOuter) / 100f)
            overlayMatrix.postTranslate(emitterX, emitterY)
            shader.setLocalMatrix(overlayMatrix)
            auraGlowPaint.shader = shader
            auraGlowPaint.alpha = ((85f + 120f * strength) * glowFactor).toInt().coerceIn(0, 240)
            auraOvalRect.set(emitterX - rxOuter, emitterY - ryOuter, emitterX + rxOuter, emitterY + ryOuter)
            canvas.drawOval(auraOvalRect, auraGlowPaint)
        }

        // 2. On tap: Luminous pulse rising from the bottom emitter upward through the outer aura
        if (hasTapBurst) {
            for (wave in 0..1) {
                val localP = ((tapProgress - wave * 0.15f) / 0.85f).coerceIn(0f, 1f)
                if (localP <= 0f || localP >= 1f) continue
                val ease = 1f - (1f - localP).pow(1.65f)
                val riseY = boundsBottom - portraitH * (0.04f + 0.92f * ease)
                val auraRx = portraitW * (0.34f + 0.24f * sin(localP * PI.toFloat()))
                val auraRy = portraitH * (0.14f + 0.08f * localP)
                val fade = (1f - localP).pow(1.1f)

                val waveShader = if (wave == 0) cyanAuraShader else pinkAuraShader
                if (waveShader != null) {
                    overlayMatrix.setScale(max(1f, auraRx) / 100f, max(1f, auraRy) / 100f)
                    overlayMatrix.postTranslate(boundsCx, riseY)
                    waveShader.setLocalMatrix(overlayMatrix)
                    auraGlowPaint.shader = waveShader
                    auraGlowPaint.alpha = ((190f * fade) * glowFactor).toInt().coerceIn(0, 245)
                    auraOvalRect.set(boundsCx - auraRx, riseY - auraRy, boundsCx + auraRx, riseY + auraRy)
                    canvas.drawOval(auraOvalRect, auraGlowPaint)
                }

                handRingPaint.color = withColorAlpha(if (wave == 0) cyan else sapphireBlue, (215f * fade * glowFactor).toInt().coerceIn(0, 240))
                handRingPaint.strokeWidth = max(1.4f, portraitW * (0.010f - 0.004f * localP) * strokeComp)
                auraOvalRect.set(boundsCx - auraRx * 0.92f, riseY - auraRy * 0.55f, boundsCx + auraRx * 0.92f, riseY + auraRy * 0.55f)
                canvas.drawOval(auraOvalRect, handRingPaint)
            }
        }
        auraGlowPaint.shader = null

        // 3. Speech-reactive pulse arc across lower emitter
        if (!staticFrame && voiceAmp > 0.03f) {
            val phase = (tSec * 2.1f) % 1f
            val ringRx = portraitW * (0.12f + (0.26f + 0.14f * voiceAmp) * phase)
            val ringRy = ringRx * 0.34f
            val ringAlpha = ((185f * voiceAmp * (1f - phase)) * glowFactor).toInt().coerceIn(0, 235)
            handRingPaint.color = withColorAlpha(sapphireBlue, ringAlpha)
            handRingPaint.strokeWidth = max(1.2f, portraitW * 0.0085f * strokeComp)
            auraOvalRect.set(emitterX - ringRx, emitterY - ringRy, emitterX + ringRx, emitterY + ringRy)
            canvas.drawOval(auraOvalRect, handRingPaint)
        }
    }

    /**
     * Intensifies the orbital planet necklace glow in cyan/electric-blue in rhythm with speech.
     */
    private fun drawOrbitalNecklaceVoiceGlow(
        canvas: Canvas,
        baseLeft: Float,
        baseTop: Float,
        portraitW: Float,
        portraitH: Float,
        neckU: Float,
        neckV: Float,
        strokeComp: Float,
        tSec: Float,
        voiceAmp: Float,
        tapProgress: Float,
        hasTapBurst: Boolean,
        cyan: Int,
        electricBlue: Int,
        glowFactor: Float
    ) {
        val neckX = baseLeft + portraitW * neckU
        val neckY = baseTop + portraitH * neckV
        val tapBoost = if (hasTapBurst) sin(tapProgress * PI.toFloat()).pow(0.8f) * 0.45f else 0f
        val strength = max(voiceAmp, tapBoost).coerceIn(0f, 1f)
        if (strength <= 0.02f) return

        val glowR = portraitW * (0.055f + 0.065f * strength)
        cyanAuraShader?.let { shader ->
            overlayMatrix.setScale(max(1f, glowR) / 100f, max(1f, glowR) / 100f)
            overlayMatrix.postTranslate(neckX, neckY)
            shader.setLocalMatrix(overlayMatrix)
            auraGlowPaint.shader = shader
            auraGlowPaint.alpha = ((105f + 145f * strength) * glowFactor).toInt().coerceIn(0, 250)
            auraOvalRect.set(neckX - glowR, neckY - glowR, neckX + glowR, neckY + glowR)
            canvas.drawOval(auraOvalRect, auraGlowPaint)
        }
        pinkAuraShader?.let { shader ->
            val outerR = glowR * 1.45f
            overlayMatrix.setScale(max(1f, outerR) / 100f, max(1f, outerR) / 100f)
            overlayMatrix.postTranslate(neckX, neckY)
            shader.setLocalMatrix(overlayMatrix)
            auraGlowPaint.shader = shader
            auraGlowPaint.alpha = ((85f + 135f * strength) * glowFactor).toInt().coerceIn(0, 235)
            auraOvalRect.set(neckX - outerR, neckY - outerR, neckX + outerR, neckY + outerR)
            canvas.drawOval(auraOvalRect, auraGlowPaint)
        }
        auraGlowPaint.shader = null

        val ringPhase = (tSec * 2.4f) % 1f
        val ringR = portraitW * (0.025f + (0.045f + 0.030f * strength) * ringPhase)
        val ringAlpha = ((185f * strength * (1f - ringPhase)) * glowFactor).toInt().coerceIn(0, 230)
        handRingPaint.color = withColorAlpha(electricBlue, ringAlpha)
        handRingPaint.strokeWidth = max(1.0f, portraitW * 0.0055f * strokeComp)
        canvas.drawCircle(neckX, neckY, ringR, handRingPaint)
        if (voiceAmp > 0.12f) {
            particlePaint.color = withColorAlpha(cyan, (190f * voiceAmp * glowFactor).toInt().coerceIn(0, 240))
            canvas.drawCircle(neckX, neckY, max(1.2f, portraitW * 0.009f * strokeComp), particlePaint)
        }
    }

    /**
     * Digital hologram stream rising smoothly from Maya's circular base emitter toward and around
     * her outstretched foreground hand. Zero per-frame allocations.
     */
    private fun drawMayaBaseToHandParticles(
        canvas: Canvas,
        baseLeft: Float,
        baseTop: Float,
        portraitW: Float,
        portraitH: Float,
        strokeComp: Float,
        tSec: Float,
        hasTapBurst: Boolean,
        tapProgress: Float,
        cyan: Int,
        electricBlue: Int,
        voiceAmp: Float,
        glowFactor: Float
    ) {
        val tapBoost = if (hasTapBurst) sin(tapProgress * PI.toFloat()) * 0.35f else 0f
        for (i in mayaBaseToHandParticles.indices) {
            val s = mayaBaseToHandParticles[i]
            val p = (s.phase + tSec * (s.speed * (1f + 0.45f * voiceAmp + tapBoost))) % 1f
            val fade = sin(p * PI.toFloat()).pow(0.75f).coerceIn(0f, 1f)
            val twinkle = 0.58f + 0.42f * sin(tSec * 4.4f + i * 1.19f)
            val alpha = ((195f * fade * twinkle + 75f * voiceAmp + 90f * tapBoost) * glowFactor)
                .toInt().coerceIn(0, 248)
            if (alpha <= 6) continue

            val startU = MAYA_EMITTER_U + s.startOffsetU
            val endU = MAYA_HAND_U + s.endOffsetU
            val endV = MAYA_HAND_V + s.endOffsetV
            val easeP = 1f - (1f - p).pow(1.45f)
            val arcSway = sin(p * PI.toFloat()) * s.curveAmp
            val u = startU + (endU - startU) * easeP + arcSway
            val v = MAYA_EMITTER_V + (endV - MAYA_EMITTER_V) * easeP

            val px = baseLeft + portraitW * u
            val py = baseTop + portraitH * v
            val rad = max(1.1f, portraitW * (0.0068f + 0.0072f * s.sizeRatio) * strokeComp)

            particlePaint.color = withColorAlpha(if (s.isAccent) electricBlue else cyan, alpha)
            if (s.isPixelSquare) {
                particleRect.set(px - rad, py - rad, px + rad, py + rad)
                canvas.drawRect(particleRect, particlePaint)
            } else {
                canvas.drawCircle(px, py, rad, particlePaint)
            }
        }
    }

    /**
     * Emits a luminous cyan/cobalt-blue light pulse radiating directly from the outstretched palm
     * when tapped or in rhythm with speech (`voiceAmp > 0`).
     */
    private fun drawHandCobaltPulse(
        canvas: Canvas,
        baseLeft: Float,
        baseTop: Float,
        portraitW: Float,
        portraitH: Float,
        handU: Float,
        handV: Float,
        strokeComp: Float,
        tSec: Float,
        hasTapBurst: Boolean,
        tapProgress: Float,
        voiceAmp: Float,
        cobaltBright: Int,
        cobaltDeep: Int,
        glowFactor: Float
    ) {
        val handX = baseLeft + portraitW * handU
        val handY = baseTop + portraitH * handV

        val tapIntensity = if (hasTapBurst) {
            sin(tapProgress * PI.toFloat()).pow(0.65f).coerceIn(0f, 1f)
        } else {
            0f
        }
        val combinedStrength = max(tapIntensity, (voiceAmp * 1.15f).coerceIn(0f, 1f))
        if (combinedStrength <= 0.02f) return

        // 1. Radial cyan-blue + electric sky-blue palm core glow
        val glowR = portraitW * (0.14f + 0.16f * combinedStrength)
        val shader = cyanAuraShader
        if (shader != null) {
            overlayMatrix.setScale(max(1f, glowR) / 100f, max(1f, glowR) / 100f)
            overlayMatrix.postTranslate(handX, handY)
            shader.setLocalMatrix(overlayMatrix)
            auraGlowPaint.shader = shader
            auraGlowPaint.alpha = ((110f + 135f * combinedStrength) * glowFactor).toInt().coerceIn(0, 250)
            auraOvalRect.set(handX - glowR, handY - glowR, handX + glowR, handY + glowR)
            canvas.drawOval(auraOvalRect, auraGlowPaint)
        }
        val deepShader = pinkAuraShader
        if (deepShader != null) {
            val deepR = glowR * 1.38f
            overlayMatrix.setScale(max(1f, deepR) / 100f, max(1f, deepR) / 100f)
            overlayMatrix.postTranslate(handX, handY)
            deepShader.setLocalMatrix(overlayMatrix)
            auraGlowPaint.shader = deepShader
            auraGlowPaint.alpha = ((95f + 130f * combinedStrength) * glowFactor).toInt().coerceIn(0, 240)
            auraOvalRect.set(handX - deepR, handY - deepR, handX + deepR, handY + deepR)
            canvas.drawOval(auraOvalRect, auraGlowPaint)
        }
        auraGlowPaint.shader = null

        // 2. Expanding cyan-blue pulse wave rings from the outstretched palm
        if (hasTapBurst) {
            for (wave in 0..1) {
                val localP = ((tapProgress - wave * 0.18f) / 0.82f).coerceIn(0f, 1f)
                if (localP <= 0f || localP >= 1f) continue
                val ease = 1f - (1f - localP).pow(2f)
                val ringR = portraitW * (0.045f + 0.26f * ease)
                val ringAlpha = ((230f * (1f - localP).pow(1.2f)) * glowFactor).toInt().coerceIn(0, 245)
                handRingPaint.color = withColorAlpha(if (wave == 0) cobaltBright else cobaltDeep, ringAlpha)
                handRingPaint.strokeWidth = max(1.4f, portraitW * (0.011f - 0.005f * localP) * strokeComp)
                canvas.drawCircle(handX, handY, ringR, handRingPaint)
            }
        }

        if (voiceAmp > 0.04f) {
            val voicePhase = (tSec * 1.8f) % 1f
            val ringR = portraitW * (0.055f + (0.14f + 0.10f * voiceAmp) * voicePhase)
            val ringAlpha = ((175f * voiceAmp * (1f - voicePhase)) * glowFactor).toInt().coerceIn(0, 230)
            handRingPaint.color = withColorAlpha(cobaltDeep, ringAlpha)
            handRingPaint.strokeWidth = max(1.2f, portraitW * 0.0085f * strokeComp)
            canvas.drawCircle(handX, handY, ringR, handRingPaint)
        }
    }

    /**
     * Tactical communicator acoustic waves (3 concentric cyan/amber arcs around ~36%, 22%)
     * plus visor and chest emblem transmission glow when voiceAmp > 0.05f or tapped.
     * Zero per-frame allocations.
     */
    private fun drawHagalelTacticalTransmissionEffects(
        canvas: Canvas,
        baseLeft: Float,
        baseTop: Float,
        portraitW: Float,
        portraitH: Float,
        strokeComp: Float,
        tSec: Float,
        staticFrame: Boolean,
        hasTapBurst: Boolean,
        tapProgress: Float,
        touchPulse: Float,
        voiceAmp: Float,
        cyan: Int,
        amber: Int,
        glowFactor: Float
    ) {
        val commX = baseLeft + portraitW * HAGALEL_COMM_U
        val commY = baseTop + portraitH * HAGALEL_COMM_V
        val tapStrength = if (hasTapBurst) {
            sin(tapProgress * PI.toFloat()).pow(0.70f).coerceIn(0f, 1f)
        } else {
            touchPulse
        }
        val activeLevel = max(voiceAmp, tapStrength).coerceIn(0f, 1f)

        // 1. 3 concentric acoustic arcs emanating from helmet communicator
        val baseArcRadius = portraitW * 0.046f
        val expansionBoost = portraitW * (0.052f * voiceAmp + 0.064f * tapStrength)
        val idlePulse = if (staticFrame) 0.35f else 0.5f + 0.5f * sin(tSec * 2.4f)
        val strokeBase = max(1.3f, portraitW * 0.0052f * strokeComp)

        for (i in 0 until 3) {
            val phase = if (staticFrame) {
                (i + 1) / 3.2f
            } else {
                ((tSec * (1.15f + 1.15f * activeLevel) + i * 0.333f) % 1f)
            }
            val radius = baseArcRadius + (portraitW * 0.075f + expansionBoost) * phase
            val waveFade = if (staticFrame) 0.45f else (1f - phase).pow(0.85f)
            val baseAlpha = (54f + 188f * activeLevel + 24f * idlePulse) * waveFade * glowFactor
            val alpha = baseAlpha.toInt().coerceIn(8, 248)
            commArcPaint.color = withColorAlpha(if (i == 1 && activeLevel > 0.22f) amber else cyan, alpha)
            commArcPaint.strokeWidth = strokeBase * (1f + 0.42f * activeLevel) * (1f - 0.22f * phase)
            commArcRect.set(commX - radius, commY - radius, commX + radius, commY + radius)
            canvas.drawArc(commArcRect, 142f, 76f, false, commArcPaint)
        }

        // Subtle communicator LED core
        val commGlowR = portraitW * (0.042f + 0.048f * activeLevel)
        cyanAuraShader?.let { shader ->
            overlayMatrix.setScale(max(1f, commGlowR) / 100f, max(1f, commGlowR) / 100f)
            overlayMatrix.postTranslate(commX, commY)
            shader.setLocalMatrix(overlayMatrix)
            auraGlowPaint.shader = shader
            auraGlowPaint.alpha = ((58f + 165f * activeLevel) * glowFactor).toInt().coerceIn(0, 245)
            auraOvalRect.set(commX - commGlowR, commY - commGlowR, commX + commGlowR, commY + commGlowR)
            canvas.drawOval(auraOvalRect, auraGlowPaint)
        }

        // 2. Visor & chest emblem transmission pulse when voiceAmp > 0.05f (or tap)
        if (voiceAmp > 0.05f || tapStrength > 0.05f) {
            val pulseWave = if (staticFrame) 1f else 0.78f + 0.22f * sin(tSec * 7.5f)
            val txStrength = max(voiceAmp, tapStrength * 0.85f).coerceIn(0f, 1f) * pulseWave

            val visorX = baseLeft + portraitW * HAGALEL_VISOR_U
            val visorY = baseTop + portraitH * HAGALEL_VISOR_V
            val visorRx = portraitW * (0.145f + 0.045f * txStrength)
            val visorRy = portraitH * (0.055f + 0.020f * txStrength)
            cyanAuraShader?.let { shader ->
                overlayMatrix.setScale(max(1f, visorRx) / 100f, max(1f, visorRy) / 100f)
                overlayMatrix.postTranslate(visorX, visorY)
                shader.setLocalMatrix(overlayMatrix)
                auraGlowPaint.shader = shader
                auraGlowPaint.alpha = ((125f * txStrength) * glowFactor).toInt().coerceIn(0, 215)
                auraOvalRect.set(visorX - visorRx, visorY - visorRy, visorX + visorRx, visorY + visorRy)
                canvas.drawOval(auraOvalRect, auraGlowPaint)
            }

            val chestX = baseLeft + portraitW * HAGALEL_CHEST_U
            val chestY = baseTop + portraitH * HAGALEL_CHEST_V
            val chestRx = portraitW * (0.20f + 0.06f * txStrength)
            val chestRy = portraitH * (0.075f + 0.025f * txStrength)
            pinkAuraShader?.let { shader ->
                overlayMatrix.setScale(max(1f, chestRx) / 100f, max(1f, chestRy) / 100f)
                overlayMatrix.postTranslate(chestX, chestY)
                shader.setLocalMatrix(overlayMatrix)
                auraGlowPaint.shader = shader
                auraGlowPaint.alpha = ((138f * txStrength) * glowFactor).toInt().coerceIn(0, 225)
                auraOvalRect.set(chestX - chestRx, chestY - chestRy, chestX + chestRx, chestY + chestRy)
                canvas.drawOval(auraOvalRect, auraGlowPaint)
            }
        }
        auraGlowPaint.shader = null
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

        // Periodic sharp horizontal scan beam (1 crisp bright leading line + short trailing gradient)
        val sweepCycle = if (staticFrame) 0.42f else (tSec * 0.44f) % 1.38f
        if (sweepCycle <= 1f) {
            val beamH = max(10f, height * 0.08f)
            val beamBottom = top + sweepCycle * (height + beamH)
            val beamTop = beamBottom - beamH
            overlayMatrix.setScale(1f, beamH / 100f)
            overlayMatrix.postTranslate(left, beamTop)
            scanBeamShader?.setLocalMatrix(overlayMatrix)
            scanlineAtopPaint.shader = scanBeamShader
            scanlineAtopPaint.alpha = ((105f + 105f * voiceAmp) * glowFactor).toInt().coerceIn(22, 235)
            canvas.drawRect(left, beamTop, right, beamBottom, scanlineAtopPaint)
            scanlineAtopPaint.shader = null

            val lineY = beamBottom - beamH * 0.06f
            scanlineRibPaint.color = withColorAlpha(
                Color.WHITE,
                ((165f + 80f * voiceAmp) * glowFactor).toInt().coerceIn(40, 245)
            )
            scanlineRibPaint.strokeWidth = max(1.2f, height * 0.0028f)
            canvas.drawLine(left, lineY, right, lineY, scanlineRibPaint)
        }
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
        val jitter = sin(tSec * 92f)
        for (i in GLITCH_SLICE_V.indices) {
            val vStart = GLITCH_SLICE_V[i]
            val vEnd = (vStart + GLITCH_SLICE_H_NORM[i]).coerceAtMost(0.96f)
            val srcTop = (vStart * bmpH).toInt().coerceIn(0, bmpH - 2)
            val srcBottom = (vEnd * bmpH).toInt().coerceIn(srcTop + 1, bmpH)
            glitchSrcRect.set(0, srcTop, bmpW, srcBottom)

            val dx = GLITCH_SLICE_SHIFT_DIR[i] * destW * (0.014f + 0.010f * voiceAmp) * burst * (0.65f + 0.35f * jitter)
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
            val fade = smoothstep(0f, 0.16f, progress) * (1f - smoothstep(0.84f, 1f, progress))
            val twinkle = 0.56f + 0.44f * sin(tSec * 3.6f + i * 1.37f)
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
        originX: Float,
        originY: Float,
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

        for (i in tapBurstParticles.indices) {
            val b = tapBurstParticles[i]
            val spreadX = b.xSpread * portraitW * (0.20f + 0.36f * ease * b.speedRatio)
            val riseY = portraitH * 0.44f * ease * b.riseRatio +
                abs(cos(b.angleRad)) * portraitH * 0.07f * ease
            val px = originX + spreadX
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
        private const val AMORE_PORTRAIT_ASPECT_RATIO = 0.75f // 864 x 1152
        private const val HAGALEL_PORTRAIT_ASPECT_RATIO = 0.75f // 864 x 1152
        private const val IRIS_PORTRAIT_ASPECT_RATIO = 1024f / 1536f // 0.6667 (2:3)
        private const val MAYA_PORTRAIT_ASPECT_RATIO = 832f / 1248f // 0.6667 (2:3)
        private const val LUNA_PORTRAIT_ASPECT_RATIO = 896f / 1119f // ~0.8007 (4:5)
        private const val MESH_COLS = 12
        private const val MESH_ROWS = 16
        private const val TAP_PULSE_DURATION_MS = 460f
        private const val IRIS_TAP_PULSE_DURATION_MS = 580f

        // Neck pivot and rigid face-region bounds measured on skin_hologram_amore (864x1152)
        private const val NECK_PIVOT_U = 0.49f
        private const val NECK_PIVOT_V = 0.57f
        private const val CURL_LEFT_U = 0.24f
        private const val CURL_RIGHT_U = 0.75f

        // Tactical helmet pivot, communicator, visor, and chest emblem measured on hagalel_hologram (864x1152)
        private const val HAGALEL_HEAD_PIVOT_U = 0.52f
        private const val HAGALEL_HEAD_PIVOT_V = 0.37f
        private const val HAGALEL_COMM_U = 0.36f
        private const val HAGALEL_COMM_V = 0.22f
        private const val HAGALEL_VISOR_U = 0.54f
        private const val HAGALEL_VISOR_V = 0.21f
        private const val HAGALEL_CHEST_U = 0.49f
        private const val HAGALEL_CHEST_V = 0.50f

        // Landmarks, orbital necklace, and circular base emitter measured on skin_hologram_iris (1024x1536)
        private const val IRIS_FACE_U = 0.495f
        private const val IRIS_FACE_V = 0.195f
        private const val IRIS_NECKLACE_U = 0.530f
        private const val IRIS_NECKLACE_V = 0.405f
        private const val IRIS_EMITTER_U = 0.500f
        private const val IRIS_EMITTER_V = 0.960f

        // Rigid landmarks, hair tips, outstretched hand, necklace, and emitter core measured on skin_hologram_maya (832x1248)
        private const val MAYA_FACE_U = 0.525f
        private const val MAYA_FACE_V = 0.215f
        private const val MAYA_NECKLACE_U = 0.505f
        private const val MAYA_NECKLACE_V = 0.415f
        private const val MAYA_HAIR_LEFT_U = 0.375f
        private const val MAYA_HAIR_RIGHT_U = 0.675f
        private const val MAYA_HAND_U = 0.235f
        private const val MAYA_HAND_V = 0.725f
        private const val MAYA_EMITTER_U = 0.505f
        private const val MAYA_EMITTER_V = 0.945f

        // Landmarks, rigid head/hand pivot, voluminous curls, orbital necklace, and base emitter measured on skin_hologram_luna (896x1119)
        private const val LUNA_FACE_U = 0.575f
        private const val LUNA_FACE_V = 0.225f
        private const val LUNA_HEAD_PIVOT_U = 0.600f
        private const val LUNA_HEAD_PIVOT_V = 0.390f
        private const val LUNA_NECKLACE_U = 0.540f
        private const val LUNA_NECKLACE_V = 0.515f
        private const val LUNA_HAIR_LEFT_U = 0.380f
        private const val LUNA_LOWER_HAIR_LEFT_U = 0.255f
        private const val LUNA_HAIR_RIGHT_U = 0.735f
        private const val LUNA_EMITTER_U = 0.495f
        private const val LUNA_EMITTER_V = 0.960f

        private val GLITCH_SLICE_V = floatArrayOf(0.24f, 0.56f, 0.77f)
        private val GLITCH_SLICE_H_NORM = floatArrayOf(0.024f, 0.028f, 0.030f)
        private val GLITCH_SLICE_SHIFT_DIR = floatArrayOf(-1f, 1f, -1f)
    }
}
