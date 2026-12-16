package com.nossouniverso.launcher.ui.views

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BlendMode
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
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
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

/**
 * Hybrid solid-luma + continuous scrolling ECG energy beam renderer for BATIMENTO CARDÍACO.
 *
 * - Renders the clean 3D crimson crystal heart (R.drawable.core_skin_batimento_cardiaco, static
 *   ECG line removed) processed via convertBlackToAlpha + BlendMode.SRC_OVER so the heart stays
 *   solid and vivid over any wallpaper.
 * - Pulses on a realistic ~65 BPM double-beat ("Tum-Tum": 1.00f -> 1.07f -> 0.99f -> 1.04f -> 1.00f -> pause).
 * - Draws a continuously sliding periodic ECG wave (tall R spikes, deep S valleys, smooth P/T waves)
 *   spanning edge-to-edge with soft transparent left/right fade, crimson neon bloom (#FF1E56), and
 *   a thin pink-white energy core (#FFD6E0).
 * - Tapping boosts ECG speed and peak amplitude for 2.0s alongside synchronized double haptics;
 *   voice input dynamically modulates peak height.
 */
internal class BatimentoCardiacoCoreRenderer(context: Context) : CoreRepresentationRenderer {
    override val rendererId: String = CoreRendererIds.BATIMENTO_CARDIACO_ENTITY
    override val usesOrbitalSystem: Boolean = false
    override val dimensionSpec: SkinDimensionSpec = SkinDimensionSpec.defaultFor(
        CoreBodyMode.SKIN_PACKAGE,
        CoreSkinCompatibility.GEOMETRY_BATIMENTO_CARDIACO_V1
    )

    private data class CrimsonSparkSeed(
        val angleRad: Float,
        val radialStart: Float,
        val radialEnd: Float,
        val speed: Float,
        val phase: Float,
        val sizeRatio: Float,
        val isWhiteHot: Boolean
    )

    private val sparkSeeds = List(20) { i ->
        val angle = i * 2.3999632f
        CrimsonSparkSeed(
            angleRad = angle,
            radialStart = 0.36f + (i % 4) * 0.05f,
            radialEnd = 0.86f + (i % 3) * 0.08f,
            speed = 0.24f + (i % 5) * 0.055f,
            phase = (i * 0.137f) % 1f,
            sizeRatio = (i % 6) / 5f,
            isWhiteHot = i % 4 == 0
        )
    }

    private val appContext: Context = context.applicationContext
    private var processedHeartBitmap: Bitmap? = null
    private var processedTargetPx: Int = 0
    private var viewWidthPx: Float = 0f

    private val heartDestRect = RectF()
    private val auraRect = RectF()
    private val batteryRect = RectF()
    private val ecgPath = Path()
    private val overlayShaderMatrix = Matrix()
    private val ecgShaderMatrix = Matrix()

    private val heartBitmapPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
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

    private val ecgBloomPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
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

    private val ecgNeonPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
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

    private val ecgCorePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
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

    // Dynamic cardiac physics & continuous sliding wave phase (integrated cleanly from elapsedMs)
    private var lastElapsedMs: Float = -1f
    private var beatPhase: Float = 0f
    private var ecgScrollCycles: Float = 0f
    private var tachycardiaLevel: Float = 0f
    private var tapBoostRemainingSec: Float = 0f
    private var lastTapSequenceCount: Int = 0

    // Cached shaders rebuilt only when colors change
    private var cachedEcgColor: Int = 0
    private var cachedEcgCoreColor: Int = 0
    private var cachedHeartGlowColor: Int = 0

    private var heartAuraShader: RadialGradient? = null
    private var ecgHorizontalFadeShader: LinearGradient? = null
    private var ecgCoreFadeShader: LinearGradient? = null

    init {
        HybridSkinBitmapCache.prewarmAsync(
            appContext,
            R.drawable.core_skin_batimento_cardiaco,
            preserveAbyssCenter = false
        )
    }

    override fun onSizeChanged(w: Int, h: Int, coreRect: RectF, currentSpec: CoreSkinSpec) {
        viewWidthPx = w.toFloat()
        val renderMin = max(min(w, h).toFloat(), coreRect.width() / 0.505f)
        val targetPx = (renderMin * 0.88f).toInt().coerceIn(32, 1024)
        ensureProcessedBitmap(targetPx)
    }

    override fun onSpecChanged(spec: CoreSkinSpec, coreRect: RectF) {
        cachedEcgColor = 0
        lastElapsedMs = -1f
        tachycardiaLevel = 0f
        tapBoostRemainingSec = 0f
    }

    override fun onHostPaused() {
        lastElapsedMs = -1f
        tachycardiaLevel = 0f
        tapBoostRemainingSec = 0f
    }

    override fun getTelemetryAnchor(cx: Float, cy: Float, coreRect: RectF, outPoint: PointF) {
        val coreR = coreRect.width() * 0.50f
        outPoint.set(cx + coreR * 1.18f, cy + coreR * 1.18f)
    }

    override fun getOrbitExclusionRadius(coreRect: RectF): Float {
        return coreRect.width() * 0.88f
    }

    private fun ensureProcessedBitmap(targetPx: Int) {
        if (targetPx <= 0) return
        val existing = processedHeartBitmap
        if (existing != null && !existing.isRecycled && processedTargetPx == targetPx) {
            return
        }
        val master = HybridSkinBitmapCache.getOrLoad(
            appContext,
            R.drawable.core_skin_batimento_cardiaco,
            preserveAbyssCenter = false
        )?.takeIf { !it.isRecycled } ?: return

        val scaled = if (master.width == targetPx && master.height == targetPx) {
            master
        } else {
            Bitmap.createScaledBitmap(master, targetPx, targetPx, true)
        }
        val prev = processedHeartBitmap
        if (prev != null && prev !== master && prev !== scaled && !prev.isRecycled) {
            prev.recycle()
        }
        processedHeartBitmap = scaled
        processedTargetPx = targetPx
    }

    private fun ensureShaders(
        ecgColor: Int,
        ecgCoreColor: Int,
        heartGlowColor: Int
    ) {
        if (cachedEcgColor == ecgColor &&
            cachedEcgCoreColor == ecgCoreColor &&
            cachedHeartGlowColor == heartGlowColor &&
            heartAuraShader != null
        ) {
            return
        }
        cachedEcgColor = ecgColor
        cachedEcgCoreColor = ecgCoreColor
        cachedHeartGlowColor = heartGlowColor

        heartAuraShader = RadialGradient(
            0f,
            0f,
            100f,
            intArrayOf(
                withColorAlpha(heartGlowColor, 185),
                withColorAlpha(ecgColor, 128),
                withColorAlpha(ecgColor, 42),
                Color.TRANSPARENT
            ),
            floatArrayOf(0f, 0.38f, 0.72f, 1f),
            Shader.TileMode.CLAMP
        )

        ecgHorizontalFadeShader = LinearGradient(
            -100f,
            0f,
            100f,
            0f,
            intArrayOf(
                Color.TRANSPARENT,
                withColorAlpha(ecgColor, 235),
                withColorAlpha(ecgColor, 255),
                withColorAlpha(ecgColor, 235),
                Color.TRANSPARENT
            ),
            floatArrayOf(0f, 0.11f, 0.50f, 0.89f, 1f),
            Shader.TileMode.CLAMP
        )

        ecgCoreFadeShader = LinearGradient(
            -100f,
            0f,
            100f,
            0f,
            intArrayOf(
                Color.TRANSPARENT,
                withColorAlpha(ecgCoreColor, 245),
                withColorAlpha(ecgCoreColor, 255),
                withColorAlpha(ecgCoreColor, 245),
                Color.TRANSPARENT
            ),
            floatArrayOf(0f, 0.11f, 0.50f, 0.89f, 1f),
            Shader.TileMode.CLAMP
        )
    }

    override fun drawBody(canvas: Canvas, state: CoreRenderState, spec: CoreSkinSpec) {
        val minDim = state.minDim
        if (minDim <= 0f) return

        val cx = state.cx
        val cy = state.cy
        val elapsedMs = state.elapsedMs
        val stealth = state.isStealthLowPowerMode
        val staticFrame = state.isReducedMotion || stealth
        val cfg = spec.batimentoCardiacoBodyOrDefault()

        val focusDim = state.focusDimension(0.32f)
        val bitmapDim = if (state.isSizeTransitioning && state.targetMinDim > 0f) {
            state.targetFocusDimension(0.32f)
        } else {
            focusDim
        }
        val targetPx = (bitmapDim * 0.88f).toInt().coerceIn(32, 1024)
        if (processedHeartBitmap == null || (!state.isSizeTransitioning && processedTargetPx != targetPx)) {
            ensureProcessedBitmap(targetPx)
        }
        val heartBmp = processedHeartBitmap ?: return

        val ecgColor = when {
            stealth -> StealthVisualPalette.COLOR_STEALTH_CYAN
            state.customAccentEnabled -> state.customPrimaryColor
            else -> ECG_NEON_CRIMSON // #FF1E56
        }
        val ecgCoreColor = when {
            stealth -> StealthVisualPalette.COLOR_STEALTH_CYAN_SOFT
            state.customAccentEnabled -> lerpRgb(state.customPrimaryColor, Color.WHITE, 0.82f)
            else -> ECG_PINK_WHITE_CORE // #FFD6E0
        }
        val heartGlowColor = when {
            stealth -> StealthVisualPalette.COLOR_STEALTH_CYAN_DIM
            state.customAccentEnabled -> state.customSecondaryColor
            else -> cfg.heartGlowColor
        }

        val stealthMul = if (stealth) StealthVisualPalette.GLOW_INTENSITY_FACTOR else 1f
        val glowFactor = spec.glowIntensity * state.customGlowFactor * stealthMul
        val voiceAmp = if (stealth) 0f else state.voiceAmplitude.coerceIn(0f, 1f)
        val drawHalf = focusDim * 0.44f
        val boundHalfX = max(drawHalf, state.renderBounds.width() * 0.50f)
        val boundHalfY = max(drawHalf, state.renderBounds.height() * 0.50f)
        val boundMinHalf = min(boundHalfX, boundHalfY)
        val expT = state.expansionProgress()
        val fullWidth = max(viewWidthPx, max(state.renderBounds.width(), max(cx * 2f, focusDim)))

        ensureShaders(ecgColor, ecgCoreColor, heartGlowColor)

        val tapElapsed = state.tapBurstElapsedMs
        val tapShockDurationMs = 740f
        val hasTapShock = !staticFrame && tapElapsed >= 0f && tapElapsed < tapShockDurationMs
        val tapShockP = if (hasTapShock) (tapElapsed / tapShockDurationMs).coerceIn(0f, 1f) else 0f

        if (!staticFrame) {
            if (state.tapSequenceCount != lastTapSequenceCount) {
                lastTapSequenceCount = state.tapSequenceCount
                tapBoostRemainingSec = TAP_BOOST_DURATION_SEC
                tachycardiaLevel = 1.0f
                if (beatPhase > 0.42f || beatPhase < 0.02f) {
                    beatPhase = 0.025f
                }
            }

            val dtMs = if (lastElapsedMs >= 0f && elapsedMs >= lastElapsedMs) {
                (elapsedMs - lastElapsedMs).coerceIn(0f, 100f)
            } else {
                0f
            }
            lastElapsedMs = elapsedMs
            val dtSec = dtMs / 1000f

            if (dtSec > 0f && tapBoostRemainingSec > 0f) {
                tapBoostRemainingSec = (tapBoostRemainingSec - dtSec).coerceAtLeast(0f)
                val norm = (tapBoostRemainingSec / TAP_BOOST_DURATION_SEC).coerceIn(0f, 1f)
                tachycardiaLevel = norm.pow(1.25f)
            } else if (tapBoostRemainingSec <= 0f) {
                tachycardiaLevel = 0f
            }

            // Realistic ~65 BPM resting beat (923ms period), speeding up during 2s tap burst
            val lowBatteryCalm = if (state.batteryLevelPercent <= 15 && !state.isCharging) 1.20f else 1f
            val basePeriodMs = 923f * lowBatteryCalm
            val speedUp = 1f + 0.95f * tachycardiaLevel + 0.25f * voiceAmp
            val effectivePeriodMs = max(410f, basePeriodMs / speedUp)

            beatPhase = (beatPhase + dtMs / effectivePeriodMs) % 1f

            // Continuous horizontal ECG scrolling phase (xOffset = time * speed)
            val scrollSpeedCyclesPerSec = 1.08f * (1f + 1.35f * tachycardiaLevel + 0.35f * voiceAmp)
            ecgScrollCycles = (ecgScrollCycles + dtSec * scrollSpeedCyclesPerSec) % 1000f
        } else {
            lastElapsedMs = -1f
            beatPhase = 0.08f
            ecgScrollCycles = 0.12f
            tachycardiaLevel = 0f
            tapBoostRemainingSec = 0f
        }

        // Realistic double heartbeat ("Tum-Tum" ~65 BPM: 1.00f -> 1.07f -> 0.99f -> 1.04f -> 1.00f)
        val doublePulseScale = if (staticFrame) 1f else computeDoubleBeatScale(beatPhase)
        val systoleKick = if (staticFrame) 0f else computeBeatGlowIntensity(beatPhase)
        val tachyScaleBoost = if (staticFrame) 0f else tachycardiaLevel * 0.022f * systoleKick
        val voiceScaleBoost = voiceAmp * 0.028f
        val pressScale = if (state.isPressed && !hasTapShock) 0.96f else 1f
        val totalScale = (doublePulseScale + tachyScaleBoost + voiceScaleBoost) * pressScale

        // 1. Heart crimson aura expanding smoothly across renderBounds, synchronized to "Tum-Tum" + voice
        val auraAlpha = StealthVisualPalette.scaleAlpha(
            ((64f + 86f * systoleKick + 90f * tachycardiaLevel + 115f * voiceAmp) * glowFactor)
                .toInt()
                .coerceIn(16, 245),
            stealth
        )
        if (auraAlpha > 3) {
            heartAuraShader?.let { shader ->
                val pulseMul = 0.88f + 0.10f * systoleKick + 0.13f * tachycardiaLevel + 0.16f * voiceAmp
                val auraRx = min(boundHalfX * 0.985f, max(drawHalf * 1.15f, boundHalfX * 0.94f) * pulseMul)
                val auraRy = min(boundHalfY * 0.985f, max(drawHalf * 1.15f, boundHalfY * 0.94f) * pulseMul)
                overlayShaderMatrix.setScale(max(1f, auraRx) / 100f, max(1f, auraRy) / 100f)
                overlayShaderMatrix.postTranslate(cx, cy)
                shader.setLocalMatrix(overlayShaderMatrix)
                auraGlowPaint.shader = shader
                auraGlowPaint.alpha = auraAlpha
                auraRect.set(cx - auraRx, cy - auraRy, cx + auraRx, cy + auraRy)
                canvas.drawOval(auraRect, auraGlowPaint)
                auraGlowPaint.shader = null
            }
        }

        // 1b. Expanding systole pulse rings across renderBounds in EXPANDED / IMMERSIVE
        if (expT > 0.02f && !stealth && !staticFrame) {
            val beatWaveP = beatPhase
            for (ringIdx in 0 until 2) {
                val p = (beatWaveP + ringIdx * 0.28f) % 1f
                val fade = (1f - p).pow(1.65f)
                val maxR = max(drawHalf * 1.05f, boundMinHalf * 0.94f)
                val pulseRingR = drawHalf * 0.42f + (maxR - drawHalf * 0.42f) * p
                val ringA = ((64f + 56f * systoleKick + 48f * tachycardiaLevel + 52f * voiceAmp) * fade * expT * glowFactor)
                    .toInt()
                    .coerceIn(0, 185)
                if (ringA > 5) {
                    waveRingPaint.strokeWidth = state.scaledStroke(0.006f * (1f - 0.4f * p), minPx = 1.0f)
                    waveRingPaint.color = withColorAlpha(if (ringIdx == 0) ecgColor else ecgCoreColor, ringA)
                    canvas.drawCircle(cx, cy, pulseRingR, waveRingPaint)
                }
            }
        }

        // 2. Solid 3D crimson crystal heart (convertBlackToAlpha + BlendMode.SRC_OVER)
        heartDestRect.set(cx - drawHalf, cy - drawHalf, cx + drawHalf, cy + drawHalf)
        heartBitmapPaint.colorFilter = if (stealth) StealthVisualPalette.STEALTH_ICON_COLOR_FILTER else null
        heartBitmapPaint.alpha = if (stealth) 205 else 255

        canvas.save()
        canvas.scale(totalScale, totalScale, cx, cy)
        canvas.drawBitmap(heartBmp, null, heartDestRect, heartBitmapPaint)
        canvas.restore()

        // 3. Continuously sliding periodic ECG wave crossing horizontally edge-to-edge
        drawSlidingEcgWave(
            canvas = canvas,
            state = state,
            cx = cx,
            cy = cy,
            drawHalf = drawHalf,
            boundHalfY = boundHalfY,
            fullWidth = fullWidth,
            ecgScrollCycles = ecgScrollCycles,
            systoleKick = systoleKick,
            tachyLevel = tachycardiaLevel,
            voiceAmp = voiceAmp,
            glowFactor = glowFactor,
            stealth = stealth,
            staticFrame = staticFrame,
            tSec = elapsedMs / 1000f
        )

        // 4. Floating crimson/white-hot energy embers rising across renderBounds around the heart
        if (!stealth && spec.particles.enabled && spec.particles.count > 0) {
            drawCardiacSparks(
                canvas = canvas,
                cx = cx,
                cy = cy,
                drawHalf = drawHalf,
                boundHalfX = boundHalfX,
                boundHalfY = boundHalfY,
                strokeComp = state.strokeCompFactor(),
                tSec = elapsedMs / 1000f,
                ecgColor = ecgColor,
                ecgCoreColor = ecgCoreColor,
                systoleKick = systoleKick,
                tachyLevel = tachycardiaLevel,
                voiceAmp = voiceAmp,
                glowFactor = glowFactor
            )
        }

        // 5. Tap shockwave ring expanding smoothly outward
        if (hasTapShock) {
            val ease = 1f - (1f - tapShockP).pow(2.15f)
            val fade = (1f - tapShockP).pow(1.35f)
            val maxRingR = max(drawHalf * 1.08f, boundMinHalf * 0.94f)
            val ringR = drawHalf * 0.30f + (maxRingR - drawHalf * 0.30f) * ease
            waveRingPaint.strokeWidth = state.scaledStroke(0.017f * (1f - 0.50f * tapShockP), minPx = 1.8f)
            waveRingPaint.color = withColorAlpha(
                lerpRgb(ecgColor, ecgCoreColor, 0.35f),
                (235f * fade).toInt().coerceIn(0, 255)
            )
            canvas.drawCircle(cx, cy, ringR, waveRingPaint)
        }

        // 6. Discreet Battery Telemetry Arc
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
            val baseA = if (state.isCharging) 78 + (48 * systoleKick).toInt() else 68 + (40 * systoleKick).toInt()
            batteryArcPaint.strokeWidth = state.scaledStroke(0.0085f, minPx = 1.4f)
            batteryArcPaint.color = withColorAlpha(bColor, StealthVisualPalette.scaleAlpha(baseA, stealth))
            canvas.drawArc(batteryRect, 90f - sweepDeg * 0.5f, sweepDeg, false, batteryArcPaint)
        }
    }

    /**
     * Generates a continuously sliding periodic ECG trace (tall R peaks, deep S valleys,
     * gentle P/T bumps) with xOffset = time * speed across the full component width.
     */
    private fun drawSlidingEcgWave(
        canvas: Canvas,
        state: CoreRenderState,
        cx: Float,
        cy: Float,
        drawHalf: Float,
        boundHalfY: Float,
        fullWidth: Float,
        ecgScrollCycles: Float,
        systoleKick: Float,
        tachyLevel: Float,
        voiceAmp: Float,
        glowFactor: Float,
        stealth: Boolean,
        staticFrame: Boolean,
        tSec: Float
    ) {
        val leftX = cx - fullWidth * 0.5f
        val rightX = cx + fullWidth * 0.5f
        val spanW = max(1f, rightX - leftX)
        val baselineY = cy + drawHalf * 0.015f

        ecgShaderMatrix.setScale(spanW * 0.5f / 100f, 1f)
        ecgShaderMatrix.postTranslate(cx, 0f)
        ecgHorizontalFadeShader?.setLocalMatrix(ecgShaderMatrix)
        ecgCoreFadeShader?.setLocalMatrix(ecgShaderMatrix)

        // ~2.9 cardiac cycles across the full width so highs & lows continuously flow through the heart
        val cycleWidthPx = max(1f, spanW * 0.345f)
        val ampGain = (1f + 0.58f * tachyLevel + 0.72f * voiceAmp) * (if (stealth) 0.70f else 1f)
        val maxPeakPx = (drawHalf * 0.285f + max(0f, boundHalfY - drawHalf) * 0.16f) * ampGain

        ecgPath.reset()
        val sampleCount = 160
        for (i in 0..sampleCount) {
            val fracX = i.toFloat() / sampleCount
            val x = leftX + spanW * fracX

            // Continuous sliding periodic ECG wave: xOffset = ecgScrollCycles * cycleWidthPx
            val rawPhase = (x - cx) / cycleWidthPx - ecgScrollCycles
            val u = ((rawPhase % 1f) + 1f) % 1f

            var ecgVal = sampleEcgComplex(u)
            if (voiceAmp > 0.015f && !staticFrame) {
                ecgVal += sin(fracX * 38f - tSec * 24f) * 0.08f * voiceAmp
            }

            val y = baselineY - ecgVal * maxPeakPx
            if (i == 0) {
                ecgPath.moveTo(x, y)
            } else {
                ecgPath.lineTo(x, y)
            }
        }

        val intensityBoost = (1f + 0.30f * systoleKick + 0.50f * tachyLevel + 0.62f * voiceAmp) * glowFactor

        // Pass 1: Wide crimson neon (#FF1E56) bloom aura
        ecgBloomPaint.shader = ecgHorizontalFadeShader
        ecgBloomPaint.strokeWidth = state.scaledStroke(
            0.025f + 0.010f * tachyLevel + 0.012f * voiceAmp,
            minPx = 3.6f
        )
        ecgBloomPaint.alpha = StealthVisualPalette.scaleAlpha(
            (138f * intensityBoost).toInt().coerceIn(36, 240),
            stealth
        )
        canvas.drawPath(ecgPath, ecgBloomPaint)
        ecgBloomPaint.shader = null

        // Pass 2: Sharp crimson neon (#FF1E56) body
        ecgNeonPaint.shader = ecgHorizontalFadeShader
        ecgNeonPaint.strokeWidth = state.scaledStroke(
            0.0105f + 0.0035f * tachyLevel + 0.004f * voiceAmp,
            minPx = 2.0f
        )
        ecgNeonPaint.alpha = StealthVisualPalette.scaleAlpha(
            (218f * min(1.22f, intensityBoost)).toInt().coerceIn(80, 255),
            stealth
        )
        canvas.drawPath(ecgPath, ecgNeonPaint)
        ecgNeonPaint.shader = null

        // Pass 3: Thin pink-white (#FFD6E0) living energy filament core
        ecgCorePaint.shader = ecgCoreFadeShader
        ecgCorePaint.strokeWidth = state.scaledStroke(0.0048f, minPx = 1.1f)
        ecgCorePaint.alpha = StealthVisualPalette.scaleAlpha(
            (230f + 25f * systoleKick).toInt().coerceIn(95, 255),
            stealth
        )
        canvas.drawPath(ecgPath, ecgCorePaint)
        ecgCorePaint.shader = null
    }

    private fun drawCardiacSparks(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        drawHalf: Float,
        boundHalfX: Float,
        boundHalfY: Float,
        strokeComp: Float,
        tSec: Float,
        ecgColor: Int,
        ecgCoreColor: Int,
        systoleKick: Float,
        tachyLevel: Float,
        voiceAmp: Float,
        glowFactor: Float
    ) {
        val spanX = max(drawHalf * 1.04f, boundHalfX * 0.95f)
        val spanY = max(drawHalf * 1.04f, boundHalfY * 0.95f)
        val speedBoost = 1f + 1.15f * tachyLevel + 0.45f * voiceAmp

        for (i in sparkSeeds.indices) {
            val s = sparkSeeds[i]
            val p = (s.phase + tSec * s.speed * speedBoost) % 1f
            val fade = sin(p * PI.toFloat()).coerceIn(0f, 1f)
            val twinkle = 0.55f + 0.45f * sin(tSec * 4.4f + i * 1.3f)
            val alpha = ((175f * fade * twinkle + 55f * systoleKick + 55f * tachyLevel + 45f * voiceAmp) * glowFactor)
                .toInt()
                .coerceIn(0, 248)
            if (alpha <= 8) continue

            val ratio = s.radialStart + (s.radialEnd - s.radialStart) * p
            val theta = s.angleRad + sin(p * 4.2f + i) * 0.18f
            val px = cx + cos(theta) * spanX * ratio
            val py = cy + sin(theta) * spanY * ratio
            val radius = max(1.0f, drawHalf * (0.011f + 0.013f * s.sizeRatio) * (0.75f + 0.35f * systoleKick) * strokeComp)

            sparkPaint.color = withColorAlpha(if (s.isWhiteHot) ecgCoreColor else ecgColor, alpha)
            canvas.drawCircle(px, py, radius, sparkPaint)
        }
    }

    companion object {
        private const val TAP_BOOST_DURATION_SEC = 2.0f
        private val ECG_NEON_CRIMSON = Color.parseColor("#FF1E56")
        private val ECG_PINK_WHITE_CORE = Color.parseColor("#FFD6E0")

        private fun lerp(a: Float, b: Float, t: Float): Float {
            return a + (b - a) * t.coerceIn(0f, 1f)
        }

        /**
         * Realistic ~65 BPM double pulse ("Tum-Tum"):
         * 1.00f -> 1.07f (rapid lub) -> 0.99f (micro-recoil) -> 1.04f (dub) -> 1.00f (diastolic pause)
         */
        internal fun computeDoubleBeatScale(phase: Float): Float {
            val p = ((phase % 1f) + 1f) % 1f
            return when {
                p < 0.08f -> {
                    val t = p / 0.08f
                    lerp(1.00f, 1.07f, sin(t * (PI * 0.5).toFloat()))
                }
                p < 0.17f -> {
                    val t = (p - 0.08f) / 0.09f
                    val s = t * t * (3f - 2f * t)
                    lerp(1.07f, 0.99f, s)
                }
                p < 0.25f -> {
                    val t = (p - 0.17f) / 0.08f
                    lerp(0.99f, 1.04f, sin(t * (PI * 0.5).toFloat()))
                }
                p < 0.40f -> {
                    val t = (p - 0.25f) / 0.15f
                    val s = t * t * (3f - 2f * t)
                    lerp(1.04f, 1.00f, s)
                }
                else -> 1.00f
            }
        }

        /**
         * Normalized beat flash envelope (0..1) aligned to Lub (0.08) & Dub (0.25) peaks.
         */
        internal fun computeBeatGlowIntensity(phase: Float): Float {
            val p = ((phase % 1f) + 1f) % 1f
            val lubDist = (p - 0.08f) / 0.055f
            val dubDist = (p - 0.25f) / 0.065f
            val lub = exp(-lubDist * lubDist)
            val dub = 0.72f * exp(-dubDist * dubDist)
            return max(lub, dub).coerceIn(0f, 1f)
        }

        /**
         * Periodic physiological P-QRS-T ECG function with tall sharp R peak, deep S valley,
         * Q dip, and smooth P & T waves.
         */
        internal fun sampleEcgComplex(u: Float): Float {
            val dP = wrapSignedDist(u, 0.88f)
            val dQ = wrapSignedDist(u, 0.045f)
            val dR = wrapSignedDist(u, 0.085f)
            val dS = wrapSignedDist(u, 0.125f)
            val dT = wrapSignedDist(u, 0.290f)

            val pWave = 0.20f * exp(-(dP * dP) / (2f * 0.032f * 0.032f))
            val qWave = -0.28f * exp(-(dQ * dQ) / (2f * 0.011f * 0.011f))
            val rPeak = 1.16f * exp(-(dR * dR) / (2f * 0.012f * 0.012f))
            val sWave = -0.58f * exp(-(dS * dS) / (2f * 0.012f * 0.012f))
            val tWave = 0.34f * exp(-(dT * dT) / (2f * 0.044f * 0.044f))

            return pWave + qWave + rPeak + sWave + tWave
        }

        private fun wrapSignedDist(u: Float, center: Float): Float {
            var d = u - center
            if (d > 0.5f) d -= 1f
            if (d < -0.5f) d += 1f
            return d
        }
    }
}
