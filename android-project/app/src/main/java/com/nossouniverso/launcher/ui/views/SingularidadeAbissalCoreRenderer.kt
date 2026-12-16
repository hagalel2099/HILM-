package com.nossouniverso.launcher.ui.views

import android.content.Context
import android.graphics.Bitmap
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
import com.nossouniverso.launcher.model.CoreBodyMode
import com.nossouniverso.launcher.model.CoreRendererIds
import com.nossouniverso.launcher.model.CoreSkinCompatibility
import com.nossouniverso.launcher.model.CoreSkinSpec
import com.nossouniverso.launcher.model.SkinDimensionSpec
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

/**
 * Clean hybrid raster + procedural energy renderer for SINGULARIDADE ABISSAL.
 *
 * Visual & Physics Architecture:
 * 1. 100% Static Nebula Base & Radial Border Fusion:
 *    - Never rotates the nebula bitmap (`canvas.rotate` is never applied to the artwork) and
 *      contains zero wireframe/grid overlays or dual-phase shader interference.
 *    - Composited via BlendMode.SRC_OVER with a smooth RadialGradient DST_IN perimeter mask so
 *      the outer edges blend organically into any wallpaper.
 * 2. Swirling Throat Plasma Disks & Absolute-Black Event Horizon (#000000, alpha = 255):
 *    - Draws 2 inclined elliptical plasma rings around the black abyss using rotating
 *      `SweepGradient` shaders (#FFF3B0 -> #FF9E00 -> Transparent) via BlendMode.SCREEN (`canvas.rotate`
 *      only on procedural rings, keeping the background nebula 100% stationary).
 *    - Draws a solid deep black ellipse (#000000, alpha = 255) on top with zero lines across its center.
 * 3. 50 Stretched Inward-Spiraling Suction Trails (#FFB45C gold & #4CC9F0 cyan):
 *    - Draws glowing tapered streaks (`drawLine`) aligned to the spiral trajectory tangent that
 *      elongate progressively under gravitational acceleration as they approach the event horizon.
 * 4. Tap Implosion Pulse & 2.5s Gravitational Surge:
 *    - Tapping the core immediately raises `threatLevel` to `1.0f` and decays smoothly back to
 *      `0.0f` over 2.5 seconds, accelerating both plasma rings and suction streaks while firing
 *      a thin golden contour wave that rapidly contracts inward into the black hole alongside
 *      synchronized VibrationEffect haptics in HilmCoreView.
 */
internal class SingularidadeAbissalCoreRenderer(context: Context) : CoreRepresentationRenderer {
    override val rendererId: String = CoreRendererIds.SINGULARIDADE_ABISSAL_ENTITY
    override val usesOrbitalSystem: Boolean = false
    override val dimensionSpec: SkinDimensionSpec = SkinDimensionSpec.defaultFor(
        CoreBodyMode.SKIN_PACKAGE,
        CoreSkinCompatibility.GEOMETRY_SINGULARIDADE_ABISSAL_V1
    )

    private data class SpiralParticleSeed(
        val angleRad: Float,
        val outerRadialRatio: Float,
        val orbitSpeedMul: Float,
        val twinkleSpeed: Float,
        val phase: Float,
        val sizeScale: Float,
        val isCyan: Boolean
    )

    private val spiralParticles = List(PARTICLE_COUNT) { i ->
        SpiralParticleSeed(
            angleRad = i * 2.3999632f,
            outerRadialRatio = 0.72f + ((i * 7) % 13) * 0.020f,
            orbitSpeedMul = 0.72f + (i % 7) * 0.11f,
            twinkleSpeed = 1.2f + (i % 5) * 0.40f,
            phase = (i * 0.1371f) % 1f,
            sizeScale = 0.75f + (i % 4) * 0.20f,
            isCyan = (i % 3 == 0)
        )
    }

    private val appContext: Context = context.applicationContext
    private var processedVortexBitmap: Bitmap? = null
    private var processedTargetPx: Int = 0

    private val fullLayerRect = RectF()
    private val horizonRect = RectF()
    private val rimRect = RectF()
    private val pulseRect = RectF()
    private val batteryRect = RectF()

    private val singularityLayerPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            blendMode = BlendMode.SRC_OVER
        } else {
            @Suppress("DEPRECATION")
            xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_OVER)
        }
    }

    private val vortexDrawPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            blendMode = BlendMode.SRC_OVER
        } else {
            @Suppress("DEPRECATION")
            xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_OVER)
        }
    }

    private val dstInMaskPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            blendMode = BlendMode.DST_IN
        } else {
            @Suppress("DEPRECATION")
            xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN)
        }
    }

    private val horizonAbyssPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.BLACK
        alpha = 255
    }

    private val throatHaloPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            blendMode = BlendMode.SCREEN
        } else {
            @Suppress("DEPRECATION")
            xfermode = PorterDuffXfermode(PorterDuff.Mode.SCREEN)
        }
    }

    private val goldenRimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            blendMode = BlendMode.SCREEN
        } else {
            @Suppress("DEPRECATION")
            xfermode = PorterDuffXfermode(PorterDuff.Mode.SCREEN)
        }
    }

    private val plasmaDiskPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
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

    private val particleTrailGlowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            blendMode = BlendMode.SCREEN
        } else {
            @Suppress("DEPRECATION")
            xfermode = PorterDuffXfermode(PorterDuff.Mode.SCREEN)
        }
    }

    private val particleTrailCorePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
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

    private val shaderMatrix = Matrix()
    private var cachedAmber = 0
    private var cachedHighlight = 0

    private var radialDstInShader: RadialGradient? = null
    private var throatGlowShader: RadialGradient? = null
    private var goldenRimShader: SweepGradient? = null
    private var plasmaDiskShaderInner: SweepGradient? = null
    private var plasmaDiskShaderOuter: SweepGradient? = null

    private var lastFocusDim = 0f
    private var lastElapsedMs = -1f
    private var suctionPhase = 0f
    private var plasmaSpinDeg = 0f
    private var threatLevel = 0f
    private var threatRemainingSec = 0f
    private var lastObservedTapCount = -1
    private var shockwaveAgeSec = 99f

    init {
        HybridSkinBitmapCache.prewarmAsync(
            appContext,
            R.drawable.core_skin_singularidade_abissal,
            preserveAbyssCenter = true
        )
    }

    override fun onSizeChanged(w: Int, h: Int, coreRect: RectF, currentSpec: CoreSkinSpec) {
        val renderMin = max(min(w, h).toFloat(), coreRect.width() / 0.505f)
        val targetPx = renderMin.toInt().coerceIn(32, 1024)
        ensureProcessedBitmap(targetPx)
    }

    override fun onSpecChanged(spec: CoreSkinSpec, coreRect: RectF) {
        cachedAmber = 0
        lastElapsedMs = -1f
        threatLevel = 0f
        threatRemainingSec = 0f
        shockwaveAgeSec = 99f
    }

    override fun onHostPaused() {
        lastElapsedMs = -1f
        threatLevel = 0f
        threatRemainingSec = 0f
        shockwaveAgeSec = 99f
    }

    override fun getThreatLevel(): Float = threatLevel

    override fun getShockwaveLevel(): Float = currentShockwaveFactor()

    override fun getAbyssCenterOffsetX(minDim: Float): Float {
        val ref = if (lastFocusDim > 0f) lastFocusDim else minDim
        return -ref * 0.021f
    }

    override fun getAbyssCenterOffsetY(minDim: Float): Float {
        val ref = if (lastFocusDim > 0f) lastFocusDim else minDim
        return -ref * 0.055f
    }

    override fun getTelemetryAnchor(cx: Float, cy: Float, coreRect: RectF, outPoint: PointF) {
        val coreR = coreRect.width() * 0.50f
        outPoint.set(cx + coreR * 1.30f, cy + coreR * 1.30f)
    }

    override fun getOrbitExclusionRadius(coreRect: RectF): Float {
        return coreRect.width() * 0.96f
    }

    private fun ensureProcessedBitmap(targetPx: Int) {
        if (targetPx <= 0) return
        val existing = processedVortexBitmap
        if (existing != null && !existing.isRecycled && processedTargetPx == targetPx) {
            return
        }
        val master = HybridSkinBitmapCache.getOrLoad(
            appContext,
            R.drawable.core_skin_singularidade_abissal,
            preserveAbyssCenter = true
        )?.takeIf { !it.isRecycled } ?: return
        val scaled = if (master.width == targetPx && master.height == targetPx) {
            master
        } else {
            Bitmap.createScaledBitmap(master, targetPx, targetPx, true)
        }
        val prev = processedVortexBitmap
        if (prev != null && prev !== master && prev !== scaled && !prev.isRecycled) {
            prev.recycle()
        }
        processedVortexBitmap = scaled
        processedTargetPx = targetPx
    }

    private fun ensureShaders(
        rimHighlight: Int,
        rimAmber: Int
    ) {
        if (radialDstInShader != null &&
            throatGlowShader != null &&
            goldenRimShader != null &&
            plasmaDiskShaderInner != null &&
            plasmaDiskShaderOuter != null &&
            cachedAmber == rimAmber &&
            cachedHighlight == rimHighlight
        ) {
            return
        }
        cachedAmber = rimAmber
        cachedHighlight = rimHighlight

        radialDstInShader = RadialGradient(
            0f,
            0f,
            100f,
            intArrayOf(
                Color.WHITE,
                Color.WHITE,
                Color.argb(190, 255, 255, 255),
                Color.argb(70, 255, 255, 255),
                Color.TRANSPARENT
            ),
            floatArrayOf(0f, 0.54f, 0.75f, 0.90f, 1f),
            Shader.TileMode.CLAMP
        )

        throatGlowShader = RadialGradient(
            0f,
            0f,
            100f,
            intArrayOf(
                Color.TRANSPARENT,
                withColorAlpha(rimHighlight, 165),
                withColorAlpha(rimAmber, 130),
                Color.TRANSPARENT
            ),
            floatArrayOf(0.38f, 0.56f, 0.74f, 1f),
            Shader.TileMode.CLAMP
        )

        goldenRimShader = SweepGradient(
            0f,
            0f,
            intArrayOf(
                withColorAlpha(rimAmber, 210),
                withColorAlpha(rimHighlight, 245),
                withColorAlpha(rimAmber, 185),
                withColorAlpha(rimHighlight, 235),
                withColorAlpha(rimAmber, 210)
            ),
            floatArrayOf(0f, 0.25f, 0.50f, 0.75f, 1f)
        )

        plasmaDiskShaderInner = SweepGradient(
            0f,
            0f,
            intArrayOf(
                Color.TRANSPARENT,
                withColorAlpha(rimAmber, 190),
                withColorAlpha(rimHighlight, 250),
                withColorAlpha(rimAmber, 115),
                Color.TRANSPARENT,
                withColorAlpha(rimAmber, 165),
                withColorAlpha(rimHighlight, 235),
                withColorAlpha(rimAmber, 85),
                Color.TRANSPARENT
            ),
            floatArrayOf(0f, 0.08f, 0.19f, 0.31f, 0.44f, 0.57f, 0.69f, 0.83f, 1f)
        )

        plasmaDiskShaderOuter = SweepGradient(
            0f,
            0f,
            intArrayOf(
                Color.TRANSPARENT,
                withColorAlpha(rimAmber, 150),
                withColorAlpha(rimHighlight, 215),
                withColorAlpha(rimAmber, 95),
                Color.TRANSPARENT,
                withColorAlpha(rimAmber, 160),
                withColorAlpha(rimHighlight, 225),
                Color.TRANSPARENT
            ),
            floatArrayOf(0f, 0.14f, 0.28f, 0.42f, 0.52f, 0.66f, 0.80f, 1f)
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

        val focusDim = state.focusDimension(0.32f)
        lastFocusDim = focusDim
        val bitmapDim = if (state.isSizeTransitioning && state.targetMinDim > 0f) {
            state.targetFocusDimension(0.32f)
        } else {
            focusDim
        }
        val targetPx = bitmapDim.toInt().coerceIn(32, 1024)
        if (processedVortexBitmap == null || (!state.isSizeTransitioning && processedTargetPx != targetPx)) {
            ensureProcessedBitmap(targetPx)
        }
        val vortexBmp = processedVortexBitmap ?: return

        val rimHighlight = when {
            stealth -> StealthVisualPalette.COLOR_STEALTH_CYAN_SOFT
            state.customAccentEnabled -> lerpRgb(state.customPrimaryColor, Color.WHITE, 0.65f)
            else -> GOLD_WHITE_HIGHLIGHT // #FFF3B0
        }
        val rimAmber = when {
            stealth -> StealthVisualPalette.COLOR_STEALTH_CYAN
            state.customAccentEnabled -> state.customPrimaryColor
            else -> GOLD_AMBER_CORE // #FF9E00
        }

        val halfSpan = focusDim * 0.50f
        fullLayerRect.set(cx - halfSpan, cy - halfSpan, cx + halfSpan, cy + halfSpan)

        val boundHalfX = if (state.renderBounds.isEmpty) halfSpan else max(halfSpan, state.renderBounds.width() * 0.485f)
        val boundHalfY = if (state.renderBounds.isEmpty) halfSpan else max(halfSpan, state.renderBounds.height() * 0.485f)
        val boundMinHalf = min(boundHalfX, boundHalfY)
        val expT = state.expansionProgress()

        // Coordinates of the tilted oval abyss opening in the static nebula artwork
        val horizonCx = cx - focusDim * 0.021f
        val horizonCy = cy - focusDim * 0.055f
        val abyssRx = focusDim * 0.104f
        val abyssRy = focusDim * 0.085f
        val rimRx = focusDim * 0.136f
        val rimRy = focusDim * 0.110f

        ensureShaders(rimHighlight = rimHighlight, rimAmber = rimAmber)

        val stealthMul = if (stealth) StealthVisualPalette.GLOW_INTENSITY_FACTOR else 1f
        val glowFactor = spec.glowIntensity * state.customGlowFactor * stealthMul
        val voiceAmp = if (stealth) 0f else state.voiceAmplitude.coerceIn(0f, 1f)
        val tSec = elapsedMs / 1000f

        // --- State Machine: Adormecido (0.0f) <-> Desperto (1.0f) ---
        if (staticFrame) {
            threatLevel = 0f
            threatRemainingSec = 0f
            shockwaveAgeSec = 99f
            lastObservedTapCount = state.tapSequenceCount
            lastElapsedMs = -1f
        } else {
            if (lastObservedTapCount < 0) {
                lastObservedTapCount = state.tapSequenceCount
            } else if (state.tapSequenceCount > lastObservedTapCount) {
                lastObservedTapCount = state.tapSequenceCount
                // Raise threatLevel immediately to 1.0f on tap; smoothly decays over 2.5 seconds
                threatLevel = 1.0f
                threatRemainingSec = THREAT_DECAY_DURATION_SEC
                shockwaveAgeSec = 0f
            }

            if (voiceAmp > 0.05f) {
                val voiceFloor = (voiceAmp * 0.85f).coerceIn(0f, 1f)
                if (voiceFloor > threatLevel) {
                    threatLevel = voiceFloor
                    threatRemainingSec = max(threatRemainingSec, voiceFloor * THREAT_DECAY_DURATION_SEC)
                }
            }

            if (lastElapsedMs < 0f || elapsedMs < lastElapsedMs) {
                lastElapsedMs = elapsedMs
            } else {
                val deltaMs = (elapsedMs - lastElapsedMs).coerceIn(0f, 100f)
                val deltaSec = deltaMs / 1000f
                lastElapsedMs = elapsedMs

                if (threatRemainingSec > 0f) {
                    threatRemainingSec = (threatRemainingSec - deltaSec).coerceAtLeast(0f)
                    val norm = (threatRemainingSec / THREAT_DECAY_DURATION_SEC).coerceIn(0f, 1f)
                    threatLevel = norm.pow(1.45f)
                } else {
                    threatLevel = 0f
                }

                if (shockwaveAgeSec < SHOCKWAVE_DURATION_SEC) {
                    shockwaveAgeSec += deltaSec
                }

                // Slow hypnotic drift at rest (threatLevel == 0), rapid inward acceleration when awake
                val cycleMs = max(2400f, cfg.suctionCyclePeriodMs)
                val activeWave = currentShockwaveFactor()
                val speedMul = 0.24f + 1.65f * threatLevel.pow(1.1f) + 0.70f * activeWave
                suctionPhase = (suctionPhase + (deltaMs / cycleMs) * speedMul) % 1000f

                // Continuous forward spin of throat plasma rings, accelerating strongly for 2.5s on tap
                val spinDegPerSec = 42f + 245f * threatLevel.pow(1.05f) + 75f * activeWave + 48f * voiceAmp
                plasmaSpinDeg = (plasmaSpinDeg + deltaSec * spinDegPerSec) % 360f
            }
        }

        val activeThreat = if (staticFrame) 0f else threatLevel
        val tapWave = if (staticFrame) 0f else currentShockwaveFactor()

        // 1. 100% Static Nebula Base Bitmap (zero canvas.rotate on bitmap, smooth radial border fusion)
        singularityLayerPaint.alpha = if (stealth) 205 else 255
        canvas.saveLayer(fullLayerRect, singularityLayerPaint)
        vortexDrawPaint.shader = null
        vortexDrawPaint.colorFilter = if (stealth) StealthVisualPalette.STEALTH_ICON_COLOR_FILTER else null
        canvas.drawBitmap(vortexBmp, null, fullLayerRect, vortexDrawPaint)

        val maskScale = max(1f, halfSpan * 0.985f) / 100f
        shaderMatrix.setScale(maskScale, maskScale)
        shaderMatrix.postTranslate(cx, cy)
        radialDstInShader?.setLocalMatrix(shaderMatrix)
        dstInMaskPaint.shader = radialDstInShader
        canvas.drawRect(fullLayerRect, dstInMaskPaint)
        dstInMaskPaint.shader = null
        canvas.restore()

        // 2. 50 Spiraling Luminous Particles (#FFB45C gold & #4CC9F0 cyan) expanding across renderBounds
        val strokeComp = state.strokeCompFactor()
        if (!stealth) {
            drawSpiralingInwardParticles(
                canvas = canvas,
                horizonCx = horizonCx,
                horizonCy = horizonCy,
                halfSpan = halfSpan,
                boundHalfX = boundHalfX,
                boundHalfY = boundHalfY,
                strokeComp = strokeComp,
                abyssRx = abyssRx,
                tSec = tSec,
                suctionPhase = suctionPhase,
                threatLevel = activeThreat,
                tapWave = tapWave,
                voiceAmp = voiceAmp,
                glowFactor = glowFactor
            )
        }

        // 2b. Crisp outer gravitational accretion arcs spanning renderBounds in EXPANDED / IMMERSIVE
        if (expT > 0.04f && !stealth) {
            val arcSpin = (tSec * 14f) % 360f
            val outerAccRx = boundHalfX * 0.86f
            val outerAccRy = boundHalfY * 0.64f
            val midAccRx = halfSpan * 0.62f + (boundHalfX * 0.68f - halfSpan * 0.62f) * expT
            val midAccRy = halfSpan * 0.48f + (boundHalfY * 0.52f - halfSpan * 0.48f) * expT

            canvas.save()
            canvas.rotate(ABYSS_TILT_DEG, horizonCx, horizonCy)

            goldenRimPaint.shader = null
            goldenRimPaint.strokeWidth = state.scaledStroke(0.0044f, minPx = 1.0f)
            goldenRimPaint.color = withColorAlpha(
                rimAmber,
                ((78f + 56f * activeThreat + 40f * tapWave) * expT * glowFactor).toInt().coerceIn(0, 175)
            )
            pulseRect.set(cx - outerAccRx, cy - outerAccRy, cx + outerAccRx, cy + outerAccRy)
            canvas.drawArc(pulseRect, arcSpin, 118f, false, goldenRimPaint)
            canvas.drawArc(pulseRect, arcSpin + 180f, 118f, false, goldenRimPaint)

            goldenRimPaint.strokeWidth = state.scaledStroke(0.0034f, minPx = 0.85f)
            goldenRimPaint.color = withColorAlpha(
                CYAN_PARTICLE,
                ((68f + 52f * activeThreat + 36f * tapWave) * expT * glowFactor).toInt().coerceIn(0, 160)
            )
            pulseRect.set(cx - midAccRx, cy - midAccRy, cx + midAccRx, cy + midAccRy)
            canvas.drawArc(pulseRect, -arcSpin * 1.25f + 40f, 96f, false, goldenRimPaint)
            canvas.drawArc(pulseRect, -arcSpin * 1.25f + 220f, 96f, false, goldenRimPaint)

            canvas.restore()
        }

        // 3. Soft Golden-White Inner Glow (#FFF3B0 -> #FF9E00) & Strong Ring Expansion Pulse on Tap
        val throatGlowAlpha = StealthVisualPalette.scaleAlpha(
            ((86f + 34f * pulse + 88f * activeThreat + 92f * voiceAmp + 78f * tapWave) * glowFactor)
                .toInt()
                .coerceIn(30, 245),
            stealth
        )
        if (throatGlowAlpha > 3) {
            val baseGlowR = max(halfSpan * 0.37f, boundMinHalf * 0.46f)
            val glowRadius = baseGlowR * (1f + 0.12f * activeThreat + 0.14f * tapWave + 0.10f * voiceAmp)
            val glowScale = max(1f, glowRadius) / 100f
            shaderMatrix.setScale(glowScale, glowScale)
            shaderMatrix.postTranslate(horizonCx, horizonCy)
            throatGlowShader?.setLocalMatrix(shaderMatrix)
            throatHaloPaint.shader = throatGlowShader
            throatHaloPaint.alpha = throatGlowAlpha
            canvas.drawCircle(horizonCx, horizonCy, glowRadius, throatHaloPaint)
            throatHaloPaint.shader = null
        }

        val expandScale = 1f + 0.015f * pulse + 0.045f * activeThreat + 0.145f * tapWave + 0.045f * voiceAmp
        val activeRimRx = rimRx * expandScale
        val activeRimRy = rimRy * expandScale

        canvas.save()
        canvas.rotate(ABYSS_TILT_DEG, horizonCx, horizonCy)

        // 3a. 2 Inclined Elliptical Swirling Plasma Rings right around the black abyss (BlendMode.SCREEN)
        // Rotates only procedural plasma rings via canvas.rotate while keeping background nebula 100% static.
        val abyssAspect = abyssRy / max(1f, abyssRx)
        val innerPlasmaR = abyssRx * (1.19f + 0.015f * pulse + 0.045f * activeThreat + 0.03f * voiceAmp)
        val outerPlasmaR = abyssRx * (1.42f + 0.020f * pulse + 0.065f * activeThreat + 0.04f * voiceAmp)
        val innerPlasmaAlpha = StealthVisualPalette.scaleAlpha(
            ((145f + 40f * pulse + 85f * activeThreat + 55f * tapWave) * glowFactor).toInt().coerceIn(50, 250),
            stealth
        )
        val outerPlasmaAlpha = StealthVisualPalette.scaleAlpha(
            ((112f + 34f * pulse + 78f * activeThreat + 48f * tapWave) * glowFactor).toInt().coerceIn(38, 228),
            stealth
        )

        plasmaDiskShaderInner?.let { shader ->
            shaderMatrix.setTranslate(horizonCx, horizonCy)
            shader.setLocalMatrix(shaderMatrix)
            plasmaDiskPaint.shader = shader
            plasmaDiskPaint.strokeWidth = state.scaledStroke(
                0.013f + 0.008f * activeThreat + 0.007f * tapWave,
                minPx = 1.8f
            )
            plasmaDiskPaint.alpha = innerPlasmaAlpha
            canvas.save()
            canvas.scale(1f, abyssAspect, horizonCx, horizonCy)
            canvas.rotate(plasmaSpinDeg, horizonCx, horizonCy)
            canvas.drawCircle(horizonCx, horizonCy, innerPlasmaR, plasmaDiskPaint)
            canvas.restore()
        }

        plasmaDiskShaderOuter?.let { shader ->
            shaderMatrix.setTranslate(horizonCx, horizonCy)
            shader.setLocalMatrix(shaderMatrix)
            plasmaDiskPaint.shader = shader
            plasmaDiskPaint.strokeWidth = state.scaledStroke(
                0.0095f + 0.006f * activeThreat + 0.005f * tapWave,
                minPx = 1.35f
            )
            plasmaDiskPaint.alpha = outerPlasmaAlpha
            canvas.save()
            canvas.scale(1f, abyssAspect * 0.96f, horizonCx, horizonCy)
            canvas.rotate((-plasmaSpinDeg * 0.72f + 130f) % 360f, horizonCx, horizonCy)
            canvas.drawCircle(horizonCx, horizonCy, outerPlasmaR, plasmaDiskPaint)
            canvas.restore()
        }
        plasmaDiskPaint.shader = null

        // Thin soft golden-white rim glow hugging the outer edge of the black abyss
        rimRect.set(
            horizonCx - activeRimRx,
            horizonCy - activeRimRy,
            horizonCx + activeRimRx,
            horizonCy + activeRimRy
        )

        shaderMatrix.setTranslate(horizonCx, horizonCy)
        goldenRimShader?.setLocalMatrix(shaderMatrix)
        goldenRimPaint.shader = goldenRimShader
        goldenRimPaint.strokeWidth = state.scaledStroke(
            0.014f + 0.010f * activeThreat + 0.014f * tapWave,
            minPx = 2.0f
        )
        goldenRimPaint.alpha = StealthVisualPalette.scaleAlpha(
            ((115f + 38f * pulse + 85f * activeThreat + 75f * tapWave) * glowFactor).toInt().coerceIn(40, 240),
            stealth
        )
        canvas.drawOval(rimRect, goldenRimPaint)

        goldenRimPaint.shader = null
        goldenRimPaint.strokeWidth = state.scaledStroke(0.0055f + 0.0045f * tapWave, minPx = 1.0f)
        goldenRimPaint.color = withColorAlpha(
            lerpRgb(rimHighlight, Color.WHITE, 0.35f * tapWave),
            StealthVisualPalette.scaleAlpha(
                ((145f + 72f * activeThreat + 68f * tapWave) * glowFactor).toInt().coerceIn(55, 255),
                stealth
            )
        )
        canvas.drawOval(rimRect, goldenRimPaint)

        // 3b. Rapid inward-contracting thin golden implosion shockwave on tap (suction into black hole)
        if (!staticFrame && shockwaveAgeSec < SHOCKWAVE_DURATION_SEC) {
            val p = (shockwaveAgeSec / SHOCKWAVE_DURATION_SEC).coerceIn(0f, 1f)
            // Accelerating inward collapse into the singularity
            val collapseEase = p.pow(1.65f)
            val fadeIn = (p / 0.10f).coerceIn(0f, 1f)
            val fadeSwallow = ((1f - p) / 0.16f).coerceIn(0f, 1f)
            val waveAlpha = (242f * fadeIn * fadeSwallow).toInt().coerceIn(0, 255)
            val startWaveRx = max(rimRx * 2.55f, boundHalfX * 0.88f)
            val startWaveRy = max(rimRy * 2.55f, boundHalfY * 0.84f)
            val endWaveRx = abyssRx * 0.68f
            val endWaveRy = abyssRy * 0.68f
            val waveRx = startWaveRx + (endWaveRx - startWaveRx) * collapseEase
            val waveRy = startWaveRy + (endWaveRy - startWaveRy) * collapseEase
            pulseRect.set(
                horizonCx - waveRx,
                horizonCy - waveRy,
                horizonCx + waveRx,
                horizonCy + waveRy
            )
            // Thin crisp incandescent gold contour line collapsing inward
            pulseRingPaint.strokeWidth = state.scaledStroke(0.0072f * (1f - 0.32f * p), minPx = 1.3f)
            pulseRingPaint.color = withColorAlpha(
                lerpRgb(rimAmber, rimHighlight, 0.65f),
                waveAlpha
            )
            canvas.drawOval(pulseRect, pulseRingPaint)
        }

        // 4. Pure Absolute-Black Solid Ellipse (#000000, alpha = 255) with ZERO lines on top
        horizonRect.set(
            horizonCx - abyssRx,
            horizonCy - abyssRy,
            horizonCx + abyssRx,
            horizonCy + abyssRy
        )
        horizonAbyssPaint.shader = null
        horizonAbyssPaint.color = Color.BLACK
        horizonAbyssPaint.alpha = 255
        canvas.drawOval(horizonRect, horizonAbyssPaint)

        canvas.restore()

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

    private fun currentShockwaveFactor(): Float {
        if (shockwaveAgeSec < 0f || shockwaveAgeSec >= SHOCKWAVE_DURATION_SEC) return 0f
        val p = (shockwaveAgeSec / SHOCKWAVE_DURATION_SEC).coerceIn(0f, 1f)
        return sin(p * PI.toFloat()).pow(0.65f) * (1f - p * 0.35f)
    }

    /**
     * Animates 50 stretched luminous suction trails (#FFB45C gold and #4CC9F0 cyan) spawning near
     * the outer rim of renderBounds and spiraling inward with progressive gravitational elongation
     * until swallowed inside the black center.
     */
    private fun drawSpiralingInwardParticles(
        canvas: Canvas,
        horizonCx: Float,
        horizonCy: Float,
        halfSpan: Float,
        boundHalfX: Float,
        boundHalfY: Float,
        strokeComp: Float,
        abyssRx: Float,
        tSec: Float,
        suctionPhase: Float,
        threatLevel: Float,
        tapWave: Float,
        voiceAmp: Float,
        glowFactor: Float
    ) {
        val goldColor = GOLD_PARTICLE // #FFB45C
        val cyanColor = CYAN_PARTICLE // #4CC9F0
        val captureRadius = abyssRx * 0.62f

        for (i in spiralParticles.indices) {
            val seed = spiralParticles[i]
            val progress = (seed.phase + suctionPhase * seed.orbitSpeedMul) % 1f

            val spawnFade = (progress / 0.14f).coerceIn(0f, 1f)
            val swallowFade = ((1f - progress) / 0.12f).coerceIn(0f, 1f)
            val envelope = spawnFade * swallowFade
            if (envelope <= 0.01f) continue

            // Progressive inward acceleration from outer renderBounds into the event horizon
            val rOuterX = boundHalfX * seed.outerRadialRatio
            val rOuterY = boundHalfY * seed.outerRadialRatio * 0.88f
            val radialDrop = progress.pow(2.15f)
            val rxNow = captureRadius + (rOuterX - captureRadius) * (1f - radialDrop)
            val ryNow = captureRadius * 0.85f + (rOuterY - captureRadius * 0.85f) * (1f - radialDrop)
            val angularAccel = progress.pow(2.35f) * (2.65f + 2.35f * threatLevel)
            val angNow = seed.angleRad + suctionPhase * 0.95f * seed.orbitSpeedMul + angularAccel

            val px = horizonCx + cos(angNow) * rxNow
            val py = horizonCy + sin(angNow) * ryNow

            val twinkle = 0.64f + 0.36f * sin(tSec * seed.twinkleSpeed + seed.phase * 6.283f)
            val alpha = ((180f * envelope * twinkle + 55f * threatLevel * envelope + 35f * tapWave + 28f * voiceAmp) * glowFactor)
                .toInt()
                .coerceIn(0, 245)
            if (alpha <= 4) continue

            // Stretch trail progressively as particle approaches center (gravitational acceleration)
            val streakSpan = 0.018f + 0.044f * progress.pow(1.40f) + 0.032f * threatLevel + 0.016f * tapWave
            val tailProgress = (progress - streakSpan).coerceAtLeast(0f)
            val tailDrop = tailProgress.pow(2.15f)
            val rxTail = captureRadius + (rOuterX - captureRadius) * (1f - tailDrop)
            val ryTail = captureRadius * 0.85f + (rOuterY - captureRadius * 0.85f) * (1f - tailDrop)
            val angTail = seed.angleRad + suctionPhase * 0.95f * seed.orbitSpeedMul +
                tailProgress.pow(2.35f) * (2.65f + 2.35f * threatLevel)
            val pxTail = horizonCx + cos(angTail) * rxTail
            val pyTail = horizonCy + sin(angTail) * ryTail

            val midProgress = progress - (progress - tailProgress) * 0.42f
            val midDrop = midProgress.pow(2.15f)
            val rxMid = captureRadius + (rOuterX - captureRadius) * (1f - midDrop)
            val ryMid = captureRadius * 0.85f + (rOuterY - captureRadius * 0.85f) * (1f - midDrop)
            val angMid = seed.angleRad + suctionPhase * 0.95f * seed.orbitSpeedMul +
                midProgress.pow(2.35f) * (2.65f + 2.35f * threatLevel)
            val pxMid = horizonCx + cos(angMid) * rxMid
            val pyMid = horizonCy + sin(angMid) * ryMid

            val baseColor = if (seed.isCyan) cyanColor else goldColor
            val coreWidth = max(1.15f, halfSpan * 0.010f * seed.sizeScale * (0.80f + 0.45f * progress) * strokeComp)

            // Soft outer plasma trail + bright tapered incandescent head streak pointing along the spiral
            particleTrailGlowPaint.strokeWidth = coreWidth * 2.5f
            particleTrailGlowPaint.color = withColorAlpha(baseColor, (alpha * 0.44f).toInt().coerceIn(0, 185))
            canvas.drawLine(pxTail, pyTail, px, py, particleTrailGlowPaint)

            particleTrailCorePaint.strokeWidth = coreWidth
            particleTrailCorePaint.color = withColorAlpha(lerpRgb(baseColor, Color.WHITE, 0.50f), alpha)
            canvas.drawLine(pxMid, pyMid, px, py, particleTrailCorePaint)
        }
    }

    companion object {
        private const val ABYSS_TILT_DEG = -14f
        private const val PARTICLE_COUNT = 50
        private const val THREAT_DECAY_DURATION_SEC = 2.5f
        private const val SHOCKWAVE_DURATION_SEC = 0.64f

        private val GOLD_WHITE_HIGHLIGHT = Color.parseColor("#FFF3B0")
        private val GOLD_AMBER_CORE = Color.parseColor("#FF9E00")
        private val GOLD_PARTICLE = Color.parseColor("#FFB45C")
        private val CYAN_PARTICLE = Color.parseColor("#4CC9F0")
    }
}
