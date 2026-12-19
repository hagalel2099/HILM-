package com.nossouniverso.launcher.ui.views

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PointF
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.os.Build
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.provider.Settings
import android.util.AttributeSet
import android.view.Choreographer
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.animation.PathInterpolator
import com.nossouniverso.launcher.data.CoreSkinDefaults
import com.nossouniverso.launcher.model.CoreBodyMode
import com.nossouniverso.launcher.model.CoreOrbVisualSpec
import com.nossouniverso.launcher.model.CoreRendererIds
import com.nossouniverso.launcher.model.CoreSizeMode
import com.nossouniverso.launcher.model.CoreSkinSpec
import com.nossouniverso.launcher.model.SkinDimensionSpec
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Renders the central HILM nucleus over the wallpaper via an extensible CoreRepresentationRenderer
 * and animates 3 independent, inclined 3D elliptical orbits when enabled by the active geometry.
 *
 * Preserves native Classic/Maya modes, external CoreSkinSpec packages, Kepler physics,
 * telemetry pills, reduced-motion gating, and the central Choreographer loop.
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

    private val renderState = CoreRenderState()
    private val rendererFactories = linkedMapOf<String, () -> CoreRepresentationRenderer>()
    private val rendererInstances = linkedMapOf<String, CoreRepresentationRenderer>()
    private var lastViewWidth: Int = 0
    private var lastViewHeight: Int = 0

    private var explicitSkinSpec: CoreSkinSpec? = null
    private var activeSkinSpec: CoreSkinSpec = CoreSkinDefaults.classicDefaultSpec()
    private var activeCompiledOrbs: List<CompiledOrbSpec> =
        activeSkinSpec.orbs.map { CompiledOrbSpec(it) }
    private var activeOrbSignature: String = ""

    private val renderBounds = RectF()
    private val hitBoxRect = RectF()
    private var activeSizeMode: CoreSizeMode = CoreSizeMode.COMPACT
    private var resolvedVisualScale: Float = 1f
    private var resolvedStrokeScale: Float = 1f
    private var resolvedAnchorOffsetY: Float = 0f
    private var currentBaseMinPx: Float = 0f
    private var targetMinDimPx: Float = 0f
    private var sizeTransitionAnimator: ValueAnimator? = null
    private var isSizeTransitioning: Boolean = false
    private var animStartRenderW: Float = 0f
    private var animStartRenderH: Float = 0f
    private var animStartOffsetY: Float = 0f
    private var animStartVisualScale: Float = 1f
    private var animStartStrokeScale: Float = 1f
    private var animTargetRenderW: Float = 0f
    private var animTargetRenderH: Float = 0f
    private var animTargetOffsetY: Float = 0f
    private var animTargetVisualScale: Float = 1f
    private var animTargetStrokeScale: Float = 1f
    private var lastLayoutTop: Int = Int.MIN_VALUE
    private var lastLayoutBottom: Int = Int.MIN_VALUE
    private var lastParentWidth: Int = 0
    private var lastParentHeight: Int = 0
    private var touchStartedInHitBox: Boolean = false
    private val fastOutSlowInInterpolator = PathInterpolator(0.4f, 0f, 0.2f, 1f)

    var enforceLauncherSafeMargins: Boolean = true
        set(value) {
            if (field != value) {
                field = value
                if (lastViewWidth > 0 && lastViewHeight > 0) {
                    recomputeDimensionGeometry(notifyRenderers = true, forceNotify = true)
                    invalidate()
                }
            }
        }

    var mayaThemeMode: Boolean = false
        set(value) {
            if (field != value) {
                field = value
                if (explicitSkinSpec == null) {
                    applyEffectiveSpec(resolveFallbackNativeSpec(), activeSizeMode)
                }
                invalidate()
            }
        }

    var auraQuartzThemeMode: Boolean = false
        set(value) {
            if (field != value) {
                field = value
                if (explicitSkinSpec == null) {
                    applyEffectiveSpec(resolveFallbackNativeSpec(), activeSizeMode)
                }
                invalidate()
            }
        }

    var floraEtereaThemeMode: Boolean = false
        set(value) {
            if (field != value) {
                field = value
                if (explicitSkinSpec == null) {
                    applyEffectiveSpec(resolveFallbackNativeSpec(), activeSizeMode)
                }
                invalidate()
            }
        }

    var kintsugiLunarThemeMode: Boolean = false
        set(value) {
            if (field != value) {
                field = value
                if (explicitSkinSpec == null) {
                    applyEffectiveSpec(resolveFallbackNativeSpec(), activeSizeMode)
                }
                invalidate()
            }
        }

    var relojoariaAstralThemeMode: Boolean = false
        set(value) {
            if (field != value) {
                field = value
                if (explicitSkinSpec == null) {
                    applyEffectiveSpec(resolveFallbackNativeSpec(), activeSizeMode)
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

    var stealthLowPowerMode: Boolean = false
        set(value) {
            if (field != value) {
                field = value
                syncOrbitLoopState()
                invalidate()
            }
        }

    /**
     * Applies an external or native CoreSkinSpec and optional CoreSizeMode.
     * Pass null to revert to native theme mode.
     * Resource/LUT caches are rebuilt outside onDraw() to avoid frame allocations.
     */
    fun applyCoreSkin(
        spec: CoreSkinSpec?,
        sizeMode: CoreSizeMode = CoreSizeMode.COMPACT
    ) {
        val prevSkinId = activeSkinSpec.skinId
        val prevSizeMode = activeSizeMode
        val effective = spec ?: resolveFallbackNativeSpec()
        explicitSkinSpec = spec
        val shouldAnimateSize = prevSkinId == effective.skinId &&
            prevSizeMode != sizeMode &&
            lastViewWidth > 0 &&
            lastViewHeight > 0
        applyEffectiveSpec(effective, sizeMode, animateSizeTransition = shouldAnimateSize)
        invalidate()
    }

    fun setCoreSizeMode(sizeMode: CoreSizeMode): CoreSizeMode {
        val renderer = resolveRenderer(activeSkinSpec)
        val dimSpec = resolveDimensionSpec(activeSkinSpec, renderer)
        val resolved = dimSpec.resolveMode(sizeMode)
        if (activeSizeMode != resolved) {
            activeSizeMode = resolved
            recomputeDimensionGeometry(
                notifyRenderers = true,
                forceNotify = true,
                animateTransition = true
            )
            invalidate()
        }
        return activeSizeMode
    }

    fun getActiveSizeMode(): CoreSizeMode = activeSizeMode

    fun getRenderBounds(outRect: RectF) {
        outRect.set(renderBounds)
    }

    fun getHitBox(outRect: RectF) {
        outRect.set(hitBoxRect)
    }

    fun getCurrentSkinId(): String = activeSkinSpec.skinId

    private fun resolveFallbackNativeSpec(): CoreSkinSpec {
        return when {
            relojoariaAstralThemeMode -> CoreSkinDefaults.relojoariaAstralNativeSpec()
            kintsugiLunarThemeMode -> CoreSkinDefaults.kintsugiLunarNativeSpec()
            floraEtereaThemeMode -> CoreSkinDefaults.floraEtereaNativeSpec()
            auraQuartzThemeMode -> CoreSkinDefaults.auraQuartzNativeSpec()
            mayaThemeMode -> CoreSkinDefaults.mayaNativeSpec()
            else -> CoreSkinDefaults.classicDefaultSpec()
        }
    }

    private fun registerDefaultRenderers() {
        registerRenderer(CoreRendererIds.CLASSIC_SPHERE) { ClassicCoreRenderer(context) }
        registerRenderer(CoreRendererIds.MAYA_HOLOGRAM) { MayaCoreRenderer(context) }
        registerRenderer(CoreRendererIds.AURA_QUARTZ_CRYSTAL) { AuraQuartzCoreRenderer() }
        registerRenderer(CoreRendererIds.FLORA_ETEREA_SEED) { FloraEtereaCoreRenderer() }
        registerRenderer(CoreRendererIds.KINTSUGI_LUNAR_ORB) { KintsugiLunarCoreRenderer() }
        registerRenderer(CoreRendererIds.RELOJOARIA_ASTRAL_ORB) { RelojoariaAstralCoreRenderer() }
        registerRenderer(CoreRendererIds.SPHERE_PACKAGE) { SpherePackageCoreRenderer() }
        registerRenderer(CoreRendererIds.LUMEN_SOLAR_ENTITY) { LumenSolarCoreRenderer() }
        registerRenderer(CoreRendererIds.DRAGAO_PLASMA_ENTITY) { DragaoPlasmaCoreRenderer(context) }
        registerRenderer(CoreRendererIds.VORTICE_NEBULOSA_ENTITY) { VorticeNebulosaCoreRenderer(context) }
        registerRenderer(CoreRendererIds.SINGULARIDADE_ABISSAL_ENTITY) { SingularidadeAbissalCoreRenderer(context) }
        registerRenderer(CoreRendererIds.KITSUNE_ASTRAL_ENTITY) { KitsuneAstralCoreRenderer(context) }
        registerRenderer(CoreRendererIds.CIDADELA_ORBITAL_ENTITY) { CidadelaOrbitalCoreRenderer(context) }
        registerRenderer(CoreRendererIds.FENDA_DIMENSIONAL_ENTITY) { FendaDimensionalCoreRenderer(context) }
        registerRenderer(CoreRendererIds.RELIQUIA_ASTRAL_ENTITY) { ReliquiaAstralCoreRenderer(context) }
        registerRenderer(CoreRendererIds.ESFERA_PRIMORDIAL_ENTITY) { EsferaPrimordialCoreRenderer(context) }
        registerRenderer(CoreRendererIds.RUNA_CIBERNETICA_ENTITY) { RunaCiberneticaCoreRenderer(context) }
        registerRenderer(CoreRendererIds.HOLOGRAM_PORTRAIT_V1) { HologramPortraitCoreRenderer(context) }
    }

    fun registerRenderer(rendererId: String, factory: () -> CoreRepresentationRenderer) {
        rendererFactories[rendererId] = factory
        rendererInstances.remove(rendererId)
    }

    private fun resolveRenderer(spec: CoreSkinSpec): CoreRepresentationRenderer {
        val targetId = spec.resolveRendererId()
        val effectiveId = when {
            rendererFactories.containsKey(targetId) -> targetId
            rendererFactories.containsKey(CoreRendererIds.SPHERE_PACKAGE) &&
                spec.bodyMode == CoreBodyMode.SKIN_PACKAGE -> CoreRendererIds.SPHERE_PACKAGE
            else -> CoreRendererIds.CLASSIC_SPHERE
        }
        return rendererInstances.getOrPut(effectiveId) {
            val created = rendererFactories.getValue(effectiveId).invoke()
            if (lastViewWidth > 0 && lastViewHeight > 0 && coreRect.width() > 0f) {
                recomputeDimensionGeometry(notifyRenderers = false, overrideRenderer = created)
                created.onSizeChanged(lastViewWidth, lastViewHeight, coreRect, spec)
            }
            created.onSpecChanged(spec, coreRect)
            created
        }
    }

    private fun resolveDimensionSpec(
        spec: CoreSkinSpec,
        renderer: CoreRepresentationRenderer
    ): SkinDimensionSpec {
        val specDim = spec.dimensionSpec
        val rendererDim = renderer.dimensionSpec
        val defaultFallback = SkinDimensionSpec.defaultFor(spec.bodyMode, spec.geometryType)
        return if (specDim != defaultFallback || rendererDim == defaultFallback) {
            specDim
        } else {
            rendererDim
        }
    }

    private fun applyEffectiveSpec(
        spec: CoreSkinSpec,
        requestedSizeMode: CoreSizeMode = activeSizeMode,
        animateSizeTransition: Boolean = false
    ) {
        val renderer = resolveRenderer(spec)
        val dimSpec = resolveDimensionSpec(spec, renderer)
        activeSizeMode = dimSpec.resolveMode(requestedSizeMode)

        val usesOrbits = spec.bodyMode != CoreBodyMode.SKIN_PACKAGE &&
            spec.usesOrbitalSystem &&
            renderer.usesOrbitalSystem
        val normalizedOrbs = if (usesOrbits) {
            if (spec.orbs.size == 3) spec.orbs else CoreSkinDefaults.classicOrbSpecs()
        } else {
            spec.orbs.take(3)
        }
        val cleanSpec = if (normalizedOrbs === spec.orbs) spec else spec.copy(orbs = normalizedOrbs)
        activeSkinSpec = cleanSpec
        activeCompiledOrbs = normalizedOrbs.map { CompiledOrbSpec(it) }

        val sig = buildOrbSignature(normalizedOrbs)
        if (sig != activeOrbSignature) {
            activeOrbSignature = sig
            rebuildOrbCaches(normalizedOrbs)
        }
        recomputeDimensionGeometry(
            notifyRenderers = true,
            forceNotify = true,
            overrideRenderer = renderer,
            animateTransition = animateSizeTransition
        )
        renderer.onSpecChanged(cleanSpec, coreRect)
        if (renderer.rendererId != CoreRendererIds.SINGULARIDADE_ABISSAL_ENTITY) {
            notifySingularityResetIfNeeded(activeSkin = false)
        }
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

    private val orbBitmaps = arrayOfNulls<Bitmap>(3)
    private val trailPuffBitmaps = arrayOfNulls<Bitmap>(3)
    private val coreRect = RectF()
    private val orbDestRect = RectF()
    private val puffDestRect = RectF()
    private val pillAnchorPoint = PointF()

    private val bitmapPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val trailPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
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
    private var targetVoiceAmplitude: Float = 0f
    private var smoothedVoiceAmplitude: Float = 0f
    private var voiceListeningActive: Boolean = false
    private var tapBurstStartSimMs: Double = -1.0
    private var tapSequenceCount: Int = 0
    private var lastBurstTriggerUptimeMs: Long = 0L
    private var touchDownX: Float = 0f
    private var touchDownY: Float = 0f
    private var touchDownUptimeMs: Long = 0L
    private val touchSlopPx: Float = ViewConfiguration.get(context).scaledTouchSlop.toFloat()
    private val dragonSecondHapticRunnable = Runnable {
        if (isHostResumed && !stealthLowPowerMode && !isReducedMotionEnabled()) {
            performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
        }
    }

    var onRenderBoundsChanged: ((renderBounds: RectF) -> Unit)? = null
    var onVoiceAmplitudeChanged: ((amplitude: Float) -> Unit)? = null

    var onSingularityDistortionChanged: ((
        active: Boolean,
        threatLevel: Float,
        shockwave: Float,
        horizonWinX: Float,
        horizonWinY: Float
    ) -> Unit)? = null
    private val windowLocationScratch = IntArray(2)
    private var lastSingularityThreatActive: Boolean = false
    private var lastSingularityHorizonX: Float = 0f
    private var lastSingularityHorizonY: Float = 0f
    private var lastDispatchedVoiceAmp: Float = -1f

    private val coreVibrator: Vibrator? by lazy(LazyThreadSafetyMode.NONE) {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val vm = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
                vm?.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            }
        } catch (_: Throwable) {
            null
        }
    }

    private val frameCallback = object : Choreographer.FrameCallback {
        override fun doFrame(frameTimeNanos: Long) {
            if (!isLoopRunning) return
            val nowMs = frameTimeNanos / 1_000_000.0
            if (lastFrameTimeMs >= 0.0) {
                val deltaMs = (nowMs - lastFrameTimeMs).coerceIn(0.0, 100.0)
                simulationTimeMs += deltaMs
                val alpha = (deltaMs / 85.0).toFloat().coerceIn(0.08f, 0.65f)
                smoothedVoiceAmplitude += (targetVoiceAmplitude - smoothedVoiceAmplitude) * alpha
                if (smoothedVoiceAmplitude < 0.002f && targetVoiceAmplitude <= 0f) {
                    smoothedVoiceAmplitude = 0f
                }
                dispatchVoiceAmplitudeIfChanged()
            }
            lastFrameTimeMs = nowMs
            invalidate()
            Choreographer.getInstance().postFrameCallback(this)
        }
    }

    init {
        registerDefaultRenderers()
        applyEffectiveSpec(resolveFallbackNativeSpec())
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
        val count = min(3, specs.size)
        for (index in 0 until count) {
            val spec = specs[index]
            orbBitmaps[index] = createOrbBitmap(spec)
            trailPuffBitmaps[index] = createTrailPuffBitmap(spec)
            precomputeTrailColors(index, spec, plasmaColorTable, filamentColorTable)
        }
        for (index in count until 3) {
            orbBitmaps[index] = null
            trailPuffBitmaps[index] = null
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

    fun getVoiceAmplitude(): Float {
        return if (isReducedMotionEnabled() || stealthLowPowerMode) 0f else smoothedVoiceAmplitude
    }

    private fun dispatchVoiceAmplitudeIfChanged() {
        val effective = getVoiceAmplitude()
        if (abs(effective - lastDispatchedVoiceAmp) > 0.002f) {
            lastDispatchedVoiceAmp = effective
            onVoiceAmplitudeChanged?.invoke(effective)
        }
    }

    /**
     * Updates normalized voice command audio amplitude (0f..1f) so reactive core skins
     * (such as LUMEN SOLAR) can pulse their golden aura proportionally to voice volume.
     */
    fun updateVoiceAmplitude(amplitude: Float) {
        targetVoiceAmplitude = amplitude.coerceIn(0f, 1f)
        if (isReducedMotionEnabled() || stealthLowPowerMode) {
            smoothedVoiceAmplitude = 0f
        } else if (!isLoopRunning) {
            smoothedVoiceAmplitude = targetVoiceAmplitude
        }
        dispatchVoiceAmplitudeIfChanged()
        invalidate()
    }

    fun setVoiceListening(listening: Boolean) {
        if (voiceListeningActive != listening) {
            voiceListeningActive = listening
            if (!listening) {
                targetVoiceAmplitude = 0f
                if (!isLoopRunning) {
                    smoothedVoiceAmplitude = 0f
                }
            }
            dispatchVoiceAmplitudeIfChanged()
            invalidate()
        }
    }

    fun triggerInteractionBurst() {
        if (isReducedMotionEnabled() || stealthLowPowerMode) return
        val nowUptimeMs = SystemClock.uptimeMillis()
        if (nowUptimeMs - lastBurstTriggerUptimeMs < 45L) return
        lastBurstTriggerUptimeMs = nowUptimeMs
        tapBurstStartSimMs = simulationTimeMs
        tapSequenceCount += 1
        triggerSynchronizedCoreHaptics()
        invalidate()
    }

    private fun triggerSynchronizedCoreHaptics() {
        if (!isHostResumed || stealthLowPowerMode || isReducedMotionEnabled()) return
        when (activeSkinSpec.resolveRendererId()) {
            CoreRendererIds.SINGULARIDADE_ABISSAL_ENTITY -> triggerSingularityHaptics()
            CoreRendererIds.DRAGAO_PLASMA_ENTITY -> triggerDragonPlasmaOverloadHaptics()
            CoreRendererIds.KITSUNE_ASTRAL_ENTITY -> triggerKitsuneCelestialHaptics()
            CoreRendererIds.CIDADELA_ORBITAL_ENTITY -> triggerCitadelBeamDischargeHaptics()
            CoreRendererIds.FENDA_DIMENSIONAL_ENTITY -> triggerFendaDimensionalShockwaveHaptics()
            CoreRendererIds.RELIQUIA_ASTRAL_ENTITY -> triggerFendaDimensionalShockwaveHaptics()
            CoreRendererIds.ESFERA_PRIMORDIAL_ENTITY -> triggerFendaDimensionalShockwaveHaptics()
            CoreRendererIds.RUNA_CIBERNETICA_ENTITY -> triggerKitsuneCelestialHaptics()
            CoreRendererIds.HOLOGRAM_PORTRAIT_V1 -> triggerKitsuneCelestialHaptics()
        }
    }

    private fun triggerKitsuneCelestialHaptics() {
        val vibrator = coreVibrator
        if (vibrator != null) {
            try {
                if (vibrator.hasVibrator()) {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        val amp = if (vibrator.hasAmplitudeControl()) 175 else VibrationEffect.DEFAULT_AMPLITUDE
                        vibrator.vibrate(VibrationEffect.createOneShot(32L, amp))
                    } else {
                        @Suppress("DEPRECATION")
                        vibrator.vibrate(32L)
                    }
                    return
                }
            } catch (_: Throwable) {
                // Fall back to view haptic feedback below
            }
        }
        performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
    }

    private fun triggerSingularityHaptics() {
        val vibrator = coreVibrator
        if (vibrator != null) {
            try {
                if (vibrator.hasVibrator()) {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        val amp = if (vibrator.hasAmplitudeControl()) 210 else VibrationEffect.DEFAULT_AMPLITUDE
                        vibrator.vibrate(VibrationEffect.createOneShot(45L, amp))
                    } else {
                        @Suppress("DEPRECATION")
                        vibrator.vibrate(45L)
                    }
                    return
                }
            } catch (_: Throwable) {
                // Fall back to view haptic feedback below
            }
        }
        performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
    }

    private fun triggerDragonPlasmaOverloadHaptics() {
        removeCallbacks(dragonSecondHapticRunnable)
        val vibrator = coreVibrator
        if (vibrator != null) {
            try {
                if (vibrator.hasVibrator()) {
                    // Double pulse: wingbeat launch pulse + apex white-cyan plasma discharge pulse
                    val timings = longArrayOf(0L, 18L, 165L, 26L)
                    val amplitudes = intArrayOf(0, 118, 0, 200)
                    vibrateWaveformCompat(vibrator, timings, amplitudes)
                    return
                }
            } catch (_: Throwable) {
                // Fall back to view haptic feedback below
            }
        }
        performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
        postDelayed(dragonSecondHapticRunnable, 180L)
    }

    private fun triggerCitadelBeamDischargeHaptics() {
        removeCallbacks(dragonSecondHapticRunnable)
        val vibrator = coreVibrator
        if (vibrator != null) {
            try {
                if (vibrator.hasVibrator()) {
                    // Sequential 3-channel ignition ramp + central beam discharge pulse (~340ms)
                    val timings = longArrayOf(0L, 14L, 115L, 14L, 115L, 30L)
                    val amplitudes = intArrayOf(0, 72, 0, 108, 0, 195)
                    vibrateWaveformCompat(vibrator, timings, amplitudes)
                    return
                }
            } catch (_: Throwable) {
                // Fall back to view haptic feedback below
            }
        }
        performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
        postDelayed(dragonSecondHapticRunnable, 340L)
    }

    private fun triggerFendaDimensionalShockwaveHaptics() {
        removeCallbacks(dragonSecondHapticRunnable)
        val vibrator = coreVibrator
        if (vibrator != null) {
            try {
                if (vibrator.hasVibrator()) {
                    // Sharp electric shockwave crackle burst
                    val timings = longArrayOf(0L, 28L, 38L, 18L, 32L, 12L)
                    val amplitudes = intArrayOf(0, 210, 0, 130, 0, 65)
                    vibrateWaveformCompat(vibrator, timings, amplitudes)
                    return
                }
            } catch (_: Throwable) {
                // Fall back to view haptic feedback below
            }
        }
        performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
    }

    private fun vibrateWaveformCompat(
        vibrator: Vibrator,
        timings: LongArray,
        amplitudes: IntArray
    ) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val effect = if (vibrator.hasAmplitudeControl()) {
                VibrationEffect.createWaveform(timings, amplitudes, -1)
            } else {
                VibrationEffect.createWaveform(timings, -1)
            }
            vibrator.vibrate(effect)
        } else {
            @Suppress("DEPRECATION")
            vibrator.vibrate(timings, -1)
        }
    }

    private fun cancelCoreHaptics() {
        removeCallbacks(dragonSecondHapticRunnable)
        try {
            coreVibrator?.cancel()
        } catch (_: Throwable) {
        }
    }

    private fun isPointInsideHitBox(x: Float, y: Float): Boolean {
        if (hitBoxRect.isEmpty) {
            val cx = width * 0.5f
            val cy = height * 0.5f
            val fallbackR = min(width, height) * 0.25f
            val dx = x - cx
            val dy = y - cy
            return dx * dx + dy * dy <= fallbackR * fallbackR
        }
        val cx = hitBoxRect.centerX()
        val cy = hitBoxRect.centerY()
        val rx = max(1f, hitBoxRect.width() * 0.5f)
        val ry = max(1f, hitBoxRect.height() * 0.5f)
        val nx = (x - cx) / rx
        val ny = (y - cy) / ry
        return nx * nx + ny * ny <= 1.0f
    }

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        if (visibility != VISIBLE) return false
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                if (!isPointInsideHitBox(event.x, event.y)) {
                    touchStartedInHitBox = false
                    return false
                }
                touchStartedInHitBox = true
                touchDownX = event.x
                touchDownY = event.y
                touchDownUptimeMs = event.eventTime
            }
            MotionEvent.ACTION_MOVE -> {
                if (!touchStartedInHitBox) return false
            }
            MotionEvent.ACTION_UP -> {
                if (!touchStartedInHitBox) return false
                touchStartedInHitBox = false
                val dx = event.x - touchDownX
                val dy = event.y - touchDownY
                val movedSq = dx * dx + dy * dy
                val pressDuration = event.eventTime - touchDownUptimeMs
                if (movedSq <= touchSlopPx * touchSlopPx &&
                    pressDuration < ViewConfiguration.getLongPressTimeout()
                ) {
                    triggerInteractionBurst()
                }
            }
            MotionEvent.ACTION_CANCEL -> {
                if (!touchStartedInHitBox) return false
                touchStartedInHitBox = false
            }
            else -> {
                if (!touchStartedInHitBox) return false
            }
        }
        return super.dispatchTouchEvent(event)
    }

    private fun shouldRunOrbitLoop(): Boolean {
        return isHostResumed &&
            !stealthLowPowerMode &&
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
            if (isAttachedToWindow && (isReducedMotionEnabled() || stealthLowPowerMode)) {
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

    private fun notifySingularityResetIfNeeded(activeSkin: Boolean) {
        if (!lastSingularityThreatActive) return
        lastSingularityThreatActive = false
        onSingularityDistortionChanged?.invoke(
            activeSkin,
            0f,
            0f,
            lastSingularityHorizonX,
            lastSingularityHorizonY
        )
    }

    private fun stopOrbitLoop() {
        cancelCoreHaptics()
        rendererInstances.values.forEach { it.onHostPaused() }
        notifySingularityResetIfNeeded(
            activeSkin = activeSkinSpec.resolveRendererId() == CoreRendererIds.SINGULARIDADE_ABISSAL_ENTITY
        )
        if (!isLoopRunning) return
        isLoopRunning = false
        lastFrameTimeMs = -1.0
        Choreographer.getInstance().removeFrameCallback(frameCallback)
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        var currentParent = parent
        var depth = 0
        while (currentParent is ViewGroup && depth < 3) {
            currentParent.clipChildren = false
            currentParent.clipToPadding = false
            currentParent = currentParent.parent
            depth += 1
        }
        syncOrbitLoopState()
    }

    override fun setTranslationY(translationY: Float) {
        val changed = this.translationY != translationY
        super.setTranslationY(translationY)
        if (changed && lastViewWidth > 0 && lastViewHeight > 0) {
            recomputeDimensionGeometry(notifyRenderers = true)
            invalidate()
        }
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
        cancelSizeTransition()
        stopOrbitLoop()
        super.onDetachedFromWindow()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        lastViewWidth = w
        lastViewHeight = h
        val minDim = min(w, h)
        if (minDim <= 0) return
        recomputeDimensionGeometry(notifyRenderers = true, forceNotify = true)
    }

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        super.onLayout(changed, left, top, right, bottom)
        val parentView = parent as? View
        val parentW = parentView?.width ?: 0
        val parentH = parentView?.height ?: 0
        if (changed ||
            top != lastLayoutTop ||
            bottom != lastLayoutBottom ||
            parentW != lastParentWidth ||
            parentH != lastParentHeight
        ) {
            lastLayoutTop = top
            lastLayoutBottom = bottom
            lastParentWidth = parentW
            lastParentHeight = parentH
            if (lastViewWidth > 0 && lastViewHeight > 0) {
                recomputeDimensionGeometry(notifyRenderers = true)
            }
        }
    }

    private fun cancelSizeTransition() {
        sizeTransitionAnimator?.cancel()
        sizeTransitionAnimator = null
        isSizeTransitioning = false
    }

    private fun computeCoreDrawSize(baseMin: Float, visualScale: Float): Float {
        val focusScale = if (visualScale > 1f) {
            1f + (visualScale - 1f) * 0.28f
        } else {
            visualScale
        }
        return (baseMin * focusScale * 0.505f).coerceAtLeast(1f)
    }

    private fun applyLiveDimensionGeometry(
        w: Int,
        h: Int,
        baseMin: Float,
        renderW: Float,
        renderH: Float,
        offsetY: Float,
        visualScale: Float,
        strokeScale: Float
    ) {
        resolvedVisualScale = visualScale
        resolvedStrokeScale = strokeScale
        resolvedAnchorOffsetY = offsetY

        val rcx = w * 0.5f
        val rcy = h * 0.5f + offsetY
        renderBounds.set(
            rcx - renderW * 0.5f,
            rcy - renderH * 0.5f,
            rcx + renderW * 0.5f,
            rcy + renderH * 0.5f
        )

        val coreDrawSize = computeCoreDrawSize(baseMin, visualScale)
        val coreHalf = coreDrawSize * 0.5f
        coreRect.set(rcx - coreHalf, rcy - coreHalf, rcx + coreHalf, rcy + coreHalf)
        onRenderBoundsChanged?.invoke(renderBounds)
    }

    private fun updateStaticHitBox(w: Int, h: Int, baseMin: Float, dimSpec: SkinDimensionSpec) {
        val density = resources.displayMetrics.density
        val hitRadiusRatio = dimSpec.hitBoxRadiusRatio.coerceIn(0.28f, 0.56f)
        val hitRadius = max(36f * density, baseMin * 0.5f * hitRadiusRatio)
        val hcx = w * 0.5f
        val hcy = h * 0.5f
        hitBoxRect.set(
            hcx - hitRadius,
            hcy - hitRadius,
            hcx + hitRadius,
            hcy + hitRadius
        )
    }

    private fun recomputeDimensionGeometry(
        notifyRenderers: Boolean,
        forceNotify: Boolean = false,
        overrideRenderer: CoreRepresentationRenderer? = null,
        animateTransition: Boolean = false
    ) {
        val w = lastViewWidth
        val h = lastViewHeight
        val baseMin = min(w, h).toFloat()
        if (baseMin <= 0f) return
        currentBaseMinPx = baseMin

        val renderer = overrideRenderer ?: resolveRenderer(activeSkinSpec)
        val dimSpec = resolveDimensionSpec(activeSkinSpec, renderer)
        val mode = dimSpec.resolveMode(activeSizeMode)
        activeSizeMode = mode

        // Keep central hitBox static & exact at the view center regardless of size mode or animation
        updateStaticHitBox(w, h, baseMin, dimSpec)

        val requestedScale = dimSpec.scaleFor(mode)
        val aspect = dimSpec.aspectRatioFor(mode)
        var desiredW: Float
        var desiredH: Float
        if (aspect >= 1f) {
            desiredH = baseMin * requestedScale
            desiredW = desiredH * aspect
        } else {
            desiredW = baseMin * requestedScale
            desiredH = desiredW / aspect
        }

        val density = resources.displayMetrics.density
        val parentView = parent as? View
        val parentW = parentView?.width ?: 0
        val parentH = parentView?.height ?: 0
        val safeMarginRatio = dimSpec.marginRatio.coerceIn(0f, 0.25f)

        val safeTop = if (enforceLauncherSafeMargins) {
            104f * density
        } else if (parentH > 0) {
            parentH * safeMarginRatio.coerceIn(0.02f, 0.10f)
        } else {
            0f
        }
        val safeBottom = if (!enforceLauncherSafeMargins) {
            if (parentH > 0) parentH * (1f - safeMarginRatio.coerceIn(0.02f, 0.10f)) else Float.MAX_VALUE
        } else if (parentH > 0) {
            max(safeTop + baseMin * 0.65f, parentH - 96f * density)
        } else {
            Float.MAX_VALUE
        }
        val safeHorizontalSpan = if (parentW > 0) {
            max(baseMin, parentW * (1f - safeMarginRatio * 2f))
        } else {
            desiredW
        }
        val safeVerticalSpan = if (parentH > 0) {
            max(baseMin, safeBottom - safeTop)
        } else {
            desiredH
        }

        val clampFactor = min(
            1f,
            min(
                safeHorizontalSpan / max(1f, desiredW),
                safeVerticalSpan / max(1f, desiredH)
            )
        )
        val clampedW = desiredW * clampFactor
        val clampedH = desiredH * clampFactor
        val desiredMinDim = min(clampedW, clampedH)
        targetMinDimPx = desiredMinDim

        val nextVisualScale = (desiredMinDim / baseMin).coerceIn(0.75f, 2.25f)
        val nextStrokeScale = if (nextVisualScale <= 1f) {
            nextVisualScale
        } else {
            1f + (nextVisualScale - 1f) * 0.35f
        }

        val rawOffsetRatio = if (enforceLauncherSafeMargins) dimSpec.anchorOffsetYFor(mode) else 0f
        val rawOffsetPx = if (mode == CoreSizeMode.COMPACT && rawOffsetRatio == 0f) {
            0f
        } else {
            rawOffsetRatio * baseMin
        }
        val effectiveOffsetPx = if (!enforceLauncherSafeMargins) {
            0f
        } else if (parentH > 0 && !(mode == CoreSizeMode.COMPACT && rawOffsetRatio == 0f)) {
            val baseCenterInParent = top + translationY + h * 0.5f
            val halfH = clampedH * 0.5f
            val minCenterY = safeTop + halfH
            val maxCenterY = safeBottom - halfH
            val clampedCenterY = if (minCenterY <= maxCenterY) {
                (baseCenterInParent + rawOffsetPx).coerceIn(minCenterY, maxCenterY)
            } else {
                (safeTop + safeBottom) * 0.5f
            }
            clampedCenterY - baseCenterInParent
        } else {
            rawOffsetPx
        }

        val shouldAnimate = animateTransition &&
            !isReducedMotionEnabled() &&
            !stealthLowPowerMode &&
            isAttachedToWindow &&
            !renderBounds.isEmpty &&
            (abs(clampedW - renderBounds.width()) > 0.5f ||
                abs(clampedH - renderBounds.height()) > 0.5f ||
                abs(effectiveOffsetPx - resolvedAnchorOffsetY) > 0.5f)

        if (shouldAnimate) {
            animStartRenderW = renderBounds.width()
            animStartRenderH = renderBounds.height()
            animStartOffsetY = resolvedAnchorOffsetY
            animStartVisualScale = resolvedVisualScale
            animStartStrokeScale = resolvedStrokeScale

            animTargetRenderW = clampedW
            animTargetRenderH = clampedH
            animTargetOffsetY = effectiveOffsetPx
            animTargetVisualScale = nextVisualScale
            animTargetStrokeScale = nextStrokeScale

            sizeTransitionAnimator?.cancel()
            isSizeTransitioning = true

            if (notifyRenderers) {
                val targetCoreSize = computeCoreDrawSize(baseMin, nextVisualScale)
                val targetCoreHalf = targetCoreSize * 0.5f
                val tCx = w * 0.5f
                val tCy = h * 0.5f + effectiveOffsetPx
                coreRect.set(
                    tCx - targetCoreHalf,
                    tCy - targetCoreHalf,
                    tCx + targetCoreHalf,
                    tCy + targetCoreHalf
                )
                if (overrideRenderer != null) {
                    overrideRenderer.onSizeChanged(w, h, coreRect, activeSkinSpec)
                } else {
                    rendererInstances.values.forEach { target ->
                        target.onSizeChanged(w, h, coreRect, activeSkinSpec)
                    }
                }
                applyLiveDimensionGeometry(
                    w = w,
                    h = h,
                    baseMin = baseMin,
                    renderW = animStartRenderW,
                    renderH = animStartRenderH,
                    offsetY = animStartOffsetY,
                    visualScale = animStartVisualScale,
                    strokeScale = animStartStrokeScale
                )
            }

            sizeTransitionAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
                duration = SIZE_TRANSITION_DURATION_MS
                interpolator = fastOutSlowInInterpolator
                addUpdateListener { anim ->
                    val frac = anim.animatedValue as Float
                    val curW = animStartRenderW + (animTargetRenderW - animStartRenderW) * frac
                    val curH = animStartRenderH + (animTargetRenderH - animStartRenderH) * frac
                    val curOffset = animStartOffsetY + (animTargetOffsetY - animStartOffsetY) * frac
                    val curVisual = animStartVisualScale + (animTargetVisualScale - animStartVisualScale) * frac
                    val curStroke = animStartStrokeScale + (animTargetStrokeScale - animStartStrokeScale) * frac
                    applyLiveDimensionGeometry(
                        w = lastViewWidth,
                        h = lastViewHeight,
                        baseMin = baseMin,
                        renderW = curW,
                        renderH = curH,
                        offsetY = curOffset,
                        visualScale = curVisual,
                        strokeScale = curStroke
                    )
                    invalidate()
                }
                addListener(object : AnimatorListenerAdapter() {
                    private var canceled = false
                    override fun onAnimationCancel(animation: Animator) {
                        canceled = true
                        isSizeTransitioning = false
                    }

                    override fun onAnimationEnd(animation: Animator) {
                        isSizeTransitioning = false
                        sizeTransitionAnimator = null
                        if (!canceled && lastViewWidth > 0 && lastViewHeight > 0) {
                            applyLiveDimensionGeometry(
                                w = lastViewWidth,
                                h = lastViewHeight,
                                baseMin = baseMin,
                                renderW = animTargetRenderW,
                                renderH = animTargetRenderH,
                                offsetY = animTargetOffsetY,
                                visualScale = animTargetVisualScale,
                                strokeScale = animTargetStrokeScale
                            )
                            if (overrideRenderer != null) {
                                overrideRenderer.onSizeChanged(lastViewWidth, lastViewHeight, coreRect, activeSkinSpec)
                            } else {
                                rendererInstances.values.forEach { target ->
                                    target.onSizeChanged(lastViewWidth, lastViewHeight, coreRect, activeSkinSpec)
                                }
                            }
                            invalidate()
                        }
                    }
                })
                start()
            }
            return
        }

        cancelSizeTransition()

        val prevCoreW = coreRect.width()
        val prevCoreCx = coreRect.centerX()
        val prevCoreCy = coreRect.centerY()
        applyLiveDimensionGeometry(
            w = w,
            h = h,
            baseMin = baseMin,
            renderW = clampedW,
            renderH = clampedH,
            offsetY = effectiveOffsetPx,
            visualScale = nextVisualScale,
            strokeScale = nextStrokeScale
        )

        val coreChanged = forceNotify ||
            abs(coreRect.width() - prevCoreW) > 0.5f ||
            abs(coreRect.centerX() - prevCoreCx) > 0.5f ||
            abs(coreRect.centerY() - prevCoreCy) > 0.5f

        if (notifyRenderers && coreChanged) {
            if (overrideRenderer != null) {
                overrideRenderer.onSizeChanged(w, h, coreRect, activeSkinSpec)
            } else {
                rendererInstances.values.forEach { target ->
                    target.onSizeChanged(w, h, coreRect, activeSkinSpec)
                }
            }
        }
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

        val orbitExpand = 1f + max(0f, resolvedVisualScale - 1f) * 0.48f
        val effectiveRatio = min(0.435f, spec.semiMajorRatio * orbitExpand)
        val semiMajor = minDim * effectiveRatio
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

        var rx = x2 * compiled.cosR - y2 * compiled.sinR
        var ry = x2 * compiled.sinR + y2 * compiled.cosR
        if (!renderBounds.isEmpty && minDim > 1f) {
            val stretchX = (renderBounds.width() / minDim).coerceIn(1f, 1.35f)
            val stretchY = (renderBounds.height() / minDim).coerceIn(1f, 1.35f)
            rx *= 1f + (stretchX - 1f) * 0.45f
            ry *= 1f + (stretchY - 1f) * 0.45f
        }
        workAdjX[idx] = rx
        workAdjY[idx] = ry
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
        val count = min(3, compiledList.size)
        if (targetIdx >= count) return
        for (i in 0 until count) {
            computeSingleBaseOrb3D(compiledList[i], elapsedMs, minDim, i)
        }

        val scaleUnit = minDim / 214f
        val sigma = 18.0f * scaleUnit
        val pushAmp = 5.5f * scaleUnit

        for (i in 0 until count) {
            for (j in i + 1 until count) {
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

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        val viewMinDim = min(w, h)
        if (viewMinDim <= 0f) return

        if (renderBounds.isEmpty || coreRect.isEmpty) {
            recomputeDimensionGeometry(notifyRenderers = true, forceNotify = true)
        }

        val spec = activeSkinSpec
        val renderer = resolveRenderer(spec)
        val cx = if (renderBounds.isEmpty) w * 0.5f else renderBounds.centerX()
        val cy = if (renderBounds.isEmpty) h * 0.5f else renderBounds.centerY()
        val minDim = if (renderBounds.isEmpty) {
            viewMinDim
        } else {
            min(renderBounds.width(), renderBounds.height()).coerceAtLeast(1f)
        }
        val orbSizeRef = (minDim / max(0.01f, resolvedVisualScale)) * resolvedStrokeScale
        val baseOrbRadius = orbSizeRef * (6.0f / 214f)
        val reducedMotion = isReducedMotionEnabled()
        val staticFrame = reducedMotion || stealthLowPowerMode
        val elapsedF = if (staticFrame) 0f else simulationTimeMs.toFloat()
        val twoPi = (2.0 * PI).toFloat()
        val orbCount = if (
            spec.bodyMode != CoreBodyMode.SKIN_PACKAGE &&
            spec.usesOrbitalSystem &&
            renderer.usesOrbitalSystem
        ) {
            min(3, activeCompiledOrbs.size)
        } else {
            0
        }

        if (orbCount > 0) {
            for (idx in 0 until orbCount) {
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

            for (i in 0 until orbCount - 1) {
                for (j in i + 1 until orbCount) {
                    if (headDepths[sortedIndices[j]] < headDepths[sortedIndices[i]]) {
                        val tmp = sortedIndices[i]
                        sortedIndices[i] = sortedIndices[j]
                        sortedIndices[j] = tmp
                    }
                }
            }

            // Pass 1: Back hemisphere (z < 0) behind central body
            for (slot in 0 until orbCount) {
                val idx = sortedIndices[slot]
                drawOrbAndCurvedTrail(canvas, idx, orbSizeRef, baseOrbRadius, drawFront = false)
            }
        }

        val pulse = if (staticFrame) {
            0f
        } else {
            val activePeriodMs = if (spec.breathPeriodMs > 100f) spec.breathPeriodMs else breathPeriodMs
            val wave = 0.5f - 0.5f * cos((elapsedF / activePeriodMs) * twoPi)
            wave.pow(1.15f)
        }

        renderState.apply {
            this.cx = cx
            this.cy = cy
            this.minDim = minDim
            this.baseMinDim = if (currentBaseMinPx > 0f) currentBaseMinPx else viewMinDim
            this.targetMinDim = if (targetMinDimPx > 0f) targetMinDimPx else minDim
            this.isSizeTransitioning = this@HilmCoreView.isSizeTransitioning
            this.pulse = pulse
            this.elapsedMs = elapsedF
            this.coreRect.set(this@HilmCoreView.coreRect)
            this.renderBounds.set(this@HilmCoreView.renderBounds)
            this.hitBoxRect.set(this@HilmCoreView.hitBoxRect)
            this.sizeMode = this@HilmCoreView.activeSizeMode
            this.visualScale = this@HilmCoreView.resolvedVisualScale
            this.strokeScale = this@HilmCoreView.resolvedStrokeScale
            this.anchorOffsetY = this@HilmCoreView.resolvedAnchorOffsetY
            this.batteryLevelPercent = this@HilmCoreView.batteryLevelPercent
            this.isCharging = this@HilmCoreView.isCharging
            this.activeNotificationCount = this@HilmCoreView.activeNotificationCount
            this.customAccentEnabled = this@HilmCoreView.customAccentEnabled
            this.customPrimaryColor = this@HilmCoreView.customPrimaryColor
            this.customSecondaryColor = this@HilmCoreView.customSecondaryColor
            this.glowIntensityPercent = this@HilmCoreView.glowIntensityPercent
            this.customGlowFactor = customGlowFactor()
            this.isPressed = this@HilmCoreView.isPressed
            this.isReducedMotion = reducedMotion
            this.isStealthLowPowerMode = this@HilmCoreView.stealthLowPowerMode
            this.voiceAmplitude = if (staticFrame) 0f else smoothedVoiceAmplitude
            this.isVoiceListening = !staticFrame && voiceListeningActive
            val burstStart = tapBurstStartSimMs
            this.tapBurstElapsedMs = if (!staticFrame && burstStart >= 0.0) {
                (simulationTimeMs - burstStart).toFloat()
            } else {
                -1f
            }
            this.tapSequenceCount = this@HilmCoreView.tapSequenceCount
        }

        // Pass 2: Central HILM nucleus via extensible CoreRepresentationRenderer
        renderer.drawBody(canvas, renderState, spec)

        if (renderer.rendererId == CoreRendererIds.SINGULARIDADE_ABISSAL_ENTITY) {
            val threat = if (staticFrame) 0f else renderer.getThreatLevel().coerceIn(0f, 1f)
            val shockwave = if (staticFrame) 0f else renderer.getShockwaveLevel().coerceIn(0f, 1f)
            val distortionActive = !staticFrame && isHostResumed && (threat > 0.004f || shockwave > 0.004f)
            if (distortionActive || lastSingularityThreatActive) {
                getLocationInWindow(windowLocationScratch)
                val horizonWinX = windowLocationScratch[0] + cx + renderer.getAbyssCenterOffsetX(minDim)
                val horizonWinY = windowLocationScratch[1] + cy + renderer.getAbyssCenterOffsetY(minDim)
                lastSingularityHorizonX = horizonWinX
                lastSingularityHorizonY = horizonWinY
                lastSingularityThreatActive = distortionActive
                onSingularityDistortionChanged?.invoke(
                    true,
                    if (distortionActive) threat else 0f,
                    if (distortionActive) shockwave else 0f,
                    horizonWinX,
                    horizonWinY
                )
            }
        } else if (lastSingularityThreatActive) {
            notifySingularityResetIfNeeded(activeSkin = false)
        }

        // Pass 2.5: Subtle skin particles around the nucleus (paused in Stealth Mode)
        if (!stealthLowPowerMode &&
            renderer.rendererId != CoreRendererIds.LUMEN_SOLAR_ENTITY &&
            renderer.rendererId != CoreRendererIds.DRAGAO_PLASMA_ENTITY &&
            renderer.rendererId != CoreRendererIds.VORTICE_NEBULOSA_ENTITY &&
            renderer.rendererId != CoreRendererIds.SINGULARIDADE_ABISSAL_ENTITY &&
            renderer.rendererId != CoreRendererIds.KITSUNE_ASTRAL_ENTITY &&
            renderer.rendererId != CoreRendererIds.CIDADELA_ORBITAL_ENTITY &&
            renderer.rendererId != CoreRendererIds.FENDA_DIMENSIONAL_ENTITY &&
            renderer.rendererId != CoreRendererIds.RELIQUIA_ASTRAL_ENTITY &&
            renderer.rendererId != CoreRendererIds.ESFERA_PRIMORDIAL_ENTITY &&
            renderer.rendererId != CoreRendererIds.RUNA_CIBERNETICA_ENTITY &&
            renderer.rendererId != CoreRendererIds.HOLOGRAM_PORTRAIT_V1 &&
            spec.particles.enabled &&
            spec.particles.count > 0
        ) {
            drawSkinParticles(
                canvas,
                cx,
                cy,
                minDim,
                elapsedF,
                spec,
                renderer.getOrbitExclusionRadius(coreRect)
            )
        }

        // Pass 3: Front hemisphere (z >= 0) in front of central body
        if (orbCount > 0) {
            for (slot in 0 until orbCount) {
                val idx = sortedIndices[slot]
                drawOrbAndCurvedTrail(canvas, idx, orbSizeRef, baseOrbRadius, drawFront = true)
            }
        }

        if (activeNotificationCount > 0) {
            renderer.getTelemetryAnchor(cx, cy, coreRect, pillAnchorPoint)
            drawNotificationTelemetryPill(canvas, pillAnchorPoint, w, h, spec)
        }
    }

    private fun drawSkinParticles(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        minDim: Float,
        elapsedMs: Float,
        spec: CoreSkinSpec,
        coreRadius: Float
    ) {
        val pSpec = spec.particles
        val count = pSpec.count.coerceIn(0, MAX_CORE_PARTICLES)
        if (count == 0) return
        if (coreRadius <= 0f) return
        val density = resources.displayMetrics.density
        val tSec = elapsedMs / 1000f
        val spanX = if (renderBounds.isEmpty) minDim * 0.45f else renderBounds.width() * 0.465f
        val spanY = if (renderBounds.isEmpty) minDim * 0.45f else renderBounds.height() * 0.465f
        val expandT = ((resolvedVisualScale - 1f) / 0.62f).coerceIn(0f, 1f)
        val particleSizeScale = 0.85f + 0.15f * resolvedStrokeScale

        for (i in 0 until count) {
            val seed = particleSeeds[i]
            val progress = (seed.phase + tSec * seed.speed * pSpec.speedScale) % 1f
            val fade = sin(progress * PI.toFloat()).coerceIn(0f, 1f)
            val alpha = (210f * fade * pSpec.alphaScale).toInt().coerceIn(0, 235)
            if (alpha <= 5) continue

            val compactDist = min(
                minDim * 0.44f,
                coreRadius * (seed.radialMin + (seed.radialMax - seed.radialMin) * progress)
            )
            val radialFrac = 0.56f + 0.42f * progress * (seed.radialMax / 1.02f).coerceIn(0.7f, 1.0f)
            val distX = compactDist + (max(compactDist, spanX * radialFrac) - compactDist) * expandT
            val distY = compactDist + (max(compactDist, spanY * radialFrac) - compactDist) * expandT
            val angularDrift = seed.angleOffset +
                tSec * 0.32f * seed.speed * pSpec.orbitDriftScale +
                sin(progress * 6.283f) * 0.24f
            val px = cx + cos(angularDrift) * distX
            val py = cy + sin(angularDrift) * distY
            val radiusPx = (pSpec.minRadiusDp + (pSpec.maxRadiusDp - pSpec.minRadiusDp) * seed.sizeRatio) *
                density * (0.65f + 0.35f * fade) * particleSizeScale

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
            stealthLowPowerMode -> StealthVisualPalette.COLOR_STEALTH_CYAN
            customAccentEnabled && spec.bodyMode != CoreBodyMode.SKIN_PACKAGE -> customSecondaryColor
            else -> spec.telemetry.pillStrokeColor
        }
        val dotAccent = when {
            stealthLowPowerMode -> StealthVisualPalette.COLOR_STEALTH_CYAN_DIM
            customAccentEnabled && spec.bodyMode != CoreBodyMode.SKIN_PACKAGE -> customPrimaryColor
            else -> spec.telemetry.pillDotColor
        }

        coreNotifTextPaint.color = if (stealthLowPowerMode) {
            StealthVisualPalette.COLOR_STEALTH_CYAN_SOFT
        } else {
            spec.telemetry.pillTextColor
        }
        coreNotifTextPaint.textSize = (10.5f * density).coerceAtLeast(10f)
        val textW = coreNotifTextPaint.measureText(countLabel)
        val dotR = 3.1f * density
        val padH = 7.5f * density
        val pillH = 20f * density
        val pillW = padH * 2f + dotR * 2f + 5f * density + textW

        val margin = 4f * density
        val boundLeft = if (renderBounds.isEmpty) 0f else min(0f, renderBounds.left)
        val boundTop = if (renderBounds.isEmpty) 0f else min(0f, renderBounds.top)
        val boundRight = if (renderBounds.isEmpty) viewWidth else max(viewWidth, renderBounds.right)
        val boundBottom = if (renderBounds.isEmpty) viewHeight else max(viewHeight, renderBounds.bottom)
        val minLeft = boundLeft + margin
        val maxLeft = max(minLeft, boundRight - pillW - margin)
        val minTop = boundTop + margin
        val maxTop = max(minTop, boundBottom - pillH - margin)
        val left = (anchor.x - pillW * 0.5f).coerceIn(minLeft, maxLeft)
        val top = (anchor.y - pillH * 0.5f).coerceIn(minTop, maxTop)

        coreNotifRect.set(left, top, left + pillW, top + pillH)
        val corner = pillH * 0.5f

        coreNotifBgPaint.color = if (stealthLowPowerMode) Color.BLACK else spec.telemetry.pillBgColor
        canvas.drawRoundRect(coreNotifRect, corner, corner, coreNotifBgPaint)

        coreNotifStrokePaint.strokeWidth = 1.2f * density
        coreNotifStrokePaint.color = withAlpha(accent, StealthVisualPalette.scaleAlpha(215, stealthLowPowerMode))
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
        val stealthAlphaMul = if (stealthLowPowerMode) StealthVisualPalette.GLOW_INTENSITY_FACTOR else 1f
        val alphaScale = orbVisual.trailAlphaScale.coerceIn(0.35f, 1.45f) * stealthAlphaMul
        val plasmaFactor = if (orbVisual.plasmaStyle) 0.72f else 1f

        val buffer = trailBuffers[index]
        val depthNormSpan = 45f * ((min(renderBounds.width(), renderBounds.height()).takeIf { it > 0f } ?: minDim) / 214f)
        val scaleUnit = minDim / 214f
        val head = buffer[0]
        val headDepthMix = ((head.z + depthNormSpan) / (2f * depthNormSpan)).coerceIn(0f, 1f)
        val headDepthDim = 0.38f + 0.62f * headDepthMix
        val comaSpan = 26f * scaleUnit

        bitmapPaint.colorFilter = if (stealthLowPowerMode) {
            StealthVisualPalette.STEALTH_ICON_COLOR_FILTER
        } else {
            null
        }

        // Layer 1: Luminous mist along the elliptical trail (skipped in Stealth Mode)
        val puffBmp = if (stealthLowPowerMode) null else trailPuffBitmaps[index]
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
            trailPaint.color = if (stealthLowPowerMode) StealthVisualPalette.COLOR_STEALTH_CYAN_DIM else plasmaColors[i]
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
            trailPaint.color = if (stealthLowPowerMode) StealthVisualPalette.COLOR_STEALTH_CYAN else filamentColors[i]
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
        bitmapPaint.alpha = ((0.56f + 0.44f * headDepthMix) * 255f * stealthAlphaMul).toInt().coerceIn(0, 255)
        canvas.drawBitmap(bmp, null, orbDestRect, bitmapPaint)
    }

    companion object {
        private const val MAX_CORE_PARTICLES = 24
        private const val SIZE_TRANSITION_DURATION_MS = 280L
    }
}
