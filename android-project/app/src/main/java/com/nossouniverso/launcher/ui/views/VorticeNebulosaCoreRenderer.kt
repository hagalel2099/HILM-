package com.nossouniverso.launcher.ui.views

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PointF
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.SweepGradient
import com.nossouniverso.launcher.model.CoreRendererIds
import com.nossouniverso.launcher.model.CoreSkinSpec
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

/**
 * Procedural cosmic renderer for the built-in VÓRTICE NEBULOSA core skin.
 * Renders the swirling violet/magenta/cyan spiral nebula vortex (without the 3 orbital spheres)
 * surrounding a deep dark event-horizon cavity and a softly pulsing deep-blue stellar core.
 *
 * Supports:
 * - Continuous fluid vortex rotation (arms, inner cavity swirls, and streaking cosmic sparks)
 * - Touch reaction: accelerates vortex spin smoothly and expands a purple-cyan shockwave ring
 * - Voice command reaction: pulses the central deep-blue stellar star glow with voiceAmplitude
 * - Automatic pause on onPause() via HilmCoreView's Choreographer simulation clock
 */
internal class VorticeNebulosaCoreRenderer : CoreRepresentationRenderer {
    override val rendererId: String = CoreRendererIds.VORTICE_NEBULOSA_ENTITY
    override val usesOrbitalSystem: Boolean = false

    private data class VortexParticleSeed(
        val angleRad: Float,
        val radialRatio: Float,
        val speedFactor: Float,
        val phase: Float,
        val lengthRatio: Float,
        val radiusScale: Float,
        val kind: Int // 0 = cyan streak, 1 = magenta droplet, 2 = deep-cavity micro dust
    )

    private val cosmicSeeds = List(42) { i ->
        val kind = when {
            i < 10 -> 2 // subtle sparks inside dark cavity
            i % 2 == 0 -> 0 // elongated cyan streak
            else -> 1 // magenta cosmic droplet
        }
        val radial = when (kind) {
            2 -> 0.22f + (i % 5) * 0.045f
            0 -> 0.56f + ((i * 7) % 10) * 0.068f
            else -> 0.58f + ((i * 5) % 10) * 0.072f
        }
        VortexParticleSeed(
            angleRad = i * 2.3999632f,
            radialRatio = radial,
            speedFactor = if (kind == 2) 1.38f + (i % 3) * 0.14f else 0.84f + (i % 5) * 0.09f,
            phase = (i * 0.137f) % 1f,
            lengthRatio = 0.045f + (i % 4) * 0.022f,
            radiusScale = 0.65f + (i % 4) * 0.24f,
            kind = kind
        )
    }

    private data class InnerArcSeed(
        val radiusRatio: Float,
        val startDeg: Float,
        val sweepDeg: Float,
        val speedMul: Float,
        val useCyan: Boolean
    )

    private val innerArcs = listOf(
        InnerArcSeed(0.20f, 18f, 68f, 1.65f, true),
        InnerArcSeed(0.23f, 195f, 74f, 1.55f, false),
        InnerArcSeed(0.29f, 75f, 82f, 1.35f, false),
        InnerArcSeed(0.32f, 250f, 66f, 1.30f, true),
        InnerArcSeed(0.37f, 130f, 88f, 1.15f, true),
        InnerArcSeed(0.40f, 310f, 78f, 1.12f, false)
    )

    private val armPath = Path()
    private val workRect = RectF()
    private val sweepMatrix = Matrix()

    private val ambientAuraPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val torusGlowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
    }
    private val spiralArmGlowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val spiralArmCorePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val voidPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val innerSwirlPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val stellarCorePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val sparkFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val streakPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val waveRingPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
    }
    private val batteryArcPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }

    private var cachedCx = -1f
    private var cachedCy = -1f
    private var cachedRadius = -1f
    private var cachedViolet = 0
    private var cachedMagenta = 0
    private var cachedCyan = 0
    private var cachedStellarBlue = 0

    private var outerNebulaAuraShader: RadialGradient? = null
    private var darkVoidShader: RadialGradient? = null
    private var stellarCoreShader: RadialGradient? = null
    private var torusBaseSweepShader: SweepGradient? = null
    private var torusHighlightSweepShader: SweepGradient? = null

    private var lastElapsedMs = -1f
    private var primarySpinDeg = 0f
    private var secondarySpinDeg = 0f
    private var innerSwirlDeg = 0f

    override fun onSizeChanged(w: Int, h: Int, coreRect: RectF, currentSpec: CoreSkinSpec) {
        cachedRadius = -1f
    }

    override fun onSpecChanged(spec: CoreSkinSpec, coreRect: RectF) {
        cachedViolet = 0
        lastElapsedMs = -1f
    }

    override fun getTelemetryAnchor(cx: Float, cy: Float, coreRect: RectF, outPoint: PointF) {
        val coreR = coreRect.width() * 0.50f
        outPoint.set(cx + coreR * 0.74f, cy + coreR * 0.74f)
    }

    override fun getOrbitExclusionRadius(coreRect: RectF): Float {
        return coreRect.width() * 0.52f
    }

    private fun ensureShaders(
        cx: Float,
        cy: Float,
        r: Float,
        voidColor: Int,
        violet: Int,
        magenta: Int,
        cyan: Int,
        stellarBlue: Int,
        stellarCore: Int
    ) {
        if (cachedCx == cx &&
            cachedCy == cy &&
            cachedRadius == r &&
            cachedViolet == violet &&
            cachedMagenta == magenta &&
            cachedCyan == cyan &&
            cachedStellarBlue == stellarBlue
        ) {
            return
        }
        cachedCx = cx
        cachedCy = cy
        cachedRadius = r
        cachedViolet = violet
        cachedMagenta = magenta
        cachedCyan = cyan
        cachedStellarBlue = stellarBlue

        outerNebulaAuraShader = RadialGradient(
            cx,
            cy,
            max(1f, r * 1.48f),
            intArrayOf(
                Color.TRANSPARENT,
                withColorAlpha(violet, 145),
                withColorAlpha(magenta, 165),
                withColorAlpha(violet, 72),
                Color.TRANSPARENT
            ),
            floatArrayOf(0.24f, 0.44f, 0.62f, 0.84f, 1f),
            Shader.TileMode.CLAMP
        )

        darkVoidShader = RadialGradient(
            cx,
            cy,
            max(1f, r * 0.56f),
            intArrayOf(
                voidColor,
                voidColor,
                withColorAlpha(lerpRgb(voidColor, violet, 0.28f), 235),
                Color.TRANSPARENT
            ),
            floatArrayOf(0f, 0.64f, 0.84f, 1f),
            Shader.TileMode.CLAMP
        )

        stellarCoreShader = RadialGradient(
            cx,
            cy,
            max(1f, r * 0.30f),
            intArrayOf(
                stellarCore,
                stellarBlue,
                withColorAlpha(stellarBlue, 115),
                Color.TRANSPARENT
            ),
            floatArrayOf(0f, 0.30f, 0.62f, 1f),
            Shader.TileMode.CLAMP
        )

        torusBaseSweepShader = SweepGradient(
            cx,
            cy,
            intArrayOf(
                violet,
                magenta,
                lerpRgb(magenta, Color.WHITE, 0.32f),
                cyan,
                violet,
                magenta,
                lerpRgb(violet, cyan, 0.48f),
                violet
            ),
            floatArrayOf(0f, 0.14f, 0.28f, 0.43f, 0.58f, 0.74f, 0.88f, 1f)
        )

        torusHighlightSweepShader = SweepGradient(
            cx,
            cy,
            intArrayOf(
                Color.TRANSPARENT,
                withColorAlpha(cyan, 230),
                withColorAlpha(Color.WHITE, 235),
                withColorAlpha(magenta, 210),
                Color.TRANSPARENT,
                withColorAlpha(violet, 180),
                withColorAlpha(cyan, 220),
                Color.TRANSPARENT
            ),
            floatArrayOf(0f, 0.10f, 0.18f, 0.30f, 0.48f, 0.68f, 0.82f, 1f)
        )
    }

    override fun drawBody(canvas: Canvas, state: CoreRenderState, spec: CoreSkinSpec) {
        val coreR = state.coreRect.width() * 0.50f
        if (coreR <= 0f) return

        val cx = state.cx
        val cy = state.cy
        val minDim = state.minDim
        val pulse = state.pulse
        val elapsedMs = state.elapsedMs
        val stealth = state.isStealthLowPowerMode
        val staticFrame = state.isReducedMotion || stealth
        val cfg = spec.vorticeNebulosaBodyOrDefault()

        val voidColor = if (stealth) Color.BLACK else cfg.voidColor
        val violet = when {
            stealth -> StealthVisualPalette.COLOR_STEALTH_CYAN_DIM
            state.customAccentEnabled -> state.customPrimaryColor
            else -> cfg.violetColor
        }
        val magenta = when {
            stealth -> StealthVisualPalette.COLOR_STEALTH_CYAN
            state.customAccentEnabled -> state.customSecondaryColor
            else -> cfg.magentaColor
        }
        val cyan = when {
            stealth -> StealthVisualPalette.COLOR_STEALTH_CYAN_SOFT
            state.customAccentEnabled -> lerpRgb(state.customPrimaryColor, Color.WHITE, 0.35f)
            else -> cfg.cyanSparkColor
        }
        val stellarBlue = when {
            stealth -> StealthVisualPalette.COLOR_STEALTH_CYAN
            state.customAccentEnabled -> lerpRgb(state.customPrimaryColor, state.customSecondaryColor, 0.32f)
            else -> cfg.stellarBlueColor
        }
        val stellarCore = if (stealth) {
            StealthVisualPalette.COLOR_STEALTH_CYAN_SOFT
        } else {
            cfg.stellarCoreColor
        }

        val r = coreR * 0.94f
        ensureShaders(cx, cy, r, voidColor, violet, magenta, cyan, stellarBlue, stellarCore)

        // Tap burst: accelerates vortex spin smoothly & expands purple-cyan shockwave ring
        val tapElapsed = state.tapBurstElapsedMs
        val tapDurationMs = 820f
        val hasTapBurst = !staticFrame && tapElapsed >= 0f && tapElapsed < tapDurationMs
        val tapP = if (hasTapBurst) (tapElapsed / tapDurationMs).coerceIn(0f, 1f) else 0f
        val tapIntensity = if (hasTapBurst) sin(tapP * PI.toFloat()).pow(0.70f) else 0f
        val spinBoostMul = 1f + 3.4f * tapIntensity

        // Continuous monotonic rotation via Choreographer simulation clock (auto-pauses on onPause)
        if (!staticFrame) {
            if (lastElapsedMs < 0f || elapsedMs < lastElapsedMs) {
                lastElapsedMs = elapsedMs
            } else {
                val deltaMs = (elapsedMs - lastElapsedMs).coerceIn(0f, 100f)
                lastElapsedMs = elapsedMs
                val degPerMs = 360f / max(1800f, cfg.rotationPeriodMs)
                primarySpinDeg = (primarySpinDeg + deltaMs * degPerMs * spinBoostMul) % 360f
                secondarySpinDeg = (secondarySpinDeg + deltaMs * degPerMs * 1.38f * spinBoostMul) % 360f
                innerSwirlDeg = (innerSwirlDeg + deltaMs * degPerMs * 1.85f * spinBoostMul) % 360f
            }
        }

        val stealthMul = if (stealth) StealthVisualPalette.GLOW_INTENSITY_FACTOR else 1f
        val glowFactor = spec.glowIntensity * state.customGlowFactor * stealthMul
        val voiceAmp = if (stealth) 0f else state.voiceAmplitude.coerceIn(0f, 1f)
        val corePeriod = max(1200f, cfg.corePulsePeriodMs)
        val corePulseWave = if (staticFrame) {
            0.35f
        } else {
            0.5f - 0.5f * cos((elapsedMs / corePeriod) * (2.0 * PI).toFloat())
        }

        val breathScale = 1f + spec.breathScaleAmp * pulse + 0.025f * tapIntensity
        val pressScale = if (state.isPressed && !hasTapBurst) 0.96f else 1f

        // 1. Ambient cosmic violet-magenta nebula haze
        val auraAlpha = ((135f + 45f * pulse + 42f * voiceAmp + 75f * tapIntensity) * glowFactor)
            .toInt()
            .coerceIn(0, 240)
        if (auraAlpha > 3) {
            ambientAuraPaint.shader = outerNebulaAuraShader
            ambientAuraPaint.alpha = auraAlpha
            canvas.drawCircle(cx, cy, r * (1.38f + 0.08f * tapIntensity), ambientAuraPaint)
            ambientAuraPaint.shader = null
        }

        canvas.save()
        canvas.scale(breathScale * pressScale, breathScale * pressScale, cx, cy)

        // 2. Dark central singularity cavity (drawn beneath the overlapping spiral rim)
        voidPaint.shader = darkVoidShader
        voidPaint.alpha = 252
        canvas.drawCircle(cx, cy, r * 0.56f, voidPaint)
        voidPaint.shader = null

        // 3. Sweeping Spiral Nebula Arms peeling off the luminous torus
        drawSpiralArms(
            canvas = canvas,
            cx = cx,
            cy = cy,
            r = r,
            primarySpinDeg = primarySpinDeg,
            secondarySpinDeg = secondarySpinDeg,
            violet = violet,
            magenta = magenta,
            cyan = cyan,
            pulse = pulse,
            tapIntensity = tapIntensity,
            glowFactor = glowFactor,
            stealth = stealth
        )

        // 4. Dense Rotating Plasma Vortex Torus Ring
        drawVortexTorus(
            canvas = canvas,
            cx = cx,
            cy = cy,
            r = r,
            primarySpinDeg = primarySpinDeg,
            secondarySpinDeg = secondarySpinDeg,
            pulse = pulse,
            tapIntensity = tapIntensity,
            voiceAmp = voiceAmp,
            glowFactor = glowFactor,
            stealth = stealth
        )

        // 5. Thin swirling arcs inside the dark cavity
        drawInnerCavitySwirls(
            canvas = canvas,
            cx = cx,
            cy = cy,
            r = r,
            innerSwirlDeg = innerSwirlDeg,
            violet = violet,
            cyan = cyan,
            stellarBlue = stellarBlue,
            pulse = pulse,
            voiceAmp = voiceAmp,
            tapIntensity = tapIntensity,
            stealth = stealth
        )

        // 6. Swirling Cosmic Cyan Streaks & Magenta Droplets
        drawCosmicSparks(
            canvas = canvas,
            cx = cx,
            cy = cy,
            r = r,
            primarySpinDeg = primarySpinDeg,
            innerSwirlDeg = innerSwirlDeg,
            elapsedMs = elapsedMs,
            magenta = magenta,
            cyan = cyan,
            stellarCore = stellarCore,
            tapIntensity = tapIntensity,
            glowFactor = glowFactor,
            stealth = stealth
        )

        // 7. Central Deep-Blue Stellar Point (pulses softly in idle & reacts strongly to voice volume)
        drawCentralStellarCore(
            canvas = canvas,
            cx = cx,
            cy = cy,
            r = r,
            corePulseWave = corePulseWave,
            voiceAmp = voiceAmp,
            tapIntensity = tapIntensity,
            stellarBlue = stellarBlue,
            stellarCore = stellarCore,
            cyan = cyan,
            glowFactor = glowFactor,
            stealth = stealth
        )

        canvas.restore()

        // 8. Expanding purple-cyan shockwave wave on tap
        if (hasTapBurst) {
            val ease = 1f - (1f - tapP).pow(2.15f)
            val fade = (1f - tapP).pow(1.35f)
            waveRingPaint.strokeWidth = max(1.8f, minDim * 0.017f * (1f - 0.55f * tapP))
            waveRingPaint.color = withColorAlpha(
                lerpRgb(violet, magenta, 0.55f),
                (235f * fade).toInt().coerceIn(0, 255)
            )
            canvas.drawCircle(cx, cy, r * (0.48f + 0.94f * ease), waveRingPaint)

            waveRingPaint.strokeWidth = max(1.1f, minDim * 0.0085f)
            waveRingPaint.color = withColorAlpha(cyan, (215f * fade).toInt().coerceIn(0, 255))
            canvas.drawCircle(cx, cy, r * (0.42f + 0.78f * ease), waveRingPaint)
        }

        // 9. Discreet Battery Telemetry Arc
        if (state.isCharging || state.batteryLevelPercent <= 15) {
            val arcR = coreR * 1.09f
            workRect.set(cx - arcR, cy - arcR, cx + arcR, cy + arcR)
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
            canvas.drawArc(workRect, 90f - sweepDeg * 0.5f, sweepDeg, false, batteryArcPaint)
        }
    }

    private fun drawSpiralArms(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        r: Float,
        primarySpinDeg: Float,
        secondarySpinDeg: Float,
        violet: Int,
        magenta: Int,
        cyan: Int,
        pulse: Float,
        tapIntensity: Float,
        glowFactor: Float,
        stealth: Boolean
    ) {
        val armCount = 10
        val brightAlpha = StealthVisualPalette.scaleAlpha(
            ((145f + 42f * pulse + 75f * tapIntensity) * glowFactor).toInt().coerceIn(45, 245),
            stealth
        )
        val glowAlpha = StealthVisualPalette.scaleAlpha(
            ((82f + 26f * pulse + 55f * tapIntensity) * glowFactor).toInt().coerceIn(24, 190),
            stealth
        )

        // Primary outer sweeping nebula arms (violet -> magenta with luminous white-magenta crests)
        canvas.save()
        canvas.rotate(primarySpinDeg, cx, cy)
        for (i in 0 until armCount) {
            val baseAngle = (i * (2.0 * PI) / armCount).toFloat()
            val reach = if (i % 2 == 0) 1.24f else 1.10f
            val twist = if (i % 2 == 0) 0.96f else 0.78f
            buildSpiralFilamentPath(
                cx = cx,
                cy = cy,
                startR = r * 0.49f,
                endR = r * reach,
                startAngle = baseAngle,
                sweepRad = twist
            )
            val armColor = when {
                i % 3 == 0 -> lerpRgb(violet, magenta, 0.72f)
                i % 3 == 1 -> violet
                else -> magenta
            }
            spiralArmGlowPaint.strokeWidth = max(2.4f, r * (if (i % 2 == 0) 0.115f else 0.085f))
            spiralArmGlowPaint.color = withColorAlpha(armColor, glowAlpha)
            canvas.drawPath(armPath, spiralArmGlowPaint)

            spiralArmCorePaint.strokeWidth = max(1.0f, r * (if (i % 2 == 0) 0.032f else 0.022f))
            spiralArmCorePaint.color = withColorAlpha(
                lerpRgb(armColor, Color.WHITE, 0.45f),
                brightAlpha
            )
            canvas.drawPath(armPath, spiralArmCorePaint)
        }
        canvas.restore()

        // Secondary differential-speed wispy cyan & magenta inner-to-outer filaments
        canvas.save()
        canvas.rotate(secondarySpinDeg, cx, cy)
        val wispCount = 8
        for (i in 0 until wispCount) {
            val baseAngle = (i * (2.0 * PI) / wispCount + 0.24).toFloat()
            buildSpiralFilamentPath(
                cx = cx,
                cy = cy,
                startR = r * 0.47f,
                endR = r * (if (i % 2 == 0) 1.12f else 0.96f),
                startAngle = baseAngle,
                sweepRad = 0.84f
            )
            val wispColor = if (i % 2 == 0) cyan else magenta
            spiralArmGlowPaint.strokeWidth = max(1.6f, r * 0.062f)
            spiralArmGlowPaint.color = withColorAlpha(wispColor, (glowAlpha * 0.82f).toInt())
            canvas.drawPath(armPath, spiralArmGlowPaint)

            spiralArmCorePaint.strokeWidth = max(0.8f, r * 0.018f)
            spiralArmCorePaint.color = withColorAlpha(
                lerpRgb(wispColor, Color.WHITE, 0.38f),
                (brightAlpha * 0.90f).toInt()
            )
            canvas.drawPath(armPath, spiralArmCorePaint)
        }
        canvas.restore()
    }

    private fun buildSpiralFilamentPath(
        cx: Float,
        cy: Float,
        startR: Float,
        endR: Float,
        startAngle: Float,
        sweepRad: Float
    ) {
        val a0 = startAngle
        val a1 = startAngle + sweepRad * 0.34f
        val a2 = startAngle + sweepRad * 0.68f
        val a3 = startAngle + sweepRad

        val r0 = startR
        val r1 = startR + (endR - startR) * 0.28f
        val r2 = startR + (endR - startR) * 0.64f
        val r3 = endR

        armPath.reset()
        armPath.moveTo(cx + cos(a0) * r0, cy + sin(a0) * r0)
        armPath.cubicTo(
            cx + cos(a1) * r1, cy + sin(a1) * r1,
            cx + cos(a2) * r2, cy + sin(a2) * r2,
            cx + cos(a3) * r3, cy + sin(a3) * r3
        )
    }

    private fun drawVortexTorus(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        r: Float,
        primarySpinDeg: Float,
        secondarySpinDeg: Float,
        pulse: Float,
        tapIntensity: Float,
        voiceAmp: Float,
        glowFactor: Float,
        stealth: Boolean
    ) {
        val ringR = r * 0.56f
        val baseRingAlpha = StealthVisualPalette.scaleAlpha(
            ((190f + 35f * pulse + 45f * tapIntensity) * glowFactor).toInt().coerceIn(75, 250),
            stealth
        )
        val highlightAlpha = StealthVisualPalette.scaleAlpha(
            ((165f + 45f * pulse + 35f * voiceAmp + 65f * tapIntensity) * glowFactor)
                .toInt()
                .coerceIn(55, 255),
            stealth
        )

        sweepMatrix.setRotate(primarySpinDeg, cx, cy)
        torusBaseSweepShader?.setLocalMatrix(sweepMatrix)
        torusGlowPaint.shader = torusBaseSweepShader
        torusGlowPaint.strokeWidth = max(3.5f, r * 0.165f)
        torusGlowPaint.alpha = (baseRingAlpha * 0.72f).toInt().coerceIn(40, 230)
        canvas.drawCircle(cx, cy, ringR, torusGlowPaint)

        torusGlowPaint.strokeWidth = max(2.2f, r * 0.088f)
        torusGlowPaint.alpha = baseRingAlpha
        canvas.drawCircle(cx, cy, r * 0.525f, torusGlowPaint)

        sweepMatrix.setRotate(secondarySpinDeg * 1.15f, cx, cy)
        torusHighlightSweepShader?.setLocalMatrix(sweepMatrix)
        torusGlowPaint.shader = torusHighlightSweepShader
        torusGlowPaint.strokeWidth = max(1.4f, r * 0.042f)
        torusGlowPaint.alpha = highlightAlpha
        canvas.drawCircle(cx, cy, r * 0.49f, torusGlowPaint)

        torusGlowPaint.strokeWidth = max(1.2f, r * 0.030f)
        torusGlowPaint.alpha = (highlightAlpha * 0.85f).toInt()
        canvas.drawCircle(cx, cy, r * 0.585f, torusGlowPaint)
        torusGlowPaint.shader = null
    }

    private fun drawInnerCavitySwirls(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        r: Float,
        innerSwirlDeg: Float,
        violet: Int,
        cyan: Int,
        stellarBlue: Int,
        pulse: Float,
        voiceAmp: Float,
        tapIntensity: Float,
        stealth: Boolean
    ) {
        val arcAlpha = StealthVisualPalette.scaleAlpha(
            (110 + (45 * pulse).toInt() + (45 * voiceAmp).toInt() + (75 * tapIntensity).toInt())
                .coerceIn(35, 235),
            stealth
        )
        innerSwirlPaint.strokeWidth = max(0.8f, r * 0.011f)
        for (idx in innerArcs.indices) {
            val arc = innerArcs[idx]
            val arcR = r * arc.radiusRatio
            workRect.set(cx - arcR, cy - arcR, cx + arcR, cy + arcR)
            val color = if (arc.useCyan) lerpRgb(cyan, stellarBlue, 0.35f) else violet
            innerSwirlPaint.color = withColorAlpha(color, arcAlpha)
            val start = (arc.startDeg + innerSwirlDeg * arc.speedMul) % 360f
            canvas.drawArc(workRect, start, arc.sweepDeg, false, innerSwirlPaint)
        }
    }

    private fun drawCosmicSparks(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        r: Float,
        primarySpinDeg: Float,
        innerSwirlDeg: Float,
        elapsedMs: Float,
        magenta: Int,
        cyan: Int,
        stellarCore: Int,
        tapIntensity: Float,
        glowFactor: Float,
        stealth: Boolean
    ) {
        val tSec = elapsedMs / 1000f
        val spinRad = Math.toRadians(primarySpinDeg.toDouble()).toFloat()
        val innerRad = Math.toRadians(innerSwirlDeg.toDouble()).toFloat()

        for (i in cosmicSeeds.indices) {
            val seed = cosmicSeeds[i]
            val progress = (seed.phase + tSec * 0.24f * seed.speedFactor) % 1f
            val fade = sin(progress * PI.toFloat()).coerceIn(0.18f, 1f)
            val alpha = StealthVisualPalette.scaleAlpha(
                ((195f * fade + 60f * tapIntensity) * glowFactor).toInt().coerceIn(18, 250),
                stealth
            )
            if (alpha <= 5) continue

            if (seed.kind == 2) {
                val ang = seed.angleRad + innerRad * seed.speedFactor
                val dist = r * seed.radialRatio
                val px = cx + cos(ang) * dist
                val py = cy + sin(ang) * dist
                sparkFillPaint.color = withColorAlpha(stellarCore, (alpha * 0.62f).toInt())
                canvas.drawCircle(px, py, max(0.8f, r * 0.011f * seed.radiusScale), sparkFillPaint)
            } else if (seed.kind == 0) {
                // Elongated cyan energy streak aligned along tangent of spiral arm
                val radial = r * (seed.radialRatio + progress * 0.12f)
                val ang = seed.angleRad + spinRad * seed.speedFactor + progress * 0.30f
                val px = cx + cos(ang) * radial
                val py = cy + sin(ang) * radial
                val tangent = ang + 1.24f // tilted slightly outward along spiral flow
                val halfLen = r * seed.lengthRatio * (0.85f + 0.45f * tapIntensity)
                val dx = cos(tangent) * halfLen
                val dy = sin(tangent) * halfLen

                streakPaint.strokeWidth = max(1.1f, r * 0.022f * seed.radiusScale)
                streakPaint.color = withColorAlpha(cyan, alpha)
                canvas.drawLine(px - dx, py - dy, px + dx, py + dy, streakPaint)
            } else {
                // Magenta plasma droplet orb
                val radial = r * (seed.radialRatio + progress * 0.10f)
                val ang = seed.angleRad + spinRad * seed.speedFactor + progress * 0.25f
                val px = cx + cos(ang) * radial
                val py = cy + sin(ang) * radial
                val dotR = max(1.1f, r * 0.020f * seed.radiusScale)
                sparkFillPaint.color = withColorAlpha(magenta, alpha)
                canvas.drawCircle(px, py, dotR, sparkFillPaint)
            }
        }
    }

    private fun drawCentralStellarCore(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        r: Float,
        corePulseWave: Float,
        voiceAmp: Float,
        tapIntensity: Float,
        stellarBlue: Int,
        stellarCore: Int,
        cyan: Int,
        glowFactor: Float,
        stealth: Boolean
    ) {
        val coreScale = 1f + 0.16f * corePulseWave + 0.68f * voiceAmp + 0.32f * tapIntensity
        val coreR = r * 0.28f * coreScale

        canvas.save()
        canvas.scale(coreScale, coreScale, cx, cy)
        stellarCorePaint.shader = stellarCoreShader
        stellarCorePaint.alpha = StealthVisualPalette.scaleAlpha(
            ((205f + 40f * corePulseWave + 50f * voiceAmp + 45f * tapIntensity) * glowFactor)
                .toInt()
                .coerceIn(70, 255),
            stealth
        )
        canvas.drawCircle(cx, cy, r * 0.30f, stellarCorePaint)
        stellarCorePaint.shader = null
        canvas.restore()

        // Bright pinpoint star core in the exact center
        val starR = max(2.2f, r * (0.048f + 0.020f * corePulseWave + 0.048f * voiceAmp + 0.028f * tapIntensity))
        sparkFillPaint.color = withColorAlpha(
            lerpRgb(stellarBlue, cyan, 0.45f),
            StealthVisualPalette.scaleAlpha(215, stealth)
        )
        canvas.drawCircle(cx, cy, starR * 1.65f, sparkFillPaint)

        sparkFillPaint.color = withColorAlpha(
            stellarCore,
            StealthVisualPalette.scaleAlpha(250, stealth)
        )
        canvas.drawCircle(cx, cy, starR, sparkFillPaint)
        if (coreR > 0f && voiceAmp > 0.08f) {
            waveRingPaint.strokeWidth = max(1.0f, r * 0.012f)
            waveRingPaint.color = withColorAlpha(cyan, (150f * voiceAmp).toInt().coerceIn(0, 200))
            canvas.drawCircle(cx, cy, coreR * 0.86f, waveRingPaint)
        }
    }
}
