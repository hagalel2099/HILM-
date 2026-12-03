package com.nossouniverso.launcher.ui.views

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PointF
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.PorterDuffXfermode
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.SweepGradient
import android.graphics.Typeface
import android.os.Build
import android.provider.Settings
import android.util.AttributeSet
import android.view.Choreographer
import android.view.View
import com.nossouniverso.launcher.R
import com.nossouniverso.launcher.data.CoreSkinColorHarmonizer
import com.nossouniverso.launcher.data.CoreSkinDefaults
import com.nossouniverso.launcher.model.CoreBodyMode
import com.nossouniverso.launcher.model.CoreMaterialFinish
import com.nossouniverso.launcher.model.CoreOrbVisualSpec
import com.nossouniverso.launcher.model.CoreSkinSpec
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Renders the central HILM nucleus over the wallpaper and animates 3 independent,
 * inclined 3D elliptical orbits with smooth crossings, perspective depth, and luminous trails.
 *
 * Supports native Classic/Maya modes as well as external commercial CoreSkinSpec packages
 * while preserving the spherical geometry, Kepler physics, telemetry, and Choreographer loop.
 */
class HilmCoreView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private class CompiledOrbSpec(val visual: CoreOrbVisualSpec) {
        val minorFactor: Float = sqrt(1f - visual.eccentricity * visual.eccentricity)
        val cosW: Float = cos(visual.argPeriapsisRad)
        val sinW: Float = sin(visual.argPeriapsisRad)
        val cosI: Float = cos(Math.toRadians(visual.inclinationDeg.toDouble())).toFloat()
        val sinI: Float = sin(Math.toRadians(visual.inclinationDeg.toDouble())).toFloat()
        val cosY: Float = cos(Math.toRadians(visual.yawDeg.toDouble())).toFloat()
        val sinY: Float = sin(Math.toRadians(visual.yawDeg.toDouble())).toFloat()
        val cosR: Float = cos(Math.toRadians(visual.rollDeg.toDouble())).toFloat()
        val sinR: Float = sin(Math.toRadians(visual.rollDeg.toDouble())).toFloat()
    }

    private class ProjectedPoint {
        var x: Float = 0f
        var y: Float = 0f
        var z: Float = 0f
        var scale: Float = 1f
    }

    private data class ParticleSeed(
        val angleOffset: Float,
        val radialMin: Float,
        val radialMax: Float,
        val speed: Float,
        val phase: Float,
        val sizeRatio: Float,
        val useSecondary: Boolean
    )

    private interface CoreBodyDrawer {
        fun onSizeChanged(w: Int, h: Int, coreRect: RectF)
        fun onSpecChanged(spec: CoreSkinSpec, coreRect: RectF)
        fun drawBody(
            canvas: Canvas,
            cx: Float,
            cy: Float,
            minDim: Float,
            pulse: Float,
            elapsedMs: Float,
            spec: CoreSkinSpec
        )
        fun getTelemetryAnchor(cx: Float, cy: Float, coreRect: RectF, outPoint: PointF) {
            val coreR = coreRect.width() * 0.50f
            outPoint.set(cx + coreR * 0.72f, cy + coreR * 0.72f)
        }
    }

    private var explicitSkinSpec: CoreSkinSpec? = null
    private var activeSkinSpec: CoreSkinSpec = CoreSkinDefaults.classicDefaultSpec()
    private var activeCompiledOrbs: List<CompiledOrbSpec> =
        activeSkinSpec.orbs.map { CompiledOrbSpec(it) }
    private var activeOrbSignature: String = ""

    var mayaThemeMode: Boolean = false
        set(value) {
            if (field != value) {
                field = value
                if (explicitSkinSpec == null) {
                    applyEffectiveSpec(resolveFallbackNativeSpec())
                }
                invalidate()
            }
        }

    var customAccentEnabled: Boolean = false
        set(value) {
            if (field != value) {
                field = value
                invalidate()
            }
        }

    var customPrimaryColor: Int = Color.parseColor("#22D3EE")
        set(value) {
            if (field != value) {
                field = value
                invalidate()
            }
        }

    var customSecondaryColor: Int = Color.parseColor("#F59E0B")
        set(value) {
            if (field != value) {
                field = value
                invalidate()
            }
        }

    var glowIntensityPercent: Int = 68
        set(value) {
            val clean = value.coerceIn(0, 100)
            if (field != clean) {
                field = clean
                invalidate()
            }
        }

    /**
     * Applies an external or native CoreSkinSpec. Pass null to revert to native theme mode.
     * Resource/LUT caches are rebuilt outside onDraw() to avoid frame allocations.
     */
    fun applyCoreSkin(spec: CoreSkinSpec?) {
        explicitSkinSpec = spec
        applyEffectiveSpec(spec ?: resolveFallbackNativeSpec())
        invalidate()
    }

    fun getCurrentSkinId(): String = activeSkinSpec.skinId

    private fun resolveFallbackNativeSpec(): CoreSkinSpec {
        return if (mayaThemeMode) {
            CoreSkinDefaults.mayaNativeSpec()
        } else {
            CoreSkinDefaults.classicDefaultSpec()
        }
    }

    private fun applyEffectiveSpec(spec: CoreSkinSpec) {
        val normalizedOrbs = if (spec.orbs.size == 3) {
            spec.orbs
        } else {
            CoreSkinDefaults.classicOrbSpecs()
        }
        val cleanSpec = if (normalizedOrbs === spec.orbs) spec else spec.copy(orbs = normalizedOrbs)
        activeSkinSpec = cleanSpec
        activeCompiledOrbs = normalizedOrbs.map { CompiledOrbSpec(it) }

        val sig = buildOrbSignature(normalizedOrbs)
        if (sig != activeOrbSignature) {
            activeOrbSignature = sig
            rebuildOrbCaches(normalizedOrbs)
        }
        classicDrawer.onSpecChanged(cleanSpec, coreRect)
        mayaDrawer.onSpecChanged(cleanSpec, coreRect)
        packagedDrawer.onSpecChanged(cleanSpec, coreRect)
    }

    private fun buildOrbSignature(orbs: List<CoreOrbVisualSpec>): String {
        val sb = StringBuilder(128)
        orbs.forEach { o ->
            sb.append(o.coreColor).append(':')
                .append(o.midColor).append(':')
                .append(o.edgeColor).append(':')
                .append(o.haloColor).append(':')
                .append(o.trailR).append(',').append(o.trailG).append(',').append(o.trailB).append(':')
                .append(o.trailCoreR).append(',').append(o.trailCoreG).append(',').append(o.trailCoreB)
                .append('|')
        }
        return sb.toString()
    }

    private fun withAlpha(color: Int, alpha: Int): Int {
        return Color.argb(alpha.coerceIn(0, 255), Color.red(color), Color.green(color), Color.blue(color))
    }

    private fun customGlowFactor(): Float {
        if (!customAccentEnabled) return 1f
        return (glowIntensityPercent / 68f).coerceIn(0f, 1.55f)
    }

    private var coreSourceBitmap: Bitmap? = null
    private var coreScaledBitmap: Bitmap? = null
    private var coreGlowBitmap: Bitmap? = null
    private var mayaPortraitSourceBitmap: Bitmap? = null
    private var mayaPortraitScaledBitmap: Bitmap? = null
    private val mayaPortraitRect = RectF()
    private val mayaClipPath = Path()
    private val mayaRingPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val mayaBevelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
    }
    private val mayaCircuitPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
    }
    private val mayaScanlinePaint = Paint(Paint.ANTI_ALIAS_FLAG)

    private val orbBitmaps = arrayOfNulls<Bitmap>(3)
    private val trailPuffBitmaps = arrayOfNulls<Bitmap>(3)
    private val coreRect = RectF()
    private val orbDestRect = RectF()
    private val puffDestRect = RectF()
    private val pillAnchorPoint = PointF()

    private val bitmapPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val coreGlowPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
        xfermode = PorterDuffXfermode(PorterDuff.Mode.ADD)
    }
    private val trailPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val batteryAuraPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
    }
    private val particlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val coreNotifBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val coreNotifStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
    }
    private val coreNotifDotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val coreNotifTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
    }
    private val coreNotifRect = RectF()

    private var batteryLevelPercent: Int = 100
    private var isCharging: Boolean = false
    private var activeNotificationCount: Int = 0

    private val breathPeriodMs = 4000f
    private val trailSegments = 126
    private val trailArcRad = 2.65f
    private val filamentLimit = (trailSegments * 0.68f).toInt()
    private val trailBuffers = Array(3) { Array(trailSegments + 1) { ProjectedPoint() } }
    private val plasmaColorTable = Array(3) { IntArray(trailSegments) }
    private val filamentColorTable = Array(3) { IntArray(trailSegments) }
    private val workAdjX = FloatArray(3)
    private val workAdjY = FloatArray(3)
    private val workAdjZ = FloatArray(3)
    private val headDepths = FloatArray(3)
    private val sortedIndices = intArrayOf(0, 1, 2)

    private val particleSeeds = List(MAX_CORE_PARTICLES) { i ->
        val golden = (i * 2.3999632f)
        ParticleSeed(
            angleOffset = golden,
            radialMin = 0.54f + (i % 4) * 0.045f,
            radialMax = 0.88f + (i % 3) * 0.07f,
            speed = 0.34f + (i % 5) * 0.09f,
            phase = (i * 0.17f) % 1f,
            sizeRatio = (i % 6) / 5f,
            useSecondary = (i % 3 == 0)
        )
    }

    private var lastFrameTimeMs: Double = -1.0
    private var simulationTimeMs: Double = 0.0
    private var isLoopRunning: Boolean = false
    private var isHostResumed: Boolean = true

    private val frameCallback = object : Choreographer.FrameCallback {
        override fun doFrame(frameTimeNanos: Long) {
            if (!isLoopRunning) return
            val nowMs = frameTimeNanos / 1_000_000.0
            if (lastFrameTimeMs >= 0.0) {
                val deltaMs = (nowMs - lastFrameTimeMs).coerceIn(0.0, 100.0)
                simulationTimeMs += deltaMs
            }
            lastFrameTimeMs = nowMs
            invalidate()
            Choreographer.getInstance().postFrameCallback(this)
        }
    }

    private val classicDrawer = object : CoreBodyDrawer {
        private var customAuraShader: RadialGradient? = null
        private var cachedAuraCx = -1f
        private var cachedAuraCy = -1f
        private var cachedAuraPri = 0
        private var cachedAuraSec = 0
        private var cachedAuraAlphaP = -1
        private var cachedAuraAlphaS = -1

        override fun onSizeChanged(w: Int, h: Int, coreRect: RectF) {
            customAuraShader = null
        }

        override fun onSpecChanged(spec: CoreSkinSpec, coreRect: RectF) {
            customAuraShader = null
        }

        override fun drawBody(
            canvas: Canvas,
            cx: Float,
            cy: Float,
            minDim: Float,
            pulse: Float,
            elapsedMs: Float,
            spec: CoreSkinSpec
        ) {
            val bmp = coreScaledBitmap ?: return
            val breathScale = 1f + spec.breathScaleAmp * pulse
            val glowFactor = customGlowFactor() * spec.glowIntensity
            canvas.save()
            canvas.scale(breathScale, breathScale, cx, cy)

            if (customAccentEnabled && glowIntensityPercent > 0) {
                val auraR = coreRect.width() * 0.64f
                val primaryAuraAlpha = ((glowIntensityPercent / 100f) * (88f + 36f * pulse)).toInt().coerceIn(0, 155)
                val secondaryAuraAlpha = ((glowIntensityPercent / 100f) * (44f + 22f * pulse)).toInt().coerceIn(0, 110)
                if (customAuraShader == null ||
                    cachedAuraCx != cx ||
                    cachedAuraCy != cy ||
                    cachedAuraPri != customPrimaryColor ||
                    cachedAuraSec != customSecondaryColor ||
                    cachedAuraAlphaP != primaryAuraAlpha ||
                    cachedAuraAlphaS != secondaryAuraAlpha
                ) {
                    cachedAuraCx = cx
                    cachedAuraCy = cy
                    cachedAuraPri = customPrimaryColor
                    cachedAuraSec = customSecondaryColor
                    cachedAuraAlphaP = primaryAuraAlpha
                    cachedAuraAlphaS = secondaryAuraAlpha
                    customAuraShader = RadialGradient(
                        cx,
                        cy,
                        max(1f, auraR),
                        intArrayOf(
                            withAlpha(customPrimaryColor, primaryAuraAlpha),
                            withAlpha(customSecondaryColor, secondaryAuraAlpha),
                            Color.TRANSPARENT
                        ),
                        floatArrayOf(0.45f, 0.78f, 1f),
                        Shader.TileMode.CLAMP
                    )
                }
                mayaRingPaint.shader = customAuraShader
                canvas.drawCircle(cx, cy, auraR, mayaRingPaint)
                mayaRingPaint.shader = null
            }

            bitmapPaint.colorFilter = null
            bitmapPaint.alpha = 255
            canvas.drawBitmap(bmp, null, coreRect, bitmapPaint)

            val pulseBoost = when {
                isCharging -> 0.44f
                batteryLevelPercent <= 15 -> 0.24f
                else -> 0.38f
            }
            val baseGlow = if (isCharging) 0.06f else 0.03f
            coreGlowPaint.alpha = ((baseGlow + pulseBoost * pulse) * 255f * glowFactor).toInt().coerceIn(0, 255)
            if (coreGlowPaint.alpha > 0) {
                canvas.drawBitmap(bmp, null, coreRect, coreGlowPaint)
            }

            coreGlowBitmap?.let { glowBmp ->
                coreGlowPaint.alpha = ((0.03f + (pulseBoost * 0.58f) * pulse) * 255f * glowFactor).toInt().coerceIn(0, 255)
                if (coreGlowPaint.alpha > 0) {
                    canvas.drawBitmap(glowBmp, null, coreRect, coreGlowPaint)
                }
            }

            if (isCharging || batteryLevelPercent <= 15) {
                batteryAuraPaint.strokeWidth = max(1.2f, minDim * 0.008f)
                batteryAuraPaint.color = if (isCharging) {
                    val c = if (customAccentEnabled) customPrimaryColor else spec.telemetry.batteryChargingColor
                    withAlpha(c, 38 + (35 * pulse).toInt())
                } else {
                    val c = if (customAccentEnabled) customSecondaryColor else spec.telemetry.batteryLowColor
                    withAlpha(c, 42 + (36 * pulse).toInt())
                }
                canvas.drawCircle(cx, cy, coreRect.width() * 0.56f, batteryAuraPaint)
            }

            canvas.restore()
        }
    }

    private val mayaDrawer = object : CoreBodyDrawer {
        private var bevelShader: SweepGradient? = null
        private var cachedCx = -1f
        private var cachedCy = -1f
        private var cachedPri = 0
        private var cachedSec = 0

        override fun onSizeChanged(w: Int, h: Int, coreRect: RectF) {
            bevelShader = null
        }

        override fun onSpecChanged(spec: CoreSkinSpec, coreRect: RectF) {
            bevelShader = null
        }

        override fun drawBody(
            canvas: Canvas,
            cx: Float,
            cy: Float,
            minDim: Float,
            pulse: Float,
            elapsedMs: Float,
            spec: CoreSkinSpec
        ) {
            val coreR = coreRect.width() * 0.50f
            if (coreR <= 0f) return

            val primaryGold = if (customAccentEnabled) customPrimaryColor else spec.primaryColor
            val secondaryBlue = if (customAccentEnabled) customSecondaryColor else spec.secondaryColor
            val glowFactor = customGlowFactor()

            if (!customAccentEnabled || glowIntensityPercent > 0) {
                mayaRingPaint.shader = RadialGradient(
                    cx,
                    cy,
                    coreR * 1.24f,
                    intArrayOf(
                        withAlpha(secondaryBlue, ((72 + (36 * pulse).toInt()) * glowFactor).toInt()),
                        withAlpha(primaryGold, ((42 + (24 * pulse).toInt()) * glowFactor).toInt()),
                        Color.TRANSPARENT
                    ),
                    floatArrayOf(0.55f, 0.80f, 1f),
                    Shader.TileMode.CLAMP
                )
                canvas.drawCircle(cx, cy, coreR * 1.24f, mayaRingPaint)
                mayaRingPaint.shader = null
            }

            mayaRingPaint.color = Color.parseColor("#111622")
            mayaRingPaint.alpha = 238
            canvas.drawCircle(cx, cy, coreR, mayaRingPaint)

            if (bevelShader == null || cachedCx != cx || cachedCy != cy || cachedPri != primaryGold || cachedSec != secondaryBlue) {
                cachedCx = cx
                cachedCy = cy
                cachedPri = primaryGold
                cachedSec = secondaryBlue
                bevelShader = SweepGradient(
                    cx,
                    cy,
                    intArrayOf(
                        primaryGold,
                        lerpRgbInt(primaryGold, Color.WHITE, 0.45f),
                        lerpRgbInt(secondaryBlue, primaryGold, 0.45f),
                        secondaryBlue,
                        primaryGold
                    ),
                    floatArrayOf(0f, 0.25f, 0.52f, 0.78f, 1f)
                )
            }
            mayaBevelPaint.strokeWidth = max(2.2f, minDim * 0.015f)
            mayaBevelPaint.shader = bevelShader
            canvas.drawCircle(cx, cy, coreR * 0.96f, mayaBevelPaint)
            mayaBevelPaint.shader = null

            val trackR = coreR * 0.86f
            mayaCircuitPaint.color = withAlpha(secondaryBlue, 175)
            mayaCircuitPaint.strokeWidth = max(1.1f, minDim * 0.006f)
            canvas.drawCircle(cx, cy, trackR, mayaCircuitPaint)

            val tickLen = coreR * 0.09f
            mayaCircuitPaint.color = primaryGold
            canvas.drawLine(cx, cy - coreR * 0.99f, cx, cy - coreR * 0.99f + tickLen, mayaCircuitPaint)
            canvas.drawLine(cx, cy + coreR * 0.99f - tickLen, cx, cy + coreR * 0.99f, mayaCircuitPaint)
            canvas.drawLine(cx - coreR * 0.99f, cy, cx - coreR * 0.99f + tickLen, cy, mayaCircuitPaint)
            canvas.drawLine(cx + coreR * 0.99f - tickLen, cy, cx + coreR * 0.99f, cy, mayaCircuitPaint)

            val portraitR = mayaPortraitRect.width() * 0.50f
            mayaClipPath.reset()
            mayaClipPath.addCircle(cx, cy, portraitR, Path.Direction.CW)
            canvas.save()
            canvas.clipPath(mayaClipPath)
            mayaPortraitScaledBitmap?.let { bmp ->
                bitmapPaint.colorFilter = null
                bitmapPaint.alpha = 244
                canvas.drawBitmap(bmp, null, mayaPortraitRect, bitmapPaint)
            }
            mayaScanlinePaint.color = withAlpha(secondaryBlue, 26)
            mayaScanlinePaint.strokeWidth = 1f
            var scanY = mayaPortraitRect.top + 2f
            val step = max(3f, portraitR * 0.08f)
            while (scanY < mayaPortraitRect.bottom) {
                canvas.drawLine(mayaPortraitRect.left, scanY, mayaPortraitRect.right, scanY, mayaScanlinePaint)
                scanY += step
            }
            canvas.restore()

            mayaCircuitPaint.color = withAlpha(lerpRgbInt(primaryGold, Color.WHITE, 0.5f), 185)
            mayaCircuitPaint.strokeWidth = max(1.1f, minDim * 0.006f)
            canvas.drawCircle(cx, cy, portraitR, mayaCircuitPaint)

            if (isCharging || batteryLevelPercent <= 15) {
                batteryAuraPaint.strokeWidth = max(1.2f, minDim * 0.008f)
                batteryAuraPaint.color = if (isCharging) {
                    withAlpha(secondaryBlue, 48 + (40 * pulse).toInt())
                } else {
                    withAlpha(primaryGold, 52 + (40 * pulse).toInt())
                }
                canvas.drawCircle(cx, cy, coreR * 1.09f, batteryAuraPaint)
            }
        }
    }

    private val packagedDrawer = object : CoreBodyDrawer {
        private val sphereClipPath = Path()
        private val ringArcRect = RectF()
        private val specularMatrix = Matrix()
        private val energyPulseMatrix = Matrix()
        private val auraPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val bodyFillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val energyGlowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val specularPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
        }
        private val innerArcPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
        }
        private val rimStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
        }
        private val domeGlossPaint = Paint(Paint.ANTI_ALIAS_FLAG)

        private var cachedSpecKey: String = ""
        private var cachedCoreR: Float = -1f
        private var auraShader: RadialGradient? = null
        private var coreEnergyShader: RadialGradient? = null
        private var bodySphereShader: RadialGradient? = null
        private var specularSweepShader: SweepGradient? = null
        private var rimBevelShader: SweepGradient? = null
        private var domeGlossShader: RadialGradient? = null
        private var scaledBodyTexture: Bitmap? = null
        private var scaledEmissiveMap: Bitmap? = null
        private var scaledSpecularMask: Bitmap? = null
        private var sourceBodyRef: Bitmap? = null
        private var sourceEmissiveRef: Bitmap? = null
        private var sourceSpecularRef: Bitmap? = null
        private var emissiveTintFilter: PorterDuffColorFilter? = null
        private var cachedTintPrimary: Int = 0

        override fun onSizeChanged(w: Int, h: Int, coreRect: RectF) {
            cachedCoreR = -1f
            rebuildScaledAssets(activeSkinSpec, coreRect)
        }

        override fun onSpecChanged(spec: CoreSkinSpec, coreRect: RectF) {
            cachedSpecKey = ""
            rebuildScaledAssets(spec, coreRect)
        }

        private fun rebuildScaledAssets(spec: CoreSkinSpec, coreRect: RectF) {
            val targetPx = coreRect.width().toInt()
            if (targetPx <= 0) return

            val bodySrc = spec.bodyTextureBitmap?.takeIf { !it.isRecycled }
            if (bodySrc !== sourceBodyRef || scaledBodyTexture == null || scaledBodyTexture?.width != targetPx) {
                sourceBodyRef = bodySrc
                scaledBodyTexture = bodySrc?.let { Bitmap.createScaledBitmap(it, targetPx, targetPx, true) }
            }

            val emissiveSrc = spec.emissiveBitmap?.takeIf { !it.isRecycled }
            if (emissiveSrc !== sourceEmissiveRef || scaledEmissiveMap == null || scaledEmissiveMap?.width != targetPx) {
                sourceEmissiveRef = emissiveSrc
                scaledEmissiveMap = emissiveSrc?.let { Bitmap.createScaledBitmap(it, targetPx, targetPx, true) }
            }

            val specSrc = spec.specularMaskBitmap?.takeIf { !it.isRecycled }
            if (specSrc !== sourceSpecularRef || scaledSpecularMask == null || scaledSpecularMask?.width != targetPx) {
                sourceSpecularRef = specSrc
                scaledSpecularMask = specSrc?.let { Bitmap.createScaledBitmap(it, targetPx, targetPx, true) }
            }
        }

        private fun ensureShaders(cx: Float, cy: Float, coreR: Float, spec: CoreSkinSpec) {
            val specKey = "${spec.skinId}|${spec.primaryColor}|${spec.secondaryColor}|${spec.coreTintColor}|${spec.auraColor}|${spec.auraRadiusRatio}|${spec.metalBaseDarkColor}|${spec.metalBaseLightColor}|${spec.specularColor}|${spec.rimHighlightColor}|${spec.materialFinish.id}"
            if (specKey == cachedSpecKey && cachedCoreR == coreR) return
            cachedSpecKey = specKey
            cachedCoreR = coreR

            sphereClipPath.reset()
            sphereClipPath.addCircle(cx, cy, coreR, Path.Direction.CW)

            val maxAuraR = max(1f, coreR * spec.auraRadiusRatio)
            auraShader = RadialGradient(
                cx,
                cy,
                maxAuraR,
                intArrayOf(
                    withAlpha(spec.auraColor, 255),
                    withAlpha(spec.secondaryColor, 140),
                    Color.TRANSPARENT
                ),
                floatArrayOf(0.45f, 0.76f, 1f),
                Shader.TileMode.CLAMP
            )

            val baseEnergyR = max(1f, coreR * 0.68f)
            coreEnergyShader = RadialGradient(
                cx,
                cy,
                baseEnergyR,
                intArrayOf(
                    withAlpha(spec.coreTintColor, 255),
                    withAlpha(spec.primaryColor, 185),
                    withAlpha(spec.secondaryColor, 72),
                    Color.TRANSPARENT
                ),
                floatArrayOf(0f, 0.28f, 0.62f, 1f),
                Shader.TileMode.CLAMP
            )

            val darkRim = CoreSkinColorHarmonizer.blend(spec.metalBaseDarkColor, Color.BLACK, 0.45f)
            bodySphereShader = RadialGradient(
                cx - coreR * 0.28f,
                cy - coreR * 0.30f,
                coreR * 1.18f,
                intArrayOf(
                    spec.metalBaseLightColor,
                    spec.metalBaseDarkColor,
                    darkRim
                ),
                floatArrayOf(0f, 0.56f, 1f),
                Shader.TileMode.CLAMP
            )

            specularSweepShader = SweepGradient(
                cx,
                cy,
                intArrayOf(
                    Color.TRANSPARENT,
                    withAlpha(spec.specularColor, 165),
                    withAlpha(Color.WHITE, 210),
                    withAlpha(spec.primaryColor, 120),
                    Color.TRANSPARENT,
                    Color.TRANSPARENT,
                    withAlpha(spec.specularColor, 95),
                    Color.TRANSPARENT
                ),
                floatArrayOf(0f, 0.08f, 0.14f, 0.22f, 0.36f, 0.62f, 0.74f, 1f)
            )

            rimBevelShader = SweepGradient(
                cx,
                cy,
                intArrayOf(
                    spec.rimHighlightColor,
                    CoreSkinColorHarmonizer.blend(spec.primaryColor, Color.WHITE, 0.42f),
                    spec.metalBaseDarkColor,
                    spec.secondaryColor,
                    spec.rimHighlightColor
                ),
                floatArrayOf(0f, 0.24f, 0.52f, 0.78f, 1f)
            )

            domeGlossShader = RadialGradient(
                cx - coreR * 0.32f,
                cy - coreR * 0.36f,
                coreR * 0.85f,
                intArrayOf(
                    Color.argb(66, 255, 255, 255),
                    Color.argb(18, 255, 255, 255),
                    Color.TRANSPARENT
                ),
                floatArrayOf(0f, 0.45f, 1f),
                Shader.TileMode.CLAMP
            )

            if (cachedTintPrimary != spec.primaryColor || emissiveTintFilter == null) {
                cachedTintPrimary = spec.primaryColor
                emissiveTintFilter = PorterDuffColorFilter(spec.coreTintColor, PorterDuff.Mode.MULTIPLY)
            }
        }

        override fun drawBody(
            canvas: Canvas,
            cx: Float,
            cy: Float,
            minDim: Float,
            pulse: Float,
            elapsedMs: Float,
            spec: CoreSkinSpec
        ) {
            val coreR = coreRect.width() * 0.50f
            if (coreR <= 0f) return
            rebuildScaledAssets(spec, coreRect)
            ensureShaders(cx, cy, coreR, spec)

            val glowMul = spec.glowIntensity * customGlowFactor()
            val breathScale = 1f + spec.breathScaleAmp * pulse

            // 1. Ambient Reactor / Aura Field
            val auraR = coreR * spec.auraRadiusRatio
            val auraPriAlpha = ((64f + 46f * pulse) * glowMul).toInt().coerceIn(0, 190)
            if (auraPriAlpha > 2) {
                auraPaint.shader = auraShader
                auraPaint.alpha = auraPriAlpha
                canvas.drawCircle(cx, cy, auraR, auraPaint)
                auraPaint.shader = null
            }

            canvas.save()
            canvas.scale(breathScale, breathScale, cx, cy)

            // 2. Clipped spherical titanium / metallic chassis
            canvas.save()
            canvas.clipPath(sphereClipPath)

            bodyFillPaint.shader = bodySphereShader
            bodyFillPaint.alpha = 255
            canvas.drawCircle(cx, cy, coreR, bodyFillPaint)
            bodyFillPaint.shader = null

            scaledBodyTexture?.let { tex ->
                bitmapPaint.colorFilter = null
                bitmapPaint.alpha = (spec.bodyTextureAlpha * 255f).toInt().coerceIn(0, 255)
                canvas.drawBitmap(tex, null, coreRect, bitmapPaint)
            }

            // 3. Concentrated internal plasma / energy core
            val coreEnergyR = coreR * (0.64f + 0.08f * pulse)
            val innerAlpha = ((135f + 78f * pulse) * spec.innerEnergyIntensity * glowMul).toInt().coerceIn(0, 245)
            val pulseScale = (0.64f + 0.08f * pulse) / 0.68f
            energyPulseMatrix.setScale(pulseScale, pulseScale, cx, cy)
            coreEnergyShader?.setLocalMatrix(energyPulseMatrix)
            energyGlowPaint.shader = coreEnergyShader
            energyGlowPaint.alpha = innerAlpha
            canvas.drawCircle(cx, cy, coreEnergyR, energyGlowPaint)
            energyGlowPaint.shader = null

            // 4. Optional emissive asset map (additive energy filaments/apertures)
            scaledEmissiveMap?.let { emissive ->
                coreGlowPaint.colorFilter = if (spec.coreTintColor != Color.WHITE) emissiveTintFilter else null
                coreGlowPaint.alpha = ((0.55f + 0.45f * pulse) * 255f * spec.innerEnergyIntensity * glowMul)
                    .toInt()
                    .coerceIn(0, 255)
                if (coreGlowPaint.alpha > 0) {
                    canvas.drawBitmap(emissive, null, coreRect, coreGlowPaint)
                }
                coreGlowPaint.colorFilter = null
            }

            // 5. Precision internal energetic containment rings
            val ringCount = spec.innerRingCount.coerceIn(0, 3)
            if (ringCount > 0) {
                val baseAngle = (elapsedMs * 0.036f * spec.innerRingRotationSpeed) % 360f
                for (rIdx in 0 until ringCount) {
                    val radiusFactor = when (rIdx) {
                        0 -> 0.52f
                        1 -> 0.72f
                        else -> 0.34f
                    }
                    val ringR = coreR * radiusFactor
                    ringArcRect.set(cx - ringR, cy - ringR, cx + ringR, cy + ringR)
                    val dir = if (rIdx % 2 == 0) 1f else -1.35f
                    val rot = (baseAngle * dir + rIdx * 54f) % 360f
                    innerArcPaint.strokeWidth = max(1.1f, coreR * (if (rIdx == 0) 0.032f else 0.022f))
                    innerArcPaint.color = withAlpha(
                        if (rIdx % 2 == 0) spec.primaryColor else spec.secondaryColor,
                        ((130 + 70 * pulse) * spec.innerEnergyIntensity).toInt().coerceIn(30, 235)
                    )
                    canvas.drawArc(ringArcRect, rot, 108f, false, innerArcPaint)
                    canvas.drawArc(ringArcRect, rot + 180f, 108f, false, innerArcPaint)
                }
            }

            // 6. Specular glass/liquid-metal gloss dome
            if (spec.materialFinish != CoreMaterialFinish.STEALTH_MATTE) {
                domeGlossPaint.shader = domeGlossShader
                domeGlossPaint.alpha = (spec.specularIntensity * 255f).toInt().coerceIn(0, 255)
                canvas.drawCircle(cx, cy, coreR * 0.94f, domeGlossPaint)
                domeGlossPaint.shader = null
            }

            scaledSpecularMask?.let { specMask ->
                coreGlowPaint.alpha = (spec.specularIntensity * (150f + 70f * pulse)).toInt().coerceIn(0, 220)
                if (coreGlowPaint.alpha > 0) {
                    canvas.drawBitmap(specMask, null, coreRect, coreGlowPaint)
                }
            }

            canvas.restore() // end sphereClipPath

            // 7. Liquid-metal rotating specular sweep on outer bevel
            val bevelW = max(1.8f, coreR * spec.rimWidthRatio)
            rimStrokePaint.strokeWidth = bevelW
            rimStrokePaint.shader = rimBevelShader
            rimStrokePaint.alpha = 232
            canvas.drawCircle(cx, cy, coreR - bevelW * 0.5f, rimStrokePaint)
            rimStrokePaint.shader = null

            if (spec.specularIntensity > 0.05f && spec.specularSweepSpeed > 0.01f) {
                val sweepAngle = (elapsedMs * 0.042f * spec.specularSweepSpeed) % 360f
                specularMatrix.setRotate(sweepAngle, cx, cy)
                specularSweepShader?.setLocalMatrix(specularMatrix)
                specularPaint.shader = specularSweepShader
                specularPaint.strokeWidth = max(1.5f, bevelW * 1.15f)
                specularPaint.alpha = (spec.specularIntensity * (165f + 55f * pulse)).toInt().coerceIn(0, 235)
                canvas.drawCircle(cx, cy, coreR * 0.93f, specularPaint)
                specularPaint.shader = null
            }

            // 8. Integrated battery telemetry ring
            if (isCharging || batteryLevelPercent <= 15) {
                batteryAuraPaint.strokeWidth = max(1.3f, minDim * 0.0085f)
                batteryAuraPaint.color = if (isCharging) {
                    withAlpha(spec.telemetry.batteryChargingColor, 54 + (44 * pulse).toInt())
                } else {
                    withAlpha(spec.telemetry.batteryLowColor, 58 + (42 * pulse).toInt())
                }
                canvas.drawCircle(cx, cy, coreR * 1.09f, batteryAuraPaint)
            }

            canvas.restore() // end breathScale
        }
    }

    init {
        coreSourceBitmap = BitmapFactory.decodeResource(resources, R.drawable.nucleo_hilm_core)
        mayaPortraitSourceBitmap = decodeMayaPortraitCrop()
        applyEffectiveSpec(resolveFallbackNativeSpec())
    }

    private fun decodeMayaPortraitCrop(): Bitmap? {
        return try {
            val opts = BitmapFactory.Options().apply { inSampleSize = 2 }
            val full = BitmapFactory.decodeResource(
                resources,
                R.drawable.wallpaper_maya_holographic_presence,
                opts
            ) ?: return null
            val cropLeft = (full.width * 0.25f).toInt().coerceIn(0, full.width - 2)
            val cropTop = (full.height * 0.045f).toInt().coerceIn(0, full.height - 2)
            val cropSpan = (full.width * 0.50f).toInt().coerceIn(
                2,
                min(full.width - cropLeft, full.height - cropTop)
            )
            val cropped = Bitmap.createBitmap(full, cropLeft, cropTop, cropSpan, cropSpan)
            if (cropped !== full) full.recycle()
            cropped
        } catch (_: Exception) {
            null
        }
    }

    private fun lerpRgbInt(c0: Int, c1: Int, t: Float): Int {
        val f = t.coerceIn(0f, 1f)
        val r0 = Color.red(c0)
        val g0 = Color.green(c0)
        val b0 = Color.blue(c0)
        val r1 = Color.red(c1)
        val g1 = Color.green(c1)
        val b1 = Color.blue(c1)
        return Color.rgb(
            (r0 + (r1 - r0) * f).toInt(),
            (g0 + (g1 - g0) * f).toInt(),
            (b0 + (b1 - b0) * f).toInt()
        )
    }

    private fun rebuildOrbCaches(specs: List<CoreOrbVisualSpec>) {
        for (index in 0 until min(3, specs.size)) {
            val spec = specs[index]
            orbBitmaps[index] = createOrbBitmap(spec)
            trailPuffBitmaps[index] = createTrailPuffBitmap(spec)
            precomputeTrailColors(index, spec, plasmaColorTable, filamentColorTable)
        }
    }

    private fun precomputeTrailColors(
        index: Int,
        spec: CoreOrbVisualSpec,
        targetPlasma: Array<IntArray>,
        targetFilament: Array<IntArray>
    ) {
        val tailColor = Color.rgb(spec.trailR, spec.trailG, spec.trailB)
        val plasma = targetPlasma[index]
        val filament = targetFilament[index]
        for (i in 0 until trailSegments) {
            val frac = (i + 0.5f) / trailSegments
            plasma[i] = when {
                frac < 0.24f -> lerpRgbInt(spec.coreColor, spec.midColor, frac / 0.24f)
                frac < 0.65f -> lerpRgbInt(spec.midColor, tailColor, (frac - 0.24f) / 0.41f)
                else -> tailColor
            }
            val innerFrac = (frac / 0.68f).coerceIn(0f, 1f)
            filament[i] = lerpRgbInt(spec.coreColor, spec.midColor, innerFrac)
        }
    }

    private fun createTrailPuffBitmap(spec: CoreOrbVisualSpec): Bitmap {
        val size = 64
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val center = size / 2f
        val puffPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(
                center,
                center,
                center,
                intArrayOf(
                    Color.argb(133, spec.trailCoreR, spec.trailCoreG, spec.trailCoreB),
                    Color.argb(71, spec.trailR, spec.trailG, spec.trailB),
                    Color.argb(20, spec.trailR, spec.trailG, spec.trailB),
                    Color.TRANSPARENT
                ),
                floatArrayOf(0f, 0.38f, 0.75f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawCircle(center, center, center, puffPaint)
        return bmp
    }

    private fun createOrbBitmap(spec: CoreOrbVisualSpec): Bitmap {
        val size = 96
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val center = size / 2f
        val haloRadius = size * 0.48f
        val bodyRadius = size * 0.19f

        val haloPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(
                center,
                center,
                haloRadius,
                intArrayOf(spec.haloColor, Color.TRANSPARENT),
                floatArrayOf(0.12f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawCircle(center, center, haloRadius, haloPaint)

        val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(
                center - bodyRadius * 0.28f,
                center - bodyRadius * 0.28f,
                bodyRadius,
                intArrayOf(spec.coreColor, spec.midColor, spec.edgeColor),
                floatArrayOf(0f, 0.45f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawCircle(center, center, bodyRadius, bodyPaint)
        return bmp
    }

    private fun isReducedMotionEnabled(): Boolean {
        val animScale = try {
            Settings.Global.getFloat(
                context.contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                1f
            )
        } catch (_: Exception) {
            1f
        }
        val sysEnabled = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            ValueAnimator.areAnimatorsEnabled()
        } else {
            true
        }
        return animScale <= 0f || !sysEnabled
    }

    fun updateBatteryTelemetry(levelPercent: Int, charging: Boolean) {
        val clamped = levelPercent.coerceIn(0, 100)
        if (batteryLevelPercent != clamped || isCharging != charging) {
            batteryLevelPercent = clamped
            isCharging = charging
            invalidate()
        }
    }

    fun updateNotificationTelemetry(count: Int) {
        val clamped = count.coerceAtLeast(0)
        if (activeNotificationCount != clamped) {
            activeNotificationCount = clamped
            invalidate()
        }
    }

    fun setHostResumed(resumed: Boolean) {
        isHostResumed = resumed
        syncOrbitLoopState()
    }

    private fun shouldRunOrbitLoop(): Boolean {
        return isHostResumed &&
            isAttachedToWindow &&
            windowVisibility == VISIBLE &&
            visibility == VISIBLE &&
            isShown &&
            !isReducedMotionEnabled()
    }

    private fun syncOrbitLoopState() {
        if (shouldRunOrbitLoop()) {
            startOrbitLoop()
        } else {
            stopOrbitLoop()
            if (isAttachedToWindow && isReducedMotionEnabled()) {
                invalidate()
            }
        }
    }

    private fun startOrbitLoop() {
        if (isLoopRunning || !shouldRunOrbitLoop()) return
        isLoopRunning = true
        lastFrameTimeMs = -1.0
        Choreographer.getInstance().postFrameCallback(frameCallback)
    }

    private fun stopOrbitLoop() {
        if (!isLoopRunning) return
        isLoopRunning = false
        lastFrameTimeMs = -1.0
        Choreographer.getInstance().removeFrameCallback(frameCallback)
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        syncOrbitLoopState()
    }

    override fun onWindowVisibilityChanged(visibility: Int) {
        super.onWindowVisibilityChanged(visibility)
        syncOrbitLoopState()
    }

    override fun onVisibilityChanged(changedView: View, visibility: Int) {
        super.onVisibilityChanged(changedView, visibility)
        syncOrbitLoopState()
    }

    override fun onDetachedFromWindow() {
        stopOrbitLoop()
        super.onDetachedFromWindow()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        val src = coreSourceBitmap ?: return
        val minDim = min(w, h)
        if (minDim <= 0) return

        val coreDrawSize = (minDim * 0.505f).toInt().coerceAtLeast(1)
        coreScaledBitmap = Bitmap.createScaledBitmap(src, coreDrawSize, coreDrawSize, true)

        val softMiniSize = (coreDrawSize / 4).coerceAtLeast(16)
        val softMini = Bitmap.createScaledBitmap(src, softMiniSize, softMiniSize, true)
        coreGlowBitmap = Bitmap.createScaledBitmap(softMini, coreDrawSize, coreDrawSize, true)
        if (softMini !== src) {
            softMini.recycle()
        }

        val cx = w / 2f
        val cy = h / 2f
        val half = coreDrawSize / 2f
        coreRect.set(cx - half, cy - half, cx + half, cy + half)

        mayaPortraitSourceBitmap?.let { portraitSrc ->
            val portraitSize = (coreDrawSize * 0.78f).toInt().coerceAtLeast(16)
            mayaPortraitScaledBitmap = Bitmap.createScaledBitmap(portraitSrc, portraitSize, portraitSize, true)
            val pHalf = portraitSize / 2f
            mayaPortraitRect.set(cx - pHalf, cy - pHalf, cx + pHalf, cy + pHalf)
        }

        classicDrawer.onSizeChanged(w, h, coreRect)
        mayaDrawer.onSizeChanged(w, h, coreRect)
        packagedDrawer.onSizeChanged(w, h, coreRect)
    }

    private fun computeSingleBaseOrb3D(
        compiled: CompiledOrbSpec,
        elapsedMs: Float,
        minDim: Float,
        idx: Int
    ) {
        val spec = compiled.visual
        val twoPi = (2.0 * PI).toFloat()
        val meanAnomaly = (elapsedMs / spec.periodMs) * twoPi + spec.basePhase
        val e = spec.eccentricity
        var eccAnom = meanAnomaly
        for (step in 0 until 4) {
            eccAnom -= (eccAnom - e * sin(eccAnom) - meanAnomaly) / (1f - e * cos(eccAnom))
        }

        val semiMajor = minDim * spec.semiMajorRatio
        val xOrb = semiMajor * (cos(eccAnom) - e)
        val yOrb = semiMajor * compiled.minorFactor * sin(eccAnom)

        val xp = xOrb * compiled.cosW - yOrb * compiled.sinW
        val yp = xOrb * compiled.sinW + yOrb * compiled.cosW

        val x1 = xp
        val y1 = yp * compiled.cosI
        val z1 = yp * compiled.sinI

        val x2 = x1 * compiled.cosY + z1 * compiled.sinY
        val y2 = y1
        val z2 = -x1 * compiled.sinY + z1 * compiled.cosY

        workAdjX[idx] = x2 * compiled.cosR - y2 * compiled.sinR
        workAdjY[idx] = x2 * compiled.sinR + y2 * compiled.cosR
        workAdjZ[idx] = z2
    }

    private fun sampleOrbAtTime(
        targetIdx: Int,
        elapsedMs: Float,
        cx: Float,
        cy: Float,
        minDim: Float,
        out: ProjectedPoint
    ) {
        val compiledList = activeCompiledOrbs
        for (i in 0..2) {
            computeSingleBaseOrb3D(compiledList[i], elapsedMs, minDim, i)
        }

        val scaleUnit = minDim / 214f
        val sigma = 18.0f * scaleUnit
        val pushAmp = 5.5f * scaleUnit

        for (i in 0..2) {
            for (j in i + 1..2) {
                val dx = workAdjX[j] - workAdjX[i]
                val dy = workAdjY[j] - workAdjY[i]
                val dz = workAdjZ[j] - workAdjZ[i]
                val d3 = sqrt(dx * dx + dy * dy + dz * dz + 1e-4f)
                val ratio = d3 / sigma
                val w3 = exp(-ratio * ratio)
                val step3 = pushAmp * w3
                val ux = dx / d3
                val uy = dy / d3
                val uz = dz / d3
                workAdjX[j] += ux * step3
                workAdjY[j] += uy * step3
                workAdjZ[j] += uz * step3
                workAdjX[i] -= ux * step3
                workAdjY[i] -= uy * step3
                workAdjZ[i] -= uz * step3
            }
        }

        val cameraDist = minDim * (240f / 214f)
        val pz = workAdjZ[targetIdx]
        val perspective = cameraDist / (cameraDist - pz)
        out.x = cx + workAdjX[targetIdx] * perspective
        out.y = cy + workAdjY[targetIdx] * perspective
        out.z = pz
        out.scale = perspective
    }

    private fun activeBodyDrawer(spec: CoreSkinSpec): CoreBodyDrawer {
        return when (spec.bodyMode) {
            CoreBodyMode.CLASSIC_BITMAP -> classicDrawer
            CoreBodyMode.MAYA_HOLOGRAM -> mayaDrawer
            CoreBodyMode.SKIN_PACKAGE -> packagedDrawer
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        val minDim = min(w, h)
        if (minDim <= 0f) return

        val spec = activeSkinSpec
        val drawer = activeBodyDrawer(spec)
        val cx = w / 2f
        val cy = h / 2f
        val baseOrbRadius = minDim * (6.0f / 214f)
        val elapsedF = if (isReducedMotionEnabled()) 0f else simulationTimeMs.toFloat()
        val twoPi = (2.0 * PI).toFloat()

        for (idx in 0..2) {
            val orbSpec = activeCompiledOrbs[idx].visual
            val trailWindowMs = (trailArcRad / twoPi) * orbSpec.periodMs
            val buffer = trailBuffers[idx]
            for (s in 0..trailSegments) {
                val frac = s.toFloat() / trailSegments
                sampleOrbAtTime(idx, elapsedF - frac * trailWindowMs, cx, cy, minDim, buffer[s])
            }
            headDepths[idx] = buffer[0].z
            sortedIndices[idx] = idx
        }

        for (i in 0 until 2) {
            for (j in i + 1 until 3) {
                if (headDepths[sortedIndices[j]] < headDepths[sortedIndices[i]]) {
                    val tmp = sortedIndices[i]
                    sortedIndices[i] = sortedIndices[j]
                    sortedIndices[j] = tmp
                }
            }
        }

        // Pass 1: Back hemisphere (z < 0) behind central sphere
        for (slot in 0..2) {
            val idx = sortedIndices[slot]
            drawOrbAndCurvedTrail(canvas, idx, minDim, baseOrbRadius, drawFront = false)
        }

        val pulse = if (isReducedMotionEnabled()) {
            0f
        } else {
            val activePeriodMs = if (spec.breathPeriodMs > 100f) spec.breathPeriodMs else breathPeriodMs
            val wave = 0.5f - 0.5f * cos((elapsedF / activePeriodMs) * twoPi)
            wave.pow(1.15f)
        }

        // Pass 2: Central HILM nucleus (Classic, Maya, or External Packaged Skin)
        drawer.drawBody(canvas, cx, cy, minDim, pulse, elapsedF, spec)

        // Pass 2.5: Subtle skin particles around the nucleus (when enabled by skin)
        if (spec.particles.enabled && spec.particles.count > 0) {
            drawSkinParticles(canvas, cx, cy, minDim, elapsedF, spec)
        }

        // Pass 3: Front hemisphere (z >= 0) in front of central sphere
        for (slot in 0..2) {
            val idx = sortedIndices[slot]
            drawOrbAndCurvedTrail(canvas, idx, minDim, baseOrbRadius, drawFront = true)
        }

        if (activeNotificationCount > 0) {
            drawer.getTelemetryAnchor(cx, cy, coreRect, pillAnchorPoint)
            drawNotificationTelemetryPill(canvas, pillAnchorPoint, w, h, spec)
        }
    }

    private fun drawSkinParticles(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        minDim: Float,
        elapsedMs: Float,
        spec: CoreSkinSpec
    ) {
        val pSpec = spec.particles
        val count = pSpec.count.coerceIn(0, MAX_CORE_PARTICLES)
        if (count == 0) return
        val coreR = coreRect.width() * 0.50f
        if (coreR <= 0f) return
        val density = resources.displayMetrics.density
        val tSec = elapsedMs / 1000f
        val maxVisualSpan = minDim * 0.44f

        for (i in 0 until count) {
            val seed = particleSeeds[i]
            val progress = (seed.phase + tSec * seed.speed * pSpec.speedScale) % 1f
            val fade = sin(progress * PI.toFloat()).coerceIn(0f, 1f)
            val alpha = (210f * fade * pSpec.alphaScale).toInt().coerceIn(0, 235)
            if (alpha <= 5) continue

            val radialDist = min(
                maxVisualSpan,
                coreR * (seed.radialMin + (seed.radialMax - seed.radialMin) * progress)
            )
            val angularDrift = seed.angleOffset +
                tSec * 0.32f * seed.speed * pSpec.orbitDriftScale +
                sin(progress * 6.283f) * 0.24f
            val px = cx + cos(angularDrift) * radialDist
            val py = cy + sin(angularDrift) * radialDist
            val radiusPx = (pSpec.minRadiusDp + (pSpec.maxRadiusDp - pSpec.minRadiusDp) * seed.sizeRatio) *
                density * (0.65f + 0.35f * fade)

            val baseColor = if (seed.useSecondary) pSpec.secondaryColor else pSpec.primaryColor
            particlePaint.color = withAlpha(baseColor, alpha)
            canvas.drawCircle(px, py, radiusPx, particlePaint)
        }
    }

    private fun drawNotificationTelemetryPill(
        canvas: Canvas,
        anchor: PointF,
        viewWidth: Float,
        viewHeight: Float,
        spec: CoreSkinSpec
    ) {
        val density = resources.displayMetrics.density
        val countLabel = if (activeNotificationCount > 99) "99+" else activeNotificationCount.toString()
        val accent = when {
            customAccentEnabled && spec.bodyMode != CoreBodyMode.SKIN_PACKAGE -> customSecondaryColor
            else -> spec.telemetry.pillStrokeColor
        }
        val dotAccent = when {
            customAccentEnabled && spec.bodyMode != CoreBodyMode.SKIN_PACKAGE -> customPrimaryColor
            else -> spec.telemetry.pillDotColor
        }

        coreNotifTextPaint.color = spec.telemetry.pillTextColor
        coreNotifTextPaint.textSize = (10.5f * density).coerceAtLeast(10f)
        val textW = coreNotifTextPaint.measureText(countLabel)
        val dotR = 3.1f * density
        val padH = 7.5f * density
        val pillH = 20f * density
        val pillW = padH * 2f + dotR * 2f + 5f * density + textW

        val margin = 4f * density
        val left = (anchor.x - pillW * 0.5f).coerceIn(margin, max(margin, viewWidth - pillW - margin))
        val top = (anchor.y - pillH * 0.5f).coerceIn(margin, max(margin, viewHeight - pillH - margin))

        coreNotifRect.set(left, top, left + pillW, top + pillH)
        val corner = pillH * 0.5f

        coreNotifBgPaint.color = spec.telemetry.pillBgColor
        canvas.drawRoundRect(coreNotifRect, corner, corner, coreNotifBgPaint)

        coreNotifStrokePaint.strokeWidth = 1.2f * density
        coreNotifStrokePaint.color = withAlpha(accent, 215)
        canvas.drawRoundRect(coreNotifRect, corner, corner, coreNotifStrokePaint)

        val dotX = left + padH + dotR
        val centerY = top + pillH * 0.5f
        coreNotifDotPaint.color = dotAccent
        canvas.drawCircle(dotX, centerY, dotR, coreNotifDotPaint)

        val fm = coreNotifTextPaint.fontMetrics
        val textY = centerY - (fm.ascent + fm.descent) * 0.5f
        canvas.drawText(countLabel, dotX + dotR + 5f * density, textY, coreNotifTextPaint)
    }

    private fun drawOrbAndCurvedTrail(
        canvas: Canvas,
        index: Int,
        minDim: Float,
        baseOrbRadius: Float,
        drawFront: Boolean
    ) {
        val orbVisual = activeCompiledOrbs[index].visual
        val thicknessScale = orbVisual.trailThicknessScale.coerceIn(0.35f, 1.5f)
        val alphaScale = orbVisual.trailAlphaScale.coerceIn(0.35f, 1.45f)
        val plasmaFactor = if (orbVisual.plasmaStyle) 0.72f else 1f

        val buffer = trailBuffers[index]
        val depthNormSpan = 45f * (minDim / 214f)
        val scaleUnit = minDim / 214f
        val head = buffer[0]
        val headDepthMix = ((head.z + depthNormSpan) / (2f * depthNormSpan)).coerceIn(0f, 1f)
        val headDepthDim = 0.38f + 0.62f * headDepthMix
        val comaSpan = 26f * scaleUnit

        bitmapPaint.colorFilter = null

        // Layer 1: Luminous mist along the elliptical trail
        val puffBmp = trailPuffBitmaps[index]
        if (puffBmp != null) {
            val mistScale = (if (orbVisual.plasmaStyle) 0.76f else 1f) * alphaScale
            val puffRadiusScale = thicknessScale * (if (orbVisual.plasmaStyle) 0.78f else 1f)
            for (i in trailSegments downTo 1) {
                val p = buffer[i]
                val isFront = p.z >= 0f
                if (isFront != drawFront) continue

                val frac = i.toFloat() / trailSegments
                val mistFade = (1f - frac).pow(1.28f)
                val depthMix = ((p.z + depthNormSpan) / (2f * depthNormSpan)).coerceIn(0f, 1f)
                val depthDim = 0.36f + 0.64f * depthMix
                val dx = p.x - head.x
                val dy = p.y - head.y
                val distFromHead = sqrt(dx * dx + dy * dy)
                val comaBoost = 0.72f + 0.28f * exp(-distFromHead / comaSpan)
                val puffAlpha = 0.145f * mistScale * mistFade * depthDim * comaBoost
                if (puffAlpha <= 0.003f) continue

                val puffRadius = (10.2f * (1f - 0.54f * frac) + 2.2f) * scaleUnit * p.scale * puffRadiusScale
                puffDestRect.set(
                    p.x - puffRadius,
                    p.y - puffRadius,
                    p.x + puffRadius,
                    p.y + puffRadius
                )
                bitmapPaint.alpha = (puffAlpha * 255f).toInt().coerceIn(0, 255)
                canvas.drawBitmap(puffBmp, null, puffDestRect, bitmapPaint)
            }
        }

        // Layer 2: Primary plasma trail
        val plasmaColors = plasmaColorTable[index]
        for (i in trailSegments - 1 downTo 0) {
            val p0 = buffer[i]
            val p1 = buffer[i + 1]
            val midZ = (p0.z + p1.z) * 0.5f
            val isFront = midZ >= 0f
            if (isFront != drawFront) continue

            val frac = (i + 0.5f) / trailSegments
            val taper = (1f - frac).pow(1.15f)
            val depthMix = ((midZ + depthNormSpan) / (2f * depthNormSpan)).coerceIn(0f, 1f)
            val segAlpha = 0.35f * alphaScale * (1f - frac).pow(1.24f) * (0.38f + 0.62f * depthMix) * (0.68f + 0.32f * headDepthDim)
            if (segAlpha <= 0.004f) continue

            val avgScale = (p0.scale + p1.scale) * 0.5f
            trailPaint.color = plasmaColors[i]
            trailPaint.strokeWidth = max(
                0.40f * scaleUnit,
                baseOrbRadius * 0.833f * avgScale * taper * thicknessScale * plasmaFactor
            )
            trailPaint.alpha = (segAlpha * 255f).toInt().coerceIn(0, 255)
            canvas.drawLine(p0.x, p0.y, p1.x, p1.y, trailPaint)
        }

        // Layer 3: Inner luminous comet filament
        val filamentColors = filamentColorTable[index]
        val filamentBoost = if (orbVisual.plasmaStyle) 1.24f else 1f
        for (i in filamentLimit - 1 downTo 0) {
            val p0 = buffer[i]
            val p1 = buffer[i + 1]
            val midZ = (p0.z + p1.z) * 0.5f
            val isFront = midZ >= 0f
            if (isFront != drawFront) continue

            val innerFrac = (i + 0.5f) / filamentLimit
            val depthMix = ((midZ + depthNormSpan) / (2f * depthNormSpan)).coerceIn(0f, 1f)
            val innerAlpha = 0.44f * alphaScale * filamentBoost * (1f - innerFrac).pow(1.38f) * (0.4f + 0.6f * depthMix) * (0.7f + 0.3f * headDepthDim)
            if (innerAlpha <= 0.005f) continue

            val avgScale = (p0.scale + p1.scale) * 0.5f
            val innerTaper = (1f - innerFrac).pow(1.25f)
            trailPaint.color = filamentColors[i]
            trailPaint.strokeWidth = max(
                0.32f * scaleUnit,
                baseOrbRadius * 0.367f * avgScale * innerTaper * thicknessScale
            )
            trailPaint.alpha = (innerAlpha * 255f).toInt().coerceIn(0, 255)
            canvas.drawLine(p0.x, p0.y, p1.x, p1.y, trailPaint)
        }

        val isFront = head.z >= 0f
        if (isFront != drawFront) return

        val bmp = orbBitmaps[index] ?: return
        val halfDrawSize = baseOrbRadius * 2.5f * head.scale
        orbDestRect.set(
            head.x - halfDrawSize,
            head.y - halfDrawSize,
            head.x + halfDrawSize,
            head.y + halfDrawSize
        )
        bitmapPaint.alpha = ((0.56f + 0.44f * headDepthMix) * 255f).toInt().coerceIn(0, 255)
        canvas.drawBitmap(bmp, null, orbDestRect, bitmapPaint)
    }

    companion object {
        private const val MAX_CORE_PARTICLES = 24
    }
}
