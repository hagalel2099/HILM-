package com.nossouniverso.launcher.ui.views

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PointF
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import com.nossouniverso.launcher.model.CoreRendererIds
import com.nossouniverso.launcher.model.CoreSkinSpec
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

/**
 * Procedural living renderer for the built-in DRAGÃO BEBÊ DE PLASMA core skin.
 * Renders the obsidian-scaled baby dragon (without the 3 orbital spheres) with cyan (#00F5D4)
 * and violet (#9D4EDD) plasma fissures, translucent energized wings, blinking cyan eyes,
 * and an unstable rotating-discharge plasma sphere cradled between its claws.
 *
 * Supports:
 * - Low-battery (<20%, non-charging) slowed wing beat & dimmed plasma veins
 * - Tap reaction: wide wing spread, purple-cyan flash, and plasma sphere overcharge
 * - Voice command reaction: plasma sphere & scale veins pulse proportionally to voiceAmplitude
 * - Automatic pause on onPause() via HilmCoreView's Choreographer simulation clock
 */
internal class DragaoPlasmaCoreRenderer : CoreRepresentationRenderer {
    override val rendererId: String = CoreRendererIds.DRAGAO_PLASMA_ENTITY
    override val usesOrbitalSystem: Boolean = false

    private data class SparkSeed(
        val angleRad: Float,
        val radialBase: Float,
        val radialSpan: Float,
        val speed: Float,
        val phase: Float,
        val sizeScale: Float,
        val useViolet: Boolean
    )

    private val ambientSparks = List(18) { i ->
        SparkSeed(
            angleRad = (i * 2.3999632f),
            radialBase = 0.72f + (i % 4) * 0.10f,
            radialSpan = 0.24f + (i % 3) * 0.08f,
            speed = 0.30f + (i % 5) * 0.07f,
            phase = (i * 0.143f) % 1f,
            sizeScale = 0.65f + (i % 4) * 0.22f,
            useViolet = i % 2 == 1
        )
    }

    private val workPath = Path()
    private val wingMembranePath = Path()
    private val wingVeinsPath = Path()
    private val wingBonePath = Path()
    private val scaleVeinsPath = Path()
    private val tailPath = Path()
    private val arcPath = Path()
    private val smilePath = Path()
    private val workRect = RectF()
    private val eyeRect = RectF()

    private val auraPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val flashRingPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
    }
    private val wingMembranePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val wingRimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val bodyFillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val facetFillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val bodyStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val veinGlowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val veinCorePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val eyePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val orbGlowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val orbShellPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val orbArcPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val sparkPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val batteryArcPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }

    private var cachedCx: Float = -1f
    private var cachedCy: Float = -1f
    private var cachedRadius: Float = -1f
    private var cachedScaleDark: Int = 0
    private var cachedScaleMid: Int = 0
    private var cachedCyan: Int = 0
    private var cachedViolet: Int = 0

    private var ambientAuraShader: RadialGradient? = null
    private var obsidianBodyShader: RadialGradient? = null
    private var bellyPlateShader: LinearGradient? = null
    private var wingMembraneShaderLeft: LinearGradient? = null
    private var wingMembraneShaderRight: LinearGradient? = null
    private var plasmaOrbHaloShader: RadialGradient? = null
    private var plasmaOrbCoreShader: RadialGradient? = null
    private var eyeIrisShader: RadialGradient? = null

    private var lastElapsedMs: Float = -1f
    private var wingPhaseRad: Float = 0f

    override fun onSizeChanged(w: Int, h: Int, coreRect: RectF, currentSpec: CoreSkinSpec) {
        cachedRadius = -1f
    }

    override fun onSpecChanged(spec: CoreSkinSpec, coreRect: RectF) {
        cachedCyan = 0
        lastElapsedMs = -1f
    }

    override fun getTelemetryAnchor(cx: Float, cy: Float, coreRect: RectF, outPoint: PointF) {
        val coreR = coreRect.width() * 0.50f
        outPoint.set(cx + coreR * 0.72f, cy + coreR * 0.74f)
    }

    override fun getOrbitExclusionRadius(coreRect: RectF): Float {
        return coreRect.width() * 0.52f
    }

    private fun ensureShaders(
        cx: Float,
        cy: Float,
        r: Float,
        scaleDark: Int,
        scaleMid: Int,
        scaleHighlight: Int,
        cyan: Int,
        violet: Int
    ) {
        if (cachedCx == cx &&
            cachedCy == cy &&
            cachedRadius == r &&
            cachedScaleDark == scaleDark &&
            cachedScaleMid == scaleMid &&
            cachedCyan == cyan &&
            cachedViolet == violet
        ) {
            return
        }
        cachedCx = cx
        cachedCy = cy
        cachedRadius = r
        cachedScaleDark = scaleDark
        cachedScaleMid = scaleMid
        cachedCyan = cyan
        cachedViolet = violet

        ambientAuraShader = RadialGradient(
            cx,
            cy + r * 0.04f,
            max(1f, r * 1.46f),
            intArrayOf(
                withColorAlpha(cyan, 165),
                withColorAlpha(violet, 145),
                withColorAlpha(violet, 48),
                Color.TRANSPARENT
            ),
            floatArrayOf(0.18f, 0.52f, 0.80f, 1f),
            Shader.TileMode.CLAMP
        )

        obsidianBodyShader = RadialGradient(
            cx - r * 0.14f,
            cy - r * 0.24f,
            max(1f, r * 0.92f),
            intArrayOf(
                scaleHighlight,
                scaleMid,
                scaleDark
            ),
            floatArrayOf(0f, 0.45f, 1f),
            Shader.TileMode.CLAMP
        )

        bellyPlateShader = LinearGradient(
            cx,
            cy + r * 0.02f,
            cx,
            cy + r * 0.65f,
            intArrayOf(
                lerpRgb(scaleMid, cyan, 0.34f),
                lerpRgb(scaleMid, violet, 0.18f),
                scaleDark
            ),
            floatArrayOf(0f, 0.55f, 1f),
            Shader.TileMode.CLAMP
        )

        wingMembraneShaderLeft = LinearGradient(
            0f,
            0f,
            -r * 0.90f,
            r * 0.22f,
            intArrayOf(
                withColorAlpha(cyan, 170),
                withColorAlpha(violet, 175),
                withColorAlpha(scaleDark, 210)
            ),
            floatArrayOf(0f, 0.55f, 1f),
            Shader.TileMode.CLAMP
        )
        wingMembraneShaderRight = LinearGradient(
            0f,
            0f,
            r * 0.90f,
            r * 0.22f,
            intArrayOf(
                withColorAlpha(cyan, 170),
                withColorAlpha(violet, 175),
                withColorAlpha(scaleDark, 210)
            ),
            floatArrayOf(0f, 0.55f, 1f),
            Shader.TileMode.CLAMP
        )

        val orbCx = cx - r * 0.03f
        val orbCy = cy + r * 0.22f
        val orbR = r * 0.23f
        plasmaOrbHaloShader = RadialGradient(
            orbCx,
            orbCy,
            max(1f, orbR * 2.15f),
            intArrayOf(
                withColorAlpha(Color.WHITE, 235),
                withColorAlpha(cyan, 185),
                withColorAlpha(violet, 120),
                Color.TRANSPARENT
            ),
            floatArrayOf(0f, 0.34f, 0.68f, 1f),
            Shader.TileMode.CLAMP
        )

        plasmaOrbCoreShader = RadialGradient(
            orbCx - orbR * 0.20f,
            orbCy - orbR * 0.20f,
            max(1f, orbR),
            intArrayOf(
                Color.WHITE,
                cyan,
                violet,
                withColorAlpha(lerpRgb(violet, scaleDark, 0.35f), 230)
            ),
            floatArrayOf(0f, 0.36f, 0.76f, 1f),
            Shader.TileMode.CLAMP
        )

        eyeIrisShader = RadialGradient(
            0f,
            r * 0.02f,
            max(1f, r * 0.14f),
            intArrayOf(
                Color.parseColor("#E0FFFA"),
                cyan,
                lerpRgb(cyan, violet, 0.42f),
                Color.parseColor("#082026")
            ),
            floatArrayOf(0f, 0.45f, 0.78f, 1f),
            Shader.TileMode.CLAMP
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
        val cfg = spec.dragaoPlasmaBodyOrDefault()

        val scaleDark = if (stealth) Color.BLACK else cfg.scaleDarkColor
        val scaleMid = if (stealth) Color.parseColor("#07131A") else cfg.scaleMidColor
        val scaleHighlight = if (stealth) StealthVisualPalette.COLOR_STEALTH_CYAN_DIM else cfg.scaleHighlightColor
        val cyan = when {
            stealth -> StealthVisualPalette.COLOR_STEALTH_CYAN
            state.customAccentEnabled -> state.customPrimaryColor
            else -> cfg.plasmaCyanColor
        }
        val violet = when {
            stealth -> StealthVisualPalette.COLOR_STEALTH_CYAN_DIM
            state.customAccentEnabled -> state.customSecondaryColor
            else -> cfg.plasmaVioletColor
        }
        val eyeCyan = if (stealth) StealthVisualPalette.COLOR_STEALTH_CYAN else cfg.eyeCyanColor

        val r = coreR * 0.90f
        ensureShaders(cx, cy, r, scaleDark, scaleMid, scaleHighlight, cyan, violet)

        // Low-battery (<20% & not charging) reduces wing rhythm & plasma vein brightness
        val isLowBattery = state.batteryLevelPercent < 20 && !state.isCharging
        val wingSpeedFactor = if (isLowBattery) 0.42f else 1.0f
        val veinEnergyFactor = if (isLowBattery) 0.40f else 1.0f

        // Advance wing phase monotonically on Choreographer simulation clock (auto-pauses on onPause)
        if (!staticFrame) {
            if (lastElapsedMs < 0f || elapsedMs < lastElapsedMs) {
                lastElapsedMs = elapsedMs
            } else {
                val deltaMs = (elapsedMs - lastElapsedMs).coerceIn(0f, 100f)
                lastElapsedMs = elapsedMs
                val wingAngularVel = ((2.0 * PI) / max(1200f, cfg.wingBeatPeriodMs)).toFloat() * wingSpeedFactor
                wingPhaseRad = (wingPhaseRad + deltaMs * wingAngularVel) % (2.0 * PI).toFloat()
            }
        }

        val stealthMul = if (stealth) StealthVisualPalette.GLOW_INTENSITY_FACTOR else 1f
        val glowFactor = spec.glowIntensity * state.customGlowFactor * stealthMul
        val voiceAmp = if (stealth) 0f else state.voiceAmplitude.coerceIn(0f, 1f)
        val tSec = elapsedMs / 1000f

        // Tap reaction: wide wing spread + purple-cyan flash + plasma orb overcharge
        val tapElapsed = state.tapBurstElapsedMs
        val tapDurationMs = 780f
        val hasTapBurst = !staticFrame && tapElapsed >= 0f && tapElapsed < tapDurationMs
        val tapP = if (hasTapBurst) (tapElapsed / tapDurationMs).coerceIn(0f, 1f) else 0f
        val tapFlash = if (hasTapBurst) sin(tapP * PI.toFloat()).pow(0.75f) else 0f
        val wingSpread = if (hasTapBurst) sin(tapP * PI.toFloat()).pow(0.65f) else 0f

        // Smooth air levitation & subtle slow wing beat
        val wingFlapWave = if (staticFrame) 0f else sin(wingPhaseRad)
        val levPeriod = max(1400f, cfg.levitationPeriodMs)
        val levWave = if (staticFrame) 0f else sin((elapsedMs / levPeriod) * (2.0 * PI).toFloat())
        val levOffsetY = -levWave * r * 0.042f - tapFlash * r * 0.06f

        val breathScale = 1f + spec.breathScaleAmp * pulse + 0.025f * voiceAmp + 0.035f * tapFlash
        val pressScale = if (state.isPressed && !hasTapBurst) 0.95f else 1f

        val veinBoost = (veinEnergyFactor * (0.76f + 0.24f * pulse + 0.72f * voiceAmp + 0.68f * tapFlash))
            .coerceIn(0.24f, 1.85f)

        // 1. Ambient plasma cyan-violet aura (flashes brightly on tap & pulses with voice volume)
        val auraScale = 1f + 0.05f * pulse + 0.24f * voiceAmp + 0.28f * tapFlash
        val auraAlpha = ((105f + 42f * pulse + 92f * voiceAmp + 95f * tapFlash) *
            glowFactor * (if (isLowBattery) 0.55f else 1f)).toInt().coerceIn(0, 245)
        if (auraAlpha > 2) {
            canvas.save()
            canvas.translate(0f, levOffsetY * 0.5f)
            canvas.scale(auraScale, auraScale, cx, cy)
            auraPaint.shader = ambientAuraShader
            auraPaint.alpha = auraAlpha
            canvas.drawCircle(cx, cy + r * 0.04f, r * 1.44f, auraPaint)
            auraPaint.shader = null
            canvas.restore()
        }

        // Expanding purple-cyan flash ring when tapped
        if (hasTapBurst) {
            val ease = 1f - (1f - tapP).pow(2.2f)
            val fade = (1f - tapP).pow(1.4f)
            flashRingPaint.strokeWidth = max(1.6f, minDim * 0.015f * (1f - 0.55f * tapP))
            flashRingPaint.color = withColorAlpha(
                lerpRgb(violet, cyan, 0.5f),
                (235f * fade).toInt().coerceIn(0, 255)
            )
            canvas.drawCircle(cx, cy + levOffsetY * 0.6f, r * (0.48f + 0.96f * ease), flashRingPaint)
            flashRingPaint.strokeWidth = max(1.1f, minDim * 0.008f)
            flashRingPaint.color = withColorAlpha(cyan, (210f * fade).toInt().coerceIn(0, 255))
            canvas.drawCircle(cx, cy + levOffsetY * 0.6f, r * (0.36f + 0.78f * ease), flashRingPaint)
        }

        // Subtle ambient cyan/violet plasma motes around the dragon
        if (!stealth && spec.particles.enabled && spec.particles.count > 0) {
            drawPlasmaMotes(
                canvas = canvas,
                cx = cx,
                cy = cy,
                r = r,
                minDim = minDim,
                tSec = tSec,
                cyan = cyan,
                violet = violet,
                count = spec.particles.count,
                alphaScale = spec.particles.alphaScale * glowFactor * (if (isLowBattery) 0.55f else 1f) + 0.28f * tapFlash
            )
        }

        // 2. Floating Dragon Body Assembly
        canvas.save()
        canvas.translate(0f, levOffsetY)
        canvas.scale(breathScale * pressScale, breathScale * pressScale, cx, cy)

        // 2a. Translucent energized wings (pivot from shoulders, open wide on tap!)
        val flapDeg = wingFlapWave * (if (isLowBattery) 5.5f else 10.5f)
        val tapOpenDeg = wingSpread * 24f
        drawDragonWing(
            canvas = canvas,
            shoulderX = cx - r * 0.24f,
            shoulderY = cy + r * 0.08f,
            r = r,
            isRight = false,
            angleDeg = -flapDeg + tapOpenDeg,
            wingScaleX = 1f + wingSpread * 0.16f,
            scaleDark = scaleDark,
            scaleHighlight = scaleHighlight,
            cyan = cyan,
            violet = violet,
            veinBoost = veinBoost,
            stealth = stealth
        )
        drawDragonWing(
            canvas = canvas,
            shoulderX = cx + r * 0.24f,
            shoulderY = cy + r * 0.08f,
            r = r,
            isRight = true,
            angleDeg = flapDeg - tapOpenDeg,
            wingScaleX = 1f + wingSpread * 0.16f,
            scaleDark = scaleDark,
            scaleHighlight = scaleHighlight,
            cyan = cyan,
            violet = violet,
            veinBoost = veinBoost,
            stealth = stealth
        )

        // 2b. Curved scaled tail curling below & left
        drawDragonTail(
            canvas = canvas,
            cx = cx,
            cy = cy,
            r = r,
            sway = if (staticFrame) 0f else sin(tSec * 2.0f) * r * 0.03f,
            scaleDark = scaleDark,
            scaleMid = scaleMid,
            scaleHighlight = scaleHighlight,
            cyan = cyan,
            violet = violet,
            veinBoost = veinBoost,
            stealth = stealth
        )

        // 2c. Chubby obsidian torso, plated chest, hind legs & hind claws
        drawTorsoAndLegs(
            canvas = canvas,
            cx = cx,
            cy = cy,
            r = r,
            scaleDark = scaleDark,
            scaleMid = scaleMid,
            scaleHighlight = scaleHighlight,
            cyan = cyan,
            violet = violet,
            veinBoost = veinBoost,
            stealth = stealth
        )

        // 2d. Obsidian Head, Horns, Cheek Spines, Faceted Scale Fissures & Blinking Cyan Eyes
        drawDragonHead(
            canvas = canvas,
            cx = cx,
            cy = cy,
            r = r,
            elapsedMs = elapsedMs,
            blinkIntervalMs = cfg.blinkIntervalMs,
            staticFrame = staticFrame,
            tapFlash = tapFlash,
            scaleDark = scaleDark,
            scaleMid = scaleMid,
            scaleHighlight = scaleHighlight,
            cyan = cyan,
            violet = violet,
            eyeCyan = eyeCyan,
            veinBoost = veinBoost,
            stealth = stealth
        )

        // 2e. Unstable Energy Plasma Sphere cradled in front of chest + Rotating Electric Discharges
        val orbCx = cx - r * 0.03f
        val orbCy = cy + r * 0.22f
        val orbRadius = r * (0.21f + 0.048f * voiceAmp + 0.068f * tapFlash)
        drawHeldPlasmaSphere(
            canvas = canvas,
            orbCx = orbCx,
            orbCy = orbCy,
            orbR = orbRadius,
            tSec = tSec,
            pulse = pulse,
            voiceAmp = voiceAmp,
            tapFlash = tapFlash,
            isLowBattery = isLowBattery,
            cyan = cyan,
            violet = violet,
            stealth = stealth
        )

        // 2f. Front arms & clawed hands gripping the sides of the plasma sphere
        drawFrontClawsHoldingOrb(
            canvas = canvas,
            cx = cx,
            cy = cy,
            r = r,
            orbCx = orbCx,
            orbCy = orbCy,
            orbR = orbRadius,
            scaleDark = scaleDark,
            scaleMid = scaleMid,
            scaleHighlight = scaleHighlight,
            cyan = cyan,
            violet = violet,
            veinBoost = veinBoost,
            stealth = stealth
        )

        canvas.restore() // end levitation & breath transform

        // 3. Discreet Battery Telemetry Arc (charging = cyan pulse; low < 20% = subtle violet/amber pulse)
        if (state.isCharging || isLowBattery) {
            val arcR = coreR * 1.07f
            workRect.set(cx - arcR, cy - arcR, cx + arcR, cy + arcR)
            val bColor = when {
                stealth && !state.isCharging -> StealthVisualPalette.COLOR_STEALTH_AMBER
                stealth -> StealthVisualPalette.COLOR_STEALTH_CYAN
                state.isCharging -> spec.telemetry.batteryChargingColor
                else -> spec.telemetry.batteryLowColor
            }
            val sweepDeg = 34f + (state.batteryLevelPercent / 100f) * 66f
            val baseA = if (state.isCharging) 72 + (44 * pulse).toInt() else 64 + (38 * pulse).toInt()
            batteryArcPaint.strokeWidth = max(1.4f, minDim * 0.0085f)
            batteryArcPaint.color = withColorAlpha(bColor, StealthVisualPalette.scaleAlpha(baseA, stealth))
            canvas.drawArc(workRect, 90f - sweepDeg * 0.5f, sweepDeg, false, batteryArcPaint)
        }
    }

    private fun drawDragonWing(
        canvas: Canvas,
        shoulderX: Float,
        shoulderY: Float,
        r: Float,
        isRight: Boolean,
        angleDeg: Float,
        wingScaleX: Float,
        scaleDark: Int,
        scaleHighlight: Int,
        cyan: Int,
        violet: Int,
        veinBoost: Float,
        stealth: Boolean
    ) {
        val dir = if (isRight) 1f else -1f
        canvas.save()
        canvas.translate(shoulderX, shoulderY)
        canvas.rotate(angleDeg)
        canvas.scale(wingScaleX, 1f)

        // Wing membrane silhouette (bat-like scalloped outer & lower edge)
        wingMembranePath.reset()
        wingMembranePath.moveTo(0f, 0f)
        wingMembranePath.quadTo(dir * r * 0.34f, -r * 0.25f, dir * r * 0.50f, -r * 0.23f)
        wingMembranePath.quadTo(dir * r * 0.72f, -r * 0.06f, dir * r * 0.90f, r * 0.06f)
        // Scallops along bottom edge
        wingMembranePath.quadTo(dir * r * 0.72f, r * 0.08f, dir * r * 0.68f, r * 0.21f)
        wingMembranePath.quadTo(dir * r * 0.52f, r * 0.14f, dir * r * 0.45f, r * 0.28f)
        wingMembranePath.quadTo(dir * r * 0.30f, r * 0.16f, dir * r * 0.22f, r * 0.24f)
        wingMembranePath.quadTo(dir * r * 0.10f, r * 0.14f, 0f, r * 0.13f)
        wingMembranePath.close()

        wingMembranePaint.shader = if (isRight) wingMembraneShaderRight else wingMembraneShaderLeft
        wingMembranePaint.alpha = StealthVisualPalette.scaleAlpha(
            (175 + (45 * min(1.3f, veinBoost)).toInt()).coerceIn(90, 235),
            stealth
        )
        canvas.drawPath(wingMembranePath, wingMembranePaint)
        wingMembranePaint.shader = null

        // Energized plasma veins branching inside the translucent wing membrane
        wingVeinsPath.reset()
        wingVeinsPath.moveTo(dir * r * 0.18f, -r * 0.04f)
        wingVeinsPath.lineTo(dir * r * 0.36f, r * 0.04f)
        wingVeinsPath.lineTo(dir * r * 0.44f, r * 0.23f)
        wingVeinsPath.moveTo(dir * r * 0.36f, r * 0.04f)
        wingVeinsPath.lineTo(dir * r * 0.56f, -r * 0.01f)
        wingVeinsPath.lineTo(dir * r * 0.67f, r * 0.18f)
        wingVeinsPath.moveTo(dir * r * 0.56f, -r * 0.01f)
        wingVeinsPath.lineTo(dir * r * 0.80f, r * 0.05f)
        wingVeinsPath.moveTo(dir * r * 0.24f, r * 0.02f)
        wingVeinsPath.lineTo(dir * r * 0.22f, r * 0.20f)

        drawPlasmaVeinPath(canvas, wingVeinsPath, r * 0.014f, cyan, violet, veinBoost, stealth)

        // Wing bone spine & finger struts
        wingBonePath.reset()
        wingBonePath.moveTo(0f, 0f)
        wingBonePath.quadTo(dir * r * 0.32f, -r * 0.24f, dir * r * 0.50f, -r * 0.23f)
        wingBonePath.quadTo(dir * r * 0.72f, -r * 0.06f, dir * r * 0.90f, r * 0.06f)
        wingBonePath.moveTo(dir * r * 0.48f, -r * 0.21f)
        wingBonePath.quadTo(dir * r * 0.60f, -r * 0.02f, dir * r * 0.68f, r * 0.21f)
        wingBonePath.moveTo(dir * r * 0.46f, -r * 0.20f)
        wingBonePath.quadTo(dir * r * 0.48f, r * 0.04f, dir * r * 0.45f, r * 0.27f)

        wingRimPaint.strokeWidth = max(1.5f, r * 0.026f)
        wingRimPaint.color = scaleHighlight
        canvas.drawPath(wingBonePath, wingRimPaint)

        // Small wing-crest thumb claw
        workPath.reset()
        workPath.moveTo(dir * r * 0.46f, -r * 0.22f)
        workPath.lineTo(dir * r * 0.50f, -r * 0.31f)
        workPath.lineTo(dir * r * 0.54f, -r * 0.21f)
        workPath.close()
        facetFillPaint.color = scaleHighlight
        canvas.drawPath(workPath, facetFillPaint)

        wingRimPaint.strokeWidth = max(1.0f, r * 0.014f)
        wingRimPaint.color = withColorAlpha(lerpRgb(scaleHighlight, cyan, 0.45f), StealthVisualPalette.scaleAlpha(190, stealth))
        canvas.drawPath(wingMembranePath, wingRimPaint)

        canvas.restore()
    }

    private fun drawDragonTail(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        r: Float,
        sway: Float,
        scaleDark: Int,
        scaleMid: Int,
        scaleHighlight: Int,
        cyan: Int,
        violet: Int,
        veinBoost: Float,
        stealth: Boolean
    ) {
        val tipX = cx - r * 0.66f + sway
        val tipY = cy + r * 0.52f

        tailPath.reset()
        tailPath.moveTo(cx + r * 0.16f, cy + r * 0.55f)
        tailPath.cubicTo(
            cx + r * 0.26f, cy + r * 0.85f,
            cx - r * 0.36f, cy + r * 0.94f,
            tipX, tipY
        )
        // Arrow/leaf tail fin tip
        tailPath.lineTo(tipX - r * 0.09f, tipY - r * 0.05f)
        tailPath.lineTo(tipX + r * 0.05f, tipY - r * 0.09f)
        tailPath.cubicTo(
            cx - r * 0.24f, cy + r * 0.78f,
            cx + r * 0.02f, cy + r * 0.70f,
            cx - r * 0.02f, cy + r * 0.52f
        )
        tailPath.close()

        bodyFillPaint.shader = obsidianBodyShader
        canvas.drawPath(tailPath, bodyFillPaint)
        bodyFillPaint.shader = null

        bodyStrokePaint.strokeWidth = max(1.0f, r * 0.016f)
        bodyStrokePaint.color = scaleHighlight
        canvas.drawPath(tailPath, bodyStrokePaint)

        // Glowing plasma fissures along tail curve
        scaleVeinsPath.reset()
        scaleVeinsPath.moveTo(cx + r * 0.08f, cy + r * 0.64f)
        scaleVeinsPath.quadTo(cx - r * 0.14f, cy + r * 0.81f, tipX + r * 0.03f, tipY - r * 0.01f)
        scaleVeinsPath.moveTo(cx - r * 0.04f, cy + r * 0.72f)
        scaleVeinsPath.lineTo(cx - r * 0.01f, cy + r * 0.82f)
        scaleVeinsPath.moveTo(cx - r * 0.24f, cy + r * 0.75f)
        scaleVeinsPath.lineTo(cx - r * 0.28f, cy + r * 0.84f)
        scaleVeinsPath.moveTo(cx - r * 0.44f, cy + r * 0.69f)
        scaleVeinsPath.lineTo(cx - r * 0.50f, cy + r * 0.76f)
        drawPlasmaVeinPath(canvas, scaleVeinsPath, r * 0.014f, cyan, violet, veinBoost, stealth)

        // Small violet dorsal tail spines
        if (!stealth) {
            val spineColor = withColorAlpha(
                lerpRgb(violet, scaleHighlight, 0.28f),
                (180 + (55 * min(1.3f, veinBoost))).toInt().coerceIn(80, 245)
            )
            facetFillPaint.color = spineColor
            drawTinySpike(canvas, cx + r * 0.19f, cy + r * 0.74f, r * 0.055f, 130f)
            drawTinySpike(canvas, cx + r * 0.02f, cy + r * 0.84f, r * 0.055f, 165f)
            drawTinySpike(canvas, cx - r * 0.20f, cy + r * 0.83f, r * 0.050f, 195f)
            drawTinySpike(canvas, cx - r * 0.42f, cy + r * 0.74f, r * 0.045f, 215f)
        }
    }

    private fun drawTorsoAndLegs(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        r: Float,
        scaleDark: Int,
        scaleMid: Int,
        scaleHighlight: Int,
        cyan: Int,
        violet: Int,
        veinBoost: Float,
        stealth: Boolean
    ) {
        // Torso pear silhouette
        workPath.reset()
        workPath.moveTo(cx - r * 0.22f, cy + r * 0.02f)
        workPath.cubicTo(
            cx - r * 0.34f, cy + r * 0.24f,
            cx - r * 0.30f, cy + r * 0.60f,
            cx, cy + r * 0.63f
        )
        workPath.cubicTo(
            cx + r * 0.30f, cy + r * 0.60f,
            cx + r * 0.34f, cy + r * 0.24f,
            cx + r * 0.22f, cy + r * 0.02f
        )
        workPath.close()

        bodyFillPaint.shader = obsidianBodyShader
        canvas.drawPath(workPath, bodyFillPaint)
        bodyFillPaint.shader = null

        // Segmented chest/belly plate
        workPath.reset()
        workPath.moveTo(cx - r * 0.14f, cy + r * 0.08f)
        workPath.cubicTo(
            cx - r * 0.19f, cy + r * 0.30f,
            cx - r * 0.15f, cy + r * 0.54f,
            cx, cy + r * 0.56f
        )
        workPath.cubicTo(
            cx + r * 0.15f, cy + r * 0.54f,
            cx + r * 0.19f, cy + r * 0.30f,
            cx + r * 0.14f, cy + r * 0.08f
        )
        workPath.close()
        bodyFillPaint.shader = bellyPlateShader
        canvas.drawPath(workPath, bodyFillPaint)
        bodyFillPaint.shader = null

        // Horizontal belly segments
        bodyStrokePaint.strokeWidth = max(0.9f, r * 0.012f)
        bodyStrokePaint.color = scaleDark
        for (row in 1..4) {
            val y = cy + r * (0.10f + row * 0.095f)
            val w = r * (0.14f - row * 0.010f)
            canvas.drawLine(cx - w, y, cx + w, y, bodyStrokePaint)
        }

        // Hind thighs & cute clawed feet
        drawHindFoot(canvas, cx - r * 0.23f, cy + r * 0.45f, r, isRight = false, scaleDark, scaleMid, scaleHighlight, cyan, violet, veinBoost, stealth)
        drawHindFoot(canvas, cx + r * 0.19f, cy + r * 0.47f, r, isRight = true, scaleDark, scaleMid, scaleHighlight, cyan, violet, veinBoost, stealth)

        // Hip/torso plasma fissure veins
        scaleVeinsPath.reset()
        scaleVeinsPath.moveTo(cx + r * 0.22f, cy + r * 0.26f)
        scaleVeinsPath.lineTo(cx + r * 0.28f, cy + r * 0.36f)
        scaleVeinsPath.lineTo(cx + r * 0.21f, cy + r * 0.45f)
        scaleVeinsPath.moveTo(cx - r * 0.23f, cy + r * 0.28f)
        scaleVeinsPath.lineTo(cx - r * 0.27f, cy + r * 0.38f)
        drawPlasmaVeinPath(canvas, scaleVeinsPath, r * 0.014f, cyan, violet, veinBoost, stealth)
    }

    private fun drawHindFoot(
        canvas: Canvas,
        fx: Float,
        fy: Float,
        r: Float,
        isRight: Boolean,
        scaleDark: Int,
        scaleMid: Int,
        scaleHighlight: Int,
        cyan: Int,
        violet: Int,
        veinBoost: Float,
        stealth: Boolean
    ) {
        val dir = if (isRight) 1f else -1f
        // Rounded obsidian thigh/foot pad
        workRect.set(fx - r * 0.12f, fy - r * 0.10f, fx + r * 0.12f, fy + r * 0.12f)
        bodyFillPaint.color = scaleMid
        canvas.drawOval(workRect, bodyFillPaint)
        bodyStrokePaint.strokeWidth = max(1.0f, r * 0.015f)
        bodyStrokePaint.color = scaleHighlight
        canvas.drawOval(workRect, bodyStrokePaint)

        // Three small claws
        facetFillPaint.color = lerpRgb(scaleHighlight, Color.WHITE, 0.25f)
        for (cIdx in -1..1) {
            val clawX = fx + dir * r * (0.04f + cIdx * 0.042f)
            val clawY = fy - r * 0.06f + (1 - kotlin.math.abs(cIdx)) * -r * 0.025f
            workPath.reset()
            workPath.moveTo(clawX - r * 0.018f, clawY + r * 0.03f)
            workPath.lineTo(clawX - dir * r * 0.025f, clawY - r * 0.045f)
            workPath.lineTo(clawX + r * 0.022f, clawY + r * 0.025f)
            workPath.close()
            canvas.drawPath(workPath, facetFillPaint)
        }

        // Subtle scale fissure on thigh
        scaleVeinsPath.reset()
        scaleVeinsPath.moveTo(fx - r * 0.05f, fy + r * 0.03f)
        scaleVeinsPath.lineTo(fx + r * 0.03f, fy + r * 0.07f)
        drawPlasmaVeinPath(canvas, scaleVeinsPath, r * 0.010f, cyan, violet, veinBoost * 0.85f, stealth)
    }

    private fun drawDragonHead(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        r: Float,
        elapsedMs: Float,
        blinkIntervalMs: Float,
        staticFrame: Boolean,
        tapFlash: Float,
        scaleDark: Int,
        scaleMid: Int,
        scaleHighlight: Int,
        cyan: Int,
        violet: Int,
        eyeCyan: Int,
        veinBoost: Float,
        stealth: Boolean
    ) {
        val headCy = cy - r * 0.22f

        // 1. Crystalline Obsidian Horns & Cheek Spines with Cyan-Violet Plasma Cracks
        drawHorn(canvas, cx - r * 0.20f, headCy - r * 0.30f, r * 0.25f, -24f, scaleMid, scaleHighlight, cyan, violet, veinBoost, stealth)
        drawHorn(canvas, cx + r * 0.22f, headCy - r * 0.30f, r * 0.27f, 24f, scaleMid, scaleHighlight, cyan, violet, veinBoost, stealth)
        // Smaller crown ridge crystals
        drawHorn(canvas, cx - r * 0.06f, headCy - r * 0.36f, r * 0.14f, -8f, scaleMid, scaleHighlight, violet, cyan, veinBoost, stealth)
        drawHorn(canvas, cx + r * 0.07f, headCy - r * 0.37f, r * 0.14f, 9f, scaleMid, scaleHighlight, violet, cyan, veinBoost, stealth)
        // Side cheek ear-spikes
        drawHorn(canvas, cx + r * 0.36f, headCy - r * 0.08f, r * 0.17f, 54f, scaleMid, scaleHighlight, cyan, violet, veinBoost, stealth)
        drawHorn(canvas, cx + r * 0.37f, headCy + r * 0.03f, r * 0.14f, 74f, scaleMid, scaleHighlight, violet, cyan, veinBoost, stealth)
        drawHorn(canvas, cx - r * 0.36f, headCy - r * 0.08f, r * 0.15f, -54f, scaleMid, scaleHighlight, cyan, violet, veinBoost, stealth)

        // 2. Head & Snout Silhouette
        workPath.reset()
        workPath.moveTo(cx, headCy - r * 0.37f)
        workPath.cubicTo(
            cx + r * 0.32f, headCy - r * 0.36f,
            cx + r * 0.43f, headCy - r * 0.10f,
            cx + r * 0.38f, headCy + r * 0.12f
        )
        workPath.cubicTo(
            cx + r * 0.32f, headCy + r * 0.29f,
            cx + r * 0.14f, headCy + r * 0.32f,
            cx, headCy + r * 0.32f
        )
        workPath.cubicTo(
            cx - r * 0.14f, headCy + r * 0.32f,
            cx - r * 0.32f, headCy + r * 0.29f,
            cx - r * 0.38f, headCy + r * 0.12f
        )
        workPath.cubicTo(
            cx - r * 0.43f, headCy - r * 0.10f,
            cx - r * 0.32f, headCy - r * 0.36f,
            cx, headCy - r * 0.37f
        )
        workPath.close()

        bodyFillPaint.shader = obsidianBodyShader
        canvas.drawPath(workPath, bodyFillPaint)
        bodyFillPaint.shader = null

        bodyStrokePaint.strokeWidth = max(1.2f, r * 0.018f)
        bodyStrokePaint.color = scaleHighlight
        canvas.drawPath(workPath, bodyStrokePaint)

        // 3. Faceted Obsidian Scale Plates on Forehead & Brow + Glowing Plasma Fissures
        drawFacetPlate(canvas, cx, headCy - r * 0.25f, r * 0.085f, scaleMid, scaleHighlight)
        drawFacetPlate(canvas, cx - r * 0.14f, headCy - r * 0.22f, r * 0.075f, scaleMid, scaleHighlight)
        drawFacetPlate(canvas, cx + r * 0.14f, headCy - r * 0.22f, r * 0.075f, scaleMid, scaleHighlight)
        drawFacetPlate(canvas, cx, headCy - r * 0.12f, r * 0.070f, scaleHighlight, cyan)
        drawFacetPlate(canvas, cx - r * 0.23f, headCy - r * 0.11f, r * 0.062f, scaleMid, scaleHighlight)
        drawFacetPlate(canvas, cx + r * 0.23f, headCy - r * 0.11f, r * 0.062f, scaleMid, scaleHighlight)

        // Glowing plasma fissures between forehead scale facets
        scaleVeinsPath.reset()
        scaleVeinsPath.moveTo(cx, headCy - r * 0.33f)
        scaleVeinsPath.lineTo(cx - r * 0.08f, headCy - r * 0.23f)
        scaleVeinsPath.lineTo(cx, headCy - r * 0.14f)
        scaleVeinsPath.lineTo(cx + r * 0.08f, headCy - r * 0.23f)
        scaleVeinsPath.close()
        scaleVeinsPath.moveTo(cx - r * 0.08f, headCy - r * 0.23f)
        scaleVeinsPath.lineTo(cx - r * 0.20f, headCy - r * 0.16f)
        scaleVeinsPath.moveTo(cx + r * 0.08f, headCy - r * 0.23f)
        scaleVeinsPath.lineTo(cx + r * 0.20f, headCy - r * 0.16f)
        drawPlasmaVeinPath(canvas, scaleVeinsPath, r * 0.013f, cyan, violet, veinBoost, stealth)

        // 4. Cute Glowing Cyan Eyes (with occasional blink)
        val blinkClosed = computeBlinkFactor(elapsedMs, blinkIntervalMs, staticFrame)
        drawDragonEye(
            canvas = canvas,
            ex = cx - r * 0.175f,
            ey = headCy + r * 0.025f,
            r = r,
            isRight = false,
            blinkClosed = blinkClosed,
            eyeCyan = eyeCyan,
            scaleDark = scaleDark,
            scaleHighlight = scaleHighlight,
            tapFlash = tapFlash,
            stealth = stealth
        )
        drawDragonEye(
            canvas = canvas,
            ex = cx + r * 0.175f,
            ey = headCy + r * 0.025f,
            r = r,
            isRight = true,
            blinkClosed = blinkClosed,
            eyeCyan = eyeCyan,
            scaleDark = scaleDark,
            scaleHighlight = scaleHighlight,
            tapFlash = tapFlash,
            stealth = stealth
        )

        // Subtle cyan cheek dots (like reference artwork)
        if (!stealth) {
            sparkPaint.color = withColorAlpha(cyan, (170 * min(1.2f, veinBoost)).toInt().coerceIn(50, 235))
            canvas.drawCircle(cx + r * 0.25f, headCy + r * 0.14f, r * 0.016f, sparkPaint)
            canvas.drawCircle(cx + r * 0.29f, headCy + r * 0.12f, r * 0.011f, sparkPaint)
            canvas.drawCircle(cx - r * 0.25f, headCy + r * 0.14f, r * 0.014f, sparkPaint)
        }

        // 5. Snout ridge, nostrils & cute gentle dragon smile
        facetFillPaint.color = scaleMid
        workRect.set(cx - r * 0.13f, headCy + r * 0.08f, cx + r * 0.13f, headCy + r * 0.24f)
        canvas.drawOval(workRect, facetFillPaint)

        eyePaint.color = scaleDark
        canvas.drawCircle(cx - r * 0.045f, headCy + r * 0.15f, r * 0.016f, eyePaint)
        canvas.drawCircle(cx + r * 0.045f, headCy + r * 0.15f, r * 0.016f, eyePaint)

        smilePath.reset()
        smilePath.moveTo(cx - r * 0.13f, headCy + r * 0.20f)
        smilePath.quadTo(cx, headCy + r * 0.28f, cx + r * 0.13f, headCy + r * 0.20f)
        bodyStrokePaint.strokeWidth = max(1.2f, r * 0.020f)
        bodyStrokePaint.color = lerpRgb(scaleHighlight, cyan, 0.35f)
        canvas.drawPath(smilePath, bodyStrokePaint)
    }

    private fun drawHorn(
        canvas: Canvas,
        baseX: Float,
        baseY: Float,
        length: Float,
        angleDeg: Float,
        scaleMid: Int,
        scaleHighlight: Int,
        primaryVein: Int,
        secondaryVein: Int,
        veinBoost: Float,
        stealth: Boolean
    ) {
        canvas.save()
        canvas.translate(baseX, baseY)
        canvas.rotate(angleDeg)

        val w = length * 0.36f
        workPath.reset()
        workPath.moveTo(-w, 0f)
        workPath.quadTo(-w * 0.65f, -length * 0.55f, 0f, -length)
        workPath.quadTo(w * 0.65f, -length * 0.55f, w, 0f)
        workPath.close()

        facetFillPaint.color = lerpRgb(scaleMid, secondaryVein, 0.22f)
        canvas.drawPath(workPath, facetFillPaint)

        bodyStrokePaint.strokeWidth = max(1.0f, length * 0.06f)
        bodyStrokePaint.color = scaleHighlight
        canvas.drawPath(workPath, bodyStrokePaint)

        // Glowing plasma crack up the crystal horn
        scaleVeinsPath.reset()
        scaleVeinsPath.moveTo(0f, -length * 0.12f)
        scaleVeinsPath.lineTo(-w * 0.22f, -length * 0.45f)
        scaleVeinsPath.lineTo(w * 0.18f, -length * 0.68f)
        scaleVeinsPath.lineTo(0f, -length * 0.88f)
        drawPlasmaVeinPath(canvas, scaleVeinsPath, max(1.0f, length * 0.06f), primaryVein, secondaryVein, veinBoost, stealth)

        canvas.restore()
    }

    private fun drawFacetPlate(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        radius: Float,
        fillColor: Int,
        edgeColor: Int
    ) {
        workPath.reset()
        for (i in 0 until 6) {
            val a = (i * 60.0 + 30.0) * PI / 180.0
            val px = cx + cos(a).toFloat() * radius
            val py = cy + sin(a).toFloat() * radius * 0.86f
            if (i == 0) workPath.moveTo(px, py) else workPath.lineTo(px, py)
        }
        workPath.close()
        facetFillPaint.color = fillColor
        canvas.drawPath(workPath, facetFillPaint)
        bodyStrokePaint.strokeWidth = max(0.8f, radius * 0.14f)
        bodyStrokePaint.color = withColorAlpha(edgeColor, 145)
        canvas.drawPath(workPath, bodyStrokePaint)
    }

    private fun drawDragonEye(
        canvas: Canvas,
        ex: Float,
        ey: Float,
        r: Float,
        isRight: Boolean,
        blinkClosed: Float,
        eyeCyan: Int,
        scaleDark: Int,
        scaleHighlight: Int,
        tapFlash: Float,
        stealth: Boolean
    ) {
        val eyeRx = r * 0.115f
        val eyeRy = r * 0.128f
        val tilt = if (isRight) -9f else 9f

        if (blinkClosed >= 0.72f) {
            arcPath.reset()
            arcPath.moveTo(ex - eyeRx * 0.88f, ey + eyeRy * 0.10f)
            arcPath.quadTo(ex, ey - eyeRy * 0.36f, ex + eyeRx * 0.88f, ey + eyeRy * 0.10f)
            bodyStrokePaint.strokeWidth = max(1.6f, r * 0.025f)
            bodyStrokePaint.color = eyeCyan
            canvas.drawPath(arcPath, bodyStrokePaint)
            return
        }

        val openScaleY = (1f - blinkClosed * 0.82f).coerceIn(0.18f, 1f)
        canvas.save()
        canvas.translate(ex, ey)
        canvas.rotate(tilt)
        canvas.scale(1f, openScaleY)

        // Obsidian socket rim
        eyeRect.set(-eyeRx * 1.06f, -eyeRy * 1.06f, eyeRx * 1.06f, eyeRy * 1.06f)
        eyePaint.color = scaleDark
        canvas.drawOval(eyeRect, eyePaint)

        // Luminous cyan iris
        eyeRect.set(-eyeRx * 0.92f, -eyeRy * 0.92f, eyeRx * 0.92f, eyeRy * 0.92f)
        eyePaint.shader = eyeIrisShader
        canvas.drawOval(eyeRect, eyePaint)
        eyePaint.shader = null

        // Deep pupil
        eyeRect.set(-eyeRx * 0.56f, -eyeRy * 0.62f, eyeRx * 0.56f, eyeRy * 0.54f)
        eyePaint.color = Color.parseColor("#050912")
        canvas.drawOval(eyeRect, eyePaint)

        // White specular catchlight + tiny cyan rim glint
        eyePaint.color = Color.WHITE
        canvas.drawCircle(-eyeRx * 0.28f, -eyeRy * 0.34f, eyeRx * (0.28f + 0.06f * tapFlash), eyePaint)
        eyePaint.color = withColorAlpha(eyeCyan, StealthVisualPalette.scaleAlpha(215, stealth))
        canvas.drawCircle(eyeRx * 0.28f, eyeRy * 0.34f, eyeRx * 0.12f, eyePaint)

        bodyStrokePaint.strokeWidth = max(0.9f, r * 0.012f)
        bodyStrokePaint.color = scaleHighlight
        eyeRect.set(-eyeRx, -eyeRy, eyeRx, eyeRy)
        canvas.drawOval(eyeRect, bodyStrokePaint)

        canvas.restore()
    }

    private fun drawHeldPlasmaSphere(
        canvas: Canvas,
        orbCx: Float,
        orbCy: Float,
        orbR: Float,
        tSec: Float,
        pulse: Float,
        voiceAmp: Float,
        tapFlash: Float,
        isLowBattery: Boolean,
        cyan: Int,
        violet: Int,
        stealth: Boolean
    ) {
        val energyMul = (if (isLowBattery) 0.48f else 1f) * (1f + 0.55f * voiceAmp + 0.85f * tapFlash)

        // Outer halo around held orb
        orbGlowPaint.shader = plasmaOrbHaloShader
        orbGlowPaint.alpha = ((175f + 45f * pulse + 70f * voiceAmp + 80f * tapFlash) *
            (if (isLowBattery) 0.55f else 1f)).toInt().coerceIn(45, 255)
        canvas.drawCircle(orbCx, orbCy, orbR * (1.85f + 0.28f * voiceAmp + 0.35f * tapFlash), orbGlowPaint)
        orbGlowPaint.shader = null

        // Translucent plasma orb body
        orbShellPaint.shader = plasmaOrbCoreShader
        orbShellPaint.alpha = StealthVisualPalette.scaleAlpha(242, stealth)
        canvas.drawCircle(orbCx, orbCy, orbR, orbShellPaint)
        orbShellPaint.shader = null

        // Spinning electric discharges inside the held plasma sphere
        val arcSpeed = if (isLowBattery) 1.3f else 3.2f + voiceAmp * 2.5f + tapFlash * 4.0f
        val baseAngle = tSec * arcSpeed
        for (arcIdx in 0 until 3) {
            val a0 = baseAngle + arcIdx * (2.094f)
            val aMid = a0 + 0.85f + 0.28f * sin(tSec * 7f + arcIdx)
            val a1 = a0 + 2.15f

            val x0 = orbCx + cos(a0) * orbR * 0.78f
            val y0 = orbCy + sin(a0) * orbR * 0.78f
            val xm1 = orbCx + cos(aMid) * orbR * 0.36f
            val ym1 = orbCy + sin(aMid) * orbR * 0.36f
            val xm2 = orbCx - cos(aMid + 0.4f) * orbR * 0.28f
            val ym2 = orbCy - sin(aMid + 0.4f) * orbR * 0.28f
            val x1 = orbCx + cos(a1) * orbR * 0.80f
            val y1 = orbCy + sin(a1) * orbR * 0.80f

            arcPath.reset()
            arcPath.moveTo(x0, y0)
            arcPath.lineTo(xm1, ym1)
            arcPath.lineTo(xm2, ym2)
            arcPath.lineTo(x1, y1)

            val boltColor = if (arcIdx % 2 == 0) cyan else violet
            orbArcPaint.strokeWidth = max(1.8f, orbR * 0.16f)
            orbArcPaint.color = withColorAlpha(
                boltColor,
                StealthVisualPalette.scaleAlpha((155f * energyMul).toInt().coerceIn(50, 235), stealth)
            )
            canvas.drawPath(arcPath, orbArcPaint)

            orbArcPaint.strokeWidth = max(0.9f, orbR * 0.065f)
            orbArcPaint.color = withColorAlpha(
                Color.WHITE,
                StealthVisualPalette.scaleAlpha((195f * energyMul).toInt().coerceIn(70, 255), stealth)
            )
            canvas.drawPath(arcPath, orbArcPaint)
        }

        // Crisp bright center & glass rim of held plasma orb
        sparkPaint.color = withColorAlpha(
            Color.WHITE,
            StealthVisualPalette.scaleAlpha((185 + (60 * pulse).toInt() + (65 * tapFlash).toInt()).coerceIn(90, 255), stealth)
        )
        canvas.drawCircle(orbCx, orbCy, orbR * (0.24f + 0.08f * tapFlash), sparkPaint)

        flashRingPaint.strokeWidth = max(1.1f, orbR * 0.075f)
        flashRingPaint.color = withColorAlpha(cyan, StealthVisualPalette.scaleAlpha(215, stealth))
        canvas.drawCircle(orbCx, orbCy, orbR * 0.96f, flashRingPaint)
    }

    private fun drawFrontClawsHoldingOrb(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        r: Float,
        orbCx: Float,
        orbCy: Float,
        orbR: Float,
        scaleDark: Int,
        scaleMid: Int,
        scaleHighlight: Int,
        cyan: Int,
        violet: Int,
        veinBoost: Float,
        stealth: Boolean
    ) {
        // Left & right obsidian arms wrapping smoothly around the held plasma orb
        val leftGripX = orbCx - orbR * 0.92f
        val rightGripX = orbCx + orbR * 0.92f

        // Left arm
        workPath.reset()
        workPath.moveTo(cx - r * 0.24f, cy + r * 0.08f)
        workPath.quadTo(cx - r * 0.34f, cy + r * 0.22f, leftGripX, orbCy + r * 0.02f)
        workPath.quadTo(leftGripX + r * 0.03f, orbCy + r * 0.11f, cx - r * 0.16f, cy + r * 0.28f)
        workPath.close()
        bodyFillPaint.color = scaleMid
        canvas.drawPath(workPath, bodyFillPaint)
        bodyStrokePaint.strokeWidth = max(1.0f, r * 0.015f)
        bodyStrokePaint.color = scaleHighlight
        canvas.drawPath(workPath, bodyStrokePaint)

        // Right arm
        workPath.reset()
        workPath.moveTo(cx + r * 0.24f, cy + r * 0.08f)
        workPath.quadTo(cx + r * 0.34f, cy + r * 0.22f, rightGripX, orbCy + r * 0.02f)
        workPath.quadTo(rightGripX - r * 0.03f, orbCy + r * 0.11f, cx + r * 0.16f, cy + r * 0.28f)
        workPath.close()
        bodyFillPaint.color = scaleMid
        canvas.drawPath(workPath, bodyFillPaint)
        canvas.drawPath(workPath, bodyStrokePaint)

        // Tiny glowing plasma fissures on front arms
        scaleVeinsPath.reset()
        scaleVeinsPath.moveTo(cx + r * 0.25f, cy + r * 0.15f)
        scaleVeinsPath.lineTo(cx + r * 0.20f, cy + r * 0.22f)
        scaleVeinsPath.moveTo(cx - r * 0.25f, cy + r * 0.15f)
        scaleVeinsPath.lineTo(cx - r * 0.20f, cy + r * 0.22f)
        drawPlasmaVeinPath(canvas, scaleVeinsPath, r * 0.011f, cyan, violet, veinBoost, stealth)

        // Tiny obsidian finger claws gripping the orb
        facetFillPaint.color = lerpRgb(scaleHighlight, Color.WHITE, 0.28f)
        for (f in -1..1) {
            val fy = orbCy + f * orbR * 0.26f
            canvas.drawCircle(leftGripX + orbR * 0.12f, fy, r * 0.022f, facetFillPaint)
            canvas.drawCircle(rightGripX - orbR * 0.12f, fy, r * 0.022f, facetFillPaint)
        }
    }

    private fun drawPlasmaVeinPath(
        canvas: Canvas,
        path: Path,
        baseWidth: Float,
        cyan: Int,
        violet: Int,
        veinBoost: Float,
        stealth: Boolean
    ) {
        val glowAlpha = StealthVisualPalette.scaleAlpha((145f * veinBoost).toInt().coerceIn(28, 240), stealth)
        val coreAlpha = StealthVisualPalette.scaleAlpha((215f * veinBoost).toInt().coerceIn(45, 255), stealth)

        veinGlowPaint.strokeWidth = max(1.8f, baseWidth * 2.15f)
        veinGlowPaint.color = withColorAlpha(violet, glowAlpha)
        canvas.drawPath(path, veinGlowPaint)

        veinCorePaint.strokeWidth = max(0.9f, baseWidth * 0.92f)
        veinCorePaint.color = withColorAlpha(cyan, coreAlpha)
        canvas.drawPath(path, veinCorePaint)
    }

    private fun drawTinySpike(canvas: Canvas, sx: Float, sy: Float, size: Float, angleDeg: Float) {
        canvas.save()
        canvas.translate(sx, sy)
        canvas.rotate(angleDeg)
        workPath.reset()
        workPath.moveTo(-size * 0.45f, 0f)
        workPath.lineTo(0f, -size)
        workPath.lineTo(size * 0.45f, 0f)
        workPath.close()
        canvas.drawPath(workPath, facetFillPaint)
        canvas.restore()
    }

    private fun computeBlinkFactor(elapsedMs: Float, blinkIntervalMs: Float, staticFrame: Boolean): Float {
        if (staticFrame) return 0f
        val interval = max(1800f, blinkIntervalMs)
        val localMs = elapsedMs % interval
        val blinkDur = 165f
        return if (localMs < blinkDur) {
            sin((localMs / blinkDur) * PI.toFloat()).coerceIn(0f, 1f)
        } else {
            0f
        }
    }

    private fun drawPlasmaMotes(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        r: Float,
        minDim: Float,
        tSec: Float,
        cyan: Int,
        violet: Int,
        count: Int,
        alphaScale: Float
    ) {
        val activeCount = min(count, ambientSparks.size)
        val maxSpan = minDim * 0.46f
        for (i in 0 until activeCount) {
            val seed = ambientSparks[i]
            val p = (seed.phase + tSec * seed.speed) % 1f
            val fade = sin(p * PI.toFloat()).coerceIn(0f, 1f)
            val alpha = (210f * fade * alphaScale).toInt().coerceIn(0, 245)
            if (alpha <= 5) continue

            val dist = min(maxSpan, r * (seed.radialBase + seed.radialSpan * p))
            val ang = seed.angleRad + tSec * 0.28f * (if (seed.useViolet) -1f else 1f)
            val px = cx + cos(ang) * dist
            val py = cy + sin(ang) * dist
            val rad = r * 0.022f * seed.sizeScale * (0.65f + 0.35f * fade)

            sparkPaint.color = withColorAlpha(if (seed.useViolet) violet else cyan, alpha)
            canvas.drawCircle(px, py, rad, sparkPaint)
        }
    }
}
