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
import kotlin.math.pow
import kotlin.math.sin

/**
 * Procedural gravitational-funnel renderer for the built-in SINGULARIDADE ABISSAL core skin.
 * Renders (without the 3 orbital spheres) a tilted 3D black-hole funnel with an absolute-black
 * (#000000) elliptical event horizon, incandescent white-gold (#FFF3B0 -> #FF9E00) inner throat rim,
 * inward-spiraling copper (#C47A48) cosmic dust waves, and outer cyan-blue (#0096C7 -> #023E8A)
 * nebula arms with pinpoint stars.
 *
 * Supports:
 * - Continuous spiral rotation & inward gravitational suction depth illusion
 * - Touch reaction: gravitational distortion pulse expanding the inner golden ring outward
 * - Voice command reaction: pulses the golden black-hole throat glow proportionally to voiceAmplitude
 * - Automatic pause on onPause() via HilmCoreView's Choreographer simulation clock
 */
internal class SingularidadeAbissalCoreRenderer : CoreRepresentationRenderer {
    override val rendererId: String = CoreRendererIds.SINGULARIDADE_ABISSAL_ENTITY
    override val usesOrbitalSystem: Boolean = false

    private data class AbyssalStarSeed(
        val angleRad: Float,
        val radialRatio: Float,
        val twinkleSpeed: Float,
        val phase: Float,
        val sizeScale: Float,
        val tintKind: Int // 0 = white-blue, 1 = cyan, 2 = warm gold, 3 = distant ember red-gold
    )

    private data class SuctionMoteSeed(
        val angleOffset: Float,
        val speed: Float,
        val phase: Float,
        val sizeScale: Float,
        val isBlueArm: Boolean
    )

    private val backgroundStars = List(34) { i ->
        AbyssalStarSeed(
            angleRad = i * 2.3999632f,
            radialRatio = 0.56f + ((i * 7) % 12) * 0.062f,
            twinkleSpeed = 1.1f + (i % 5) * 0.45f,
            phase = (i * 0.19f) % 1f,
            sizeScale = 0.55f + (i % 4) * 0.25f,
            tintKind = when {
                i % 9 == 0 -> 3
                i % 3 == 0 -> 1
                i % 3 == 1 -> 2
                else -> 0
            }
        )
    }

    private val suctionMotes = List(26) { i ->
        SuctionMoteSeed(
            angleOffset = i * 2.3999632f,
            speed = 0.18f + (i % 5) * 0.045f,
            phase = (i * 0.131f) % 1f,
            sizeScale = 0.65f + (i % 4) * 0.22f,
            isBlueArm = i % 3 == 0
        )
    }

    private val spiralPath = Path()
    private val ellipseRect = RectF()
    private val throatRect = RectF()
    private val distortionRect = RectF()
    private val sweepMatrix = Matrix()

    private val outerAuraPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val nebulaArmGlowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val nebulaArmCorePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val funnelWallPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val funnelRibPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
    }
    private val rimGlowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
    }
    private val horizonFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val starPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val waveStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
    }
    private val batteryArcPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }

    private var cachedCx = -1f
    private var cachedCy = -1f
    private var cachedR = -1f
    private var cachedAmber = 0
    private var cachedCopper = 0
    private var cachedCyan = 0
    private var cachedDeepBlue = 0

    private var outerCosmosAuraShader: RadialGradient? = null
    private var goldThroatGlowShader: RadialGradient? = null
    private var rimSweepShader: SweepGradient? = null
    private var funnelWallSweepShader: SweepGradient? = null

    private var lastElapsedMs = -1f
    private var outerSpinDeg = 0f
    private var innerSpinDeg = 0f
    private var suctionPhase = 0f

    override fun onSizeChanged(w: Int, h: Int, coreRect: RectF, currentSpec: CoreSkinSpec) {
        cachedR = -1f
    }

    override fun onSpecChanged(spec: CoreSkinSpec, coreRect: RectF) {
        cachedAmber = 0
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
        rimHighlight: Int,
        rimAmber: Int,
        copperDust: Int,
        nebulaCyan: Int,
        nebulaDeepBlue: Int
    ) {
        if (cachedCx == cx &&
            cachedCy == cy &&
            cachedR == r &&
            cachedAmber == rimAmber &&
            cachedCopper == copperDust &&
            cachedCyan == nebulaCyan &&
            cachedDeepBlue == nebulaDeepBlue
        ) {
            return
        }
        cachedCx = cx
        cachedCy = cy
        cachedR = r
        cachedAmber = rimAmber
        cachedCopper = copperDust
        cachedCyan = nebulaCyan
        cachedDeepBlue = nebulaDeepBlue

        outerCosmosAuraShader = RadialGradient(
            cx,
            cy,
            max(1f, r * 1.48f),
            intArrayOf(
                Color.TRANSPARENT,
                withColorAlpha(copperDust, 145),
                withColorAlpha(nebulaCyan, 130),
                withColorAlpha(nebulaDeepBlue, 110),
                Color.TRANSPARENT
            ),
            floatArrayOf(0.28f, 0.48f, 0.68f, 0.86f, 1f),
            Shader.TileMode.CLAMP
        )

        goldThroatGlowShader = RadialGradient(
            cx,
            cy,
            max(1f, r * 0.78f),
            intArrayOf(
                Color.TRANSPARENT,
                withColorAlpha(rimAmber, 190),
                withColorAlpha(copperDust, 135),
                Color.TRANSPARENT
            ),
            floatArrayOf(0.26f, 0.54f, 0.76f, 1f),
            Shader.TileMode.CLAMP
        )

        // Asymmetric incandescent rim highlight (blazing brightest on lower-left lip like reference)
        rimSweepShader = SweepGradient(
            cx,
            cy,
            intArrayOf(
                rimAmber,
                lerpRgb(rimAmber, rimHighlight, 0.55f),
                rimHighlight,
                Color.WHITE,
                rimHighlight,
                rimAmber,
                lerpRgb(rimAmber, copperDust, 0.35f),
                rimAmber
            ),
            floatArrayOf(0f, 0.16f, 0.30f, 0.42f, 0.54f, 0.70f, 0.85f, 1f)
        )

        funnelWallSweepShader = SweepGradient(
            cx,
            cy,
            intArrayOf(
                withColorAlpha(copperDust, 165),
                withColorAlpha(rimAmber, 185),
                withColorAlpha(rimHighlight, 175),
                withColorAlpha(copperDust, 140),
                withColorAlpha(nebulaDeepBlue, 130),
                withColorAlpha(copperDust, 165)
            ),
            floatArrayOf(0f, 0.22f, 0.40f, 0.58f, 0.80f, 1f)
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
        val cfg = spec.singularidadeAbissalBodyOrDefault()

        val horizonColor = if (stealth) Color.BLACK else cfg.horizonColor
        val rimHighlight = when {
            stealth -> StealthVisualPalette.COLOR_STEALTH_CYAN_SOFT
            state.customAccentEnabled -> lerpRgb(state.customPrimaryColor, Color.WHITE, 0.72f)
            else -> cfg.rimHighlightColor
        }
        val rimAmber = when {
            stealth -> StealthVisualPalette.COLOR_STEALTH_CYAN
            state.customAccentEnabled -> state.customPrimaryColor
            else -> cfg.rimAmberColor
        }
        val copperDust = when {
            stealth -> StealthVisualPalette.COLOR_STEALTH_CYAN_DIM
            state.customAccentEnabled -> lerpRgb(state.customPrimaryColor, Color.BLACK, 0.28f)
            else -> cfg.copperDustColor
        }
        val nebulaCyan = when {
            stealth -> StealthVisualPalette.COLOR_STEALTH_CYAN
            state.customAccentEnabled -> state.customSecondaryColor
            else -> cfg.nebulaCyanColor
        }
        val nebulaDeepBlue = when {
            stealth -> StealthVisualPalette.COLOR_STEALTH_CYAN_DIM
            state.customAccentEnabled -> lerpRgb(state.customSecondaryColor, Color.BLACK, 0.45f)
            else -> cfg.nebulaDeepBlueColor
        }

        val r = coreR * 0.94f
        ensureShaders(cx, cy, r, rimHighlight, rimAmber, copperDust, nebulaCyan, nebulaDeepBlue)

        // Tap reaction: gravitational distortion pulse expanding inner golden ring outward + subtle spin surge
        val tapElapsed = state.tapBurstElapsedMs
        val tapDurationMs = 860f
        val hasTapBurst = !staticFrame && tapElapsed >= 0f && tapElapsed < tapDurationMs
        val tapP = if (hasTapBurst) (tapElapsed / tapDurationMs).coerceIn(0f, 1f) else 0f
        val tapWave = if (hasTapBurst) sin(tapP * PI.toFloat()).pow(0.68f) else 0f
        val spinBoost = 1f + 2.4f * tapWave

        if (!staticFrame) {
            if (lastElapsedMs < 0f || elapsedMs < lastElapsedMs) {
                lastElapsedMs = elapsedMs
            } else {
                val deltaMs = (elapsedMs - lastElapsedMs).coerceIn(0f, 100f)
                lastElapsedMs = elapsedMs
                val baseDegPerMs = 360f / max(2200f, cfg.rotationPeriodMs)
                outerSpinDeg = (outerSpinDeg + deltaMs * baseDegPerMs * spinBoost) % 360f
                innerSpinDeg = (innerSpinDeg + deltaMs * baseDegPerMs * 1.65f * spinBoost) % 360f
                val suctionSpeed = 1f / max(1500f, cfg.suctionCyclePeriodMs)
                suctionPhase = (suctionPhase + deltaMs * suctionSpeed * (1f + 1.4f * tapWave)) % 1f
            }
        }

        val stealthMul = if (stealth) StealthVisualPalette.GLOW_INTENSITY_FACTOR else 1f
        val glowFactor = spec.glowIntensity * state.customGlowFactor * stealthMul
        val voiceAmp = if (stealth) 0f else state.voiceAmplitude.coerceIn(0f, 1f)
        val tSec = elapsedMs / 1000f

        val breathScale = 1f + spec.breathScaleAmp * pulse + 0.020f * voiceAmp + 0.030f * tapWave
        val pressScale = if (state.isPressed && !hasTapBurst) 0.96f else 1f

        // 1. Outer deep-space nebula glow
        val auraAlpha = ((145f + 42f * pulse + 45f * voiceAmp + 65f * tapWave) * glowFactor)
            .toInt()
            .coerceIn(0, 240)
        if (auraAlpha > 3) {
            outerAuraPaint.shader = outerCosmosAuraShader
            outerAuraPaint.alpha = auraAlpha
            canvas.drawCircle(cx, cy, r * (1.38f + 0.07f * tapWave), outerAuraPaint)
            outerAuraPaint.shader = null
        }

        canvas.save()
        canvas.scale(breathScale * pressScale, breathScale * pressScale, cx, cy)

        // 2. Outer Cosmic Blue Nebula Arms (#0096C7 -> #023E8A) & Copper Accretion Spiral Dust (#C47A48)
        drawOuterNebulaAndDustWaves(
            canvas = canvas,
            cx = cx,
            cy = cy,
            r = r,
            outerSpinDeg = outerSpinDeg,
            suctionPhase = suctionPhase,
            rimHighlight = rimHighlight,
            rimAmber = rimAmber,
            copperDust = copperDust,
            nebulaCyan = nebulaCyan,
            nebulaDeepBlue = nebulaDeepBlue,
            pulse = pulse,
            voiceAmp = voiceAmp,
            tapWave = tapWave,
            glowFactor = glowFactor,
            stealth = stealth
        )

        // 3. Pinpoint Cosmic Stars & Inward-Pulled Suction Motes
        drawCosmicStarsAndSuctionMotes(
            canvas = canvas,
            cx = cx,
            cy = cy,
            r = r,
            tSec = tSec,
            outerSpinDeg = outerSpinDeg,
            suctionPhase = suctionPhase,
            rimHighlight = rimHighlight,
            copperDust = copperDust,
            nebulaCyan = nebulaCyan,
            tapWave = tapWave,
            glowFactor = glowFactor,
            stealth = stealth
        )

        // 4. Tilted 3D Gravitational Funnel Throat, Concentric Suction Ribs & Absolute-Black Event Horizon (#000000)
        drawGravitationalFunnelAndHorizon(
            canvas = canvas,
            cx = cx,
            cy = cy,
            r = r,
            innerSpinDeg = innerSpinDeg,
            suctionPhase = suctionPhase,
            horizonColor = horizonColor,
            rimHighlight = rimHighlight,
            rimAmber = rimAmber,
            copperDust = copperDust,
            nebulaDeepBlue = nebulaDeepBlue,
            pulse = pulse,
            voiceAmp = voiceAmp,
            tapWave = tapWave,
            glowFactor = glowFactor,
            stealth = stealth
        )

        canvas.restore()

        // 5. Gravitational Distortion Pulse Wave on Tap (expands the golden inner ring outward)
        if (hasTapBurst) {
            val ease = 1f - (1f - tapP).pow(2.1f)
            val fade = (1f - tapP).pow(1.30f)
            val ringRx = r * (0.44f + 0.96f * ease)
            val ringRy = ringRx * (0.76f + 0.22f * ease)

            canvas.save()
            canvas.rotate(-14f, cx, cy)
            distortionRect.set(cx - ringRx, cy - ringRy, cx + ringRx, cy + ringRy)

            waveStrokePaint.strokeWidth = max(2.0f, minDim * 0.018f * (1f - 0.52f * tapP))
            waveStrokePaint.color = withColorAlpha(
                lerpRgb(rimAmber, rimHighlight, 0.45f),
                (235f * fade).toInt().coerceIn(0, 255)
            )
            canvas.drawOval(distortionRect, waveStrokePaint)

            val outerWaveRx = ringRx * 0.84f
            val outerWaveRy = ringRy * 0.84f
            distortionRect.set(cx - outerWaveRx, cy - outerWaveRy, cx + outerWaveRx, cy + outerWaveRy)
            waveStrokePaint.strokeWidth = max(1.1f, minDim * 0.0085f)
            waveStrokePaint.color = withColorAlpha(nebulaCyan, (205f * fade).toInt().coerceIn(0, 255))
            canvas.drawOval(distortionRect, waveStrokePaint)
            canvas.restore()
        }

        // 6. Discreet Battery Telemetry Arc
        if (state.isCharging || state.batteryLevelPercent <= 15) {
            val arcR = coreR * 1.09f
            ellipseRect.set(cx - arcR, cy - arcR, cx + arcR, cy + arcR)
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
            canvas.drawArc(ellipseRect, 90f - sweepDeg * 0.5f, sweepDeg, false, batteryArcPaint)
        }
    }

    private fun drawOuterNebulaAndDustWaves(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        r: Float,
        outerSpinDeg: Float,
        suctionPhase: Float,
        rimHighlight: Int,
        rimAmber: Int,
        copperDust: Int,
        nebulaCyan: Int,
        nebulaDeepBlue: Int,
        pulse: Float,
        voiceAmp: Float,
        tapWave: Float,
        glowFactor: Float,
        stealth: Boolean
    ) {
        // Soft radial golden accretion glow behind the disk
        outerAuraPaint.shader = goldThroatGlowShader
        outerAuraPaint.alpha = StealthVisualPalette.scaleAlpha(
            ((170f + 35f * pulse + 58f * voiceAmp + 45f * tapWave) * glowFactor).toInt().coerceIn(50, 245),
            stealth
        )
        canvas.drawCircle(cx, cy, r * 0.80f, outerAuraPaint)
        outerAuraPaint.shader = null

        val armGlowAlpha = StealthVisualPalette.scaleAlpha(
            ((118f + 32f * pulse + 38f * tapWave) * glowFactor).toInt().coerceIn(30, 215),
            stealth
        )
        val armCoreAlpha = StealthVisualPalette.scaleAlpha(
            ((165f + 40f * pulse + 55f * tapWave) * glowFactor).toInt().coerceIn(45, 245),
            stealth
        )

        // Outer Cyan-Blue Nebula Arms (#0096C7 -> #023E8A) curving inward
        canvas.save()
        canvas.rotate(outerSpinDeg, cx, cy)
        val blueArmCount = 6
        for (i in 0 until blueArmCount) {
            val phaseShift = (suctionPhase + i * 0.167f) % 1f
            val baseAngle = (i * (2.0 * PI) / blueArmCount + phaseShift * 0.22).toFloat()
            val reach = 1.24f - phaseShift * 0.14f
            buildInwardSpiralPath(
                cx = cx,
                cy = cy,
                outerR = r * reach,
                innerR = r * 0.52f,
                startAngle = baseAngle,
                sweepRad = 1.38f
            )
            val blueTint = if (i % 2 == 0) nebulaCyan else lerpRgb(nebulaCyan, nebulaDeepBlue, 0.55f)
            nebulaArmGlowPaint.strokeWidth = max(3.2f, r * (0.145f - phaseShift * 0.035f))
            nebulaArmGlowPaint.color = withColorAlpha(blueTint, (armGlowAlpha * 0.86f).toInt())
            canvas.drawPath(spiralPath, nebulaArmGlowPaint)

            nebulaArmCorePaint.strokeWidth = max(1.1f, r * 0.026f)
            nebulaArmCorePaint.color = withColorAlpha(
                lerpRgb(nebulaCyan, Color.WHITE, 0.35f),
                (armCoreAlpha * 0.78f).toInt()
            )
            canvas.drawPath(spiralPath, nebulaArmCorePaint)
        }

        // Copper & Golden Cosmic Dust Waves (#C47A48 -> #FF9E00 -> #FFF3B0) pulled inward
        val dustWaveCount = 8
        for (i in 0 until dustWaveCount) {
            val localP = (suctionPhase + i * 0.125f) % 1f
            val fadeIn = sin(localP * PI.toFloat()).coerceIn(0.28f, 1f)
            val baseAngle = (i * (2.0 * PI) / dustWaveCount + 0.38).toFloat()
            val outerR = r * (1.12f - 0.32f * localP)
            val innerR = r * (0.46f - 0.04f * localP)
            buildInwardSpiralPath(
                cx = cx,
                cy = cy,
                outerR = outerR,
                innerR = innerR,
                startAngle = baseAngle,
                sweepRad = 1.55f
            )
            val dustTone = lerpRgb(copperDust, rimAmber, 0.38f + 0.32f * (1f - localP))
            nebulaArmGlowPaint.strokeWidth = max(2.6f, r * 0.11f)
            nebulaArmGlowPaint.color = withColorAlpha(dustTone, (armGlowAlpha * fadeIn).toInt())
            canvas.drawPath(spiralPath, nebulaArmGlowPaint)

            nebulaArmCorePaint.strokeWidth = max(1.0f, r * 0.024f)
            nebulaArmCorePaint.color = withColorAlpha(
                lerpRgb(dustTone, rimHighlight, 0.48f),
                (armCoreAlpha * fadeIn * 0.92f).toInt()
            )
            canvas.drawPath(spiralPath, nebulaArmCorePaint)
        }
        canvas.restore()
    }

    private fun buildInwardSpiralPath(
        cx: Float,
        cy: Float,
        outerR: Float,
        innerR: Float,
        startAngle: Float,
        sweepRad: Float
    ) {
        val a0 = startAngle
        val a1 = startAngle + sweepRad * 0.34f
        val a2 = startAngle + sweepRad * 0.68f
        val a3 = startAngle + sweepRad

        val r0 = outerR
        val r1 = outerR - (outerR - innerR) * 0.34f
        val r2 = outerR - (outerR - innerR) * 0.70f
        val r3 = innerR

        spiralPath.reset()
        spiralPath.moveTo(cx + cos(a0) * r0, cy + sin(a0) * r0)
        spiralPath.cubicTo(
            cx + cos(a1) * r1, cy + sin(a1) * r1,
            cx + cos(a2) * r2, cy + sin(a2) * r2,
            cx + cos(a3) * r3, cy + sin(a3) * r3
        )
    }

    private fun drawCosmicStarsAndSuctionMotes(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        r: Float,
        tSec: Float,
        outerSpinDeg: Float,
        suctionPhase: Float,
        rimHighlight: Int,
        copperDust: Int,
        nebulaCyan: Int,
        tapWave: Float,
        glowFactor: Float,
        stealth: Boolean
    ) {
        val spinRad = Math.toRadians(outerSpinDeg.toDouble()).toFloat()

        // Distant pinpoint stars in the cosmic arms
        for (i in backgroundStars.indices) {
            val s = backgroundStars[i]
            val twinkle = 0.45f + 0.55f * sin(tSec * s.twinkleSpeed + s.phase * 6.283f)
            val ang = s.angleRad + spinRad * 0.35f
            val dist = r * s.radialRatio
            val px = cx + cos(ang) * dist
            val py = cy + sin(ang) * dist
            val starColor = when (s.tintKind) {
                1 -> nebulaCyan
                2 -> rimHighlight
                3 -> if (stealth) nebulaCyan else Color.parseColor("#FF7A59")
                else -> Color.WHITE
            }
            val alpha = StealthVisualPalette.scaleAlpha(
                ((190f * twinkle + 45f * tapWave) * glowFactor).toInt().coerceIn(20, 250),
                stealth
            )
            starPaint.color = withColorAlpha(starColor, alpha)
            canvas.drawCircle(px, py, max(0.8f, r * 0.013f * s.sizeScale), starPaint)
        }

        // Cosmic dust motes spiraling inward into the gravitational funnel
        for (i in suctionMotes.indices) {
            val m = suctionMotes[i]
            val p = (m.phase + suctionPhase * (0.85f + m.speed)) % 1f
            val fade = sin(p * PI.toFloat()).coerceIn(0f, 1f)
            val alpha = StealthVisualPalette.scaleAlpha(
                ((205f * fade + 40f * tapWave) * glowFactor).toInt().coerceIn(0, 245),
                stealth
            )
            if (alpha <= 5) continue

            // p moves 0 -> 1 pulling radially inward from r*1.16 down to r*0.44 while winding angle
            val radial = r * (1.16f - 0.72f * p)
            val ang = m.angleOffset + spinRad + p * 2.15f
            val px = cx + cos(ang) * radial
            val py = cy + sin(ang) * radial
            val moteColor = if (m.isBlueArm) nebulaCyan else lerpRgb(copperDust, rimHighlight, p * 0.75f)
            starPaint.color = withColorAlpha(moteColor, alpha)
            canvas.drawCircle(px, py, max(0.9f, r * 0.015f * m.sizeScale * (1.1f - 0.35f * p)), starPaint)
        }
    }

    private fun drawGravitationalFunnelAndHorizon(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        r: Float,
        innerSpinDeg: Float,
        suctionPhase: Float,
        horizonColor: Int,
        rimHighlight: Int,
        rimAmber: Int,
        copperDust: Int,
        nebulaDeepBlue: Int,
        pulse: Float,
        voiceAmp: Float,
        tapWave: Float,
        glowFactor: Float,
        stealth: Boolean
    ) {
        val rimExpand = 1f + 0.055f * voiceAmp + 0.075f * tapWave
        val rimRx = r * 0.455f * rimExpand
        val rimRy = r * 0.355f * rimExpand

        canvas.save()
        canvas.rotate(-14f, cx, cy)

        // Funnel depth throat: nested contracting tilted ellipses sinking down-right toward #000000 pit
        val depthSteps = 12
        for (step in 0 until depthSteps) {
            val rawFrac = (step.toFloat() / depthSteps)
            val flowFrac = (rawFrac + suctionPhase * 0.14f).coerceIn(0f, 1f)
            val scale = 1f - flowFrac * 0.56f
            val shiftX = r * 0.036f * flowFrac
            val shiftY = r * 0.068f * flowFrac
            val rx = rimRx * scale
            val ry = rimRy * scale

            throatRect.set(cx + shiftX - rx, cy + shiftY - ry, cx + shiftX + rx, cy + shiftY + ry)

            val wallColor = when {
                flowFrac < 0.25f -> lerpRgb(rimAmber, copperDust, flowFrac / 0.25f)
                flowFrac < 0.62f -> lerpRgb(copperDust, nebulaDeepBlue, (flowFrac - 0.25f) / 0.37f * 0.65f)
                else -> lerpRgb(lerpRgb(copperDust, nebulaDeepBlue, 0.65f), horizonColor, (flowFrac - 0.62f) / 0.38f)
            }
            funnelWallPaint.color = withColorAlpha(wallColor, 245)
            canvas.drawOval(throatRect, funnelWallPaint)

            // Fine textured accretion ribs descending into the black abyss
            sweepMatrix.setRotate(innerSpinDeg + step * 18f, cx + shiftX, cy + shiftY)
            funnelWallSweepShader?.setLocalMatrix(sweepMatrix)
            funnelRibPaint.shader = funnelWallSweepShader
            funnelRibPaint.strokeWidth = max(0.8f, r * 0.012f * (1f - flowFrac * 0.45f))
            funnelRibPaint.alpha = StealthVisualPalette.scaleAlpha(
                ((135f * (1f - flowFrac * 0.78f)) + 45f * voiceAmp).toInt().coerceIn(18, 210),
                stealth
            )
            canvas.drawOval(throatRect, funnelRibPaint)
        }
        funnelRibPaint.shader = null

        // Absolute-black central elliptical event horizon (#000000)
        val pitRx = rimRx * 0.45f
        val pitRy = rimRy * 0.43f
        val pitCx = cx + r * 0.036f
        val pitCy = cy + r * 0.068f
        throatRect.set(pitCx - pitRx, pitCy - pitRy, pitCx + pitRx, pitCy + pitRy)
        horizonFillPaint.color = horizonColor
        canvas.drawOval(throatRect, horizonFillPaint)

        // Incandescent white-gold inner rim (#FFF3B0 -> #FF9E00) — pulses brightly on voice command
        throatRect.set(cx - rimRx, cy - rimRy, cx + rimRx, cy + rimRy)
        sweepMatrix.setRotate(innerSpinDeg * 0.28f, cx, cy)
        rimSweepShader?.setLocalMatrix(sweepMatrix)

        val voiceGlowBoost = 1f + 0.75f * voiceAmp + 0.65f * tapWave
        rimGlowPaint.shader = rimSweepShader
        rimGlowPaint.strokeWidth = max(2.6f, r * (0.065f + 0.042f * voiceAmp + 0.025f * tapWave))
        rimGlowPaint.alpha = StealthVisualPalette.scaleAlpha(
            ((155f + 40f * pulse) * glowFactor * voiceGlowBoost).toInt().coerceIn(70, 240),
            stealth
        )
        canvas.drawOval(throatRect, rimGlowPaint)

        // Crisp blazing white-gold photon ring edge
        rimGlowPaint.strokeWidth = max(1.4f, r * (0.024f + 0.016f * voiceAmp))
        rimGlowPaint.alpha = StealthVisualPalette.scaleAlpha(
            ((220f + 35f * pulse + 40f * voiceAmp + 45f * tapWave)).toInt().coerceIn(110, 255),
            stealth
        )
        canvas.drawOval(throatRect, rimGlowPaint)
        rimGlowPaint.shader = null

        canvas.restore()
    }
}
