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
 * Hybrid raster + mesh/procedural renderer for the built-in ESFERA PRIMORDIAL skin.
 *
 * - Processes `core_skin_esfera_primordial` through `HybridSkinBitmapCache` (`convertBlackToAlpha`)
 *   and draws centered at 92% of component width (`BlendMode.SRC_OVER`) so the planetary core stays
 *   solid over any wallpaper and lateral cyan/magenta plasma wings never clip.
 * - Continuous energy pulsation (`0.98f <-> 1.02f`) + fluid 16x16 `drawBitmapMesh` plasma wing
 *   undulation leaving the central planetary core crisp while lateral cyan/magenta filaments flow.
 * - Luminous cyan & magenta sparks drifting along swirling orbital arcs around the sphere.
 * - Tap triggers an electric overload pulse intensifying both plasma wings + crackling arcs +
 *   haptic feedback; voice commands pulse the central planetary core proportionally to audio.
 * - Zero per-frame allocations inside `drawBody`; pauses cleanly in `onHostPaused()`.
 */
internal class EsferaPrimordialCoreRenderer(context: Context) : CoreRepresentationRenderer {
    override val rendererId: String = CoreRendererIds.ESFERA_PRIMORDIAL_ENTITY
    override val usesOrbitalSystem: Boolean = false
    override val dimensionSpec: SkinDimensionSpec = SkinDimensionSpec.defaultFor(
        CoreBodyMode.SKIN_PACKAGE,
        CoreSkinCompatibility.GEOMETRY_ESFERA_PRIMORDIAL_V1
    )

    private data class ArcSparkSeed(
        val baseAngleRad: Float,
        val radialRatio: Float,
        val eccentricity: Float,
        val tiltRad: Float,
        val angularSpeed: Float,
        val phase: Float,
        val sizeRatio: Float,
        val isCyan: Boolean,
        val isStar: Boolean
    )

    private data class ElectricWingArcSeed(
        val startU: Float,
        val startV: Float,
        val endU: Float,
        val endV: Float,
        val bendSign: Float,
        val freqMul: Float,
        val seedOffset: Float,
        val isCyan: Boolean
    )

    private val arcSparks = List(28) { i ->
        val isOuterWing = i % 4 == 0
        ArcSparkSeed(
            baseAngleRad = i * 2.3999632f,
            radialRatio = if (isOuterWing) 0.30f + (i % 4) * 0.036f else 0.21f + (i % 5) * 0.022f,
            eccentricity = if (isOuterWing) 1.32f else 1.10f,
            tiltRad = if (i % 2 == 0) -0.48f else 0.36f,
            angularSpeed = (0.58f + (i % 5) * 0.16f) * (if (i % 3 == 0) -1f else 1f),
            phase = (i * 0.157f) % 1f,
            sizeRatio = 0.65f + (i % 5) * 0.18f,
            isCyan = i % 2 == 0,
            isStar = i % 3 == 0
        )
    }

    private val electricWingArcs = List(6) { i ->
        when (i) {
            // Upper-left cyan wing filaments
            0 -> ElectricWingArcSeed(0.36f, 0.41f, 0.07f, 0.20f, 1f, 1.35f, 0.5f, true)
            1 -> ElectricWingArcSeed(0.34f, 0.49f, 0.11f, 0.36f, -1f, 1.65f, 2.1f, true)
            // Lower-right cyan wing filaments
            2 -> ElectricWingArcSeed(0.65f, 0.58f, 0.93f, 0.77f, -1f, 1.45f, 3.7f, true)
            // Swirling magenta upper & lower plasma arcs hugging the sphere
            3 -> ElectricWingArcSeed(0.28f, 0.35f, 0.66f, 0.25f, -1f, 1.50f, 5.2f, false)
            4 -> ElectricWingArcSeed(0.68f, 0.63f, 0.36f, 0.79f, 1f, 1.25f, 6.8f, false)
            else -> ElectricWingArcSeed(0.66f, 0.42f, 0.88f, 0.49f, 1f, 1.75f, 8.4f, false)
        }
    }

    private val appContext: Context = context.applicationContext
    private var processedBitmap: Bitmap? = null
    private var processedTargetPx: Int = 0

    // Pre-allocated 16x16 mesh buffers (17 * 17 * 2 = 578 floats, zero per-frame alloc)
    private val baseVerts = FloatArray((MESH_COLS + 1) * (MESH_ROWS + 1) * 2)
    private val meshVerts = FloatArray((MESH_COLS + 1) * (MESH_ROWS + 1) * 2)
    private var lastMeshLeft: Float = Float.NaN
    private var lastMeshTop: Float = Float.NaN
    private var lastMeshSize: Float = Float.NaN

    private val destRect = RectF()
    private val auraOvalRect = RectF()
    private val batteryRect = RectF()
    private val lightningPath = Path()
    private val starPath = Path()
    private val overlayShaderMatrix = Matrix()

    private val bodyBitmapPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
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

    private val overloadRingPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            blendMode = BlendMode.SCREEN
        } else {
            @Suppress("DEPRECATION")
            xfermode = PorterDuffXfermode(PorterDuff.Mode.SCREEN)
        }
    }

    private val lightningAuraPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            blendMode = BlendMode.SCREEN
        } else {
            @Suppress("DEPRECATION")
            xfermode = PorterDuffXfermode(PorterDuff.Mode.SCREEN)
        }
    }

    private val lightningCorePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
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

    private var cachedCyan: Int = 0
    private var cachedMagenta: Int = 0
    private var cachedCoreBlue: Int = 0

    private var ambientAuraShader: RadialGradient? = null
    private var coreVoiceShader: RadialGradient? = null
    private var cyanWingShader: RadialGradient? = null
    private var magentaWingShader: RadialGradient? = null

    private var lastElapsedMs: Float = -1f
    private var plasmaPhaseSec: Float = 0f

    init {
        HybridSkinBitmapCache.prewarmAsync(appContext, R.drawable.core_skin_esfera_primordial)
    }

    override fun onSizeChanged(w: Int, h: Int, coreRect: RectF, currentSpec: CoreSkinSpec) {
        val compW = max(min(w, h).toFloat(), coreRect.width() / 0.505f)
        val targetPx = (compW * 0.92f).toInt().coerceIn(32, 1024)
        ensureProcessedBitmap(targetPx)
        lastMeshLeft = Float.NaN
    }

    override fun onSpecChanged(spec: CoreSkinSpec, coreRect: RectF) {
        cachedCyan = 0
        cachedMagenta = 0
        cachedCoreBlue = 0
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

    private fun ensureProcessedBitmap(targetPx: Int) {
        if (targetPx <= 0) return
        val existing = processedBitmap
        if (existing != null && !existing.isRecycled && processedTargetPx == targetPx) {
            return
        }

        val master = HybridSkinBitmapCache.getOrLoad(
            appContext,
            R.drawable.core_skin_esfera_primordial
        )?.takeIf { !it.isRecycled } ?: return

        val scaled = if (master.width == targetPx && master.height == targetPx) {
            master.copy(Bitmap.Config.ARGB_8888, true)
        } else {
            val rawScaled = Bitmap.createScaledBitmap(master, targetPx, targetPx, true)
            if (rawScaled.isMutable) {
                rawScaled
            } else {
                rawScaled.copy(Bitmap.Config.ARGB_8888, true).also {
                    if (rawScaled !== master && !rawScaled.isRecycled) rawScaled.recycle()
                }
            }
        }

        applyPlasmaIsolationMask(scaled)

        val prev = processedBitmap
        if (prev != null && prev !== master && prev !== scaled && !prev.isRecycled) {
            prev.recycle()
        }
        processedBitmap = scaled
        processedTargetPx = targetPx
    }

    /**
     * Keeps the central planetary sphere and swirling plasma arcs solid over bright wallpapers
     * while preserving full lateral cyan/magenta filament tips and softly feathering extreme borders.
     */
    private fun applyPlasmaIsolationMask(bitmap: Bitmap) {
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

                val rCenter = hypot(u - SPHERE_CENTER_U, v - SPHERE_CENTER_V)

                // Recover rich solid planetary density inside the central sphere & bright plasma ring
                if (rCenter <= 0.305f && a0 >= 20) {
                    val coreWeight = if (rCenter <= 0.190f) {
                        1f
                    } else {
                        1f - smoothstep(0.190f, 0.305f, rCenter)
                    }
                    val alphaRamp = smoothstep(20f, 84f, a0.toFloat())
                    val targetAlpha = 216f + 34f * coreWeight
                    if (targetAlpha > newA && alphaRamp > 0.001f) {
                        val boostedA = newA + (targetAlpha - newA) * alphaRamp * (0.55f + 0.45f * coreWeight)
                        val rgbRatio = newA / max(1f, boostedA)
                        r = (r * rgbRatio).toInt().coerceIn(0, 255)
                        g = (g * rgbRatio).toInt().coerceIn(0, 255)
                        b = (b * rgbRatio).toInt().coerceIn(0, 255)
                        newA = boostedA
                    }
                }

                // Feather only extreme canvas boundary pixels while keeping lateral plasma wings intact
                val edgeDistX = min(u, 1f - u)
                val edgeDistY = min(v, 1f - v)
                val fadeX = smoothstep(0.002f, 0.022f, edgeDistX)
                val fadeY = smoothstep(0.006f, 0.042f, edgeDistY)

                val finalA = (newA * fadeX * fadeY).toInt().coerceIn(0, 255)
                pixels[rowOff + px] = if (finalA <= 1) {
                    0
                } else {
                    (finalA shl 24) or (r shl 16) or (g shl 8) or b
                }
            }
        }

        bitmap.setPixels(pixels, 0, w, 0, 0, w, h)
    }

    private fun ensureShaders(cyan: Int, magenta: Int, coreBlue: Int) {
        if (ambientAuraShader != null &&
            coreVoiceShader != null &&
            cyanWingShader != null &&
            magentaWingShader != null &&
            cachedCyan == cyan &&
            cachedMagenta == magenta &&
            cachedCoreBlue == coreBlue
        ) {
            return
        }
        cachedCyan = cyan
        cachedMagenta = magenta
        cachedCoreBlue = coreBlue

        ambientAuraShader = RadialGradient(
            0f,
            0f,
            100f,
            intArrayOf(
                withColorAlpha(magenta, 145),
                withColorAlpha(cyan, 112),
                withColorAlpha(coreBlue, 52),
                Color.TRANSPARENT
            ),
            floatArrayOf(0f, 0.42f, 0.74f, 1f),
            Shader.TileMode.CLAMP
        )

        coreVoiceShader = RadialGradient(
            0f,
            0f,
            100f,
            intArrayOf(
                withColorAlpha(Color.WHITE, 250),
                withColorAlpha(cyan, 218),
                withColorAlpha(magenta, 168),
                Color.TRANSPARENT
            ),
            floatArrayOf(0f, 0.28f, 0.66f, 1f),
            Shader.TileMode.CLAMP
        )

        cyanWingShader = RadialGradient(
            0f,
            0f,
            100f,
            intArrayOf(
                withColorAlpha(Color.WHITE, 225),
                withColorAlpha(cyan, 198),
                withColorAlpha(coreBlue, 86),
                Color.TRANSPARENT
            ),
            floatArrayOf(0f, 0.30f, 0.68f, 1f),
            Shader.TileMode.CLAMP
        )

        magentaWingShader = RadialGradient(
            0f,
            0f,
            100f,
            intArrayOf(
                withColorAlpha(Color.WHITE, 215),
                withColorAlpha(magenta, 192),
                withColorAlpha(cyan, 64),
                Color.TRANSPARENT
            ),
            floatArrayOf(0f, 0.30f, 0.68f, 1f),
            Shader.TileMode.CLAMP
        )
    }

    private fun ensureBaseMesh(left: Float, top: Float, drawSize: Float) {
        if (lastMeshLeft == left && lastMeshTop == top && lastMeshSize == drawSize) {
            return
        }
        lastMeshLeft = left
        lastMeshTop = top
        lastMeshSize = drawSize

        var idx = 0
        for (row in 0..MESH_ROWS) {
            val v = row / MESH_ROWS.toFloat()
            val y = top + v * drawSize
            for (col in 0..MESH_COLS) {
                val u = col / MESH_COLS.toFloat()
                val x = left + u * drawSize
                baseVerts[idx] = x
                baseVerts[idx + 1] = y
                idx += 2
            }
        }
    }

    private fun updatePlasmaMeshVerts(
        drawSize: Float,
        tSec: Float,
        staticFrame: Boolean,
        overloadEnvelope: Float,
        voiceAmp: Float
    ) {
        if (staticFrame) {
            System.arraycopy(baseVerts, 0, meshVerts, 0, baseVerts.size)
            return
        }

        val fluidAmp = drawSize * (0.015f + 0.014f * overloadEnvelope + 0.008f * voiceAmp)
        var idx = 0
        for (row in 0..MESH_ROWS) {
            val v = row / MESH_ROWS.toFloat()
            val dv = v - SPHERE_CENTER_V
            val edgeY = smoothstep(0.0f, 0.08f, min(v, 1f - v))
            for (col in 0..MESH_COLS) {
                val u = col / MESH_COLS.toFloat()
                val du = u - SPHERE_CENTER_U
                val edgeX = smoothstep(0.0f, 0.08f, min(u, 1f - u))
                val borderClamp = edgeX * edgeY

                val r = hypot(du, dv)
                // Central planetary sphere stays crisp and stable; outer plasma wings oscillate fluidly
                val wingMask = smoothstep(0.185f, 0.34f, r) * borderClamp

                val bx = baseVerts[idx]
                val by = baseVerts[idx + 1]
                if (wingMask <= 0.0005f || r <= 0.0005f) {
                    meshVerts[idx] = bx
                    meshVerts[idx + 1] = by
                } else {
                    val dirX = du / r
                    val dirY = dv / r
                    val perpX = -dirY
                    val perpY = dirX

                    val waveA = sin(tSec * 2.35f - r * 11.0f + u * 3.1f)
                    val waveB = cos(tSec * 1.75f + r * 7.8f - v * 2.7f)

                    val swirlShift = (waveA * 0.72f + waveB * 0.28f) * fluidAmp * wingMask
                    val radialBreath = waveB * fluidAmp * 0.42f * wingMask

                    meshVerts[idx] = bx + perpX * swirlShift + dirX * radialBreath
                    meshVerts[idx + 1] = by + perpY * swirlShift + dirY * radialBreath
                }
                idx += 2
            }
        }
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
        val cfg = spec.esferaPrimordialBodyOrDefault()

        val compW = if (state.renderBounds.isEmpty) minDim else state.renderBounds.width()
        val compH = if (state.renderBounds.isEmpty) minDim else state.renderBounds.height()
        val drawSize = min(compW * 0.92f, compH * 0.95f)
        val drawHalf = drawSize * 0.5f

        val bitmapRefWidth = if (state.isSizeTransitioning && state.targetMinDim > 0f) {
            state.targetMinDim
        } else {
            compW
        }
        val targetPx = (bitmapRefWidth * 0.92f).toInt().coerceIn(32, 1024)
        if (processedBitmap == null || (!state.isSizeTransitioning && processedTargetPx != targetPx)) {
            ensureProcessedBitmap(targetPx)
        }
        val bmp = processedBitmap ?: return

        val cyan = when {
            stealth -> StealthVisualPalette.COLOR_STEALTH_CYAN
            state.customAccentEnabled -> state.customPrimaryColor
            else -> cfg.plasmaCyanColor
        }
        val magenta = when {
            stealth -> StealthVisualPalette.COLOR_STEALTH_CYAN_DIM
            state.customAccentEnabled -> state.customSecondaryColor
            else -> cfg.plasmaMagentaColor
        }
        val coreBlue = when {
            stealth -> StealthVisualPalette.COLOR_STEALTH_CYAN_SOFT
            state.customAccentEnabled -> lerpRgb(state.customPrimaryColor, cfg.coreBlueColor, 0.40f)
            else -> cfg.coreBlueColor
        }

        if (!staticFrame) {
            if (lastElapsedMs < 0f || elapsedMs < lastElapsedMs) {
                lastElapsedMs = elapsedMs
            } else {
                val deltaSec = ((elapsedMs - lastElapsedMs).coerceIn(0f, 100f)) / 1000f
                lastElapsedMs = elapsedMs
                plasmaPhaseSec = (plasmaPhaseSec + deltaSec) % 3600f
            }
        }

        val stealthMul = if (stealth) StealthVisualPalette.GLOW_INTENSITY_FACTOR else 1f
        val glowFactor = spec.glowIntensity * state.customGlowFactor * stealthMul
        val voiceAmp = if (stealth) 0f else state.voiceAmplitude.coerceIn(0f, 1f)
        val tSec = plasmaPhaseSec

        val destLeft = cx - drawHalf
        val destTop = cy - drawHalf
        destRect.set(destLeft, destTop, destLeft + drawSize, destTop + drawSize)

        ensureShaders(cyan, magenta, coreBlue)
        ensureBaseMesh(destLeft, destTop, drawSize)

        // Tap overload reaction (700ms electrical surge across both plasma wings)
        val tapElapsed = state.tapBurstElapsedMs
        val hasTapBurst = !staticFrame && tapElapsed >= 0f && tapElapsed < TAP_OVERLOAD_DURATION_MS
        val tapP = if (hasTapBurst) (tapElapsed / TAP_OVERLOAD_DURATION_MS).coerceIn(0f, 1f) else 0f
        val overloadEnvelope = if (hasTapBurst) sin(tapP * PI.toFloat()).pow(0.68f) else 0f
        val overloadFlash = if (hasTapBurst) {
            val d = (tapProgressPeak(tapP) - 0.24f) / 0.19f
            (exp(-d * d) * sin(tapP * PI.toFloat()).pow(0.32f)).coerceIn(0f, 1f)
        } else {
            0f
        }

        // Continuous energy pulsation: scale 0.98f <-> 1.02f
        val pulsePeriodSec = max(1.4f, cfg.plasmaPulsePeriodMs / 1000f)
        val pulseWave = if (staticFrame) 0f else sin((tSec / pulsePeriodSec) * (2f * PI.toFloat()))
        val energyScale = (1f + 0.02f * pulseWave + 0.024f * overloadEnvelope) *
            (if (state.isPressed && !hasTapBurst) 0.97f else 1f)

        val sphereCx = destLeft + drawSize * SPHERE_CENTER_U
        val sphereCy = destTop + drawSize * SPHERE_CENTER_V
        val sphereR = drawSize * SPHERE_RADIUS_RATIO

        // 1. Ambient plasma aura behind the sphere & wings
        val auraAlpha = StealthVisualPalette.scaleAlpha(
            ((54f + 34f * pulse + 122f * voiceAmp + 96f * overloadFlash) * glowFactor)
                .toInt().coerceIn(12, 240),
            stealth
        )
        if (auraAlpha > 3) {
            val auraR = max(1f, drawHalf * (0.94f + 0.04f * pulse + 0.12f * voiceAmp + 0.10f * overloadEnvelope))
            overlayShaderMatrix.setScale(auraR / 100f, auraR / 100f)
            overlayShaderMatrix.postTranslate(sphereCx, sphereCy)
            ambientAuraShader?.setLocalMatrix(overlayShaderMatrix)
            screenGlowPaint.shader = ambientAuraShader
            screenGlowPaint.alpha = auraAlpha
            auraOvalRect.set(sphereCx - auraR, sphereCy - auraR, sphereCx + auraR, sphereCy + auraR)
            canvas.drawOval(auraOvalRect, screenGlowPaint)
            screenGlowPaint.shader = null
        }

        // 2. Pulsing Transform (`0.98f <-> 1.02f`) + Fluid Mesh-Deformed Hybrid Raster Body
        canvas.save()
        canvas.scale(energyScale, energyScale, cx, cy)

        updatePlasmaMeshVerts(
            drawSize = drawSize,
            tSec = tSec,
            staticFrame = staticFrame,
            overloadEnvelope = overloadEnvelope,
            voiceAmp = voiceAmp
        )

        bodyBitmapPaint.colorFilter = if (stealth) StealthVisualPalette.STEALTH_ICON_COLOR_FILTER else null
        bodyBitmapPaint.alpha = if (stealth) 208 else 255
        canvas.drawBitmapMesh(
            bmp,
            MESH_COLS,
            MESH_ROWS,
            meshVerts,
            0,
            null,
            0,
            bodyBitmapPaint
        )

        // 2a. Voice-reactive planetary core pulse (scales & blooms proportionally to voiceAmplitude)
        if (!stealth && (voiceAmp > 0.02f || overloadFlash > 0.02f || pulse > 0.05f)) {
            val coreScale = 1f + 0.08f * voiceAmp + 0.04f * overloadFlash
            val voiceGlowR = max(1f, sphereR * (1.28f + 0.56f * voiceAmp + 0.34f * overloadFlash) * coreScale)
            val voiceAlpha = ((28f + 190f * voiceAmp + 92f * overloadFlash) * glowFactor)
                .toInt().coerceIn(0, 245)
            if (voiceAlpha > 4) {
                overlayShaderMatrix.setScale(voiceGlowR / 100f, voiceGlowR / 100f)
                overlayShaderMatrix.postTranslate(sphereCx, sphereCy)
                coreVoiceShader?.setLocalMatrix(overlayShaderMatrix)
                screenGlowPaint.shader = coreVoiceShader
                screenGlowPaint.alpha = voiceAlpha
                canvas.drawCircle(sphereCx, sphereCy, voiceGlowR, screenGlowPaint)
                screenGlowPaint.shader = null
            }

            if (voiceAmp > 0.03f) {
                overloadRingPaint.color = withColorAlpha(
                    lerpRgb(cyan, magenta, 0.45f),
                    ((165f * voiceAmp + 50f * overloadFlash) * glowFactor).toInt().coerceIn(0, 245)
                )
                overloadRingPaint.strokeWidth = state.scaledStroke(0.009f + 0.012f * voiceAmp, minPx = 1.6f)
                canvas.drawCircle(sphereCx, sphereCy, sphereR * (1.02f + 0.07f * voiceAmp), overloadRingPaint)
            }
        }

        // 2b. Tap electrical overload brightening on lateral cyan & swirling magenta wings
        if (!stealth && (hasTapBurst || voiceAmp > 0.08f)) {
            drawWingPlasmaOverloadGlow(
                canvas = canvas,
                destLeft = destLeft,
                destTop = destTop,
                drawSize = drawSize,
                overloadFlash = overloadFlash,
                voiceAmp = voiceAmp,
                glowFactor = glowFactor
            )
            if (hasTapBurst) {
                drawElectricOverloadArcs(
                    canvas = canvas,
                    destLeft = destLeft,
                    destTop = destTop,
                    drawSize = drawSize,
                    strokeComp = state.strokeCompFactor(),
                    tSec = tSec,
                    overloadFlash = overloadFlash,
                    cyan = cyan,
                    magenta = magenta,
                    glowFactor = glowFactor
                )
            }
        }

        // 2c. Luminous cyan & magenta sparks drifting along the energy arcs around the sphere
        if (!stealth && spec.particles.enabled && spec.particles.count > 0) {
            drawArcEnergySparks(
                canvas = canvas,
                sphereCx = sphereCx,
                sphereCy = sphereCy,
                drawSize = drawSize,
                strokeComp = state.strokeCompFactor(),
                tSec = tSec,
                overloadFlash = overloadFlash,
                voiceAmp = voiceAmp,
                cyan = cyan,
                magenta = magenta,
                glowFactor = glowFactor
            )
        }

        canvas.restore()

        // 3. Expanding electric shockwave rings on tap
        if (hasTapBurst && !stealth) {
            val ease = 1f - (1f - tapP).pow(2.1f)
            val fade = (1f - tapP).pow(1.25f)
            val outerR = sphereR + (drawHalf * 0.94f - sphereR) * ease
            overloadRingPaint.strokeWidth = state.scaledStroke(0.016f * (1f - 0.45f * tapP), minPx = 1.8f)
            overloadRingPaint.color = withColorAlpha(cyan, (225f * fade * min(1.1f, glowFactor)).toInt().coerceIn(0, 245))
            canvas.drawCircle(sphereCx, sphereCy, outerR, overloadRingPaint)

            val innerR = sphereR * 0.85f + (drawHalf * 0.68f - sphereR * 0.85f) * ease
            overloadRingPaint.strokeWidth = state.scaledStroke(0.010f, minPx = 1.2f)
            overloadRingPaint.color = withColorAlpha(magenta, (205f * fade * min(1.1f, glowFactor)).toInt().coerceIn(0, 240))
            canvas.drawCircle(sphereCx, sphereCy, innerR, overloadRingPaint)
        }

        // 4. Discreet Battery Telemetry Arc
        if (state.isCharging || state.batteryLevelPercent <= 15) {
            val arcR = sphereR * 1.16f
            batteryRect.set(sphereCx - arcR, sphereCy - arcR, sphereCx + arcR, sphereCy + arcR)
            val bColor = when {
                stealth && !state.isCharging -> StealthVisualPalette.COLOR_STEALTH_AMBER
                stealth -> StealthVisualPalette.COLOR_STEALTH_CYAN
                state.isCharging -> spec.telemetry.batteryChargingColor
                else -> spec.telemetry.batteryLowColor
            }
            val sweepDeg = 36f + (state.batteryLevelPercent / 100f) * 68f
            val baseA = if (state.isCharging) 76 + (44 * pulse).toInt() else 68 + (38 * pulse).toInt()
            batteryArcPaint.strokeWidth = state.scaledStroke(0.0085f, minPx = 1.4f)
            batteryArcPaint.color = withColorAlpha(bColor, StealthVisualPalette.scaleAlpha(baseA, stealth))
            canvas.drawArc(batteryRect, 90f - sweepDeg * 0.5f, sweepDeg, false, batteryArcPaint)
        }
    }

    private fun drawWingPlasmaOverloadGlow(
        canvas: Canvas,
        destLeft: Float,
        destTop: Float,
        drawSize: Float,
        overloadFlash: Float,
        voiceAmp: Float,
        glowFactor: Float
    ) {
        val cyanAlpha = ((175f * overloadFlash + 52f * voiceAmp) * glowFactor).toInt().coerceIn(0, 240)
        if (cyanAlpha > 4) {
            val rCyan = max(1f, drawSize * (0.24f + 0.08f * overloadFlash))
            // Upper-left cyan wing
            val lx = destLeft + drawSize * 0.16f
            val ly = destTop + drawSize * 0.30f
            overlayShaderMatrix.setScale(rCyan / 100f, rCyan / 100f)
            overlayShaderMatrix.postTranslate(lx, ly)
            cyanWingShader?.setLocalMatrix(overlayShaderMatrix)
            screenGlowPaint.shader = cyanWingShader
            screenGlowPaint.alpha = cyanAlpha
            canvas.drawCircle(lx, ly, rCyan, screenGlowPaint)

            // Lower-right cyan wing
            val rx = destLeft + drawSize * 0.82f
            val ry = destTop + drawSize * 0.72f
            overlayShaderMatrix.setScale((rCyan * 0.92f) / 100f, (rCyan * 0.92f) / 100f)
            overlayShaderMatrix.postTranslate(rx, ry)
            cyanWingShader?.setLocalMatrix(overlayShaderMatrix)
            canvas.drawCircle(rx, ry, rCyan * 0.92f, screenGlowPaint)
            screenGlowPaint.shader = null
        }

        val magAlpha = ((165f * overloadFlash + 56f * voiceAmp) * glowFactor).toInt().coerceIn(0, 238)
        if (magAlpha > 4) {
            val rMag = max(1f, drawSize * (0.22f + 0.07f * overloadFlash))
            // Upper-magenta swirl shoulder
            val ux = destLeft + drawSize * 0.62f
            val uy = destTop + drawSize * 0.32f
            overlayShaderMatrix.setScale(rMag / 100f, rMag / 100f)
            overlayShaderMatrix.postTranslate(ux, uy)
            magentaWingShader?.setLocalMatrix(overlayShaderMatrix)
            screenGlowPaint.shader = magentaWingShader
            screenGlowPaint.alpha = magAlpha
            canvas.drawCircle(ux, uy, rMag, screenGlowPaint)

            // Lower-magenta swirl tail
            val bx = destLeft + drawSize * 0.44f
            val by = destTop + drawSize * 0.72f
            overlayShaderMatrix.setScale((rMag * 0.92f) / 100f, (rMag * 0.92f) / 100f)
            overlayShaderMatrix.postTranslate(bx, by)
            magentaWingShader?.setLocalMatrix(overlayShaderMatrix)
            canvas.drawCircle(bx, by, rMag * 0.92f, screenGlowPaint)
            screenGlowPaint.shader = null
        }
    }

    private fun drawElectricOverloadArcs(
        canvas: Canvas,
        destLeft: Float,
        destTop: Float,
        drawSize: Float,
        strokeComp: Float,
        tSec: Float,
        overloadFlash: Float,
        cyan: Int,
        magenta: Int,
        glowFactor: Float
    ) {
        val flicker = 0.55f + 0.45f * abs(sin(tSec * 44f))
        val intensity = (overloadFlash * 1.45f * flicker).coerceIn(0f, 1.8f)
        val auraAlpha = (195f * intensity * glowFactor).toInt().coerceIn(0, 245)
        val coreAlpha = (225f * intensity * glowFactor).toInt().coerceIn(0, 255)
        if (auraAlpha <= 6 && coreAlpha <= 6) return

        for (i in electricWingArcs.indices) {
            val arc = electricWingArcs[i]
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
            val segments = 6
            for (seg in 1 until segments) {
                val frac = seg / segments.toFloat()
                val env = sin(frac * PI.toFloat())
                val jitter = sin(tSec * (16f * arc.freqMul) + seg * 2.4f + arc.seedOffset)
                val offset = len * (0.085f * arc.bendSign * env + 0.068f * jitter * env)
                lightningPath.lineTo(sx + dx * frac + nx * offset, sy + dy * frac + ny * offset)
            }
            lightningPath.lineTo(ex, ey)

            val arcColor = if (arc.isCyan) cyan else magenta
            lightningAuraPaint.color = withColorAlpha(arcColor, auraAlpha)
            lightningAuraPaint.strokeWidth = max(2.0f, drawSize * (0.0085f + 0.006f * overloadFlash) * strokeComp)
            canvas.drawPath(lightningPath, lightningAuraPaint)

            lightningCorePaint.color = withColorAlpha(Color.WHITE, coreAlpha)
            lightningCorePaint.strokeWidth = max(0.9f, drawSize * (0.0028f + 0.0022f * overloadFlash) * strokeComp)
            canvas.drawPath(lightningPath, lightningCorePaint)
        }
    }

    private fun drawArcEnergySparks(
        canvas: Canvas,
        sphereCx: Float,
        sphereCy: Float,
        drawSize: Float,
        strokeComp: Float,
        tSec: Float,
        overloadFlash: Float,
        voiceAmp: Float,
        cyan: Int,
        magenta: Int,
        glowFactor: Float
    ) {
        val speedMul = 1f + 0.75f * overloadFlash + 0.45f * voiceAmp
        for (i in arcSparks.indices) {
            val s = arcSparks[i]
            val angle = s.baseAngleRad + tSec * s.angularSpeed * speedMul
            val twinkle = 0.48f + 0.52f * sin(tSec * 3.8f + s.phase * 6.283f)
            val alpha = ((175f * twinkle + 70f * overloadFlash + 52f * voiceAmp) * glowFactor)
                .toInt().coerceIn(0, 248)
            if (alpha <= 6) continue

            val rx = drawSize * s.radialRatio * s.eccentricity
            val ry = drawSize * s.radialRatio * 0.88f
            val localX = cos(angle) * rx
            val localY = sin(angle) * ry
            val cosT = cos(s.tiltRad)
            val sinT = sin(s.tiltRad)
            val px = sphereCx + localX * cosT - localY * sinT
            val py = sphereCy + localX * sinT + localY * cosT

            val rad = max(1.0f, drawSize * (0.0042f + 0.0048f * s.sizeRatio) * strokeComp)
            sparkPaint.color = withColorAlpha(if (s.isCyan) cyan else magenta, alpha)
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

    private fun tapProgressPeak(tapP: Float): Float {
        return tapP.coerceIn(0f, 1f)
    }

    private fun smoothstep(edge0: Float, edge1: Float, x: Float): Float {
        if (edge1 <= edge0) return if (x >= edge1) 1f else 0f
        val t = ((x - edge0) / (edge1 - edge0)).coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }

    companion object {
        private const val MESH_COLS = 16
        private const val MESH_ROWS = 16
        private const val TAP_OVERLOAD_DURATION_MS = 700f
        private const val SPHERE_CENTER_U = 0.500f
        private const val SPHERE_CENTER_V = 0.495f
        private const val SPHERE_RADIUS_RATIO = 0.184f
    }
}
