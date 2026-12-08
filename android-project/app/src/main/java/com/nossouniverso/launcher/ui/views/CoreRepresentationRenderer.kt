package com.nossouniverso.launcher.ui.views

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
import com.nossouniverso.launcher.R
import com.nossouniverso.launcher.data.CoreSkinColorHarmonizer
import com.nossouniverso.launcher.model.CoreMaterialFinish
import com.nossouniverso.launcher.model.CoreRendererIds
import com.nossouniverso.launcher.model.CoreSkinSpec
import kotlin.math.max
import kotlin.math.min

/**
 * Reusable pre-allocated frame state passed from HilmCoreView to the active
 * CoreRepresentationRenderer so renderers can read shared HUD/telemetry/interaction
 * state without holding View references or allocating inside onDraw().
 */
class CoreRenderState {
    var cx: Float = 0f
    var cy: Float = 0f
    var minDim: Float = 0f
    var pulse: Float = 0f
    var elapsedMs: Float = 0f
    val coreRect: RectF = RectF()
    var batteryLevelPercent: Int = 100
    var isCharging: Boolean = false
    var activeNotificationCount: Int = 0
    var customAccentEnabled: Boolean = false
    var customPrimaryColor: Int = 0
    var customSecondaryColor: Int = 0
    var glowIntensityPercent: Int = 68
    var customGlowFactor: Float = 1f
    var isPressed: Boolean = false
    var isReducedMotion: Boolean = false
    var isStealthLowPowerMode: Boolean = false
}

/**
 * Minimal contract for rendering the central body of the HILM Core.
 * Implementations encapsulate shape/material/animation visuals while HilmCoreView
 * owns lifecycle, Choreographer timing, reduced-motion gating, and HUD integration.
 */
interface CoreRepresentationRenderer {
    val rendererId: String
    val usesOrbitalSystem: Boolean get() = true

    fun onSizeChanged(w: Int, h: Int, coreRect: RectF, currentSpec: CoreSkinSpec)
    fun onSpecChanged(spec: CoreSkinSpec, coreRect: RectF)
    fun drawBody(canvas: Canvas, state: CoreRenderState, spec: CoreSkinSpec)

    fun getTelemetryAnchor(cx: Float, cy: Float, coreRect: RectF, outPoint: PointF) {
        val coreR = coreRect.width() * 0.50f
        outPoint.set(cx + coreR * 0.72f, cy + coreR * 0.72f)
    }

    fun getOrbitExclusionRadius(coreRect: RectF): Float {
        return coreRect.width() * 0.50f
    }
}

internal fun withColorAlpha(color: Int, alpha: Int): Int {
    return Color.argb(alpha.coerceIn(0, 255), Color.red(color), Color.green(color), Color.blue(color))
}

internal fun lerpRgb(c0: Int, c1: Int, t: Float): Int {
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

internal class ClassicCoreRenderer(context: Context) : CoreRepresentationRenderer {
    override val rendererId: String = CoreRendererIds.CLASSIC_SPHERE

    private val resources = context.resources
    private val coreSourceBitmap: Bitmap? = BitmapFactory.decodeResource(resources, R.drawable.nucleo_hilm_core)
    private var coreScaledBitmap: Bitmap? = null
    private var coreGlowBitmap: Bitmap? = null

    private val bitmapPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val coreGlowPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
        xfermode = PorterDuffXfermode(PorterDuff.Mode.ADD)
    }
    private val auraPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val batteryAuraPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
    }

    private var customAuraShader: RadialGradient? = null
    private var cachedAuraCx = -1f
    private var cachedAuraCy = -1f
    private var cachedAuraPri = 0
    private var cachedAuraSec = 0
    private var cachedAuraAlphaP = -1
    private var cachedAuraAlphaS = -1

    override fun onSizeChanged(w: Int, h: Int, coreRect: RectF, currentSpec: CoreSkinSpec) {
        customAuraShader = null
        val src = coreSourceBitmap ?: return
        val coreDrawSize = coreRect.width().toInt().coerceAtLeast(1)
        coreScaledBitmap = Bitmap.createScaledBitmap(src, coreDrawSize, coreDrawSize, true)

        val softMiniSize = (coreDrawSize / 4).coerceAtLeast(16)
        val softMini = Bitmap.createScaledBitmap(src, softMiniSize, softMiniSize, true)
        coreGlowBitmap = Bitmap.createScaledBitmap(softMini, coreDrawSize, coreDrawSize, true)
        if (softMini !== src) {
            softMini.recycle()
        }
    }

    override fun onSpecChanged(spec: CoreSkinSpec, coreRect: RectF) {
        customAuraShader = null
    }

    override fun drawBody(canvas: Canvas, state: CoreRenderState, spec: CoreSkinSpec) {
        val bmp = coreScaledBitmap ?: return
        val cx = state.cx
        val cy = state.cy
        val minDim = state.minDim
        val pulse = state.pulse
        val coreRect = state.coreRect
        val breathScale = 1f + spec.breathScaleAmp * pulse
        val glowFactor = state.customGlowFactor * spec.glowIntensity
        canvas.save()
        canvas.scale(breathScale, breathScale, cx, cy)

        if (state.customAccentEnabled && state.glowIntensityPercent > 0) {
            val auraR = coreRect.width() * 0.64f
            val primaryAuraAlpha = ((state.glowIntensityPercent / 100f) * (88f + 36f * pulse)).toInt().coerceIn(0, 155)
            val secondaryAuraAlpha = ((state.glowIntensityPercent / 100f) * (44f + 22f * pulse)).toInt().coerceIn(0, 110)
            if (customAuraShader == null ||
                cachedAuraCx != cx ||
                cachedAuraCy != cy ||
                cachedAuraPri != state.customPrimaryColor ||
                cachedAuraSec != state.customSecondaryColor ||
                cachedAuraAlphaP != primaryAuraAlpha ||
                cachedAuraAlphaS != secondaryAuraAlpha
            ) {
                cachedAuraCx = cx
                cachedAuraCy = cy
                cachedAuraPri = state.customPrimaryColor
                cachedAuraSec = state.customSecondaryColor
                cachedAuraAlphaP = primaryAuraAlpha
                cachedAuraAlphaS = secondaryAuraAlpha
                customAuraShader = RadialGradient(
                    cx,
                    cy,
                    max(1f, auraR),
                    intArrayOf(
                        withColorAlpha(state.customPrimaryColor, primaryAuraAlpha),
                        withColorAlpha(state.customSecondaryColor, secondaryAuraAlpha),
                        Color.TRANSPARENT
                    ),
                    floatArrayOf(0.45f, 0.78f, 1f),
                    Shader.TileMode.CLAMP
                )
            }
            auraPaint.shader = customAuraShader
            canvas.drawCircle(cx, cy, auraR, auraPaint)
            auraPaint.shader = null
        }

        val pulseBoost = when {
            state.isCharging -> 0.44f
            state.batteryLevelPercent <= 15 -> 0.24f
            else -> 0.38f
        }
        val stealthMul = if (state.isStealthLowPowerMode) StealthVisualPalette.GLOW_INTENSITY_FACTOR else 1f
        val baseGlow = if (state.isCharging) 0.06f else 0.03f

        bitmapPaint.colorFilter = if (state.isStealthLowPowerMode) {
            StealthVisualPalette.STEALTH_ICON_COLOR_FILTER
        } else {
            null
        }
        bitmapPaint.alpha = if (state.isStealthLowPowerMode) 220 else 255
        canvas.drawBitmap(bmp, null, coreRect, bitmapPaint)

        coreGlowPaint.alpha = ((baseGlow + pulseBoost * pulse) * 255f * glowFactor * stealthMul)
            .toInt()
            .coerceIn(0, 255)
        if (coreGlowPaint.alpha > 0) {
            canvas.drawBitmap(bmp, null, coreRect, coreGlowPaint)
        }

        if (!state.isStealthLowPowerMode) {
            coreGlowBitmap?.let { glowBmp ->
                coreGlowPaint.alpha = ((0.03f + (pulseBoost * 0.58f) * pulse) * 255f * glowFactor)
                    .toInt()
                    .coerceIn(0, 255)
                if (coreGlowPaint.alpha > 0) {
                    canvas.drawBitmap(glowBmp, null, coreRect, coreGlowPaint)
                }
            }
        }

        if (state.isCharging || state.batteryLevelPercent <= 15) {
            batteryAuraPaint.strokeWidth = max(1.2f, minDim * 0.008f)
            val auraAlphaBase = if (state.isCharging) 38 + (35 * pulse).toInt() else 42 + (36 * pulse).toInt()
            val ringColor = when {
                state.isStealthLowPowerMode && !state.isCharging -> StealthVisualPalette.COLOR_STEALTH_AMBER
                state.isStealthLowPowerMode -> StealthVisualPalette.COLOR_STEALTH_CYAN
                state.isCharging -> if (state.customAccentEnabled) state.customPrimaryColor else spec.telemetry.batteryChargingColor
                else -> if (state.customAccentEnabled) state.customSecondaryColor else spec.telemetry.batteryLowColor
            }
            batteryAuraPaint.color = withColorAlpha(
                ringColor,
                StealthVisualPalette.scaleAlpha(auraAlphaBase, state.isStealthLowPowerMode)
            )
            canvas.drawCircle(cx, cy, coreRect.width() * 0.56f, batteryAuraPaint)
        }

        canvas.restore()
    }
}

internal class MayaCoreRenderer(context: Context) : CoreRepresentationRenderer {
    override val rendererId: String = CoreRendererIds.MAYA_HOLOGRAM

    private val mayaPortraitSourceBitmap: Bitmap? = decodeMayaPortraitCrop(context)
    private var mayaPortraitScaledBitmap: Bitmap? = null
    private val mayaPortraitRect = RectF()
    private val mayaClipPath = Path()
    private val bitmapPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val mayaRingPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val mayaBevelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
    }
    private val mayaCircuitPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
    }
    private val mayaScanlinePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val batteryAuraPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
    }

    private var bevelShader: SweepGradient? = null
    private var cachedCx = -1f
    private var cachedCy = -1f
    private var cachedPri = 0
    private var cachedSec = 0

    override fun onSizeChanged(w: Int, h: Int, coreRect: RectF, currentSpec: CoreSkinSpec) {
        bevelShader = null
        val coreDrawSize = coreRect.width().toInt()
        if (coreDrawSize <= 0) return
        val cx = coreRect.centerX()
        val cy = coreRect.centerY()
        mayaPortraitSourceBitmap?.let { portraitSrc ->
            val portraitSize = (coreDrawSize * 0.78f).toInt().coerceAtLeast(16)
            mayaPortraitScaledBitmap = Bitmap.createScaledBitmap(portraitSrc, portraitSize, portraitSize, true)
            val pHalf = portraitSize / 2f
            mayaPortraitRect.set(cx - pHalf, cy - pHalf, cx + pHalf, cy + pHalf)
        }
    }

    override fun onSpecChanged(spec: CoreSkinSpec, coreRect: RectF) {
        bevelShader = null
    }

    override fun drawBody(canvas: Canvas, state: CoreRenderState, spec: CoreSkinSpec) {
        val coreR = state.coreRect.width() * 0.50f
        if (coreR <= 0f) return

        val cx = state.cx
        val cy = state.cy
        val minDim = state.minDim
        val pulse = state.pulse
        val stealth = state.isStealthLowPowerMode
        val primaryGold = when {
            stealth -> StealthVisualPalette.COLOR_STEALTH_AMBER
            state.customAccentEnabled -> state.customPrimaryColor
            else -> spec.primaryColor
        }
        val secondaryBlue = when {
            stealth -> StealthVisualPalette.COLOR_STEALTH_CYAN
            state.customAccentEnabled -> state.customSecondaryColor
            else -> spec.secondaryColor
        }
        val glowFactor = state.customGlowFactor *
            if (stealth) StealthVisualPalette.GLOW_INTENSITY_FACTOR else 1f

        if (!state.customAccentEnabled || state.glowIntensityPercent > 0) {
            mayaRingPaint.shader = RadialGradient(
                cx,
                cy,
                coreR * 1.24f,
                intArrayOf(
                    withColorAlpha(secondaryBlue, ((72 + (36 * pulse).toInt()) * glowFactor).toInt()),
                    withColorAlpha(primaryGold, ((42 + (24 * pulse).toInt()) * glowFactor).toInt()),
                    Color.TRANSPARENT
                ),
                floatArrayOf(0.55f, 0.80f, 1f),
                Shader.TileMode.CLAMP
            )
            canvas.drawCircle(cx, cy, coreR * 1.24f, mayaRingPaint)
            mayaRingPaint.shader = null
        }

        mayaRingPaint.color = if (stealth) Color.BLACK else Color.parseColor("#111622")
        mayaRingPaint.alpha = if (stealth) 245 else 238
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
                    lerpRgb(primaryGold, Color.WHITE, 0.45f),
                    lerpRgb(secondaryBlue, primaryGold, 0.45f),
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
        mayaCircuitPaint.color = withColorAlpha(secondaryBlue, 175)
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
            bitmapPaint.colorFilter = if (stealth) StealthVisualPalette.STEALTH_ICON_COLOR_FILTER else null
            bitmapPaint.alpha = if (stealth) 205 else 244
            canvas.drawBitmap(bmp, null, mayaPortraitRect, bitmapPaint)
        }
        if (!stealth) {
            mayaScanlinePaint.color = withColorAlpha(secondaryBlue, 26)
            mayaScanlinePaint.strokeWidth = 1f
            var scanY = mayaPortraitRect.top + 2f
            val step = max(3f, portraitR * 0.08f)
            while (scanY < mayaPortraitRect.bottom) {
                canvas.drawLine(mayaPortraitRect.left, scanY, mayaPortraitRect.right, scanY, mayaScanlinePaint)
                scanY += step
            }
        }
        canvas.restore()

        mayaCircuitPaint.color = withColorAlpha(
            lerpRgb(primaryGold, Color.WHITE, if (stealth) 0.25f else 0.5f),
            StealthVisualPalette.scaleAlpha(185, stealth)
        )
        mayaCircuitPaint.strokeWidth = max(1.1f, minDim * 0.006f)
        canvas.drawCircle(cx, cy, portraitR, mayaCircuitPaint)

        if (state.isCharging || state.batteryLevelPercent <= 15) {
            batteryAuraPaint.strokeWidth = max(1.2f, minDim * 0.008f)
            batteryAuraPaint.color = if (state.isCharging) {
                withColorAlpha(secondaryBlue, 48 + (40 * pulse).toInt())
            } else {
                withColorAlpha(primaryGold, 52 + (40 * pulse).toInt())
            }
            canvas.drawCircle(cx, cy, coreR * 1.09f, batteryAuraPaint)
        }
    }

    private fun decodeMayaPortraitCrop(context: Context): Bitmap? {
        return try {
            val opts = BitmapFactory.Options().apply { inSampleSize = 2 }
            val full = BitmapFactory.decodeResource(
                context.resources,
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
}

internal class SpherePackageCoreRenderer : CoreRepresentationRenderer {
    override val rendererId: String = CoreRendererIds.SPHERE_PACKAGE

    private val sphereClipPath = Path()
    private val ringArcRect = RectF()
    private val specularMatrix = Matrix()
    private val energyPulseMatrix = Matrix()
    private val bitmapPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val coreGlowPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
        xfermode = PorterDuffXfermode(PorterDuff.Mode.ADD)
    }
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
    private val batteryAuraPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
    }

    private var cachedSpecKey: String = ""
    private var cachedCoreR: Float = -1f
    private var cachedCx: Float = -1f
    private var cachedCy: Float = -1f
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
    private var cachedEmissiveTintColor: Int = 0

    override fun onSizeChanged(w: Int, h: Int, coreRect: RectF, currentSpec: CoreSkinSpec) {
        cachedCoreR = -1f
        rebuildScaledAssets(currentSpec, coreRect)
    }

    override fun onSpecChanged(spec: CoreSkinSpec, coreRect: RectF) {
        cachedSpecKey = ""
        rebuildScaledAssets(spec, coreRect)
    }

    private fun rebuildScaledAssets(spec: CoreSkinSpec, coreRect: RectF) {
        val targetPx = coreRect.width().toInt()
        if (targetPx <= 0) return
        val body = spec.sphereBodyOrDefault()

        val bodySrc = body.bodyTextureBitmap?.takeIf { !it.isRecycled }
        if (bodySrc !== sourceBodyRef || scaledBodyTexture == null || scaledBodyTexture?.width != targetPx) {
            sourceBodyRef = bodySrc
            scaledBodyTexture = bodySrc?.let { Bitmap.createScaledBitmap(it, targetPx, targetPx, true) }
        }

        val emissiveSrc = body.emissiveBitmap?.takeIf { !it.isRecycled }
        if (emissiveSrc !== sourceEmissiveRef || scaledEmissiveMap == null || scaledEmissiveMap?.width != targetPx) {
            sourceEmissiveRef = emissiveSrc
            scaledEmissiveMap = emissiveSrc?.let { Bitmap.createScaledBitmap(it, targetPx, targetPx, true) }
        }

        val specSrc = body.specularMaskBitmap?.takeIf { !it.isRecycled }
        if (specSrc !== sourceSpecularRef || scaledSpecularMask == null || scaledSpecularMask?.width != targetPx) {
            sourceSpecularRef = specSrc
            scaledSpecularMask = specSrc?.let { Bitmap.createScaledBitmap(it, targetPx, targetPx, true) }
        }
    }

    private fun ensureShaders(cx: Float, cy: Float, coreR: Float, spec: CoreSkinSpec) {
        val body = spec.sphereBodyOrDefault()
        val specKey = "${spec.skinId}|${spec.primaryColor}|${spec.secondaryColor}|${body.coreTintColor}|${spec.auraColor}|${spec.auraRadiusRatio}|${body.metalBaseDarkColor}|${body.metalBaseLightColor}|${body.specularColor}|${body.rimHighlightColor}|${body.materialFinish.id}"
        if (specKey == cachedSpecKey && cachedCoreR == coreR && cachedCx == cx && cachedCy == cy) return
        cachedSpecKey = specKey
        cachedCoreR = coreR
        cachedCx = cx
        cachedCy = cy

        sphereClipPath.reset()
        sphereClipPath.addCircle(cx, cy, coreR, Path.Direction.CW)

        val maxAuraR = max(1f, coreR * spec.auraRadiusRatio)
        auraShader = RadialGradient(
            cx,
            cy,
            maxAuraR,
            intArrayOf(
                withColorAlpha(spec.auraColor, 255),
                withColorAlpha(spec.secondaryColor, 140),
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
                withColorAlpha(body.coreTintColor, 255),
                withColorAlpha(spec.primaryColor, 185),
                withColorAlpha(spec.secondaryColor, 72),
                Color.TRANSPARENT
            ),
            floatArrayOf(0f, 0.28f, 0.62f, 1f),
            Shader.TileMode.CLAMP
        )

        val darkRim = CoreSkinColorHarmonizer.blend(body.metalBaseDarkColor, Color.BLACK, 0.45f)
        bodySphereShader = RadialGradient(
            cx - coreR * 0.28f,
            cy - coreR * 0.30f,
            coreR * 1.18f,
            intArrayOf(
                body.metalBaseLightColor,
                body.metalBaseDarkColor,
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
                withColorAlpha(body.specularColor, 165),
                withColorAlpha(Color.WHITE, 210),
                withColorAlpha(spec.primaryColor, 120),
                Color.TRANSPARENT,
                Color.TRANSPARENT,
                withColorAlpha(body.specularColor, 95),
                Color.TRANSPARENT
            ),
            floatArrayOf(0f, 0.08f, 0.14f, 0.22f, 0.36f, 0.62f, 0.74f, 1f)
        )

        rimBevelShader = SweepGradient(
            cx,
            cy,
            intArrayOf(
                body.rimHighlightColor,
                CoreSkinColorHarmonizer.blend(spec.primaryColor, Color.WHITE, 0.42f),
                body.metalBaseDarkColor,
                spec.secondaryColor,
                body.rimHighlightColor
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

        if (cachedEmissiveTintColor != body.coreTintColor || emissiveTintFilter == null) {
            cachedEmissiveTintColor = body.coreTintColor
            emissiveTintFilter = PorterDuffColorFilter(body.coreTintColor, PorterDuff.Mode.MULTIPLY)
        }
    }

    override fun drawBody(canvas: Canvas, state: CoreRenderState, spec: CoreSkinSpec) {
        val coreRect = state.coreRect
        val coreR = coreRect.width() * 0.50f
        if (coreR <= 0f) return
        val cx = state.cx
        val cy = state.cy
        val minDim = state.minDim
        val pulse = state.pulse
        val elapsedMs = state.elapsedMs
        val body = spec.sphereBodyOrDefault()

        rebuildScaledAssets(spec, coreRect)
        ensureShaders(cx, cy, coreR, spec)

        val stealth = state.isStealthLowPowerMode
        val stealthMul = if (stealth) StealthVisualPalette.GLOW_INTENSITY_FACTOR else 1f
        val glowMul = spec.glowIntensity * state.customGlowFactor * stealthMul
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
        bodyFillPaint.colorFilter = if (stealth) StealthVisualPalette.STEALTH_ICON_COLOR_FILTER else null
        bodyFillPaint.alpha = 255
        canvas.drawCircle(cx, cy, coreR, bodyFillPaint)
        bodyFillPaint.shader = null
        bodyFillPaint.colorFilter = null

        scaledBodyTexture?.let { tex ->
            bitmapPaint.colorFilter = if (stealth) StealthVisualPalette.STEALTH_ICON_COLOR_FILTER else null
            bitmapPaint.alpha = (body.bodyTextureAlpha * 255f).toInt().coerceIn(0, 255)
            canvas.drawBitmap(tex, null, coreRect, bitmapPaint)
        }

        // 3. Concentrated internal plasma / energy core
        val coreEnergyR = coreR * (0.64f + 0.08f * pulse)
        val innerAlpha = ((135f + 78f * pulse) * body.innerEnergyIntensity * glowMul).toInt().coerceIn(0, 245)
        val pulseScale = (0.64f + 0.08f * pulse) / 0.68f
        energyPulseMatrix.setScale(pulseScale, pulseScale, cx, cy)
        coreEnergyShader?.setLocalMatrix(energyPulseMatrix)
        energyGlowPaint.shader = coreEnergyShader
        energyGlowPaint.colorFilter = if (stealth) StealthVisualPalette.STEALTH_ICON_COLOR_FILTER else null
        energyGlowPaint.alpha = innerAlpha
        canvas.drawCircle(cx, cy, coreEnergyR, energyGlowPaint)
        energyGlowPaint.shader = null
        energyGlowPaint.colorFilter = null

        // 4. Optional emissive asset map (additive energy filaments/apertures)
        scaledEmissiveMap?.let { emissive ->
            coreGlowPaint.colorFilter = when {
                stealth -> StealthVisualPalette.STEALTH_ICON_COLOR_FILTER
                body.coreTintColor != Color.WHITE -> emissiveTintFilter
                else -> null
            }
            coreGlowPaint.alpha = ((0.55f + 0.45f * pulse) * 255f * body.innerEnergyIntensity * glowMul)
                .toInt()
                .coerceIn(0, 255)
            if (coreGlowPaint.alpha > 0) {
                canvas.drawBitmap(emissive, null, coreRect, coreGlowPaint)
            }
            coreGlowPaint.colorFilter = null
        }

        // 5. Precision internal energetic containment rings
        val ringCount = body.innerRingCount.coerceIn(0, 3)
        if (ringCount > 0) {
            val baseAngle = (elapsedMs * 0.036f * body.innerRingRotationSpeed) % 360f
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
                val ringBaseColor = when {
                    stealth && rIdx % 2 == 0 -> StealthVisualPalette.COLOR_STEALTH_CYAN
                    stealth -> StealthVisualPalette.COLOR_STEALTH_CYAN_DIM
                    rIdx % 2 == 0 -> spec.primaryColor
                    else -> spec.secondaryColor
                }
                innerArcPaint.color = withColorAlpha(
                    ringBaseColor,
                    StealthVisualPalette.scaleAlpha(
                        ((130 + 70 * pulse) * body.innerEnergyIntensity).toInt().coerceIn(30, 235),
                        stealth
                    )
                )
                canvas.drawArc(ringArcRect, rot, 108f, false, innerArcPaint)
                canvas.drawArc(ringArcRect, rot + 180f, 108f, false, innerArcPaint)
            }
        }

        // 6. Specular glass/liquid-metal gloss dome
        if (!stealth && body.materialFinish != CoreMaterialFinish.STEALTH_MATTE) {
            domeGlossPaint.shader = domeGlossShader
            domeGlossPaint.alpha = (body.specularIntensity * 255f).toInt().coerceIn(0, 255)
            canvas.drawCircle(cx, cy, coreR * 0.94f, domeGlossPaint)
            domeGlossPaint.shader = null
        }

        if (!stealth) {
            scaledSpecularMask?.let { specMask ->
                coreGlowPaint.alpha = (body.specularIntensity * (150f + 70f * pulse)).toInt().coerceIn(0, 220)
                if (coreGlowPaint.alpha > 0) {
                    canvas.drawBitmap(specMask, null, coreRect, coreGlowPaint)
                }
            }
        }

        canvas.restore() // end sphereClipPath

        // 7. Liquid-metal rotating specular sweep on outer bevel
        val bevelW = max(1.8f, coreR * body.rimWidthRatio)
        rimStrokePaint.strokeWidth = bevelW
        if (stealth) {
            rimStrokePaint.shader = null
            rimStrokePaint.color = withColorAlpha(StealthVisualPalette.COLOR_STEALTH_CYAN_DIM, 155)
        } else {
            rimStrokePaint.shader = rimBevelShader
            rimStrokePaint.alpha = 232
        }
        canvas.drawCircle(cx, cy, coreR - bevelW * 0.5f, rimStrokePaint)
        rimStrokePaint.shader = null

        if (!stealth && body.specularIntensity > 0.05f && body.specularSweepSpeed > 0.01f) {
            val sweepAngle = (elapsedMs * 0.042f * body.specularSweepSpeed) % 360f
            specularMatrix.setRotate(sweepAngle, cx, cy)
            specularSweepShader?.setLocalMatrix(specularMatrix)
            specularPaint.shader = specularSweepShader
            specularPaint.strokeWidth = max(1.5f, bevelW * 1.15f)
            specularPaint.alpha = (body.specularIntensity * (165f + 55f * pulse)).toInt().coerceIn(0, 235)
            canvas.drawCircle(cx, cy, coreR * 0.93f, specularPaint)
            specularPaint.shader = null
        }

        // 8. Integrated battery telemetry ring
        if (state.isCharging || state.batteryLevelPercent <= 15) {
            batteryAuraPaint.strokeWidth = max(1.3f, minDim * 0.0085f)
            val baseA = if (state.isCharging) 54 + (44 * pulse).toInt() else 58 + (42 * pulse).toInt()
            val bColor = when {
                stealth && !state.isCharging -> StealthVisualPalette.COLOR_STEALTH_AMBER
                stealth -> StealthVisualPalette.COLOR_STEALTH_CYAN
                state.isCharging -> spec.telemetry.batteryChargingColor
                else -> spec.telemetry.batteryLowColor
            }
            batteryAuraPaint.color = withColorAlpha(bColor, StealthVisualPalette.scaleAlpha(baseA, stealth))
            canvas.drawCircle(cx, cy, coreR * 1.09f, batteryAuraPaint)
        }

        canvas.restore() // end breathScale
    }
}
