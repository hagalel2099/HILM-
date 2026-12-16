package com.nossouniverso.launcher.ui.views

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PointF
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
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
 * Procedural living renderer for the built-in LUMEN SOLAR core skin.
 * Renders a floating golden-amber luminous spirit entity (without the 3 orbital spheres),
 * featuring vertical levitation, periodic eye blinking, upward-rising starlight particles,
 * a joyful hop + starlight burst on tap, voice-volume-reactive aura pulsing,
 * and discreet battery/notification telemetry integration.
 */
internal class LumenSolarCoreRenderer : CoreRepresentationRenderer {
    override val rendererId: String = CoreRendererIds.LUMEN_SOLAR_ENTITY
    override val usesOrbitalSystem: Boolean = false
    override val dimensionSpec: SkinDimensionSpec = SkinDimensionSpec.defaultFor(
        CoreBodyMode.SKIN_PACKAGE,
        CoreSkinCompatibility.GEOMETRY_LUMEN_SOLAR_V1
    )

    private data class RisingStarSeed(
        val xSpread: Float,
        val speed: Float,
        val phase: Float,
        val swayFreq: Float,
        val swayAmp: Float,
        val sizeRatio: Float,
        val isFourPointStar: Boolean,
        val useSecondary: Boolean
    )

    private data class BurstStarSeed(
        val angleRad: Float,
        val distanceScale: Float,
        val sizeScale: Float,
        val spinOffset: Float,
        val isFourPointStar: Boolean
    )

    private val risingSeeds = List(22) { i ->
        val golden = ((i * 0.6180339887f) % 1f) * 2f - 1f
        RisingStarSeed(
            xSpread = golden * 1.12f,
            speed = 0.24f + (i % 5) * 0.055f,
            phase = (i * 0.137f) % 1f,
            swayFreq = 1.6f + (i % 4) * 0.45f,
            swayAmp = 0.04f + (i % 3) * 0.02f,
            sizeRatio = (i % 6) / 5f,
            isFourPointStar = i % 3 != 1,
            useSecondary = i % 3 == 0
        )
    }

    private val burstSeeds = List(14) { i ->
        val angle = (i * (2.0 * PI / 14.0) + (i % 2) * 0.14).toFloat()
        BurstStarSeed(
            angleRad = angle,
            distanceScale = 0.78f + (i % 3) * 0.24f,
            sizeScale = 0.72f + (i % 4) * 0.20f,
            spinOffset = i * 0.35f,
            isFourPointStar = i % 2 == 0
        )
    }

    private val bodyPath = Path()
    private val tailWispPath = Path()
    private val leftArmPath = Path()
    private val rightArmPath = Path()
    private val smilePath = Path()
    private val browPath = Path()
    private val blinkArcPath = Path()
    private val starPath = Path()
    private val workRect = RectF()
    private val auraRect = RectF()
    private val eyeRect = RectF()
    private val auraShaderMatrix = Matrix()
    private val bodyShaderMatrix = Matrix()
    private val irisShaderMatrix = Matrix()

    private val auraPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
            blendMode = android.graphics.BlendMode.SCREEN
        } else {
            @Suppress("DEPRECATION")
            xfermode = android.graphics.PorterDuffXfermode(android.graphics.PorterDuff.Mode.SCREEN)
        }
    }
    private val floorGlowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
            blendMode = android.graphics.BlendMode.SCREEN
        } else {
            @Suppress("DEPRECATION")
            xfermode = android.graphics.PorterDuffXfermode(android.graphics.PorterDuff.Mode.SCREEN)
        }
    }
    private val voiceRingPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
    }
    private val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val bodyRimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
    }
    private val innerGlowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val cheekPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val scleraPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val pupilPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val irisPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val catchlightPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val featureStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val particlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val burstRingPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
    }
    private val batteryArcPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }

    private var cachedBodyLight: Int = 0
    private var cachedBodyAmber: Int = 0
    private var cachedCoreGlow: Int = 0
    private var cachedCheekGlow: Int = 0
    private var cachedIris: Int = 0

    private var ambientAuraShader: RadialGradient? = null
    private var floorGlowShader: RadialGradient? = null
    private var bodyFillShader: RadialGradient? = null
    private var innerChestShader: RadialGradient? = null
    private var wispTailShader: LinearGradient? = null
    private var leftCheekShader: RadialGradient? = null
    private var rightCheekShader: RadialGradient? = null
    private var irisGlowShader: LinearGradient? = null

    override fun onSizeChanged(w: Int, h: Int, coreRect: RectF, currentSpec: CoreSkinSpec) = Unit

    override fun onSpecChanged(spec: CoreSkinSpec, coreRect: RectF) {
        cachedBodyLight = 0
    }

    override fun getTelemetryAnchor(cx: Float, cy: Float, coreRect: RectF, outPoint: PointF) {
        val coreR = coreRect.width() * 0.50f
        outPoint.set(cx + coreR * 0.72f, cy + coreR * 0.74f)
    }

    override fun getOrbitExclusionRadius(coreRect: RectF): Float {
        return coreRect.width() * 0.52f
    }

    private fun ensureShaders(
        bodyLight: Int,
        bodyAmber: Int,
        coreGlow: Int,
        cheekGlow: Int,
        irisColor: Int
    ) {
        if (cachedBodyLight == bodyLight &&
            cachedBodyAmber == bodyAmber &&
            cachedCoreGlow == coreGlow &&
            cachedCheekGlow == cheekGlow &&
            cachedIris == irisColor &&
            ambientAuraShader != null
        ) {
            return
        }
        cachedBodyLight = bodyLight
        cachedBodyAmber = bodyAmber
        cachedCoreGlow = coreGlow
        cachedCheekGlow = cheekGlow
        cachedIris = irisColor

        // Normalized 100f-unit shaders positioned cleanly at draw time via Matrix
        val goldenLight = lerpRgb(bodyLight, GOLDEN_LIGHT, 0.55f)
        val goldenAmber = lerpRgb(bodyAmber, GOLDEN_AMBER, 0.55f)
        ambientAuraShader = RadialGradient(
            0f,
            0f,
            100f,
            intArrayOf(
                withColorAlpha(coreGlow, 232),
                withColorAlpha(goldenLight, 182),
                withColorAlpha(goldenLight, 112),
                withColorAlpha(goldenAmber, 56),
                withColorAlpha(goldenAmber, 20),
                withColorAlpha(goldenAmber, 6),
                Color.TRANSPARENT
            ),
            floatArrayOf(0f, 0.22f, 0.42f, 0.60f, 0.76f, 0.89f, 1f),
            Shader.TileMode.CLAMP
        )

        floorGlowShader = RadialGradient(
            0f,
            0f,
            100f,
            intArrayOf(
                withColorAlpha(coreGlow, 155),
                withColorAlpha(goldenLight, 88),
                withColorAlpha(goldenAmber, 34),
                Color.TRANSPARENT
            ),
            floatArrayOf(0f, 0.34f, 0.68f, 1f),
            Shader.TileMode.CLAMP
        )

        bodyFillShader = RadialGradient(
            -12f,
            -24f,
            118f,
            intArrayOf(
                coreGlow,
                bodyLight,
                lerpRgb(bodyLight, bodyAmber, 0.45f),
                bodyAmber
            ),
            floatArrayOf(0f, 0.44f, 0.82f, 1f),
            Shader.TileMode.CLAMP
        )

        innerChestShader = RadialGradient(
            0f,
            22f,
            56f,
            intArrayOf(
                withColorAlpha(coreGlow, 210),
                withColorAlpha(bodyLight, 95),
                Color.TRANSPARENT
            ),
            floatArrayOf(0f, 0.52f, 1f),
            Shader.TileMode.CLAMP
        )

        wispTailShader = LinearGradient(
            0f,
            28f,
            0f,
            102f,
            intArrayOf(
                withColorAlpha(bodyLight, 230),
                withColorAlpha(bodyAmber, 185),
                withColorAlpha(coreGlow, 215)
            ),
            floatArrayOf(0f, 0.62f, 1f),
            Shader.TileMode.CLAMP
        )

        leftCheekShader = RadialGradient(
            -36f,
            4f,
            20f,
            intArrayOf(withColorAlpha(cheekGlow, 145), withColorAlpha(cheekGlow, 45), Color.TRANSPARENT),
            floatArrayOf(0f, 0.56f, 1f),
            Shader.TileMode.CLAMP
        )
        rightCheekShader = RadialGradient(
            36f,
            4f,
            20f,
            intArrayOf(withColorAlpha(cheekGlow, 145), withColorAlpha(cheekGlow, 45), Color.TRANSPARENT),
            floatArrayOf(0f, 0.56f, 1f),
            Shader.TileMode.CLAMP
        )

        irisGlowShader = LinearGradient(
            0f,
            -16f,
            0f,
            18f,
            intArrayOf(
                irisColor,
                lerpRgb(irisColor, bodyAmber, 0.62f),
                bodyLight
            ),
            floatArrayOf(0f, 0.58f, 1f),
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
        val bodyCfg = spec.lumenSolarBodyOrDefault()

        val bodyLight = when {
            stealth -> StealthVisualPalette.COLOR_STEALTH_CYAN_SOFT
            state.customAccentEnabled -> lerpRgb(state.customPrimaryColor, Color.WHITE, 0.28f)
            else -> bodyCfg.bodyLightColor
        }
        val bodyAmber = when {
            stealth -> StealthVisualPalette.COLOR_STEALTH_CYAN_DIM
            state.customAccentEnabled -> state.customSecondaryColor
            else -> bodyCfg.bodyAmberColor
        }
        val coreGlow = when {
            stealth -> StealthVisualPalette.COLOR_STEALTH_CYAN
            state.customAccentEnabled -> lerpRgb(state.customPrimaryColor, Color.WHITE, 0.78f)
            else -> bodyCfg.coreGlowColor
        }
        val cheekGlow = if (stealth) StealthVisualPalette.COLOR_STEALTH_CYAN_DIM else bodyCfg.cheekGlowColor
        val irisColor = if (stealth) StealthVisualPalette.COLOR_STEALTH_CYAN_DIM else bodyCfg.eyeIrisColor
        val pupilColor = if (stealth) Color.parseColor("#04121A") else bodyCfg.eyePupilColor

        val r = coreR * 0.88f
        val boundHalfX = max(coreR, state.renderBounds.width() * 0.50f)
        val boundHalfY = max(coreR, state.renderBounds.height() * 0.50f)
        val boundMinHalf = min(boundHalfX, boundHalfY)
        val expT = state.expansionProgress()

        ensureShaders(bodyLight, bodyAmber, coreGlow, cheekGlow, irisColor)

        val bodyUnitScale = max(1f, r) / 100f
        bodyShaderMatrix.setScale(bodyUnitScale, bodyUnitScale)
        bodyShaderMatrix.postTranslate(cx, cy)
        bodyFillShader?.setLocalMatrix(bodyShaderMatrix)
        innerChestShader?.setLocalMatrix(bodyShaderMatrix)
        wispTailShader?.setLocalMatrix(bodyShaderMatrix)
        leftCheekShader?.setLocalMatrix(bodyShaderMatrix)
        rightCheekShader?.setLocalMatrix(bodyShaderMatrix)
        irisShaderMatrix.setScale(bodyUnitScale, bodyUnitScale)
        irisGlowShader?.setLocalMatrix(irisShaderMatrix)

        val stealthMul = if (stealth) StealthVisualPalette.GLOW_INTENSITY_FACTOR else 1f
        val glowFactor = spec.glowIntensity * state.customGlowFactor * stealthMul
        val voiceAmp = if (stealth) 0f else state.voiceAmplitude.coerceIn(0f, 1f)
        val tSec = elapsedMs / 1000f

        // Smooth levitation motion (frozen in reduced-motion / stealth / onPause)
        val levWave = if (staticFrame) {
            0f
        } else {
            val levPeriod = max(1200f, bodyCfg.levitationPeriodMs)
            sin((elapsedMs / levPeriod) * (2.0 * PI).toFloat())
        }
        val levOffsetY = -levWave * (r * bodyCfg.levitationAmplitudeRatio * 1.45f)
        val swayTiltDeg = if (staticFrame) 0f else cos(tSec * 1.75f) * 1.8f

        // Joyful tap jump + starburst progression (driven by Choreographer simulation clock)
        val tapElapsed = state.tapBurstElapsedMs
        val tapDurationMs = 760f
        val hasTapBurst = !staticFrame && tapElapsed >= 0f && tapElapsed < tapDurationMs
        val tapP = if (hasTapBurst) (tapElapsed / tapDurationMs).coerceIn(0f, 1f) else 0f
        val jumpArc = if (hasTapBurst) sin(tapP * PI.toFloat()).pow(0.85f) else 0f
        val jumpOffsetY = -jumpArc * r * 0.25f
        val jumpTiltDeg = if (hasTapBurst) sin(tapP * (2f * PI.toFloat())) * 5.5f else 0f
        val squashStretchY = if (hasTapBurst) {
            when {
                tapP < 0.14f -> 1f - 0.08f * (1f - tapP / 0.14f)
                tapP < 0.65f -> 1f + 0.09f * sin(((tapP - 0.14f) / 0.51f) * PI.toFloat())
                else -> 1f - 0.05f * sin(((tapP - 0.65f) / 0.35f) * PI.toFloat())
            }
        } else {
            1f
        }
        val squashStretchX = 1f / squashStretchY

        // 1. Soft golden floor reflection pool beneath the floating entity
        if (!stealth) {
            floorGlowShader?.let { shader ->
                val floorScaleX = 1f - levWave * 0.06f + voiceAmp * 0.16f
                val floorRx = min(boundHalfX * 0.90f, max(r * 0.96f, boundHalfX * 0.64f * expT + r * 0.96f * (1f - expT)) * floorScaleX)
                val floorRy = max(1f, r * 0.96f * 0.28f)
                val floorCy = cy + r * 1.12f
                val floorAlpha = ((86f + 38f * pulse + 88f * voiceAmp + 52f * jumpArc) * glowFactor)
                    .toInt().coerceIn(0, 220)
                auraShaderMatrix.setScale(max(1f, floorRx) / 100f, floorRy / 100f)
                auraShaderMatrix.postTranslate(cx, floorCy)
                shader.setLocalMatrix(auraShaderMatrix)
                floorGlowPaint.shader = shader
                floorGlowPaint.alpha = floorAlpha
                auraRect.set(cx - floorRx, floorCy - floorRy, cx + floorRx, floorCy + floorRy)
                canvas.drawOval(auraRect, floorGlowPaint)
                floorGlowPaint.shader = null
            }
        }

        // 2. Wide, seamless golden aura (#FFD166 -> #FF9F1C) expanding cleanly into renderBounds
        val auraShiftY = (levOffsetY + jumpOffsetY) * 0.40f
        val auraCy = cy - r * 0.02f + auraShiftY
        val auraPulseMul = 1f + 0.04f * pulse + 0.12f * jumpArc + 0.18f * voiceAmp
        val maxSafeAuraRx = max(1f, boundHalfX * 0.985f)
        val maxSafeAuraRy = max(1f, boundHalfY * 0.985f - kotlin.math.abs(auraShiftY - r * 0.02f))
        val auraRx = min(maxSafeAuraRx, max(r * 2.15f, boundHalfX * 0.95f) * auraPulseMul)
        val auraRy = min(maxSafeAuraRy, max(r * 2.15f, boundHalfY * 0.95f) * auraPulseMul)
        val auraAlpha = ((148f + 48f * pulse + 92f * voiceAmp + 72f * jumpArc) * glowFactor)
            .toInt().coerceIn(0, 250)
        if (auraAlpha > 2) {
            ambientAuraShader?.let { shader ->
                auraShaderMatrix.setScale(max(1f, auraRx) / 100f, max(1f, auraRy) / 100f)
                auraShaderMatrix.postTranslate(cx, auraCy)
                shader.setLocalMatrix(auraShaderMatrix)
                auraPaint.shader = shader
                auraPaint.alpha = auraAlpha
                auraRect.set(cx - auraRx, auraCy - auraRy, cx + auraRx, auraCy + auraRy)
                canvas.drawOval(auraRect, auraPaint)
                auraPaint.shader = null
            }
        }

        // Voice-volume golden light pulse rings when speaking in voice command
        if (!stealth && (voiceAmp > 0.025f || state.isVoiceListening)) {
            val effectiveVoice = max(voiceAmp, if (state.isVoiceListening) 0.12f else 0f)
            val ringProgress = (tSec * 1.9f) % 1f
            val maxVoiceR = max(minDim * 0.47f, boundMinHalf * 0.94f)
            for (waveIdx in 0 until 2) {
                val p = (ringProgress + waveIdx * 0.5f) % 1f
                val fade = (1f - p).pow(1.45f)
                val targetSpanR = max(r * (0.58f + 0.34f * effectiveVoice), (maxVoiceR - r * 0.94f) * (0.78f + 0.22f * effectiveVoice))
                val ringR = min(maxVoiceR, r * 0.94f + targetSpanR * p)
                voiceRingPaint.strokeWidth = state.scaledStroke(
                    0.008f * (1f + effectiveVoice * 1.1f) * (1f - 0.45f * p),
                    minPx = 1.2f
                )
                voiceRingPaint.color = withColorAlpha(
                    if (waveIdx == 0) GOLDEN_LIGHT else GOLDEN_AMBER,
                    ((88f + 150f * effectiveVoice) * fade * glowFactor).toInt().coerceIn(0, 235)
                )
                canvas.drawCircle(cx, cy + levOffsetY * 0.5f, ringR, voiceRingPaint)
            }
        }

        // 3. Upward-rising golden starlight particles & sparkles filling renderBounds around the entity
        val strokeComp = state.strokeCompFactor()
        if (!stealth && spec.particles.enabled && spec.particles.count > 0) {
            drawRisingStarlightParticles(
                canvas = canvas,
                cx = cx,
                cy = cy,
                r = r,
                boundHalfX = boundHalfX,
                boundHalfY = boundHalfY,
                strokeComp = strokeComp,
                elapsedMs = elapsedMs,
                pulse = pulse,
                voiceAmp = voiceAmp,
                primaryColor = spec.particles.primaryColor,
                secondaryColor = spec.particles.secondaryColor,
                coreGlow = coreGlow,
                count = spec.particles.count,
                speedScale = spec.particles.speedScale,
                alphaScale = spec.particles.alphaScale * glowFactor
            )
        }

        // 4. Tap Starlight Explosion (ring + 14 golden starlight sparks)
        if (hasTapBurst) {
            drawTapStarlightExplosion(
                canvas = canvas,
                state = state,
                cx = cx,
                cy = cy + jumpOffsetY * 0.6f,
                r = r,
                boundMinHalf = boundMinHalf,
                progress = tapP,
                bodyLight = bodyLight,
                bodyAmber = bodyAmber,
                coreGlow = coreGlow
            )
        }

        // 5. Floating Luminous Entity Body (with levitation, gentle sway, breath & tap bounce)
        val breathScale = 1f + spec.breathScaleAmp * pulse + voiceAmp * 0.045f
        val totalScaleX = breathScale * squashStretchX
        val totalScaleY = breathScale * squashStretchY
        val pressScale = if (state.isPressed && !hasTapBurst) 0.94f else 1f

        canvas.save()
        canvas.translate(0f, levOffsetY + jumpOffsetY)
        canvas.rotate(swayTiltDeg + jumpTiltDeg, cx, cy)
        canvas.scale(totalScaleX * pressScale, totalScaleY * pressScale, cx, cy)

        val tailSway = if (staticFrame) 0f else sin(tSec * 2.65f) * r * 0.068f
        val tailTipWave = if (staticFrame) 0f else cos(tSec * 2.65f - 0.85f) * r * 0.042f
        val armLift = if (hasTapBurst) jumpArc * r * 0.11f else levWave * r * 0.028f

        // 5a. Small glowing nub arms behind torso curve
        buildArmPaths(cx, cy, r, armLift)
        bodyPaint.shader = bodyFillShader
        bodyPaint.alpha = if (stealth) 215 else 246
        canvas.drawPath(leftArmPath, bodyPaint)
        canvas.drawPath(rightArmPath, bodyPaint)

        // 5b. Secondary translucent side wisp near tail base
        if (!stealth) {
            buildTailSecondaryWisp(cx, cy, r, tailSway)
            bodyPaint.shader = wispTailShader
            bodyPaint.alpha = 185
            canvas.drawPath(tailWispPath, bodyPaint)
        }

        // 5c. Main luminous head + torso + swirling tail silhouette
        buildEntitySilhouettePath(cx, cy, r, tailSway, tailTipWave)
        bodyPaint.shader = bodyFillShader
        bodyPaint.alpha = if (stealth) 222 else 255
        canvas.drawPath(bodyPath, bodyPaint)
        bodyPaint.shader = null

        // Soft glowing chest/core pulse inside the ethereal body
        innerGlowPaint.shader = innerChestShader
        innerGlowPaint.alpha = ((135f + 75f * pulse + 65f * voiceAmp) * glowFactor).toInt().coerceIn(0, 235)
        canvas.drawCircle(cx, cy + r * 0.18f, r * 0.56f, innerGlowPaint)
        innerGlowPaint.shader = null

        // Soft luminous rim contour around the silhouette
        bodyRimPaint.strokeWidth = max(1.3f, r * 0.032f * strokeComp)
        bodyRimPaint.color = withColorAlpha(
            coreGlow,
            StealthVisualPalette.scaleAlpha((155 + (65 * pulse).toInt()).coerceIn(0, 240), stealth)
        )
        canvas.drawPath(bodyPath, bodyRimPaint)

        // 5d. Rosy-peach glowing cheeks
        if (!stealth) {
            val cheekAlpha = (145 + (35 * pulse).toInt() + (45 * jumpArc).toInt()).coerceIn(0, 225)
            cheekPaint.alpha = cheekAlpha
            cheekPaint.shader = leftCheekShader
            canvas.drawCircle(cx - r * 0.36f, cy + r * 0.04f, r * 0.20f, cheekPaint)
            cheekPaint.shader = rightCheekShader
            canvas.drawCircle(cx + r * 0.36f, cy + r * 0.04f, r * 0.20f, cheekPaint)
            cheekPaint.shader = null
        }

        // 5e. Expressive eyes (natural blink + cheerful ^ ^ closed eyes on tap + voice glow)
        val blinkClosedFactor = computeBlinkFactor(elapsedMs, bodyCfg.blinkIntervalMs, staticFrame)
        val happySquint = if (hasTapBurst && tapP in 0.08f..0.72f) {
            sin(((tapP - 0.08f) / 0.64f) * PI.toFloat()).pow(0.45f)
        } else {
            0f
        }
        val effectiveBlink = max(blinkClosedFactor, happySquint)

        drawEntityEye(
            canvas = canvas,
            eyeCx = cx - r * 0.245f,
            eyeCy = cy - r * 0.135f,
            r = r,
            strokeComp = strokeComp,
            isRightEye = false,
            blinkClosed = effectiveBlink,
            irisColor = irisColor,
            pupilColor = pupilColor,
            coreGlow = coreGlow,
            bodyAmber = bodyAmber,
            stealth = stealth,
            jumpSparkle = jumpArc,
            voiceAmp = voiceAmp
        )
        drawEntityEye(
            canvas = canvas,
            eyeCx = cx + r * 0.245f,
            eyeCy = cy - r * 0.135f,
            r = r,
            strokeComp = strokeComp,
            isRightEye = true,
            blinkClosed = effectiveBlink,
            irisColor = irisColor,
            pupilColor = pupilColor,
            coreGlow = coreGlow,
            bodyAmber = bodyAmber,
            stealth = stealth,
            jumpSparkle = jumpArc,
            voiceAmp = voiceAmp
        )

        // 5f. Gentle happy curved smile
        val smileWidth = r * (0.145f + 0.032f * jumpArc)
        val smileY = cy + r * (0.075f - 0.012f * jumpArc)
        val smileDip = r * (0.088f + 0.030f * jumpArc)
        smilePath.reset()
        smilePath.moveTo(cx - smileWidth, smileY)
        smilePath.quadTo(cx, smileY + smileDip, cx + smileWidth, smileY)
        featureStrokePaint.strokeWidth = max(1.6f, r * 0.034f * strokeComp)
        featureStrokePaint.color = if (stealth) {
            StealthVisualPalette.COLOR_STEALTH_CYAN_DIM
        } else {
            lerpRgb(pupilColor, bodyAmber, 0.36f)
        }
        canvas.drawPath(smilePath, featureStrokePaint)

        canvas.restore() // end body transform

        // 6. Discreet battery telemetry halo arc (only when charging or battery <= 15%)
        if (state.isCharging || state.batteryLevelPercent <= 15) {
            val arcR = coreR * 1.07f
            workRect.set(cx - arcR, cy - arcR, cx + arcR, cy + arcR)
            val bColor = when {
                stealth && !state.isCharging -> StealthVisualPalette.COLOR_STEALTH_AMBER
                stealth -> StealthVisualPalette.COLOR_STEALTH_CYAN
                state.isCharging -> spec.telemetry.batteryChargingColor
                else -> spec.telemetry.batteryLowColor
            }
            val sweepDeg = 36f + (state.batteryLevelPercent / 100f) * 68f
            val baseA = if (state.isCharging) 74 + (44 * pulse).toInt() else 84 + (46 * pulse).toInt()
            batteryArcPaint.strokeWidth = state.scaledStroke(0.0085f, minPx = 1.4f)
            batteryArcPaint.color = withColorAlpha(bColor, StealthVisualPalette.scaleAlpha(baseA, stealth))
            canvas.drawArc(workRect, 90f - sweepDeg * 0.5f, sweepDeg, false, batteryArcPaint)
        }
    }

    private fun computeBlinkFactor(elapsedMs: Float, blinkIntervalMs: Float, staticFrame: Boolean): Float {
        if (staticFrame) return 0f
        val interval = max(1800f, blinkIntervalMs)
        val cycleIndex = (elapsedMs / interval).toInt()
        val localMs = elapsedMs % interval
        val blinkDur = 170f
        if (localMs < blinkDur) {
            return sin((localMs / blinkDur) * PI.toFloat()).coerceIn(0f, 1f)
        }
        // Occasional playful double-blink every 3rd cycle
        if (cycleIndex % 3 == 1 && localMs in 260f..(260f + blinkDur)) {
            return sin(((localMs - 260f) / blinkDur) * PI.toFloat()).coerceIn(0f, 1f)
        }
        return 0f
    }

    private fun buildEntitySilhouettePath(
        cx: Float,
        cy: Float,
        r: Float,
        tailSway: Float,
        tailTipWave: Float
    ) {
        bodyPath.reset()
        // Start near top-center crest and build the curved hair tuft + rounded head + swirling tail
        bodyPath.moveTo(cx - r * 0.04f, cy - r * 0.69f)
        // Little flame hair tuft at top curving right
        bodyPath.cubicTo(
            cx + r * 0.08f, cy - r * 0.85f,
            cx + r * 0.24f, cy - r * 0.87f,
            cx + r * 0.30f, cy - r * 0.78f
        )
        bodyPath.cubicTo(
            cx + r * 0.24f, cy - r * 0.75f,
            cx + r * 0.22f, cy - r * 0.70f,
            cx + r * 0.28f, cy - r * 0.66f
        )
        // Right side of rounded head down to cheek
        bodyPath.cubicTo(
            cx + r * 0.56f, cy - r * 0.55f,
            cx + r * 0.66f, cy - r * 0.24f,
            cx + r * 0.63f, cy - r * 0.02f
        )
        // Small cute right-side wisp flare
        bodyPath.cubicTo(
            cx + r * 0.70f, cy + r * 0.04f,
            cx + r * 0.73f, cy + r * 0.09f,
            cx + r * 0.61f, cy + r * 0.13f
        )
        // Under right cheek into torso
        bodyPath.cubicTo(
            cx + r * 0.54f, cy + r * 0.21f,
            cx + r * 0.42f, cy + r * 0.23f,
            cx + r * 0.36f, cy + r * 0.28f
        )
        // Right side of torso tapering into swirling wisp tail
        bodyPath.cubicTo(
            cx + r * 0.44f, cy + r * 0.49f,
            cx + r * 0.38f + tailSway * 0.45f, cy + r * 0.78f,
            cx + r * 0.11f + tailSway + tailTipWave * 0.6f, cy + r * 0.99f + tailTipWave * 0.35f
        )
        // Curled tip of the tail oscillating gently
        bodyPath.cubicTo(
            cx + r * 0.02f + tailSway + tailTipWave, cy + r * 1.04f + tailTipWave * 0.45f,
            cx - r * 0.04f + tailSway * 0.8f + tailTipWave * 0.7f, cy + r * 1.00f + tailTipWave * 0.25f,
            cx + r * 0.04f + tailSway * 0.6f, cy + r * 0.92f
        )
        // Left inner curve of swirling tail back up to torso
        bodyPath.cubicTo(
            cx + r * 0.12f + tailSway * 0.35f, cy + r * 0.80f,
            cx - r * 0.25f, cy + r * 0.68f,
            cx - r * 0.34f, cy + r * 0.28f
        )
        // Under left cheek
        bodyPath.cubicTo(
            cx - r * 0.43f, cy + r * 0.23f,
            cx - r * 0.58f, cy + r * 0.19f,
            cx - r * 0.63f, cy + r * 0.02f
        )
        // Left head contour back up to top crest
        bodyPath.cubicTo(
            cx - r * 0.67f, cy - r * 0.28f,
            cx - r * 0.44f, cy - r * 0.66f,
            cx - r * 0.04f, cy - r * 0.69f
        )
        bodyPath.close()
    }

    private fun buildTailSecondaryWisp(cx: Float, cy: Float, r: Float, tailSway: Float) {
        tailWispPath.reset()
        tailWispPath.moveTo(cx + r * 0.31f, cy + r * 0.52f)
        tailWispPath.cubicTo(
            cx + r * 0.49f + tailSway * 0.5f, cy + r * 0.62f,
            cx + r * 0.54f + tailSway * 0.7f, cy + r * 0.74f,
            cx + r * 0.42f + tailSway * 0.8f, cy + r * 0.82f
        )
        tailWispPath.cubicTo(
            cx + r * 0.41f + tailSway * 0.4f, cy + r * 0.72f,
            cx + r * 0.36f, cy + r * 0.66f,
            cx + r * 0.27f, cy + r * 0.66f
        )
        tailWispPath.close()
    }

    private fun buildArmPaths(cx: Float, cy: Float, r: Float, armLift: Float) {
        leftArmPath.reset()
        leftArmPath.moveTo(cx - r * 0.31f, cy + r * 0.29f)
        leftArmPath.cubicTo(
            cx - r * 0.49f, cy + r * 0.37f - armLift,
            cx - r * 0.52f, cy + r * 0.54f - armLift,
            cx - r * 0.40f, cy + r * 0.56f - armLift
        )
        leftArmPath.cubicTo(
            cx - r * 0.31f, cy + r * 0.55f - armLift * 0.5f,
            cx - r * 0.27f, cy + r * 0.44f,
            cx - r * 0.27f, cy + r * 0.36f
        )
        leftArmPath.close()

        rightArmPath.reset()
        rightArmPath.moveTo(cx + r * 0.31f, cy + r * 0.29f)
        rightArmPath.cubicTo(
            cx + r * 0.49f, cy + r * 0.37f - armLift,
            cx + r * 0.52f, cy + r * 0.54f - armLift,
            cx + r * 0.40f, cy + r * 0.56f - armLift
        )
        rightArmPath.cubicTo(
            cx + r * 0.31f, cy + r * 0.55f - armLift * 0.5f,
            cx + r * 0.27f, cy + r * 0.44f,
            cx + r * 0.27f, cy + r * 0.36f
        )
        rightArmPath.close()
    }

    private fun drawEntityEye(
        canvas: Canvas,
        eyeCx: Float,
        eyeCy: Float,
        r: Float,
        strokeComp: Float,
        isRightEye: Boolean,
        blinkClosed: Float,
        irisColor: Int,
        pupilColor: Int,
        coreGlow: Int,
        bodyAmber: Int,
        stealth: Boolean,
        jumpSparkle: Float,
        voiceAmp: Float
    ) {
        val eyeRx = r * 0.165f
        val eyeRy = r * 0.195f
        val browColor = if (stealth) {
            StealthVisualPalette.COLOR_STEALTH_CYAN_DIM
        } else {
            lerpRgb(irisColor, bodyAmber, 0.35f)
        }

        // Delicate arched eyebrow
        val browDrop = blinkClosed * r * 0.04f
        browPath.reset()
        browPath.moveTo(eyeCx - eyeRx * 0.85f, eyeCy - eyeRy * 1.18f + browDrop)
        browPath.quadTo(
            eyeCx,
            eyeCy - eyeRy * 1.44f + browDrop,
            eyeCx + eyeRx * 0.85f,
            eyeCy - eyeRy * 1.16f + browDrop
        )
        featureStrokePaint.strokeWidth = max(1.1f, r * 0.022f * strokeComp)
        featureStrokePaint.color = withColorAlpha(browColor, StealthVisualPalette.scaleAlpha(185, stealth))
        canvas.drawPath(browPath, featureStrokePaint)

        if (blinkClosed >= 0.72f) {
            // Happy closed-eye arc (^ ^) during blink or cheerful tap hop
            blinkArcPath.reset()
            blinkArcPath.moveTo(eyeCx - eyeRx * 0.88f, eyeCy + eyeRy * 0.10f)
            blinkArcPath.quadTo(
                eyeCx,
                eyeCy - eyeRy * 0.46f,
                eyeCx + eyeRx * 0.88f,
                eyeCy + eyeRy * 0.10f
            )
            featureStrokePaint.strokeWidth = max(2.0f, r * 0.038f * strokeComp)
            featureStrokePaint.color = if (voiceAmp > 0.08f && !stealth) {
                lerpRgb(pupilColor, GOLDEN_LIGHT, voiceAmp * 0.55f)
            } else {
                pupilColor
            }
            canvas.drawPath(blinkArcPath, featureStrokePaint)
            return
        }

        val openScaleY = (1f - blinkClosed * 0.82f).coerceIn(0.18f, 1f)
        val tilt = if (isRightEye) -7f else 7f

        canvas.save()
        canvas.translate(eyeCx, eyeCy)
        canvas.rotate(tilt)
        canvas.scale(1f, openScaleY)

        // Subtle warm sclera highlight on outer edge
        val scleraShiftX = if (isRightEye) eyeRx * 0.16f else -eyeRx * 0.16f
        eyeRect.set(
            -eyeRx + scleraShiftX * 0.45f,
            -eyeRy * 0.96f,
            eyeRx + scleraShiftX * 0.75f,
            eyeRy * 0.98f
        )
        scleraPaint.color = if (stealth) StealthVisualPalette.COLOR_STEALTH_CYAN_SOFT else Color.parseColor("#FFF4DE")
        scleraPaint.alpha = StealthVisualPalette.scaleAlpha(235, stealth)
        canvas.drawOval(eyeRect, scleraPaint)

        // Deep espresso-brown eye base
        eyeRect.set(-eyeRx * 0.92f, -eyeRy * 0.96f, eyeRx * 0.92f, eyeRy * 0.96f)
        pupilPaint.color = pupilColor
        canvas.drawOval(eyeRect, pupilPaint)

        // Lower warm amber iris crescent (brightens smoothly with voice volume)
        eyeRect.set(-eyeRx * 0.78f, -eyeRy * 0.10f, eyeRx * 0.78f, eyeRy * 0.88f)
        irisPaint.shader = irisGlowShader
        irisPaint.alpha = StealthVisualPalette.scaleAlpha((225f + 30f * voiceAmp).toInt().coerceIn(0, 255), stealth)
        canvas.drawOval(eyeRect, irisPaint)
        irisPaint.shader = null

        // Voice-reactive golden iris inner shimmer
        if (voiceAmp > 0.04f && !stealth) {
            eyeRect.set(-eyeRx * 0.72f, -eyeRy * 0.04f, eyeRx * 0.72f, eyeRy * 0.82f)
            catchlightPaint.color = withColorAlpha(GOLDEN_LIGHT, (125f * voiceAmp).toInt().coerceIn(0, 165))
            canvas.drawOval(eyeRect, catchlightPaint)
        }

        // Inner dark pupil center overlapping upper part of iris
        eyeRect.set(-eyeRx * 0.62f, -eyeRy * 0.72f, eyeRx * 0.62f, eyeRy * 0.56f)
        pupilPaint.color = pupilColor
        canvas.drawOval(eyeRect, pupilPaint)

        // Crisp white & golden voice-reactive specular catchlights
        catchlightPaint.color = if (stealth) StealthVisualPalette.COLOR_STEALTH_CYAN else Color.WHITE
        val catchR = eyeRx * (0.31f + 0.08f * jumpSparkle + 0.09f * voiceAmp)
        canvas.drawCircle(-eyeRx * 0.28f, -eyeRy * 0.34f, catchR, catchlightPaint)
        catchlightPaint.color = withColorAlpha(
            if (voiceAmp > 0.10f && !stealth) GOLDEN_LIGHT else coreGlow,
            StealthVisualPalette.scaleAlpha((205f + 50f * voiceAmp).toInt().coerceIn(0, 255), stealth)
        )
        canvas.drawCircle(eyeRx * 0.30f, eyeRy * 0.36f, eyeRx * (0.12f + 0.08f * voiceAmp), catchlightPaint)

        canvas.restore()
    }

    private fun drawRisingStarlightParticles(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        r: Float,
        boundHalfX: Float,
        boundHalfY: Float,
        strokeComp: Float,
        elapsedMs: Float,
        pulse: Float,
        voiceAmp: Float,
        primaryColor: Int,
        secondaryColor: Int,
        coreGlow: Int,
        count: Int,
        speedScale: Float,
        alphaScale: Float
    ) {
        val activeCount = min(count, risingSeeds.size)
        val tSec = elapsedMs / 1000f
        val riseSpan = max(r * 2.45f, boundHalfY * 1.84f)
        val baseBottom = cy + max(r * 1.05f, boundHalfY * 0.90f)
        val maxLateral = max(r * 1.48f, boundHalfX * 0.90f)

        for (i in 0 until activeCount) {
            val seed = risingSeeds[i]
            val progress = (seed.phase + tSec * seed.speed * speedScale) % 1f
            val fade = sin(progress * PI.toFloat()).coerceIn(0f, 1f)
            val twinkle = 0.68f + 0.32f * sin(tSec * 4.5f + i * 1.3f)
            val alpha = ((225f + 45f * voiceAmp) * fade * twinkle * alphaScale)
                .toInt().coerceIn(0, 255)
            if (alpha <= 6) continue

            val px = cx + seed.xSpread * maxLateral * (0.76f + 0.24f * progress) +
                sin(progress * seed.swayFreq * (2f * PI.toFloat()) + i) * r * seed.swayAmp
            val py = baseBottom - progress * riseSpan
            val particleSize = max(
                1.0f,
                r * (0.022f + 0.036f * seed.sizeRatio) * (0.72f + 0.28f * fade + 0.15f * pulse) * strokeComp
            )

            val color = when {
                seed.isFourPointStar && i % 2 == 0 -> coreGlow
                seed.useSecondary -> secondaryColor
                else -> primaryColor
            }
            particlePaint.color = withColorAlpha(color, alpha)

            if (seed.isFourPointStar) {
                drawFourPointStar(canvas, px, py, particleSize * 1.45f, particlePaint)
            } else {
                canvas.drawCircle(px, py, particleSize, particlePaint)
            }
        }
    }

    private fun drawTapStarlightExplosion(
        canvas: Canvas,
        state: CoreRenderState,
        cx: Float,
        cy: Float,
        r: Float,
        boundMinHalf: Float,
        progress: Float,
        bodyLight: Int,
        bodyAmber: Int,
        coreGlow: Int
    ) {
        val easeOut = 1f - (1f - progress).pow(2.4f)
        val fade = (1f - progress).pow(1.45f)
        val strokeComp = state.strokeCompFactor()

        // Expanding golden halo ring
        val maxRingR = max(r * 1.63f, boundMinHalf * 0.92f)
        val burstR = r * 0.55f + (maxRingR - r * 0.55f) * easeOut
        burstRingPaint.strokeWidth = state.scaledStroke(0.013f * (1f - 0.65f * progress), minPx = 1.4f)
        burstRingPaint.color = withColorAlpha(bodyLight, (235f * fade).toInt().coerceIn(0, 255))
        canvas.drawCircle(cx, cy, burstR, burstRingPaint)

        // Radial 4-point star sparkles & glowing orbs bursting outward
        val sparkSpreadSpan = max(r * 1.12f, boundMinHalf * 0.88f - r * 0.38f)
        for (i in burstSeeds.indices) {
            val seed = burstSeeds[i]
            val dist = r * 0.38f + sparkSpreadSpan * seed.distanceScale * easeOut
            val sx = cx + cos(seed.angleRad) * dist
            val sy = cy + sin(seed.angleRad) * dist
            val sparkSize = max(1.2f, r * 0.072f * seed.sizeScale * (1.15f - 0.45f * progress) * strokeComp)
            val color = when (i % 3) {
                0 -> coreGlow
                1 -> bodyLight
                else -> bodyAmber
            }
            particlePaint.color = withColorAlpha(color, (250f * fade).toInt().coerceIn(0, 255))
            if (seed.isFourPointStar) {
                canvas.save()
                canvas.rotate(progress * 65f + seed.spinOffset * 35f, sx, sy)
                drawFourPointStar(canvas, sx, sy, sparkSize * 1.55f, particlePaint)
                canvas.restore()
            } else {
                canvas.drawCircle(sx, sy, sparkSize * 0.78f, particlePaint)
            }
        }
    }

    private fun drawFourPointStar(canvas: Canvas, x: Float, y: Float, radius: Float, paint: Paint) {
        val inner = radius * 0.28f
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
        private val GOLDEN_LIGHT = Color.parseColor("#FFD166")
        private val GOLDEN_AMBER = Color.parseColor("#FF9F1C")
    }
}
