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
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Hybrid raster + procedural renderer for the built-in CIDADELA ORBITAL core skin.
 *
 * - Uses HybridSkinBitmapCache (convertBlackToAlpha + un-premultiplied RGB recovery) composited
 *   with BlendMode.SRC_OVER / PorterDuff.Mode.SRC_OVER plus a soft radial alpha feather at the
 *   perimeter so the colossal triangular megastructure and orbital rings float cleanly over any
 *   wallpaper without rectangular clipping.
 * - Cosmic animations: slow spatial levitation + micro-tilt, continuous pulsing blue thrusters
 *   at all 3 triangle vertices, and a living central artificial cyan-white sun (#00E5FF -> #FFFFFF).
 * - Tap reaction: all 3 triangular blue energy channels ignite sequentially from the outer hull
 *   inward to trigger a central starlight beam discharge & expanding shockwave ring.
 * - Voice command reaction: central cyan sun sphere & lens rays pulse proportionally to voiceAmplitude.
 */
internal class CidadelaOrbitalCoreRenderer(context: Context) : CoreRepresentationRenderer {
    override val rendererId: String = CoreRendererIds.CIDADELA_ORBITAL_ENTITY
    override val usesOrbitalSystem: Boolean = false
    override val dimensionSpec: SkinDimensionSpec = SkinDimensionSpec.defaultFor(
        CoreBodyMode.SKIN_PACKAGE,
        CoreSkinCompatibility.GEOMETRY_CIDADELA_ORBITAL_V1
    )

    private data class VertexThruster(
        val nx: Float,
        val ny: Float,
        val phaseOffset: Float,
        val radiusScale: Float
    )

    private data class EnergyChannel(
        val startNx: Float,
        val startNy: Float,
        val endNx: Float,
        val endNy: Float,
        val delayNorm: Float
    )

    private data class OrbitalDustSeed(
        val angleRad: Float,
        val radialRatio: Float,
        val angularSpeed: Float,
        val sizeRatio: Float,
        val phase: Float,
        val isWhite: Boolean
    )

    // Exact normalized coordinates measured from the centered 1260x1260 Citadel asset
    private val vertexThrusters = listOf(
        VertexThruster(nx = -0.018f, ny = -0.618f, phaseOffset = 0.0f, radiusScale = 1.08f),
        VertexThruster(nx = -0.624f, ny = 0.353f, phaseOffset = 2.094f, radiusScale = 1.00f),
        VertexThruster(nx = 0.631f, ny = 0.372f, phaseOffset = 4.188f, radiusScale = 1.00f)
    )

    private val energyChannels = listOf(
        EnergyChannel(startNx = -0.633f, startNy = -0.321f, endNx = -0.197f, endNy = -0.098f, delayNorm = 0.00f),
        EnergyChannel(startNx = 0.692f, startNy = -0.313f, endNx = 0.208f, endNy = -0.090f, delayNorm = 0.14f),
        EnergyChannel(startNx = -0.008f, startNy = 0.679f, endNx = -0.002f, endNy = 0.275f, delayNorm = 0.28f)
    )

    private val orbitalDust = List(20) { i ->
        OrbitalDustSeed(
            angleRad = i * 2.3999632f,
            radialRatio = 0.56f + (i % 6) * 0.07f,
            angularSpeed = (0.09f + (i % 4) * 0.035f) * (if (i % 2 == 0) 1f else -0.75f),
            sizeRatio = (i % 5) / 4f,
            phase = (i * 0.163f) % 1f,
            isWhite = i % 3 == 0
        )
    }

    private val appContext: Context = context.applicationContext
    private var processedCitadelBitmap: Bitmap? = null
    private var processedTargetPx: Int = 0

    private val citadelDestRect = RectF()
    private val auraRect = RectF()
    private val orbitArcRect = RectF()
    private val batteryRect = RectF()
    private val starPath = Path()
    private val beamMatrix = Matrix()
    private val overlayShaderMatrix = Matrix()

    private val citadelBitmapPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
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

    private val channelStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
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

    private val dustPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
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
    private var cachedCoreWhite: Int = 0
    private var cachedThrusterBlue: Int = 0

    private var ambientAuraShader: RadialGradient? = null
    private var sunSphereShader: RadialGradient? = null
    private var thrusterShader: RadialGradient? = null
    private var lensStreakShader: RadialGradient? = null

    init {
        HybridSkinBitmapCache.prewarmAsync(appContext, R.drawable.core_skin_cidadela_orbital)
    }

    override fun onSizeChanged(w: Int, h: Int, coreRect: RectF, currentSpec: CoreSkinSpec) {
        val renderMin = max(min(w, h).toFloat(), coreRect.width() / 0.505f)
        val targetPx = (renderMin * 0.88f).toInt().coerceIn(32, 1024)
        ensureProcessedBitmap(targetPx)
    }

    override fun onSpecChanged(spec: CoreSkinSpec, coreRect: RectF) {
        cachedCyan = 0
    }

    override fun getTelemetryAnchor(cx: Float, cy: Float, coreRect: RectF, outPoint: PointF) {
        val coreR = coreRect.width() * 0.50f
        outPoint.set(cx + coreR * 1.22f, cy + coreR * 1.22f)
    }

    override fun getOrbitExclusionRadius(coreRect: RectF): Float {
        return coreRect.width() * 0.90f
    }

    /**
     * Scales the cached convertBlackToAlpha bitmap to targetPx and applies a soft radial
     * perimeter alpha mask so the outer orbital rings dissolve organically into any wallpaper
     * without ever exhibiting rectangular edges.
     */
    private fun ensureProcessedBitmap(targetPx: Int) {
        if (targetPx <= 0) return
        val existing = processedCitadelBitmap
        if (existing != null && !existing.isRecycled && processedTargetPx == targetPx) {
            return
        }
        val master = HybridSkinBitmapCache.getOrLoad(
            appContext,
            R.drawable.core_skin_cidadela_orbital
        )?.takeIf { !it.isRecycled } ?: return

        val scaled = if (master.width == targetPx && master.height == targetPx) {
            master.copy(Bitmap.Config.ARGB_8888, true)
        } else {
            Bitmap.createScaledBitmap(master, targetPx, targetPx, true)
        }

        val w = scaled.width
        val h = scaled.height
        val pixels = IntArray(w * h)
        scaled.getPixels(pixels, 0, w, 0, 0, w, h)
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
                if (rNorm >= 0.99f) {
                    pixels[rowOff + x] = 0
                    continue
                }
                if (rNorm > 0.78f) {
                    val fade = 1f - smoothstep(0.78f, 0.99f, rNorm)
                    val outA = (a * fade).toInt().coerceIn(0, 255)
                    pixels[rowOff + x] = (outA shl 24) or (c and 0x00FFFFFF)
                }
            }
        }

        val outBitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        outBitmap.setPixels(pixels, 0, w, 0, 0, w, h)
        if (!scaled.isRecycled) {
            scaled.recycle()
        }

        val prev = processedCitadelBitmap
        if (prev != null && prev !== master && prev !== outBitmap && !prev.isRecycled) {
            prev.recycle()
        }
        processedCitadelBitmap = outBitmap
        processedTargetPx = targetPx
    }

    private fun ensureShaders(
        sunCyan: Int,
        sunCore: Int,
        thrusterBlue: Int
    ) {
        if (cachedCyan == sunCyan &&
            cachedCoreWhite == sunCore &&
            cachedThrusterBlue == thrusterBlue &&
            ambientAuraShader != null
        ) {
            return
        }
        cachedCyan = sunCyan
        cachedCoreWhite = sunCore
        cachedThrusterBlue = thrusterBlue

        ambientAuraShader = RadialGradient(
            0f,
            0f,
            100f,
            intArrayOf(
                withColorAlpha(sunCyan, 128),
                withColorAlpha(thrusterBlue, 88),
                withColorAlpha(thrusterBlue, 26),
                Color.TRANSPARENT
            ),
            floatArrayOf(0f, 0.36f, 0.72f, 1f),
            Shader.TileMode.CLAMP
        )

        sunSphereShader = RadialGradient(
            0f,
            0f,
            100f,
            intArrayOf(
                withColorAlpha(sunCore, 255),
                withColorAlpha(sunCyan, 235),
                withColorAlpha(thrusterBlue, 115),
                Color.TRANSPARENT
            ),
            floatArrayOf(0f, 0.26f, 0.56f, 1f),
            Shader.TileMode.CLAMP
        )

        thrusterShader = RadialGradient(
            0f,
            0f,
            100f,
            intArrayOf(
                withColorAlpha(sunCore, 250),
                withColorAlpha(sunCyan, 215),
                withColorAlpha(thrusterBlue, 90),
                Color.TRANSPARENT
            ),
            floatArrayOf(0f, 0.25f, 0.62f, 1f),
            Shader.TileMode.CLAMP
        )

        lensStreakShader = RadialGradient(
            0f,
            0f,
            100f,
            intArrayOf(
                withColorAlpha(sunCore, 245),
                withColorAlpha(sunCyan, 195),
                withColorAlpha(thrusterBlue, 60),
                Color.TRANSPARENT
            ),
            floatArrayOf(0f, 0.22f, 0.55f, 1f),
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
        val cfg = spec.cidadelaOrbitalBodyOrDefault()

        val focusDim = state.focusDimension(0.32f)
        val bitmapDim = if (state.isSizeTransitioning && state.targetMinDim > 0f) {
            state.targetFocusDimension(0.32f)
        } else {
            focusDim
        }
        val targetPx = (bitmapDim * 0.88f).toInt().coerceIn(32, 1024)
        if (processedCitadelBitmap == null || (!state.isSizeTransitioning && processedTargetPx != targetPx)) {
            ensureProcessedBitmap(targetPx)
        }
        val citadelBmp = processedCitadelBitmap ?: return

        val sunCyan = when {
            stealth -> StealthVisualPalette.COLOR_STEALTH_CYAN
            state.customAccentEnabled -> state.customPrimaryColor
            else -> cfg.sunCyanColor
        }
        val sunCore = when {
            stealth -> StealthVisualPalette.COLOR_STEALTH_CYAN_SOFT
            state.customAccentEnabled -> lerpRgb(state.customPrimaryColor, Color.WHITE, 0.80f)
            else -> cfg.sunCoreColor
        }
        val thrusterBlue = when {
            stealth -> StealthVisualPalette.COLOR_STEALTH_CYAN_DIM
            state.customAccentEnabled -> state.customSecondaryColor
            else -> cfg.thrusterBlueColor
        }

        val stealthMul = if (stealth) StealthVisualPalette.GLOW_INTENSITY_FACTOR else 1f
        val glowFactor = spec.glowIntensity * state.customGlowFactor * stealthMul
        val voiceAmp = if (stealth) 0f else state.voiceAmplitude.coerceIn(0f, 1f)
        val tSec = elapsedMs / 1000f

        val drawHalf = focusDim * 0.44f
        val boundHalfX = max(drawHalf, state.renderBounds.width() * 0.50f)
        val boundHalfY = max(drawHalf, state.renderBounds.height() * 0.50f)
        val boundMinHalf = min(boundHalfX, boundHalfY)
        val expT = state.expansionProgress()
        citadelDestRect.set(cx - drawHalf, cy - drawHalf, cx + drawHalf, cy + drawHalf)

        ensureShaders(sunCyan, sunCore, thrusterBlue)

        // Tap reaction: sequential energy channel ignition (0..0.58) -> central beam launch (0.36..0.95)
        val tapElapsed = state.tapBurstElapsedMs
        val tapDurationMs = 940f
        val hasTapBurst = !staticFrame && tapElapsed >= 0f && tapElapsed < tapDurationMs
        val tapP = if (hasTapBurst) (tapElapsed / tapDurationMs).coerceIn(0f, 1f) else 0f
        val beamFireEnvelope = if (hasTapBurst && tapP > 0.34f) {
            val bP = ((tapP - 0.34f) / 0.66f).coerceIn(0f, 1f)
            sin(bP * PI.toFloat()).pow(0.75f)
        } else {
            0f
        }

        // Slow cosmic levitation & micro-tilt
        val levPeriodSec = max(1.6f, cfg.levitationPeriodMs / 1000f)
        val levWave = if (staticFrame) 0f else sin((tSec / levPeriodSec) * (2f * PI.toFloat()))
        val driftWave = if (staticFrame) 0f else cos((tSec / (levPeriodSec * 1.43f)) * (2f * PI.toFloat()))
        val tiltWave = if (staticFrame) 0f else sin((tSec / (levPeriodSec * 1.67f)) * (2f * PI.toFloat()) + 0.7f)

        val levOffsetX = driftWave * drawHalf * 0.012f
        val levOffsetY = -levWave * drawHalf * 0.036f - beamFireEnvelope * drawHalf * 0.020f
        val tiltDeg = tiltWave * 1.35f

        val breathScale = 1.0f + (if (staticFrame) 0f else 0.012f * pulse) + 0.016f * beamFireEnvelope
        val pressScale = if (state.isPressed && !hasTapBurst) 0.96f else 1f

        // 1. Ambient orbital cyan halo expanding smoothly across renderBounds in EXPANDED / IMMERSIVE
        val auraAlpha = StealthVisualPalette.scaleAlpha(
            ((48f + 36f * pulse + 135f * voiceAmp + 75f * beamFireEnvelope) * glowFactor)
                .toInt()
                .coerceIn(14, 242),
            stealth
        )
        if (auraAlpha > 3) {
            ambientAuraShader?.let { shader ->
                val pulseMul = 0.88f + 0.06f * pulse + 0.22f * voiceAmp + 0.14f * beamFireEnvelope
                val auraRx = min(boundHalfX * 0.985f, max(drawHalf * 1.15f, boundHalfX * 0.94f) * pulseMul)
                val auraRy = min(boundHalfY * 0.985f, max(drawHalf * 1.15f, boundHalfY * 0.94f) * pulseMul)
                val auraCx = cx + levOffsetX * 0.5f
                val auraCy = cy + levOffsetY * 0.5f
                overlayShaderMatrix.setScale(max(1f, auraRx) / 100f, max(1f, auraRy) / 100f)
                overlayShaderMatrix.postTranslate(auraCx, auraCy)
                shader.setLocalMatrix(overlayShaderMatrix)
                screenGlowPaint.shader = shader
                screenGlowPaint.alpha = auraAlpha
                auraRect.set(auraCx - auraRx, auraCy - auraRy, auraCx + auraRx, auraCy + auraRy)
                canvas.drawOval(auraRect, screenGlowPaint)
                screenGlowPaint.shader = null
            }
        }

        // 1b. Expanded outer orbital telemetry arcs framing the megastructure inside renderBounds
        if (expT > 0.02f && !stealth) {
            drawOuterOrbitalArcs(
                canvas = canvas,
                state = state,
                cx = cx + levOffsetX * 0.35f,
                cy = cy + levOffsetY * 0.35f,
                drawHalf = drawHalf,
                boundHalfX = boundHalfX,
                boundHalfY = boundHalfY,
                expT = expT,
                tSec = tSec,
                sunCyan = sunCyan,
                thrusterBlue = thrusterBlue,
                voiceAmp = voiceAmp,
                beamFireEnvelope = beamFireEnvelope,
                glowFactor = glowFactor,
                staticFrame = staticFrame
            )
        }

        // 2. Floating Triangular Citadel + Dynamic Thrusters + Central Artificial Sun + Sequential Channels
        canvas.save()
        canvas.translate(levOffsetX, levOffsetY)
        canvas.rotate(tiltDeg, cx, cy)
        canvas.scale(breathScale * pressScale, breathScale * pressScale, cx, cy)

        // 2a. Solid Citadel Body via convertBlackToAlpha + BlendMode.SRC_OVER
        citadelBitmapPaint.colorFilter = if (stealth) StealthVisualPalette.STEALTH_ICON_COLOR_FILTER else null
        citadelBitmapPaint.alpha = if (stealth) 205 else 255
        canvas.drawBitmap(citadelBmp, null, citadelDestRect, citadelBitmapPaint)

        // 2b. Continuous pulsing blue thrusters at the 3 triangular vertices
        thrusterShader?.let { shader ->
            for (idx in vertexThrusters.indices) {
                val thruster = vertexThrusters[idx]
                val wave = if (staticFrame) 0.45f else 0.5f + 0.5f * sin(tSec * 2.9f + thruster.phaseOffset)
                val alpha = StealthVisualPalette.scaleAlpha(
                    ((96f + 82f * wave + 65f * voiceAmp + 70f * beamFireEnvelope) * glowFactor)
                        .toInt()
                        .coerceIn(22, 248),
                    stealth
                )
                if (alpha <= 4) continue
                val tx = cx + thruster.nx * drawHalf
                val ty = cy + thruster.ny * drawHalf
                val tScale = thruster.radiusScale * (0.72f + 0.28f * wave + 0.24f * voiceAmp + 0.22f * beamFireEnvelope)
                val tr = max(1f, drawHalf * 0.12f * tScale)
                overlayShaderMatrix.setScale(tr / 100f, tr / 100f)
                overlayShaderMatrix.postTranslate(tx, ty)
                shader.setLocalMatrix(overlayShaderMatrix)
                screenGlowPaint.shader = shader
                screenGlowPaint.alpha = alpha
                canvas.drawCircle(tx, ty, tr, screenGlowPaint)
            }
            screenGlowPaint.shader = null
        }

        // 2c. Tap Reaction: Sequential illumination of all 3 blue energy channels on the triangle
        if (hasTapBurst) {
            drawSequentialEnergyChannels(
                canvas = canvas,
                state = state,
                cx = cx,
                cy = cy,
                drawHalf = drawHalf,
                tapP = tapP,
                sunCyan = sunCyan,
                sunCore = sunCore,
                glowFactor = glowFactor
            )
        }

        // 2d. Living central artificial cyan-white sun (#00E5FF -> #FFFFFF), highly voice-reactive
        drawCentralArtificialSun(
            canvas = canvas,
            cx = cx,
            cy = cy,
            drawHalf = drawHalf,
            boundHalfX = boundHalfX,
            boundHalfY = boundHalfY,
            expT = expT,
            pulse = pulse,
            tSec = tSec,
            sunCyan = sunCyan,
            sunCore = sunCore,
            voiceAmp = voiceAmp,
            beamFireEnvelope = beamFireEnvelope,
            glowFactor = glowFactor,
            stealth = stealth,
            staticFrame = staticFrame
        )

        canvas.restore() // end levitation + tilt transform

        // 3. Orbiting stellar dust particles spanning renderBounds around the Citadel
        if (!stealth && spec.particles.enabled && spec.particles.count > 0) {
            drawOrbitalDustParticles(
                canvas = canvas,
                cx = cx + levOffsetX * 0.4f,
                cy = cy + levOffsetY * 0.4f,
                drawHalf = drawHalf,
                boundHalfX = boundHalfX,
                boundHalfY = boundHalfY,
                strokeComp = state.strokeCompFactor(),
                tSec = tSec,
                sunCyan = sunCyan,
                sunCore = sunCore,
                voiceAmp = voiceAmp,
                beamFireEnvelope = beamFireEnvelope,
                glowFactor = glowFactor
            )
        }

        // 4. Tap Reaction: Radial light shockwave ring expanding out from the central star
        if (hasTapBurst && tapP > 0.32f) {
            val ringP = ((tapP - 0.32f) / 0.68f).coerceIn(0f, 1f)
            val ease = 1f - (1f - ringP).pow(2.15f)
            val fade = (1f - ringP).pow(1.30f)
            val startR = drawHalf * 0.14f
            val maxRingR = max(drawHalf * 1.04f, boundMinHalf * 0.94f)
            val outerR = startR + (maxRingR - startR) * ease
            waveRingPaint.strokeWidth = state.scaledStroke(0.018f * (1f - 0.55f * ringP), minPx = 1.8f)
            waveRingPaint.color = withColorAlpha(
                lerpRgb(sunCyan, sunCore, 0.40f),
                (235f * fade).toInt().coerceIn(0, 255)
            )
            canvas.drawCircle(cx, cy, outerR, waveRingPaint)
        }

        // 5. Discreet Battery Telemetry Arc
        if (state.isCharging || state.batteryLevelPercent <= 15) {
            val arcR = focusDim * 0.445f
            batteryRect.set(cx - arcR, cy - arcR, cx + arcR, cy + arcR)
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

    private fun drawOuterOrbitalArcs(
        canvas: Canvas,
        state: CoreRenderState,
        cx: Float,
        cy: Float,
        drawHalf: Float,
        boundHalfX: Float,
        boundHalfY: Float,
        expT: Float,
        tSec: Float,
        sunCyan: Int,
        thrusterBlue: Int,
        voiceAmp: Float,
        beamFireEnvelope: Float,
        glowFactor: Float,
        staticFrame: Boolean
    ) {
        val rxOuter = drawHalf + (boundHalfX * 0.92f - drawHalf) * expT
        val ryOuter = drawHalf + (boundHalfY * 0.92f - drawHalf) * expT
        val rxInner = drawHalf * 0.92f + (boundHalfX * 0.80f - drawHalf * 0.92f) * expT
        val ryInner = drawHalf * 0.92f + (boundHalfY * 0.80f - drawHalf * 0.92f) * expT
        val rotOuter = if (staticFrame) 18f else (tSec * 9.5f) % 360f
        val rotInner = if (staticFrame) -32f else (-tSec * 14f) % 360f

        val outerA = ((66f + 42f * voiceAmp + 50f * beamFireEnvelope) * expT * glowFactor)
            .toInt()
            .coerceIn(0, 210)
        if (outerA > 5) {
            orbitArcRect.set(cx - rxOuter, cy - ryOuter, cx + rxOuter, cy + ryOuter)
            waveRingPaint.strokeWidth = state.scaledStroke(0.0055f, minPx = 1.1f)
            waveRingPaint.color = withColorAlpha(thrusterBlue, outerA)
            for (seg in 0 until 3) {
                val startDeg = rotOuter + seg * 120f
                canvas.drawArc(orbitArcRect, startDeg, 62f, false, waveRingPaint)
            }
        }

        val innerA = ((84f + 48f * voiceAmp + 54f * beamFireEnvelope) * expT * glowFactor)
            .toInt()
            .coerceIn(0, 225)
        if (innerA > 5) {
            orbitArcRect.set(cx - rxInner, cy - ryInner, cx + rxInner, cy + ryInner)
            waveRingPaint.strokeWidth = state.scaledStroke(0.0045f, minPx = 1.0f)
            waveRingPaint.color = withColorAlpha(sunCyan, innerA)
            for (seg in 0 until 2) {
                val startDeg = rotInner + seg * 180f
                canvas.drawArc(orbitArcRect, startDeg, 78f, false, waveRingPaint)
            }
        }
    }

    private fun drawSequentialEnergyChannels(
        canvas: Canvas,
        state: CoreRenderState,
        cx: Float,
        cy: Float,
        drawHalf: Float,
        tapP: Float,
        sunCyan: Int,
        sunCore: Int,
        glowFactor: Float
    ) {
        for (idx in energyChannels.indices) {
            val ch = energyChannels[idx]
            val localP = ((tapP - ch.delayNorm) / 0.36f).coerceIn(0f, 1f)
            if (localP <= 0f || localP >= 1f) continue

            val intensity = sin(localP * PI.toFloat()).pow(0.70f)
            val sx = cx + ch.startNx * drawHalf
            val sy = cy + ch.startNy * drawHalf
            val ex = cx + ch.endNx * drawHalf
            val ey = cy + ch.endNy * drawHalf

            // Glowing blue channel outer bloom
            channelStrokePaint.strokeWidth = state.scaledStroke(0.022f, minPx = 3.0f)
            channelStrokePaint.color = withColorAlpha(
                sunCyan,
                (175f * intensity * min(1.25f, glowFactor)).toInt().coerceIn(0, 240)
            )
            canvas.drawLine(sx, sy, ex, ey, channelStrokePaint)

            // Crisp white-cyan inner conduit filament
            channelStrokePaint.strokeWidth = state.scaledStroke(0.0075f, minPx = 1.2f)
            channelStrokePaint.color = withColorAlpha(
                sunCore,
                (235f * intensity).toInt().coerceIn(0, 255)
            )
            canvas.drawLine(sx, sy, ex, ey, channelStrokePaint)

            // Bright photon packet racing inward along the channel toward the artificial sun
            val headX = sx + (ex - sx) * localP
            val headY = sy + (ey - sy) * localP
            thrusterShader?.let { shader ->
                val pr = max(1f, drawHalf * 0.12f * 0.85f)
                overlayShaderMatrix.setScale(pr / 100f, pr / 100f)
                overlayShaderMatrix.postTranslate(headX, headY)
                shader.setLocalMatrix(overlayShaderMatrix)
                screenGlowPaint.shader = shader
                screenGlowPaint.alpha = (245f * intensity).toInt().coerceIn(0, 255)
                canvas.drawCircle(headX, headY, pr, screenGlowPaint)
                screenGlowPaint.shader = null
            }
        }
    }

    private fun drawCentralArtificialSun(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        drawHalf: Float,
        boundHalfX: Float,
        boundHalfY: Float,
        expT: Float,
        pulse: Float,
        tSec: Float,
        sunCyan: Int,
        sunCore: Int,
        voiceAmp: Float,
        beamFireEnvelope: Float,
        glowFactor: Float,
        stealth: Boolean,
        staticFrame: Boolean
    ) {
        val coreWave = if (staticFrame) 0.45f else 0.5f + 0.5f * sin(tSec * 2.4f)
        val sunScale = 0.72f + 0.14f * coreWave + 0.10f * pulse + 0.48f * voiceAmp + 0.42f * beamFireEnvelope
        val sunAlpha = StealthVisualPalette.scaleAlpha(
            ((150f + 55f * coreWave + 95f * voiceAmp + 90f * beamFireEnvelope) * glowFactor)
                .toInt()
                .coerceIn(40, 255),
            stealth
        )

        // Multi-stop spherical cyan -> white stellar aura at center
        if (sunAlpha > 4) {
            sunSphereShader?.let { shader ->
                val sr = max(1f, drawHalf * 0.24f * sunScale)
                overlayShaderMatrix.setScale(sr / 100f, sr / 100f)
                overlayShaderMatrix.postTranslate(cx, cy)
                shader.setLocalMatrix(overlayShaderMatrix)
                screenGlowPaint.shader = shader
                screenGlowPaint.alpha = sunAlpha
                canvas.drawCircle(cx, cy, sr, screenGlowPaint)
                screenGlowPaint.shader = null
            }
        }

        // Anamorphic horizontal lens beam + tap discharge beam expanding cleanly with renderBounds
        lensStreakShader?.let { shader ->
            val hScaleX = 0.82f + 0.55f * voiceAmp + 1.08f * beamFireEnvelope
            val hScaleY = 0.055f + 0.032f * voiceAmp + 0.045f * beamFireEnvelope
            val hBaseR = drawHalf * 0.45f + max(0f, boundHalfX * 0.56f - drawHalf * 0.45f) * expT
            val hRadiusX = max(1f, min(boundHalfX * 0.96f, hBaseR * hScaleX))
            val hRadiusY = max(1f, drawHalf * 0.45f * hScaleY)
            val hAlpha = StealthVisualPalette.scaleAlpha(
                ((108f + 50f * coreWave + 115f * voiceAmp + 110f * beamFireEnvelope) * glowFactor)
                    .toInt()
                    .coerceIn(20, 255),
                stealth
            )
            if (hAlpha > 4) {
                beamMatrix.setScale(hRadiusX / 100f, hRadiusY / 100f)
                beamMatrix.postTranslate(cx, cy)
                shader.setLocalMatrix(beamMatrix)
                screenGlowPaint.shader = shader
                screenGlowPaint.alpha = hAlpha
                auraRect.set(cx - hRadiusX, cy - hRadiusY, cx + hRadiusX, cy + hRadiusY)
                canvas.drawOval(auraRect, screenGlowPaint)

                // Secondary vertical starlight beam fired cleanly on tap discharge
                if (beamFireEnvelope > 0.04f) {
                    val vRadiusX = max(1f, drawHalf * 0.45f * (0.065f + 0.04f * beamFireEnvelope))
                    val vBaseY = max(drawHalf * 0.78f, boundHalfY * 0.90f * expT + drawHalf * 0.78f * (1f - expT))
                    val vRadiusY = max(1f, vBaseY * (0.85f + 0.25f * beamFireEnvelope))
                    beamMatrix.setScale(vRadiusX / 100f, vRadiusY / 100f)
                    beamMatrix.postTranslate(cx, cy)
                    shader.setLocalMatrix(beamMatrix)
                    screenGlowPaint.alpha = (235f * beamFireEnvelope).toInt().coerceIn(0, 255)
                    auraRect.set(cx - vRadiusX, cy - vRadiusY, cx + vRadiusX, cy + vRadiusY)
                    canvas.drawOval(auraRect, screenGlowPaint)
                }
                screenGlowPaint.shader = null
            }
        }

        // Crisp rotating 4-point stellar spark right inside the artificial sun
        val starR = drawHalf * (0.082f + 0.022f * coreWave + 0.068f * voiceAmp + 0.075f * beamFireEnvelope)
        val starRot = if (staticFrame) 0f else (tSec * 16f) % 360f
        dustPaint.color = withColorAlpha(
            sunCore,
            StealthVisualPalette.scaleAlpha(
                ((165f + 60f * coreWave + 65f * voiceAmp + 75f * beamFireEnvelope)).toInt().coerceIn(45, 255),
                stealth
            )
        )
        canvas.save()
        canvas.rotate(starRot, cx, cy)
        drawFourPointStar(canvas, cx, cy, starR, dustPaint)
        canvas.restore()

        // Inner voice-reactive pure white/cyan core sphere dot
        val coreDotR = drawHalf * (0.048f + 0.012f * pulse + 0.052f * voiceAmp + 0.040f * beamFireEnvelope)
        dustPaint.color = withColorAlpha(sunCore, StealthVisualPalette.scaleAlpha(235, stealth))
        canvas.drawCircle(cx, cy, coreDotR, dustPaint)
    }

    private fun drawOrbitalDustParticles(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        drawHalf: Float,
        boundHalfX: Float,
        boundHalfY: Float,
        strokeComp: Float,
        tSec: Float,
        sunCyan: Int,
        sunCore: Int,
        voiceAmp: Float,
        beamFireEnvelope: Float,
        glowFactor: Float
    ) {
        val spanX = max(drawHalf * 0.98f, boundHalfX * 0.95f)
        val spanY = max(drawHalf * 0.98f, boundHalfY * 0.95f)
        for (i in orbitalDust.indices) {
            val d = orbitalDust[i]
            val twinkle = 0.46f + 0.54f * sin(tSec * 2.8f + d.phase * (2f * PI.toFloat()))
            val alpha = ((155f * twinkle + 48f * voiceAmp + 52f * beamFireEnvelope) * glowFactor)
                .toInt()
                .coerceIn(0, 238)
            if (alpha <= 6) continue

            val theta = d.angleRad + tSec * d.angularSpeed
            val px = cx + cos(theta) * spanX * d.radialRatio
            val py = cy + sin(theta) * spanY * 0.80f * d.radialRatio
            val dotR = max(0.85f, drawHalf * (0.008f + 0.011f * d.sizeRatio) * (0.76f + 0.32f * twinkle) * strokeComp)

            dustPaint.color = withColorAlpha(if (d.isWhite) sunCore else sunCyan, alpha)
            canvas.drawCircle(px, py, dotR, dustPaint)
        }
    }

    private fun drawFourPointStar(canvas: Canvas, x: Float, y: Float, radius: Float, paint: Paint) {
        val inner = radius * 0.22f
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
        private fun smoothstep(edge0: Float, edge1: Float, x: Float): Float {
            if (edge1 <= edge0) return if (x >= edge1) 1f else 0f
            val t = ((x - edge0) / (edge1 - edge0)).coerceIn(0f, 1f)
            return t * t * (3f - 2f * t)
        }
    }
}
