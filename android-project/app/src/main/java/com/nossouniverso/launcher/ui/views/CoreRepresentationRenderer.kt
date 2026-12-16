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
import com.nossouniverso.launcher.model.CoreBodyMode
import com.nossouniverso.launcher.model.CoreMaterialFinish
import com.nossouniverso.launcher.model.CoreRendererIds
import com.nossouniverso.launcher.model.CoreSizeMode
import com.nossouniverso.launcher.model.CoreSkinCompatibility
import com.nossouniverso.launcher.model.CoreSkinSpec
import com.nossouniverso.launcher.model.SkinDimensionSpec
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.FutureTask
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Reusable pre-allocated frame state passed from HilmCoreView to the active
 * CoreRepresentationRenderer so renderers can read shared HUD/telemetry/interaction
 * state without holding View references or allocating inside onDraw().
 */
class CoreRenderState {
    var cx: Float = 0f
    var cy: Float = 0f
    var minDim: Float = 0f
    var baseMinDim: Float = 0f
    var targetMinDim: Float = 0f
    var isSizeTransitioning: Boolean = false
    var pulse: Float = 0f
    var elapsedMs: Float = 0f
    val coreRect: RectF = RectF()
    val renderBounds: RectF = RectF()
    val hitBoxRect: RectF = RectF()
    var sizeMode: CoreSizeMode = CoreSizeMode.COMPACT
    var visualScale: Float = 1f
    var strokeScale: Float = 1f
    var anchorOffsetY: Float = 0f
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
    var voiceAmplitude: Float = 0f
    var isVoiceListening: Boolean = false
    var tapBurstElapsedMs: Float = -1f
    var tapSequenceCount: Int = 0
}

/**
 * Computes crisp stroke width that scales sub-linearly (`strokeScale`) rather than thickening
 * strokes linearly when rendering EXPANDED or IMMERSIVE core sizes without canvas.scale().
 */
internal fun CoreRenderState.scaledStroke(
    baseRatioOfMinDim: Float,
    minPx: Float = 1f,
    maxPx: Float = Float.MAX_VALUE
): Float {
    val safeVisual = max(0.01f, visualScale)
    val baseAtCompact = (minDim / safeVisual) * baseRatioOfMinDim
    return (baseAtCompact * strokeScale).coerceIn(minPx, maxPx)
}

internal fun CoreRenderState.strokeCompFactor(): Float {
    val safeVisual = max(0.01f, visualScale)
    return strokeScale / safeVisual
}

internal fun CoreRenderState.focusDimension(expandWeight: Float = 0.34f): Float {
    val base = if (baseMinDim > 0f) baseMinDim else minDim
    if (minDim <= base) return minDim
    return base + (minDim - base) * expandWeight.coerceIn(0f, 1f)
}

internal fun CoreRenderState.targetFocusDimension(expandWeight: Float = 0.34f): Float {
    val base = if (baseMinDim > 0f) baseMinDim else minDim
    val target = if (targetMinDim > 0f) targetMinDim else minDim
    if (target <= base) return target
    return base + (target - base) * expandWeight.coerceIn(0f, 1f)
}

internal fun CoreRenderState.expansionProgress(): Float {
    val base = if (baseMinDim > 0f) baseMinDim else minDim
    if (base <= 1f) return 0f
    val boundSpan = if (renderBounds.isEmpty) minDim else max(renderBounds.width(), renderBounds.height())
    return ((boundSpan / base) - 1f).coerceIn(0f, 1.0f)
}

/**
 * Minimal contract for rendering the central body of the HILM Core.
 * Implementations encapsulate shape/material/animation visuals while HilmCoreView
 * owns lifecycle, Choreographer timing, reduced-motion gating, dimension sizing, and HUD integration.
 */
interface CoreRepresentationRenderer {
    val rendererId: String
    val usesOrbitalSystem: Boolean get() = true
    val dimensionSpec: SkinDimensionSpec get() = SkinDimensionSpec()

    fun onSizeChanged(w: Int, h: Int, coreRect: RectF, currentSpec: CoreSkinSpec)
    fun onSpecChanged(spec: CoreSkinSpec, coreRect: RectF)
    fun drawBody(canvas: Canvas, state: CoreRenderState, spec: CoreSkinSpec)
    fun onHostPaused() {}

    fun getTelemetryAnchor(cx: Float, cy: Float, coreRect: RectF, outPoint: PointF) {
        val coreR = coreRect.width() * 0.50f
        outPoint.set(cx + coreR * 0.72f, cy + coreR * 0.72f)
    }

    fun getOrbitExclusionRadius(coreRect: RectF): Float {
        return coreRect.width() * 0.50f
    }

    fun getThreatLevel(): Float = 0f

    fun getShockwaveLevel(): Float = 0f

    fun getAbyssCenterOffsetX(minDim: Float): Float = 0f

    fun getAbyssCenterOffsetY(minDim: Float): Float = 0f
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

/**
 * Converts a dark-background hybrid skin bitmap to a true transparent ARGB_8888 bitmap using
 * max-RGB Luma-to-Alpha extraction with un-premultiplied color recovery:
 * - Pure black background & noise (maxRGB < 12) -> alpha = 0
 * - Smooth contrast curve: ((maxRGB / 255f)^0.65f * 255).toInt()
 * - Un-premultiplies RGB by (255f / alpha) so bodies render solid and vibrant with BlendMode.SRC_OVER
 */
internal fun convertBlackToAlpha(bitmap: Bitmap): Bitmap {
    val w = bitmap.width
    val h = bitmap.height
    val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    if (w <= 0 || h <= 0) return out

    val total = w * h
    val pixels = IntArray(total)
    bitmap.getPixels(pixels, 0, w, 0, 0, w, h)

    for (i in 0 until total) {
        val c = pixels[i]
        val r = (c ushr 16) and 0xFF
        val g = (c ushr 8) and 0xFF
        val b = c and 0xFF

        val maxRGB = max(r, max(g, b))
        if (maxRGB < 12) {
            pixels[i] = 0
            continue
        }

        val alpha = ((maxRGB / 255f).pow(0.65f) * 255f).toInt().coerceIn(0, 255)
        if (alpha <= 0) {
            pixels[i] = 0
        } else {
            val invAlpha = 255f / alpha
            val outR = (r * invAlpha).toInt().coerceIn(0, 255)
            val outG = (g * invAlpha).toInt().coerceIn(0, 255)
            val outB = (b * invAlpha).toInt().coerceIn(0, 255)
            pixels[i] = (alpha shl 24) or (outR shl 16) or (outG shl 8) or outB
        }
    }

    out.setPixels(pixels, 0, w, 0, 0, w, h)
    return out
}

/**
 * Preserves the central elliptical abyss of SINGULARIDADE ABISSAL with full opacity (alpha = 255,
 * color #050508) after convertBlackToAlpha so the event horizon remains deep even over light
 * or brightly colored wallpapers.
 */
internal fun preserveSingularityAbyssCenter(bitmap: Bitmap) {
    val w = bitmap.width
    val h = bitmap.height
    if (w <= 0 || h <= 0) return

    val minDim = min(w, h).toFloat()
    val horizonCx = w * 0.5f - minDim * 0.021f
    val horizonCy = h * 0.5f - minDim * 0.055f
    val abyssRx = max(1f, minDim * 0.100f)
    val abyssRy = max(1f, minDim * 0.082f)
    val angleRad = Math.toRadians(14.0) // inverse of -14 deg canvas rotation
    val cosA = cos(angleRad).toFloat()
    val sinA = sin(angleRad).toFloat()

    val scanMarginX = (abyssRx * 1.35f).toInt()
    val scanMarginY = (abyssRy * 1.35f).toInt()
    val startX = (horizonCx.toInt() - scanMarginX).coerceIn(0, w - 1)
    val endX = (horizonCx.toInt() + scanMarginX).coerceIn(startX, w - 1)
    val startY = (horizonCy.toInt() - scanMarginY).coerceIn(0, h - 1)
    val endY = (horizonCy.toInt() + scanMarginY).coerceIn(startY, h - 1)
    val boxW = endX - startX + 1
    val boxH = endY - startY + 1

    val patch = IntArray(boxW * boxH)
    bitmap.getPixels(patch, 0, boxW, startX, startY, boxW, boxH)

    for (py in 0 until boxH) {
        val dy = (startY + py) - horizonCy
        val rowOff = py * boxW
        for (px in 0 until boxW) {
            val dx = (startX + px) - horizonCx
            val rotX = dx * cosA - dy * sinA
            val rotY = dx * sinA + dy * cosA
            val normDist = sqrt((rotX / abyssRx) * (rotX / abyssRx) + (rotY / abyssRy) * (rotY / abyssRy))

            if (normDist <= 0.86f) {
                patch[rowOff + px] = Color.BLACK // #FF000000
            } else if (normDist < 1.06f) {
                val blend = 1f - ((normDist - 0.86f) / 0.20f).coerceIn(0f, 1f)
                val smooth = blend * blend * (3f - 2f * blend)
                val c = patch[rowOff + px]
                val a0 = (c ushr 24) and 0xFF
                val r0 = (c ushr 16) and 0xFF
                val g0 = (c ushr 8) and 0xFF
                val b0 = c and 0xFF

                val outA = (a0 + (255 - a0) * smooth).toInt().coerceIn(0, 255)
                val outR = (r0 * (1f - smooth)).toInt().coerceIn(0, 255)
                val outG = (g0 * (1f - smooth)).toInt().coerceIn(0, 255)
                val outB = (b0 * (1f - smooth)).toInt().coerceIn(0, 255)
                patch[rowOff + px] = (outA shl 24) or (outR shl 16) or (outG shl 8) or outB
            }
        }
    }

    bitmap.setPixels(patch, 0, boxW, startX, startY, boxW, boxH)
}

/**
 * Single-pass process-wide background cache for hybrid skin alpha bitmaps.
 * Avoids repeating decode + pixel-loop work across Catalog, Preview, and Home view instances.
 */
internal object HybridSkinBitmapCache {
    private val workerExecutor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "hilm-skin-alpha-cache").apply { isDaemon = true }
    }
    private val tasks = ConcurrentHashMap<Int, FutureTask<Bitmap?>>()

    fun prewarmAsync(context: Context, drawableResId: Int, preserveAbyssCenter: Boolean = false) {
        val appContext = context.applicationContext
        if (tasks.containsKey(drawableResId)) return
        val created = FutureTask<Bitmap?> {
            decodeAndConvert(appContext, drawableResId, preserveAbyssCenter)
        }
        val existing = tasks.putIfAbsent(drawableResId, created)
        if (existing == null) {
            workerExecutor.execute(created)
        }
    }

    fun getOrLoad(
        context: Context,
        drawableResId: Int,
        preserveAbyssCenter: Boolean = false
    ): Bitmap? {
        prewarmAsync(context, drawableResId, preserveAbyssCenter)
        val task = tasks[drawableResId] ?: return null
        return try {
            task.get()
        } catch (_: Throwable) {
            null
        }
    }

    private fun decodeAndConvert(
        context: Context,
        drawableResId: Int,
        preserveAbyssCenter: Boolean
    ): Bitmap? {
        return try {
            val opts = BitmapFactory.Options().apply {
                inPreferredConfig = Bitmap.Config.ARGB_8888
                inMutable = false
            }
            val src = BitmapFactory.decodeResource(context.resources, drawableResId, opts)
                ?: return null
            val converted = convertBlackToAlpha(src)
            if (preserveAbyssCenter) {
                preserveSingularityAbyssCenter(converted)
            }
            if (converted !== src && !src.isRecycled) {
                src.recycle()
            }
            converted
        } catch (_: Throwable) {
            null
        }
    }
}

internal class ClassicCoreRenderer(context: Context) : CoreRepresentationRenderer {
    override val rendererId: String = CoreRendererIds.CLASSIC_SPHERE
    override val dimensionSpec: SkinDimensionSpec =
        SkinDimensionSpec.defaultFor(CoreBodyMode.CLASSIC_BITMAP)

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

    private val outerOrbitPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val outerOrbitRect = RectF()
    private val auraMatrix = Matrix()

    private var customAuraShader: RadialGradient? = null
    private var cachedAuraPri = 0
    private var cachedAuraSec = 0

    override fun onSizeChanged(w: Int, h: Int, coreRect: RectF, currentSpec: CoreSkinSpec) {
        ensureScaledBitmaps(coreRect.width().toInt().coerceIn(1, 1024))
    }

    private fun ensureScaledBitmaps(coreDrawSize: Int) {
        val src = coreSourceBitmap ?: return
        val cleanSize = coreDrawSize.coerceIn(1, 1024)
        if (coreScaledBitmap?.width == cleanSize && coreGlowBitmap?.width == cleanSize) return
        coreScaledBitmap = Bitmap.createScaledBitmap(src, cleanSize, cleanSize, true)

        val softMiniSize = (cleanSize / 4).coerceAtLeast(16)
        val softMini = Bitmap.createScaledBitmap(src, softMiniSize, softMiniSize, true)
        coreGlowBitmap = Bitmap.createScaledBitmap(softMini, cleanSize, cleanSize, true)
        if (softMini !== src) {
            softMini.recycle()
        }
    }

    override fun onSpecChanged(spec: CoreSkinSpec, coreRect: RectF) {
        customAuraShader = null
    }

    override fun drawBody(canvas: Canvas, state: CoreRenderState, spec: CoreSkinSpec) {
        if (!state.isSizeTransitioning || coreScaledBitmap == null) {
            val targetDrawSize = state.coreRect.width().toInt().coerceIn(1, 1024)
            ensureScaledBitmaps(targetDrawSize)
        }
        val bmp = coreScaledBitmap ?: return
        val cx = state.cx
        val cy = state.cy
        val pulse = state.pulse
        val elapsedMs = state.elapsedMs
        val coreRect = state.coreRect
        val coreR = coreRect.width() * 0.50f
        val breathScale = 1f + spec.breathScaleAmp * pulse
        val glowFactor = state.customGlowFactor * spec.glowIntensity
        val boundMinHalf = if (state.renderBounds.isEmpty) coreR * 1.28f else min(state.renderBounds.width(), state.renderBounds.height()) * 0.485f
        val expT = state.expansionProgress()

        canvas.save()
        canvas.scale(breathScale, breathScale, cx, cy)

        if (state.customAccentEnabled && state.glowIntensityPercent > 0) {
            val auraR = max(coreRect.width() * 0.64f, boundMinHalf)
            if (customAuraShader == null ||
                cachedAuraPri != state.customPrimaryColor ||
                cachedAuraSec != state.customSecondaryColor
            ) {
                cachedAuraPri = state.customPrimaryColor
                cachedAuraSec = state.customSecondaryColor
                customAuraShader = RadialGradient(
                    0f,
                    0f,
                    100f,
                    intArrayOf(
                        withColorAlpha(state.customPrimaryColor, 185),
                        withColorAlpha(state.customSecondaryColor, 105),
                        Color.TRANSPARENT
                    ),
                    floatArrayOf(0.42f, 0.76f, 1f),
                    Shader.TileMode.CLAMP
                )
            }
            val auraScale = max(1f, auraR) / 100f
            auraMatrix.setScale(auraScale, auraScale)
            auraMatrix.postTranslate(cx, cy)
            customAuraShader?.setLocalMatrix(auraMatrix)
            auraPaint.shader = customAuraShader
            auraPaint.alpha = ((state.glowIntensityPercent / 100f) * (120f + 50f * pulse)).toInt().coerceIn(0, 210)
            canvas.drawCircle(cx, cy, auraR, auraPaint)
            auraPaint.shader = null
        }

        if (expT > 0.04f && !state.isStealthLowPowerMode) {
            val spanX = max(coreR * 1.22f, state.renderBounds.width() * 0.455f)
            val spanY = max(coreR * 1.22f, state.renderBounds.height() * 0.455f)
            val orbitRot = (elapsedMs * 0.008f) % 360f
            val priColor = if (state.customAccentEnabled) state.customPrimaryColor else spec.primaryColor
            val secColor = if (state.customAccentEnabled) state.customSecondaryColor else spec.secondaryColor

            outerOrbitPaint.strokeWidth = state.scaledStroke(0.0045f, minPx = 1.0f)
            outerOrbitPaint.color = withColorAlpha(priColor, (96f * expT * glowFactor).toInt().coerceIn(0, 150))
            outerOrbitRect.set(cx - spanX * 0.92f, cy - spanY * 0.46f, cx + spanX * 0.92f, cy + spanY * 0.46f)
            canvas.save()
            canvas.rotate(-18f + orbitRot, cx, cy)
            canvas.drawArc(outerOrbitRect, 14f, 140f, false, outerOrbitPaint)
            canvas.drawArc(outerOrbitRect, 194f, 140f, false, outerOrbitPaint)
            canvas.restore()

            outerOrbitPaint.strokeWidth = state.scaledStroke(0.0036f, minPx = 0.85f)
            outerOrbitPaint.color = withColorAlpha(secColor, (82f * expT * glowFactor).toInt().coerceIn(0, 130))
            outerOrbitRect.set(cx - spanX * 0.84f, cy - spanY * 0.84f, cx + spanX * 0.84f, cy + spanY * 0.84f)
            canvas.save()
            canvas.rotate(24f - orbitRot * 0.8f, cx, cy)
            canvas.drawArc(outerOrbitRect, 35f, 96f, false, outerOrbitPaint)
            canvas.drawArc(outerOrbitRect, 215f, 96f, false, outerOrbitPaint)
            canvas.restore()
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
            batteryAuraPaint.strokeWidth = state.scaledStroke(0.008f, minPx = 1.2f)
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
    override val dimensionSpec: SkinDimensionSpec =
        SkinDimensionSpec.defaultFor(CoreBodyMode.MAYA_HOLOGRAM)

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

    private val mayaFrameRect = RectF()
    private val mayaAuraMatrix = Matrix()
    private val mayaBevelMatrix = Matrix()
    private var mayaAuraShader: RadialGradient? = null
    private var bevelShader: SweepGradient? = null
    private var cachedPri = 0
    private var cachedSec = 0

    override fun onSizeChanged(w: Int, h: Int, coreRect: RectF, currentSpec: CoreSkinSpec) {
        ensurePortraitBitmapAndBounds(coreRect, allowBitmapRescale = true)
    }

    private fun ensurePortraitBitmapAndBounds(coreRect: RectF, allowBitmapRescale: Boolean) {
        val coreDrawSize = coreRect.width().toInt()
        if (coreDrawSize <= 0) return
        val cx = coreRect.centerX()
        val cy = coreRect.centerY()
        mayaPortraitSourceBitmap?.let { portraitSrc ->
            if (allowBitmapRescale || mayaPortraitScaledBitmap == null) {
                val portraitSize = (coreDrawSize * 0.78f).toInt().coerceIn(16, 1024)
                if (mayaPortraitScaledBitmap?.width != portraitSize) {
                    mayaPortraitScaledBitmap = Bitmap.createScaledBitmap(portraitSrc, portraitSize, portraitSize, true)
                }
            }
            val pHalf = (coreDrawSize * 0.78f) * 0.5f
            mayaPortraitRect.set(cx - pHalf, cy - pHalf, cx + pHalf, cy + pHalf)
        }
    }

    override fun onSpecChanged(spec: CoreSkinSpec, coreRect: RectF) {
        bevelShader = null
        mayaAuraShader = null
    }

    override fun drawBody(canvas: Canvas, state: CoreRenderState, spec: CoreSkinSpec) {
        val coreR = state.coreRect.width() * 0.50f
        if (coreR <= 0f) return
        ensurePortraitBitmapAndBounds(state.coreRect, allowBitmapRescale = !state.isSizeTransitioning)

        val cx = state.cx
        val cy = state.cy
        val pulse = state.pulse
        val elapsedMs = state.elapsedMs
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

        if (mayaAuraShader == null || bevelShader == null ||
            cachedPri != primaryGold || cachedSec != secondaryBlue
        ) {
            cachedPri = primaryGold
            cachedSec = secondaryBlue

            mayaAuraShader = RadialGradient(
                0f,
                0f,
                100f,
                intArrayOf(
                    withColorAlpha(secondaryBlue, 185),
                    withColorAlpha(primaryGold, 110),
                    Color.TRANSPARENT
                ),
                floatArrayOf(0.48f, 0.78f, 1f),
                Shader.TileMode.CLAMP
            )

            bevelShader = SweepGradient(
                0f,
                0f,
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

        val boundHalfX = if (state.renderBounds.isEmpty) coreR * 1.24f else max(coreR * 1.24f, state.renderBounds.width() * 0.48f)
        val boundHalfY = if (state.renderBounds.isEmpty) coreR * 1.24f else max(coreR * 1.24f, state.renderBounds.height() * 0.48f)
        val expT = state.expansionProgress()

        if (!state.customAccentEnabled || state.glowIntensityPercent > 0) {
            mayaAuraMatrix.setScale(max(1f, boundHalfX) / 100f, max(1f, boundHalfY) / 100f)
            mayaAuraMatrix.postTranslate(cx, cy)
            mayaAuraShader?.setLocalMatrix(mayaAuraMatrix)
            mayaRingPaint.shader = mayaAuraShader
            mayaRingPaint.alpha = ((105 + (55 * pulse).toInt()) * glowFactor).toInt().coerceIn(0, 210)
            mayaFrameRect.set(cx - boundHalfX, cy - boundHalfY, cx + boundHalfX, cy + boundHalfY)
            canvas.drawOval(mayaFrameRect, mayaRingPaint)
            mayaRingPaint.shader = null
            mayaRingPaint.alpha = 255
        }

        // Expanded/Immersive holographic portrait frame & orbital HUD telemetry rails
        if (expT > 0.04f && !stealth) {
            val railW = boundHalfX * 0.90f
            val railH = boundHalfY * 0.92f
            val cornerSpan = min(railW, railH) * 0.22f
            val holoAlpha = (145f * expT * glowFactor).toInt().coerceIn(0, 210)

            mayaFrameRect.set(cx - railW, cy - railH, cx + railW, cy + railH)
            mayaCircuitPaint.strokeWidth = state.scaledStroke(0.0044f, minPx = 1.0f)
            mayaCircuitPaint.color = withColorAlpha(secondaryBlue, (holoAlpha * 0.72f).toInt())
            canvas.drawArc(mayaFrameRect, -64f, 44f, false, mayaCircuitPaint)
            canvas.drawArc(mayaFrameRect, 20f, 44f, false, mayaCircuitPaint)
            canvas.drawArc(mayaFrameRect, 116f, 44f, false, mayaCircuitPaint)
            canvas.drawArc(mayaFrameRect, 200f, 44f, false, mayaCircuitPaint)

            // Crisp portrait corner brackets around vertical/expanded silhouette space
            mayaCircuitPaint.color = withColorAlpha(primaryGold, holoAlpha)
            mayaCircuitPaint.strokeWidth = state.scaledStroke(0.0052f, minPx = 1.15f)
            // Top-left & Top-right
            canvas.drawLine(cx - railW * 0.78f, cy - railH, cx - railW * 0.78f + cornerSpan, cy - railH, mayaCircuitPaint)
            canvas.drawLine(cx - railW * 0.78f, cy - railH, cx - railW * 0.78f, cy - railH + cornerSpan * 0.7f, mayaCircuitPaint)
            canvas.drawLine(cx + railW * 0.78f, cy - railH, cx + railW * 0.78f - cornerSpan, cy - railH, mayaCircuitPaint)
            canvas.drawLine(cx + railW * 0.78f, cy - railH, cx + railW * 0.78f, cy - railH + cornerSpan * 0.7f, mayaCircuitPaint)
            // Bottom-left & Bottom-right
            canvas.drawLine(cx - railW * 0.78f, cy + railH, cx - railW * 0.78f + cornerSpan, cy + railH, mayaCircuitPaint)
            canvas.drawLine(cx - railW * 0.78f, cy + railH, cx - railW * 0.78f, cy + railH - cornerSpan * 0.7f, mayaCircuitPaint)
            canvas.drawLine(cx + railW * 0.78f, cy + railH, cx + railW * 0.78f - cornerSpan, cy + railH, mayaCircuitPaint)
            canvas.drawLine(cx + railW * 0.78f, cy + railH, cx + railW * 0.78f, cy + railH - cornerSpan * 0.7f, mayaCircuitPaint)

            // Rotating holographic astrolabe ellipse spanning expanded bounds
            val holoRot = (elapsedMs * 0.009f) % 360f
            mayaFrameRect.set(cx - railW * 0.88f, cy - railH * 0.44f, cx + railW * 0.88f, cy + railH * 0.44f)
            canvas.save()
            canvas.rotate(-16f + holoRot, cx, cy)
            mayaCircuitPaint.strokeWidth = state.scaledStroke(0.0038f, minPx = 0.9f)
            mayaCircuitPaint.color = withColorAlpha(secondaryBlue, (holoAlpha * 0.65f).toInt())
            canvas.drawOval(mayaFrameRect, mayaCircuitPaint)
            canvas.restore()
        }

        mayaRingPaint.color = if (stealth) Color.BLACK else Color.parseColor("#111622")
        mayaRingPaint.alpha = if (stealth) 245 else 238
        canvas.drawCircle(cx, cy, coreR, mayaRingPaint)

        mayaBevelMatrix.setTranslate(cx, cy)
        bevelShader?.setLocalMatrix(mayaBevelMatrix)
        mayaBevelPaint.strokeWidth = state.scaledStroke(0.015f, minPx = 2.2f)
        mayaBevelPaint.shader = bevelShader
        canvas.drawCircle(cx, cy, coreR * 0.96f, mayaBevelPaint)
        mayaBevelPaint.shader = null

        val trackR = coreR * 0.86f
        mayaCircuitPaint.color = withColorAlpha(secondaryBlue, 175)
        mayaCircuitPaint.strokeWidth = state.scaledStroke(0.006f, minPx = 1.1f)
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
        mayaCircuitPaint.strokeWidth = state.scaledStroke(0.006f, minPx = 1.1f)
        canvas.drawCircle(cx, cy, portraitR, mayaCircuitPaint)

        if (state.isCharging || state.batteryLevelPercent <= 15) {
            batteryAuraPaint.strokeWidth = state.scaledStroke(0.008f, minPx = 1.2f)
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
    override val dimensionSpec: SkinDimensionSpec =
        SkinDimensionSpec.defaultFor(CoreBodyMode.SKIN_PACKAGE, CoreSkinCompatibility.GEOMETRY_SPHERE_V1)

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

    private val outerReactorRect = RectF()
    private val auraMatrix = Matrix()

    private var cachedSkinId: String = ""
    private var cachedPrimaryColor: Int = 0
    private var cachedSecondaryColor: Int = 0
    private var cachedCoreTintColor: Int = 0
    private var cachedAuraColor: Int = 0
    private var cachedAuraRadiusRatio: Float = -1f
    private var cachedMetalDarkColor: Int = 0
    private var cachedMetalLightColor: Int = 0
    private var cachedSpecularColor: Int = 0
    private var cachedRimHighlightColor: Int = 0
    private var cachedMaterialFinishId: String = ""
    private var cachedCoreR: Float = -1f
    private var cachedCx: Float = -1f
    private var cachedCy: Float = -1f
    private var cachedAuraBaseR: Float = -1f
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
        rebuildScaledAssets(currentSpec, coreRect, allowRescale = true)
    }

    override fun onSpecChanged(spec: CoreSkinSpec, coreRect: RectF) {
        cachedSkinId = ""
        rebuildScaledAssets(spec, coreRect, allowRescale = true)
    }

    private fun rebuildScaledAssets(spec: CoreSkinSpec, coreRect: RectF, allowRescale: Boolean) {
        val targetPx = coreRect.width().toInt().coerceIn(0, 1024)
        if (targetPx <= 0) return
        val body = spec.sphereBodyOrDefault()

        val bodySrc = body.bodyTextureBitmap?.takeIf { !it.isRecycled }
        if (bodySrc !== sourceBodyRef || scaledBodyTexture == null || (allowRescale && scaledBodyTexture?.width != targetPx)) {
            sourceBodyRef = bodySrc
            scaledBodyTexture = bodySrc?.let { Bitmap.createScaledBitmap(it, targetPx, targetPx, true) }
        }

        val emissiveSrc = body.emissiveBitmap?.takeIf { !it.isRecycled }
        if (emissiveSrc !== sourceEmissiveRef || scaledEmissiveMap == null || (allowRescale && scaledEmissiveMap?.width != targetPx)) {
            sourceEmissiveRef = emissiveSrc
            scaledEmissiveMap = emissiveSrc?.let { Bitmap.createScaledBitmap(it, targetPx, targetPx, true) }
        }

        val specSrc = body.specularMaskBitmap?.takeIf { !it.isRecycled }
        if (specSrc !== sourceSpecularRef || scaledSpecularMask == null || (allowRescale && scaledSpecularMask?.width != targetPx)) {
            sourceSpecularRef = specSrc
            scaledSpecularMask = specSrc?.let { Bitmap.createScaledBitmap(it, targetPx, targetPx, true) }
        }
    }

    private fun ensureShaders(cx: Float, cy: Float, coreR: Float, spec: CoreSkinSpec) {
        val body = spec.sphereBodyOrDefault()
        if (cachedSkinId == spec.skinId &&
            cachedPrimaryColor == spec.primaryColor &&
            cachedSecondaryColor == spec.secondaryColor &&
            cachedCoreTintColor == body.coreTintColor &&
            cachedAuraColor == spec.auraColor &&
            cachedAuraRadiusRatio == spec.auraRadiusRatio &&
            cachedMetalDarkColor == body.metalBaseDarkColor &&
            cachedMetalLightColor == body.metalBaseLightColor &&
            cachedSpecularColor == body.specularColor &&
            cachedRimHighlightColor == body.rimHighlightColor &&
            cachedMaterialFinishId == body.materialFinish.id &&
            cachedCoreR == coreR &&
            cachedCx == cx &&
            cachedCy == cy
        ) {
            return
        }
        cachedSkinId = spec.skinId
        cachedPrimaryColor = spec.primaryColor
        cachedSecondaryColor = spec.secondaryColor
        cachedCoreTintColor = body.coreTintColor
        cachedAuraColor = spec.auraColor
        cachedAuraRadiusRatio = spec.auraRadiusRatio
        cachedMetalDarkColor = body.metalBaseDarkColor
        cachedMetalLightColor = body.metalBaseLightColor
        cachedSpecularColor = body.specularColor
        cachedRimHighlightColor = body.rimHighlightColor
        cachedMaterialFinishId = body.materialFinish.id
        cachedCoreR = coreR
        cachedCx = cx
        cachedCy = cy

        sphereClipPath.reset()
        sphereClipPath.addCircle(cx, cy, coreR, Path.Direction.CW)

        val maxAuraR = max(1f, coreR * spec.auraRadiusRatio)
        cachedAuraBaseR = maxAuraR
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
        val pulse = state.pulse
        val elapsedMs = state.elapsedMs
        val body = spec.sphereBodyOrDefault()

        rebuildScaledAssets(spec, coreRect, allowRescale = !state.isSizeTransitioning)
        ensureShaders(cx, cy, coreR, spec)

        val stealth = state.isStealthLowPowerMode
        val stealthMul = if (stealth) StealthVisualPalette.GLOW_INTENSITY_FACTOR else 1f
        val glowMul = spec.glowIntensity * state.customGlowFactor * stealthMul
        val breathScale = 1f + spec.breathScaleAmp * pulse
        val boundMinHalf = if (state.renderBounds.isEmpty) coreR * spec.auraRadiusRatio else min(state.renderBounds.width(), state.renderBounds.height()) * 0.485f
        val expT = state.expansionProgress()

        // 1. Ambient Reactor / Aura Field expanding smoothly into renderBounds
        val auraR = max(coreR * spec.auraRadiusRatio, boundMinHalf)
        val auraPriAlpha = ((64f + 46f * pulse) * glowMul).toInt().coerceIn(0, 190)
        if (auraPriAlpha > 2) {
            val auraScale = auraR / max(1f, cachedAuraBaseR)
            auraMatrix.setScale(auraScale, auraScale, cx, cy)
            auraShader?.setLocalMatrix(auraMatrix)
            auraPaint.shader = auraShader
            auraPaint.alpha = auraPriAlpha
            canvas.drawCircle(cx, cy, auraR, auraPaint)
            auraPaint.shader = null
        }

        // Outer magnetic containment arcs filling expanded/immersive renderBounds
        if (expT > 0.04f && !stealth) {
            val spanX = max(coreR * 1.24f, state.renderBounds.width() * 0.46f)
            val spanY = max(coreR * 1.24f, state.renderBounds.height() * 0.46f)
            val orbitRot = (elapsedMs * 0.015f) % 360f
            innerArcPaint.strokeWidth = state.scaledStroke(0.0048f, minPx = 1.0f)
            innerArcPaint.color = withColorAlpha(spec.primaryColor, (120f * expT * glowMul).toInt().coerceIn(0, 185))
            outerReactorRect.set(cx - spanX * 0.90f, cy - spanY * 0.44f, cx + spanX * 0.90f, cy + spanY * 0.44f)
            canvas.save()
            canvas.rotate(-22f + orbitRot * 0.55f, cx, cy)
            canvas.drawArc(outerReactorRect, 12f, 132f, false, innerArcPaint)
            canvas.drawArc(outerReactorRect, 192f, 132f, false, innerArcPaint)
            canvas.restore()

            innerArcPaint.strokeWidth = state.scaledStroke(0.0036f, minPx = 0.85f)
            innerArcPaint.color = withColorAlpha(spec.secondaryColor, (105f * expT * glowMul).toInt().coerceIn(0, 165))
            outerReactorRect.set(cx - spanX * 0.85f, cy - spanY * 0.85f, cx + spanX * 0.85f, cy + spanY * 0.85f)
            canvas.save()
            canvas.rotate(28f - orbitRot * 0.45f, cx, cy)
            canvas.drawArc(outerReactorRect, 30f, 108f, false, innerArcPaint)
            canvas.drawArc(outerReactorRect, 210f, 108f, false, innerArcPaint)
            canvas.restore()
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
                innerArcPaint.strokeWidth = max(
                    1.1f,
                    coreR * (if (rIdx == 0) 0.032f else 0.022f) * state.strokeCompFactor()
                )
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
        val bevelW = max(1.8f, coreR * body.rimWidthRatio * state.strokeCompFactor())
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
            batteryAuraPaint.strokeWidth = state.scaledStroke(0.0085f, minPx = 1.3f)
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

internal class AuraQuartzCoreRenderer : CoreRepresentationRenderer {
    override val rendererId: String = CoreRendererIds.AURA_QUARTZ_CRYSTAL
    override val dimensionSpec: SkinDimensionSpec =
        SkinDimensionSpec.defaultFor(CoreBodyMode.AURA_QUARTZ)

    private val orbClipPath = Path()
    private val facetPathA = Path()
    private val facetPathB = Path()
    private val facetPathCenter = Path()
    private val ringRectOuter = RectF()
    private val ringRectInner = RectF()
    private val sweepMatrix = Matrix()
    private val auraMatrix = Matrix()

    private val auraPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val facetPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val facetLinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
    }
    private val domeGlossPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val orbitalRingPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val rimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
    }
    private val sparklePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val batteryAuraPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
    }

    private var cachedCx = -1f
    private var cachedCy = -1f
    private var cachedCoreR = -1f
    private var cachedPri = 0
    private var cachedSec = 0
    private var auraShader: RadialGradient? = null
    private var quartzBodyShader: RadialGradient? = null
    private var quartzCoreGlowShader: RadialGradient? = null
    private var domeGlossShader: RadialGradient? = null
    private var roseGoldBevelShader: SweepGradient? = null
    private var prismSweepShader: SweepGradient? = null

    override fun onSizeChanged(w: Int, h: Int, coreRect: RectF, currentSpec: CoreSkinSpec) {
        cachedCoreR = -1f
    }

    override fun onSpecChanged(spec: CoreSkinSpec, coreRect: RectF) {
        cachedPri = 0
    }

    private fun ensureGeometryAndShaders(
        cx: Float,
        cy: Float,
        coreR: Float,
        roseGold: Int,
        lavender: Int,
        pearlWhite: Int
    ) {
        if (cachedCx == cx && cachedCy == cy && cachedCoreR == coreR &&
            cachedPri == roseGold && cachedSec == lavender
        ) {
            return
        }
        cachedCx = cx
        cachedCy = cy
        cachedCoreR = coreR
        cachedPri = roseGold
        cachedSec = lavender

        orbClipPath.reset()
        orbClipPath.addCircle(cx, cy, coreR, Path.Direction.CW)

        // Internal crystalline facets inside the translucent rose-quartz orb
        facetPathA.reset()
        facetPathA.moveTo(cx, cy - coreR * 0.88f)
        facetPathA.lineTo(cx + coreR * 0.62f, cy - coreR * 0.14f)
        facetPathA.lineTo(cx + coreR * 0.24f, cy + coreR * 0.72f)
        facetPathA.lineTo(cx - coreR * 0.44f, cy + coreR * 0.36f)
        facetPathA.close()

        facetPathB.reset()
        facetPathB.moveTo(cx - coreR * 0.72f, cy - coreR * 0.12f)
        facetPathB.lineTo(cx + coreR * 0.12f, cy - coreR * 0.74f)
        facetPathB.lineTo(cx + coreR * 0.68f, cy + coreR * 0.22f)
        facetPathB.lineTo(cx - coreR * 0.16f, cy + coreR * 0.82f)
        facetPathB.close()

        facetPathCenter.reset()
        facetPathCenter.moveTo(cx, cy - coreR * 0.44f)
        facetPathCenter.lineTo(cx + coreR * 0.36f, cy)
        facetPathCenter.lineTo(cx, cy + coreR * 0.44f)
        facetPathCenter.lineTo(cx - coreR * 0.36f, cy)
        facetPathCenter.close()

        auraShader = RadialGradient(
            cx,
            cy,
            max(1f, coreR * 1.38f),
            intArrayOf(
                withColorAlpha(pearlWhite, 92),
                withColorAlpha(roseGold, 118),
                withColorAlpha(lavender, 68),
                Color.TRANSPARENT
            ),
            floatArrayOf(0.28f, 0.56f, 0.78f, 1f),
            Shader.TileMode.CLAMP
        )

        val roseTranslucentMid = lerpRgb(roseGold, pearlWhite, 0.56f)
        val plumQuartzEdge = Color.parseColor("#3B1B36")
        quartzBodyShader = RadialGradient(
            cx - coreR * 0.24f,
            cy - coreR * 0.28f,
            max(1f, coreR * 1.15f),
            intArrayOf(
                withColorAlpha(pearlWhite, 232),
                withColorAlpha(roseTranslucentMid, 212),
                withColorAlpha(lerpRgb(roseGold, lavender, 0.35f), 192),
                withColorAlpha(plumQuartzEdge, 224)
            ),
            floatArrayOf(0f, 0.36f, 0.74f, 1f),
            Shader.TileMode.CLAMP
        )

        quartzCoreGlowShader = RadialGradient(
            cx,
            cy,
            max(1f, coreR * 0.68f),
            intArrayOf(
                withColorAlpha(pearlWhite, 215),
                withColorAlpha(roseGold, 128),
                withColorAlpha(lavender, 62),
                Color.TRANSPARENT
            ),
            floatArrayOf(0f, 0.34f, 0.72f, 1f),
            Shader.TileMode.CLAMP
        )

        domeGlossShader = RadialGradient(
            cx - coreR * 0.30f,
            cy - coreR * 0.34f,
            max(1f, coreR * 0.80f),
            intArrayOf(
                withColorAlpha(pearlWhite, 148),
                withColorAlpha(pearlWhite, 38),
                Color.TRANSPARENT
            ),
            floatArrayOf(0f, 0.44f, 1f),
            Shader.TileMode.CLAMP
        )

        val roseShadow = lerpRgb(roseGold, Color.parseColor("#2A1224"), 0.48f)
        roseGoldBevelShader = SweepGradient(
            cx,
            cy,
            intArrayOf(
                roseGold,
                pearlWhite,
                lerpRgb(roseGold, lavender, 0.28f),
                roseShadow,
                roseGold,
                pearlWhite,
                roseGold
            ),
            floatArrayOf(0f, 0.16f, 0.36f, 0.56f, 0.72f, 0.88f, 1f)
        )

        prismSweepShader = SweepGradient(
            cx,
            cy,
            intArrayOf(
                Color.TRANSPARENT,
                withColorAlpha(pearlWhite, 155),
                withColorAlpha(lavender, 115),
                Color.TRANSPARENT,
                Color.TRANSPARENT,
                withColorAlpha(roseGold, 120),
                Color.TRANSPARENT
            ),
            floatArrayOf(0f, 0.10f, 0.22f, 0.38f, 0.66f, 0.80f, 1f)
        )
    }

    override fun drawBody(canvas: Canvas, state: CoreRenderState, spec: CoreSkinSpec) {
        val coreR = state.coreRect.width() * 0.50f
        if (coreR <= 0f) return
        val cx = state.cx
        val cy = state.cy
        val pulse = state.pulse
        val elapsedMs = state.elapsedMs
        val stealth = state.isStealthLowPowerMode

        val roseGold = when {
            stealth -> StealthVisualPalette.COLOR_STEALTH_CYAN
            state.customAccentEnabled -> state.customPrimaryColor
            else -> spec.primaryColor
        }
        val lavender = when {
            stealth -> StealthVisualPalette.COLOR_STEALTH_CYAN_DIM
            state.customAccentEnabled -> state.customSecondaryColor
            else -> spec.secondaryColor
        }
        val pearlWhite = if (stealth) StealthVisualPalette.COLOR_STEALTH_CYAN_SOFT else Color.parseColor("#FFF0F5")

        ensureGeometryAndShaders(cx, cy, coreR, roseGold, lavender, pearlWhite)

        val stealthMul = if (stealth) StealthVisualPalette.GLOW_INTENSITY_FACTOR else 1f
        val glowFactor = spec.glowIntensity * state.customGlowFactor * stealthMul
        val breathScale = 1f + spec.breathScaleAmp * pulse
        val boundMinHalf = if (state.renderBounds.isEmpty) coreR * 1.34f else min(state.renderBounds.width(), state.renderBounds.height()) * 0.485f
        val expT = state.expansionProgress()

        // 1. Soft rose-quartz & lavender halo expanding cleanly into renderBounds
        if (!state.customAccentEnabled || state.glowIntensityPercent > 0) {
            val auraR = max(coreR * 1.34f, boundMinHalf)
            val auraScale = auraR / max(1f, coreR * 1.38f)
            auraMatrix.setScale(auraScale, auraScale, cx, cy)
            auraShader?.setLocalMatrix(auraMatrix)
            auraPaint.shader = auraShader
            auraPaint.alpha = ((112f + 56f * pulse) * glowFactor).toInt().coerceIn(0, 210)
            canvas.drawCircle(cx, cy, auraR, auraPaint)
            auraPaint.shader = null
        }

        canvas.save()
        canvas.scale(breathScale, breathScale, cx, cy)

        // 2. Thin tilted metallic Rose Gold astrolabe rings expanding across renderBounds
        if (!stealth) {
            val tiltAngle = (elapsedMs * 0.012f) % 360f
            val spanX = if (state.renderBounds.isEmpty) coreR * 1.24f else max(coreR * 1.24f, state.renderBounds.width() * 0.455f)
            val spanY = if (state.renderBounds.isEmpty) coreR * 1.24f else max(coreR * 1.24f, state.renderBounds.height() * 0.455f)
            val outerRx = coreR * 1.24f + (spanX - coreR * 1.24f) * expT
            val outerRy = coreR * 0.44f + (spanY * 0.44f - coreR * 0.44f) * expT
            val innerRx = coreR * 1.18f + (spanX * 0.90f - coreR * 1.18f) * expT
            val innerRy = coreR * 0.38f + (spanY * 0.36f - coreR * 0.38f) * expT

            orbitalRingPaint.strokeWidth = state.scaledStroke(0.0055f, minPx = 1.1f)
            orbitalRingPaint.shader = roseGoldBevelShader
            orbitalRingPaint.alpha = 215
            ringRectOuter.set(cx - outerRx, cy - outerRy, cx + outerRx, cy + outerRy)
            ringRectInner.set(cx - innerRx, cy - innerRy, cx + innerRx, cy + innerRy)

            canvas.save()
            canvas.rotate(-24f + tiltAngle * 0.25f, cx, cy)
            canvas.drawOval(ringRectOuter, orbitalRingPaint)
            canvas.restore()

            canvas.save()
            canvas.rotate(26f - tiltAngle * 0.18f, cx, cy)
            orbitalRingPaint.shader = null
            orbitalRingPaint.color = withColorAlpha(lavender, 165)
            orbitalRingPaint.strokeWidth = state.scaledStroke(0.0042f, minPx = 0.95f)
            canvas.drawOval(ringRectInner, orbitalRingPaint)
            canvas.restore()
            orbitalRingPaint.shader = null
        }

        // 3. Translucent pearl / rose-quartz crystal sphere
        canvas.save()
        canvas.clipPath(orbClipPath)

        bodyPaint.shader = quartzBodyShader
        bodyPaint.colorFilter = if (stealth) StealthVisualPalette.STEALTH_ICON_COLOR_FILTER else null
        bodyPaint.alpha = if (stealth) 205 else 242
        canvas.drawCircle(cx, cy, coreR, bodyPaint)
        bodyPaint.shader = null
        bodyPaint.colorFilter = null

        // Internal soft-faceted crystal planes
        facetPaint.color = withColorAlpha(pearlWhite, StealthVisualPalette.scaleAlpha(40 + (20 * pulse).toInt(), stealth))
        canvas.drawPath(facetPathA, facetPaint)

        facetPaint.color = withColorAlpha(lavender, StealthVisualPalette.scaleAlpha(36 + (18 * pulse).toInt(), stealth))
        canvas.drawPath(facetPathB, facetPaint)

        facetPaint.color = withColorAlpha(roseGold, StealthVisualPalette.scaleAlpha(44 + (22 * pulse).toInt(), stealth))
        canvas.drawPath(facetPathCenter, facetPaint)

        // Inner luminous pearl core glow
        bodyPaint.shader = quartzCoreGlowShader
        bodyPaint.alpha = ((150f + 70f * pulse) * glowFactor).toInt().coerceIn(0, 245)
        canvas.drawCircle(cx, cy, coreR * 0.68f, bodyPaint)
        bodyPaint.shader = null

        // Delicate facet hairline edges
        facetLinePaint.strokeWidth = max(0.9f, coreR * 0.015f * state.strokeCompFactor())
        facetLinePaint.color = withColorAlpha(pearlWhite, StealthVisualPalette.scaleAlpha(115, stealth))
        canvas.drawPath(facetPathCenter, facetLinePaint)
        facetLinePaint.color = withColorAlpha(roseGold, StealthVisualPalette.scaleAlpha(78, stealth))
        canvas.drawPath(facetPathA, facetLinePaint)

        // Translucent pearl specular dome sheen
        if (!stealth) {
            domeGlossPaint.shader = domeGlossShader
            domeGlossPaint.alpha = (165 + (45 * pulse).toInt()).coerceIn(0, 230)
            canvas.drawCircle(cx, cy, coreR * 0.94f, domeGlossPaint)
            domeGlossPaint.shader = null
        }

        canvas.restore() // end orbClipPath

        // 4. Fine metallic Rose Gold crystal bezel + prismatic shimmer sweep
        val rimW = state.scaledStroke(0.009f, minPx = 1.6f)
        rimPaint.strokeWidth = rimW
        if (stealth) {
            rimPaint.shader = null
            rimPaint.color = withColorAlpha(StealthVisualPalette.COLOR_STEALTH_CYAN_DIM, 150)
        } else {
            rimPaint.shader = roseGoldBevelShader
            rimPaint.alpha = 238
        }
        canvas.drawCircle(cx, cy, coreR - rimW * 0.45f, rimPaint)
        rimPaint.shader = null

        if (!stealth) {
            val sweepDeg = (elapsedMs * 0.022f) % 360f
            sweepMatrix.setRotate(sweepDeg, cx, cy)
            prismSweepShader?.setLocalMatrix(sweepMatrix)
            rimPaint.shader = prismSweepShader
            rimPaint.strokeWidth = max(1.2f, rimW * 1.1f)
            rimPaint.alpha = (145 + (55 * pulse).toInt()).coerceIn(0, 225)
            canvas.drawCircle(cx, cy, coreR * 0.93f, rimPaint)
            rimPaint.shader = null

            // Discrete crystal facet pinpoint highlights
            val glintAlpha = (140 + (95 * pulse).toInt()).coerceIn(0, 255)
            sparklePaint.color = withColorAlpha(pearlWhite, glintAlpha)
            canvas.drawCircle(cx - coreR * 0.34f, cy - coreR * 0.38f, max(1.4f, coreR * 0.028f), sparklePaint)
            sparklePaint.color = withColorAlpha(lavender, (glintAlpha * 0.8f).toInt())
            canvas.drawCircle(cx + coreR * 0.38f, cy + coreR * 0.28f, max(1.1f, coreR * 0.021f), sparklePaint)
        }

        // 5. Integrated battery telemetry ring
        if (state.isCharging || state.batteryLevelPercent <= 15) {
            batteryAuraPaint.strokeWidth = state.scaledStroke(0.008f, minPx = 1.2f)
            val baseA = if (state.isCharging) 50 + (42 * pulse).toInt() else 54 + (40 * pulse).toInt()
            val bColor = when {
                stealth && !state.isCharging -> StealthVisualPalette.COLOR_STEALTH_AMBER
                stealth -> StealthVisualPalette.COLOR_STEALTH_CYAN
                state.isCharging -> lavender
                else -> roseGold
            }
            batteryAuraPaint.color = withColorAlpha(bColor, StealthVisualPalette.scaleAlpha(baseA, stealth))
            canvas.drawCircle(cx, cy, coreR * 1.11f, batteryAuraPaint)
        }

        canvas.restore() // end breathScale
    }
}

internal class FloraEtereaCoreRenderer : CoreRepresentationRenderer {
    override val rendererId: String = CoreRendererIds.FLORA_ETEREA_SEED
    override val dimensionSpec: SkinDimensionSpec =
        SkinDimensionSpec.defaultFor(CoreBodyMode.FLORA_ETEREA)

    private val orbClipPath = Path()
    private val leafVeinTop = Path()
    private val leafVeinBottom = Path()
    private val leafVeinLeft = Path()
    private val leafVeinRight = Path()
    private val seedHeartPath = Path()
    private val ringRectOuter = RectF()
    private val ringRectInner = RectF()
    private val sweepMatrix = Matrix()
    private val auraMatrix = Matrix()

    private val auraPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val veinPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val petalPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val domeGlossPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val orbitalRingPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val rimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
    }
    private val pollenPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val batteryAuraPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
    }

    private var cachedCx = -1f
    private var cachedCy = -1f
    private var cachedCoreR = -1f
    private var cachedPri = 0
    private var cachedSec = 0
    private var auraShader: RadialGradient? = null
    private var seedBodyShader: RadialGradient? = null
    private var seedKernelShader: RadialGradient? = null
    private var dewGlossShader: RadialGradient? = null
    private var emeraldRimShader: SweepGradient? = null
    private var coralShimmerShader: SweepGradient? = null

    override fun onSizeChanged(w: Int, h: Int, coreRect: RectF, currentSpec: CoreSkinSpec) {
        cachedCoreR = -1f
    }

    override fun onSpecChanged(spec: CoreSkinSpec, coreRect: RectF) {
        cachedPri = 0
    }

    private fun ensureGeometryAndShaders(
        cx: Float,
        cy: Float,
        coreR: Float,
        emerald: Int,
        coral: Int,
        ivoryPetal: Int
    ) {
        if (cachedCx == cx && cachedCy == cy && cachedCoreR == coreR &&
            cachedPri == emerald && cachedSec == coral
        ) {
            return
        }
        cachedCx = cx
        cachedCy = cy
        cachedCoreR = coreR
        cachedPri = emerald
        cachedSec = coral

        orbClipPath.reset()
        orbClipPath.addCircle(cx, cy, coreR, Path.Direction.CW)

        // Botanical energy veins radiating through the living seed
        leafVeinTop.reset()
        leafVeinTop.moveTo(cx, cy)
        leafVeinTop.quadTo(cx - coreR * 0.24f, cy - coreR * 0.44f, cx + coreR * 0.08f, cy - coreR * 0.90f)

        leafVeinBottom.reset()
        leafVeinBottom.moveTo(cx, cy)
        leafVeinBottom.quadTo(cx + coreR * 0.26f, cy + coreR * 0.42f, cx - coreR * 0.10f, cy + coreR * 0.90f)

        leafVeinLeft.reset()
        leafVeinLeft.moveTo(cx, cy)
        leafVeinLeft.quadTo(cx - coreR * 0.44f, cy + coreR * 0.22f, cx - coreR * 0.88f, cy - coreR * 0.14f)

        leafVeinRight.reset()
        leafVeinRight.moveTo(cx, cy)
        leafVeinRight.quadTo(cx + coreR * 0.42f, cy - coreR * 0.22f, cx + coreR * 0.88f, cy + coreR * 0.16f)

        // Symmetrical living seed diamond-leaf kernel in the center
        seedHeartPath.reset()
        seedHeartPath.moveTo(cx, cy - coreR * 0.42f)
        seedHeartPath.quadTo(cx + coreR * 0.34f, cy - coreR * 0.06f, cx, cy + coreR * 0.42f)
        seedHeartPath.quadTo(cx - coreR * 0.34f, cy - coreR * 0.06f, cx, cy - coreR * 0.42f)
        seedHeartPath.close()

        auraShader = RadialGradient(
            cx,
            cy,
            max(1f, coreR * 1.44f),
            intArrayOf(
                withColorAlpha(emerald, 128),
                withColorAlpha(coral, 74),
                withColorAlpha(emerald, 36),
                Color.TRANSPARENT
            ),
            floatArrayOf(0.24f, 0.54f, 0.78f, 1f),
            Shader.TileMode.CLAMP
        )

        val deepMossEdge = Color.parseColor("#071410")
        val mossMid = Color.parseColor("#0E3629")
        seedBodyShader = RadialGradient(
            cx - coreR * 0.18f,
            cy - coreR * 0.22f,
            max(1f, coreR * 1.12f),
            intArrayOf(
                withColorAlpha(ivoryPetal, 232),
                withColorAlpha(emerald, 224),
                withColorAlpha(mossMid, 228),
                withColorAlpha(deepMossEdge, 240)
            ),
            floatArrayOf(0f, 0.34f, 0.72f, 1f),
            Shader.TileMode.CLAMP
        )

        seedKernelShader = RadialGradient(
            cx,
            cy,
            max(1f, coreR * 0.62f),
            intArrayOf(
                withColorAlpha(ivoryPetal, 230),
                withColorAlpha(emerald, 175),
                withColorAlpha(coral, 108),
                Color.TRANSPARENT
            ),
            floatArrayOf(0f, 0.38f, 0.72f, 1f),
            Shader.TileMode.CLAMP
        )

        dewGlossShader = RadialGradient(
            cx - coreR * 0.28f,
            cy - coreR * 0.32f,
            max(1f, coreR * 0.76f),
            intArrayOf(
                withColorAlpha(ivoryPetal, 138),
                withColorAlpha(emerald, 44),
                Color.TRANSPARENT
            ),
            floatArrayOf(0f, 0.46f, 1f),
            Shader.TileMode.CLAMP
        )

        val deepShadow = Color.parseColor("#06261C")
        emeraldRimShader = SweepGradient(
            cx,
            cy,
            intArrayOf(
                emerald,
                ivoryPetal,
                coral,
                deepShadow,
                emerald,
                ivoryPetal,
                emerald
            ),
            floatArrayOf(0f, 0.14f, 0.34f, 0.56f, 0.74f, 0.88f, 1f)
        )

        coralShimmerShader = SweepGradient(
            cx,
            cy,
            intArrayOf(
                Color.TRANSPARENT,
                withColorAlpha(coral, 170),
                withColorAlpha(ivoryPetal, 150),
                Color.TRANSPARENT,
                Color.TRANSPARENT,
                withColorAlpha(emerald, 165),
                Color.TRANSPARENT
            ),
            floatArrayOf(0f, 0.10f, 0.22f, 0.38f, 0.64f, 0.80f, 1f)
        )
    }

    override fun drawBody(canvas: Canvas, state: CoreRenderState, spec: CoreSkinSpec) {
        val coreR = state.coreRect.width() * 0.50f
        if (coreR <= 0f) return
        val cx = state.cx
        val cy = state.cy
        val pulse = state.pulse
        val elapsedMs = state.elapsedMs
        val stealth = state.isStealthLowPowerMode

        val emerald = when {
            stealth -> StealthVisualPalette.COLOR_STEALTH_CYAN
            state.customAccentEnabled -> state.customPrimaryColor
            else -> spec.primaryColor
        }
        val coral = when {
            stealth -> StealthVisualPalette.COLOR_STEALTH_CYAN_DIM
            state.customAccentEnabled -> state.customSecondaryColor
            else -> spec.secondaryColor
        }
        val ivoryPetal = if (stealth) StealthVisualPalette.COLOR_STEALTH_CYAN_SOFT else Color.parseColor("#FFF8EE")

        ensureGeometryAndShaders(cx, cy, coreR, emerald, coral, ivoryPetal)

        val stealthMul = if (stealth) StealthVisualPalette.GLOW_INTENSITY_FACTOR else 1f
        val glowFactor = spec.glowIntensity * state.customGlowFactor * stealthMul
        val breathScale = 1f + spec.breathScaleAmp * pulse
        val boundMinHalf = if (state.renderBounds.isEmpty) coreR * 1.40f else min(state.renderBounds.width(), state.renderBounds.height()) * 0.485f
        val expT = state.expansionProgress()

        // 1. Soft bioluminescent emerald & coral halo expanding cleanly into renderBounds
        if (!state.customAccentEnabled || state.glowIntensityPercent > 0) {
            val auraR = max(coreR * 1.40f, boundMinHalf)
            val auraScale = auraR / max(1f, coreR * 1.44f)
            auraMatrix.setScale(auraScale, auraScale, cx, cy)
            auraShader?.setLocalMatrix(auraMatrix)
            auraPaint.shader = auraShader
            auraPaint.alpha = ((122f + 58f * pulse) * glowFactor).toInt().coerceIn(0, 220)
            canvas.drawCircle(cx, cy, auraR, auraPaint)
            auraPaint.shader = null
        }

        canvas.save()
        canvas.scale(breathScale, breathScale, cx, cy)

        // 2. Delicate coral & emerald botanical tendril rings expanding across renderBounds
        if (!stealth) {
            val tiltAngle = (elapsedMs * 0.011f) % 360f
            val spanX = if (state.renderBounds.isEmpty) coreR * 1.24f else max(coreR * 1.24f, state.renderBounds.width() * 0.455f)
            val spanY = if (state.renderBounds.isEmpty) coreR * 1.24f else max(coreR * 1.24f, state.renderBounds.height() * 0.455f)
            val outerRx = coreR * 1.24f + (spanX - coreR * 1.24f) * expT
            val outerRy = coreR * 0.45f + (spanY * 0.45f - coreR * 0.45f) * expT
            val innerRx = coreR * 1.16f + (spanX * 0.90f - coreR * 1.16f) * expT
            val innerRy = coreR * 0.38f + (spanY * 0.36f - coreR * 0.38f) * expT

            orbitalRingPaint.strokeWidth = state.scaledStroke(0.0048f, minPx = 1.05f)
            orbitalRingPaint.shader = null
            orbitalRingPaint.color = withColorAlpha(coral, 185)
            ringRectOuter.set(cx - outerRx, cy - outerRy, cx + outerRx, cy + outerRy)
            ringRectInner.set(cx - innerRx, cy - innerRy, cx + innerRx, cy + innerRy)

            canvas.save()
            canvas.rotate(-22f + tiltAngle * 0.24f, cx, cy)
            canvas.drawOval(ringRectOuter, orbitalRingPaint)
            canvas.restore()

            canvas.save()
            canvas.rotate(28f - tiltAngle * 0.19f, cx, cy)
            orbitalRingPaint.color = withColorAlpha(emerald, 175)
            orbitalRingPaint.strokeWidth = state.scaledStroke(0.0040f, minPx = 0.95f)
            canvas.drawOval(ringRectInner, orbitalRingPaint)
            canvas.restore()
        }

        // 3. Living bioluminescent emerald seed sphere
        canvas.save()
        canvas.clipPath(orbClipPath)

        bodyPaint.shader = seedBodyShader
        bodyPaint.colorFilter = if (stealth) StealthVisualPalette.STEALTH_ICON_COLOR_FILTER else null
        bodyPaint.alpha = if (stealth) 205 else 244
        canvas.drawCircle(cx, cy, coreR, bodyPaint)
        bodyPaint.shader = null
        bodyPaint.colorFilter = null

        // Inner living energy core
        bodyPaint.shader = seedKernelShader
        bodyPaint.alpha = ((162f + 68f * pulse) * glowFactor).toInt().coerceIn(0, 245)
        canvas.drawCircle(cx, cy, coreR * 0.62f, bodyPaint)
        bodyPaint.shader = null

        // Organic luminous botanical veins inside the seed
        val veinRotation = if (stealth) 0f else (elapsedMs * 0.004f) % 360f
        canvas.save()
        canvas.rotate(veinRotation, cx, cy)
        veinPaint.strokeWidth = max(1.1f, coreR * 0.022f * state.strokeCompFactor())
        veinPaint.color = withColorAlpha(emerald, StealthVisualPalette.scaleAlpha(135 + (45 * pulse).toInt(), stealth))
        canvas.drawPath(leafVeinTop, veinPaint)
        canvas.drawPath(leafVeinBottom, veinPaint)
        veinPaint.color = withColorAlpha(coral, StealthVisualPalette.scaleAlpha(115 + (45 * pulse).toInt(), stealth))
        canvas.drawPath(leafVeinLeft, veinPaint)
        canvas.drawPath(leafVeinRight, veinPaint)
        canvas.restore()

        // Inner living seed heart silhouette
        petalPaint.color = withColorAlpha(ivoryPetal, StealthVisualPalette.scaleAlpha(76 + (38 * pulse).toInt(), stealth))
        canvas.drawPath(seedHeartPath, petalPaint)
        veinPaint.strokeWidth = max(1.0f, coreR * 0.018f * state.strokeCompFactor())
        veinPaint.color = withColorAlpha(coral, StealthVisualPalette.scaleAlpha(148, stealth))
        canvas.drawPath(seedHeartPath, veinPaint)

        // Dewdrop organic sheen
        if (!stealth) {
            domeGlossPaint.shader = dewGlossShader
            domeGlossPaint.alpha = (155 + (42 * pulse).toInt()).coerceIn(0, 220)
            canvas.drawCircle(cx, cy, coreR * 0.92f, domeGlossPaint)
            domeGlossPaint.shader = null
        }

        canvas.restore() // end orbClipPath

        // 4. Bioluminescent emerald rim + warm coral sap shimmer
        val rimW = state.scaledStroke(0.0085f, minPx = 1.5f)
        rimPaint.strokeWidth = rimW
        if (stealth) {
            rimPaint.shader = null
            rimPaint.color = withColorAlpha(StealthVisualPalette.COLOR_STEALTH_CYAN_DIM, 150)
        } else {
            rimPaint.shader = emeraldRimShader
            rimPaint.alpha = 240
        }
        canvas.drawCircle(cx, cy, coreR - rimW * 0.45f, rimPaint)
        rimPaint.shader = null

        if (!stealth) {
            val sweepDeg = (elapsedMs * 0.019f) % 360f
            sweepMatrix.setRotate(sweepDeg, cx, cy)
            coralShimmerShader?.setLocalMatrix(sweepMatrix)
            rimPaint.shader = coralShimmerShader
            rimPaint.strokeWidth = max(1.1f, rimW * 1.05f)
            rimPaint.alpha = (145 + (55 * pulse).toInt()).coerceIn(0, 225)
            canvas.drawCircle(cx, cy, coreR * 0.92f, rimPaint)
            rimPaint.shader = null

            // Delicate pollen highlight motes at orbital intersections
            val moteAlpha = (145 + (95 * pulse).toInt()).coerceIn(0, 255)
            pollenPaint.color = withColorAlpha(ivoryPetal, moteAlpha)
            canvas.drawCircle(cx - coreR * 0.30f, cy - coreR * 0.34f, max(1.3f, coreR * 0.026f), pollenPaint)
            pollenPaint.color = withColorAlpha(coral, (moteAlpha * 0.85f).toInt())
            canvas.drawCircle(cx + coreR * 0.34f, cy + coreR * 0.24f, max(1.2f, coreR * 0.024f), pollenPaint)
        }

        // 5. Integrated battery telemetry ring
        if (state.isCharging || state.batteryLevelPercent <= 15) {
            batteryAuraPaint.strokeWidth = state.scaledStroke(0.008f, minPx = 1.2f)
            val baseA = if (state.isCharging) 52 + (42 * pulse).toInt() else 56 + (40 * pulse).toInt()
            val bColor = when {
                stealth && !state.isCharging -> StealthVisualPalette.COLOR_STEALTH_AMBER
                stealth -> StealthVisualPalette.COLOR_STEALTH_CYAN
                state.isCharging -> emerald
                else -> coral
            }
            batteryAuraPaint.color = withColorAlpha(bColor, StealthVisualPalette.scaleAlpha(baseA, stealth))
            canvas.drawCircle(cx, cy, coreR * 1.11f, batteryAuraPaint)
        }

        canvas.restore() // end breathScale
    }
}

internal class KintsugiLunarCoreRenderer : CoreRepresentationRenderer {
    override val rendererId: String = CoreRendererIds.KINTSUGI_LUNAR_ORB
    override val dimensionSpec: SkinDimensionSpec =
        SkinDimensionSpec.defaultFor(CoreBodyMode.KINTSUGI_LUNAR)

    private val orbClipPath = Path()
    private val crackUpperPath = Path()
    private val crackLowerPath = Path()
    private val crackSidePath = Path()
    private val ringRectOuter = RectF()
    private val ringRectInner = RectF()
    private val sweepMatrix = Matrix()

    private val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val seamPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val lunarSheenPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val orbitalRingPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val rimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
    }
    private val joineryPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val batteryAuraPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
    }

    private var cachedCx = -1f
    private var cachedCy = -1f
    private var cachedCoreR = -1f
    private var cachedGold = 0
    private var cachedIvory = 0
    private var translucentPorcelainShader: RadialGradient? = null
    private var lunarCrestSheenShader: RadialGradient? = null
    private var goldRimShader: SweepGradient? = null
    private var ivoryShimmerShader: SweepGradient? = null

    override fun onSizeChanged(w: Int, h: Int, coreRect: RectF, currentSpec: CoreSkinSpec) {
        cachedCoreR = -1f
    }

    override fun onSpecChanged(spec: CoreSkinSpec, coreRect: RectF) {
        cachedGold = 0
    }

    private fun ensureGeometryAndShaders(
        cx: Float,
        cy: Float,
        coreR: Float,
        gold: Int,
        ivory: Int
    ) {
        if (cachedCx == cx && cachedCy == cy && cachedCoreR == coreR &&
            cachedGold == gold && cachedIvory == ivory
        ) {
            return
        }
        cachedCx = cx
        cachedCy = cy
        cachedCoreR = coreR
        cachedGold = gold
        cachedIvory = ivory

        orbClipPath.reset()
        orbClipPath.addCircle(cx, cy, coreR, Path.Direction.CW)

        // Artisanal gold kintsugi hairline seams near the outer porcelain meniscus
        crackUpperPath.reset()
        crackUpperPath.moveTo(cx - coreR * 0.72f, cy - coreR * 0.46f)
        crackUpperPath.lineTo(cx - coreR * 0.36f, cy - coreR * 0.56f)
        crackUpperPath.lineTo(cx - coreR * 0.14f, cy - coreR * 0.38f)
        crackUpperPath.lineTo(cx + coreR * 0.24f, cy - coreR * 0.62f)
        crackUpperPath.lineTo(cx + coreR * 0.74f, cy - coreR * 0.40f)

        crackLowerPath.reset()
        crackLowerPath.moveTo(cx - coreR * 0.68f, cy + coreR * 0.44f)
        crackLowerPath.lineTo(cx - coreR * 0.28f, cy + coreR * 0.54f)
        crackLowerPath.lineTo(cx + coreR * 0.08f, cy + coreR * 0.42f)
        crackLowerPath.lineTo(cx + coreR * 0.42f, cy + coreR * 0.60f)
        crackLowerPath.lineTo(cx + coreR * 0.78f, cy + coreR * 0.32f)

        crackSidePath.reset()
        crackSidePath.moveTo(cx + coreR * 0.36f, cy - coreR * 0.52f)
        crackSidePath.lineTo(cx + coreR * 0.54f, cy - coreR * 0.16f)
        crackSidePath.lineTo(cx + coreR * 0.46f, cy + coreR * 0.24f)

        val obsidianDeep = Color.parseColor("#111114")
        val porcelainRim = Color.parseColor("#1B1B20")
        // Translucent center (~42% opacity) so the central full moon remains softly visible underneath
        translucentPorcelainShader = RadialGradient(
            cx,
            cy,
            max(1f, coreR * 1.02f),
            intArrayOf(
                withColorAlpha(obsidianDeep, 86),
                withColorAlpha(obsidianDeep, 128),
                withColorAlpha(porcelainRim, 186),
                withColorAlpha(obsidianDeep, 224)
            ),
            floatArrayOf(0f, 0.44f, 0.78f, 1f),
            Shader.TileMode.CLAMP
        )

        lunarCrestSheenShader = RadialGradient(
            cx - coreR * 0.30f,
            cy - coreR * 0.32f,
            max(1f, coreR * 0.76f),
            intArrayOf(
                withColorAlpha(ivory, 68),
                withColorAlpha(gold, 26),
                Color.TRANSPARENT
            ),
            floatArrayOf(0f, 0.48f, 1f),
            Shader.TileMode.CLAMP
        )

        val bronzeDark = Color.parseColor("#6E501E")
        goldRimShader = SweepGradient(
            cx,
            cy,
            intArrayOf(
                gold,
                ivory,
                gold,
                bronzeDark,
                gold,
                ivory,
                gold
            ),
            floatArrayOf(0f, 0.15f, 0.34f, 0.56f, 0.74f, 0.89f, 1f)
        )

        ivoryShimmerShader = SweepGradient(
            cx,
            cy,
            intArrayOf(
                Color.TRANSPARENT,
                withColorAlpha(ivory, 155),
                withColorAlpha(gold, 130),
                Color.TRANSPARENT,
                Color.TRANSPARENT,
                withColorAlpha(ivory, 145),
                Color.TRANSPARENT
            ),
            floatArrayOf(0f, 0.10f, 0.22f, 0.36f, 0.64f, 0.82f, 1f)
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

        val gold = when {
            stealth -> StealthVisualPalette.COLOR_STEALTH_CYAN
            state.customAccentEnabled -> state.customPrimaryColor
            else -> spec.primaryColor
        }
        val ivory = when {
            stealth -> StealthVisualPalette.COLOR_STEALTH_CYAN_SOFT
            state.customAccentEnabled -> state.customSecondaryColor
            else -> spec.secondaryColor
        }

        ensureGeometryAndShaders(cx, cy, coreR, gold, ivory)

        val breathScale = 1f + spec.breathScaleAmp * pulse
        canvas.save()
        canvas.scale(breathScale, breathScale, cx, cy)

        // 1. Thin orbital rings in Liquid Gold (#E6B85C) and Lunar Ivory (#F5F2EB) expanding across renderBounds
        val expT = state.expansionProgress()
        if (!stealth) {
            val tiltAngle = (elapsedMs * 0.009f) % 360f
            val spanX = if (state.renderBounds.isEmpty) coreR * 1.24f else max(coreR * 1.24f, state.renderBounds.width() * 0.455f)
            val spanY = if (state.renderBounds.isEmpty) coreR * 1.24f else max(coreR * 1.24f, state.renderBounds.height() * 0.455f)
            val outerRx = coreR * 1.24f + (spanX - coreR * 1.24f) * expT
            val outerRy = coreR * 0.42f + (spanY * 0.42f - coreR * 0.42f) * expT
            val innerRx = coreR * 1.16f + (spanX * 0.90f - coreR * 1.16f) * expT
            val innerRy = coreR * 0.35f + (spanY * 0.34f - coreR * 0.35f) * expT

            orbitalRingPaint.shader = null
            orbitalRingPaint.strokeWidth = state.scaledStroke(0.0042f, minPx = 1.0f)
            orbitalRingPaint.color = withColorAlpha(gold, 195)
            ringRectOuter.set(cx - outerRx, cy - outerRy, cx + outerRx, cy + outerRy)
            ringRectInner.set(cx - innerRx, cy - innerRy, cx + innerRx, cy + innerRy)

            canvas.save()
            canvas.rotate(-24f + tiltAngle * 0.22f, cx, cy)
            canvas.drawOval(ringRectOuter, orbitalRingPaint)
            canvas.restore()

            canvas.save()
            canvas.rotate(28f - tiltAngle * 0.18f, cx, cy)
            orbitalRingPaint.color = withColorAlpha(ivory, 170)
            orbitalRingPaint.strokeWidth = state.scaledStroke(0.0034f, minPx = 0.85f)
            canvas.drawOval(ringRectInner, orbitalRingPaint)
            canvas.restore()
        }

        // 2. Dark translucent obsidian-porcelain lens gently overlaying the central full moon
        canvas.save()
        canvas.clipPath(orbClipPath)

        bodyPaint.shader = translucentPorcelainShader
        bodyPaint.colorFilter = if (stealth) StealthVisualPalette.STEALTH_ICON_COLOR_FILTER else null
        bodyPaint.alpha = if (stealth) 205 else 230
        canvas.drawCircle(cx, cy, coreR, bodyPaint)
        bodyPaint.shader = null
        bodyPaint.colorFilter = null

        // Subtle kintsugi liquid gold seams near the rim without obscuring the central moon
        seamPaint.strokeWidth = max(0.95f, coreR * 0.018f * state.strokeCompFactor())
        seamPaint.color = withColorAlpha(gold, StealthVisualPalette.scaleAlpha(168 + (38 * pulse).toInt(), stealth))
        canvas.drawPath(crackUpperPath, seamPaint)
        canvas.drawPath(crackLowerPath, seamPaint)
        seamPaint.strokeWidth = max(0.75f, coreR * 0.013f * state.strokeCompFactor())
        seamPaint.color = withColorAlpha(ivory, StealthVisualPalette.scaleAlpha(112 + (24 * pulse).toInt(), stealth))
        canvas.drawPath(crackSidePath, seamPaint)

        // Subtle curved lunar porcelain sheen (no bright neon bloom)
        if (!stealth) {
            lunarSheenPaint.shader = lunarCrestSheenShader
            lunarSheenPaint.alpha = (118 + (32 * pulse).toInt()).coerceIn(0, 180)
            canvas.drawCircle(cx, cy, coreR * 0.94f, lunarSheenPaint)
            lunarSheenPaint.shader = null
        }

        canvas.restore() // end orbClipPath

        // 3. Crisp thin Liquid Gold & Ivory bezel + artisanal cardinal joinery ticks
        val rimW = state.scaledStroke(0.0072f, minPx = 1.4f)
        rimPaint.strokeWidth = rimW
        if (stealth) {
            rimPaint.shader = null
            rimPaint.color = withColorAlpha(StealthVisualPalette.COLOR_STEALTH_CYAN_DIM, 150)
        } else {
            rimPaint.shader = goldRimShader
            rimPaint.alpha = 242
        }
        canvas.drawCircle(cx, cy, coreR - rimW * 0.45f, rimPaint)
        rimPaint.shader = null

        if (!stealth) {
            val sweepDeg = (elapsedMs * 0.015f) % 360f
            sweepMatrix.setRotate(sweepDeg, cx, cy)
            ivoryShimmerShader?.setLocalMatrix(sweepMatrix)
            rimPaint.shader = ivoryShimmerShader
            rimPaint.strokeWidth = max(0.9f, rimW * 0.72f)
            rimPaint.alpha = (128 + (42 * pulse).toInt()).coerceIn(0, 195)
            canvas.drawCircle(cx, cy, coreR * 0.925f, rimPaint)
            rimPaint.shader = null

            // Artisanal cardinal gold & ivory kintsugi joinery points on the rim
            val dotR = max(1.3f, coreR * 0.024f)
            joineryPaint.color = withColorAlpha(gold, 225)
            canvas.drawCircle(cx, cy - coreR + rimW * 0.45f, dotR, joineryPaint)
            canvas.drawCircle(cx, cy + coreR - rimW * 0.45f, dotR, joineryPaint)
            joineryPaint.color = withColorAlpha(ivory, 210)
            canvas.drawCircle(cx - coreR + rimW * 0.45f, cy, dotR * 0.85f, joineryPaint)
            canvas.drawCircle(cx + coreR - rimW * 0.45f, cy, dotR * 0.85f, joineryPaint)
        }

        // 4. Integrated crisp battery telemetry ring
        if (state.isCharging || state.batteryLevelPercent <= 15) {
            batteryAuraPaint.strokeWidth = state.scaledStroke(0.0072f, minPx = 1.1f)
            val baseA = if (state.isCharging) 64 + (44 * pulse).toInt() else 68 + (42 * pulse).toInt()
            val bColor = when {
                stealth && !state.isCharging -> StealthVisualPalette.COLOR_STEALTH_AMBER
                stealth -> StealthVisualPalette.COLOR_STEALTH_CYAN
                state.isCharging -> gold
                else -> ivory
            }
            batteryAuraPaint.color = withColorAlpha(bColor, StealthVisualPalette.scaleAlpha(baseA, stealth))
            canvas.drawCircle(cx, cy, coreR * 1.10f, batteryAuraPaint)
        }

        canvas.restore() // end breathScale
    }
}

internal class RelojoariaAstralCoreRenderer : CoreRepresentationRenderer {
    override val rendererId: String = CoreRendererIds.RELOJOARIA_ASTRAL_ORB
    override val dimensionSpec: SkinDimensionSpec =
        SkinDimensionSpec.defaultFor(CoreBodyMode.RELOJOARIA_ASTRAL)

    private val dialClipPath = Path()
    private val ringRectOuter = RectF()
    private val ringRectInner = RectF()
    private val balanceArcRect = RectF()
    private val escapementArcRect = RectF()
    private val sweepMatrix = Matrix()

    private val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val dialTrackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
    }
    private val bridgePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val orbitalRingPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val rimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
    }
    private val jewelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val batteryAuraPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
    }

    private var cachedCx = -1f
    private var cachedCy = -1f
    private var cachedCoreR = -1f
    private var cachedChampagne = 0
    private var cachedSilver = 0
    private var midnightDialShader: RadialGradient? = null
    private var champagneBevelShader: SweepGradient? = null
    private var silverSweepShader: SweepGradient? = null

    override fun onSizeChanged(w: Int, h: Int, coreRect: RectF, currentSpec: CoreSkinSpec) {
        cachedCoreR = -1f
    }

    override fun onSpecChanged(spec: CoreSkinSpec, coreRect: RectF) {
        cachedChampagne = 0
    }

    private fun ensureShaders(
        cx: Float,
        cy: Float,
        coreR: Float,
        champagne: Int,
        silver: Int
    ) {
        if (cachedCx == cx && cachedCy == cy && cachedCoreR == coreR &&
            cachedChampagne == champagne && cachedSilver == silver
        ) {
            return
        }
        cachedCx = cx
        cachedCy = cy
        cachedCoreR = coreR
        cachedChampagne = champagne
        cachedSilver = silver

        dialClipPath.reset()
        dialClipPath.addCircle(cx, cy, coreR, Path.Direction.CW)

        val midnight = Color.parseColor("#0B132B")
        val velvet = Color.parseColor("#121D3D")
        midnightDialShader = RadialGradient(
            cx,
            cy,
            max(1f, coreR * 1.02f),
            intArrayOf(
                withColorAlpha(velvet, 165),
                withColorAlpha(midnight, 210),
                withColorAlpha(midnight, 242)
            ),
            floatArrayOf(0f, 0.58f, 1f),
            Shader.TileMode.CLAMP
        )

        val antiqueBrass = Color.parseColor("#7A5F3D")
        champagneBevelShader = SweepGradient(
            cx,
            cy,
            intArrayOf(
                champagne,
                silver,
                champagne,
                antiqueBrass,
                champagne,
                silver,
                champagne
            ),
            floatArrayOf(0f, 0.16f, 0.34f, 0.55f, 0.75f, 0.90f, 1f)
        )

        silverSweepShader = SweepGradient(
            cx,
            cy,
            intArrayOf(
                Color.TRANSPARENT,
                withColorAlpha(silver, 165),
                withColorAlpha(champagne, 145),
                Color.TRANSPARENT,
                Color.TRANSPARENT,
                withColorAlpha(silver, 150),
                Color.TRANSPARENT
            ),
            floatArrayOf(0f, 0.10f, 0.22f, 0.38f, 0.66f, 0.82f, 1f)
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

        val champagne = when {
            stealth -> StealthVisualPalette.COLOR_STEALTH_CYAN
            state.customAccentEnabled -> state.customPrimaryColor
            else -> spec.primaryColor
        }
        val silver = when {
            stealth -> StealthVisualPalette.COLOR_STEALTH_CYAN_SOFT
            state.customAccentEnabled -> state.customSecondaryColor
            else -> spec.secondaryColor
        }

        ensureShaders(cx, cy, coreR, champagne, silver)

        val breathScale = 1f + spec.breathScaleAmp * pulse
        canvas.save()
        canvas.scale(breathScale, breathScale, cx, cy)

        // 1. Precision tilted astrolabe armillary rings in Champagne Gold & Lunar Silver expanding across renderBounds
        val expT = state.expansionProgress()
        if (!stealth) {
            val tiltAngle = (elapsedMs * 0.011f) % 360f
            val spanX = if (state.renderBounds.isEmpty) coreR * 1.20f else max(coreR * 1.20f, state.renderBounds.width() * 0.455f)
            val spanY = if (state.renderBounds.isEmpty) coreR * 1.20f else max(coreR * 1.20f, state.renderBounds.height() * 0.455f)
            val outerRx = coreR * 1.20f + (spanX - coreR * 1.20f) * expT
            val outerRy = coreR * 0.40f + (spanY * 0.40f - coreR * 0.40f) * expT
            val innerRx = coreR * 1.12f + (spanX * 0.90f - coreR * 1.12f) * expT
            val innerRy = coreR * 0.34f + (spanY * 0.33f - coreR * 0.34f) * expT

            orbitalRingPaint.shader = null
            orbitalRingPaint.strokeWidth = state.scaledStroke(0.0040f, minPx = 1.0f)
            orbitalRingPaint.color = withColorAlpha(champagne, 210)
            ringRectOuter.set(cx - outerRx, cy - outerRy, cx + outerRx, cy + outerRy)
            ringRectInner.set(cx - innerRx, cy - innerRy, cx + innerRx, cy + innerRy)

            canvas.save()
            canvas.rotate(-22f + tiltAngle * 0.24f, cx, cy)
            canvas.drawOval(ringRectOuter, orbitalRingPaint)
            canvas.restore()

            canvas.save()
            canvas.rotate(26f - tiltAngle * 0.19f, cx, cy)
            orbitalRingPaint.color = withColorAlpha(silver, 185)
            orbitalRingPaint.strokeWidth = state.scaledStroke(0.0033f, minPx = 0.85f)
            canvas.drawOval(ringRectInner, orbitalRingPaint)
            canvas.restore()

            if (expT > 0.08f) {
                val trackRx = spanX * 0.92f
                val trackRy = spanY * 0.92f
                ringRectOuter.set(cx - trackRx, cy - trackRy, cx + trackRx, cy + trackRy)
                orbitalRingPaint.strokeWidth = state.scaledStroke(0.0030f, minPx = 0.8f)
                orbitalRingPaint.color = withColorAlpha(champagne, (115f * expT).toInt().coerceIn(0, 175))
                canvas.drawArc(ringRectOuter, -70f + tiltAngle * 0.3f, 52f, false, orbitalRingPaint)
                canvas.drawArc(ringRectOuter, 110f + tiltAngle * 0.3f, 52f, false, orbitalRingPaint)
                orbitalRingPaint.color = withColorAlpha(silver, (105f * expT).toInt().coerceIn(0, 160))
                canvas.drawArc(ringRectOuter, 20f - tiltAngle * 0.25f, 52f, false, orbitalRingPaint)
                canvas.drawArc(ringRectOuter, 200f - tiltAngle * 0.25f, 52f, false, orbitalRingPaint)
            }
        }

        // 2. Deep midnight-silk horology dial plate
        canvas.save()
        canvas.clipPath(dialClipPath)

        bodyPaint.shader = midnightDialShader
        bodyPaint.colorFilter = if (stealth) StealthVisualPalette.STEALTH_ICON_COLOR_FILTER else null
        bodyPaint.alpha = if (stealth) 215 else 242
        canvas.drawCircle(cx, cy, coreR, bodyPaint)
        bodyPaint.shader = null
        bodyPaint.colorFilter = null

        // Concentric degree/chapter tracks
        val chapterOuterR = coreR * 0.87f
        val chapterInnerR = coreR * 0.72f
        val scFactor = state.strokeCompFactor()
        dialTrackPaint.strokeWidth = max(0.85f, coreR * 0.014f * scFactor)
        dialTrackPaint.color = withColorAlpha(silver, StealthVisualPalette.scaleAlpha(135, stealth))
        canvas.drawCircle(cx, cy, chapterOuterR, dialTrackPaint)
        dialTrackPaint.color = withColorAlpha(champagne, StealthVisualPalette.scaleAlpha(155, stealth))
        canvas.drawCircle(cx, cy, chapterInnerR, dialTrackPaint)

        // 24 astronomical degree ticks around perimeter
        for (i in 0 until 24) {
            val angleRad = (i * 15.0) * Math.PI / 180.0
            val cosA = kotlin.math.cos(angleRad).toFloat()
            val sinA = kotlin.math.sin(angleRad).toFloat()
            val isMajor = i % 2 == 0
            val tickInner = if (isMajor) coreR * 0.77f else coreR * 0.82f
            val tickOuter = coreR * 0.90f
            dialTrackPaint.strokeWidth = if (isMajor) {
                max(1.1f, coreR * 0.018f * scFactor)
            } else {
                max(0.7f, coreR * 0.010f * scFactor)
            }
            dialTrackPaint.color = withColorAlpha(
                if (isMajor) champagne else silver,
                StealthVisualPalette.scaleAlpha(if (isMajor) 215 else 140, stealth)
            )
            canvas.drawLine(
                cx + cosA * tickInner,
                cy + sinA * tickInner,
                cx + cosA * tickOuter,
                cy + sinA * tickOuter,
                dialTrackPaint
            )
        }

        // 3. Mechanical Tourbillon Carriage & Oscillating Balance Wheel
        val cageAngle = if (stealth) 0f else (elapsedMs * 0.022f) % 360f
        val oscillation = if (stealth) 0f else kotlin.math.sin(elapsedMs * 0.0052f) * 42f

        // Counter-rotating Lunar Silver escapement sub-ring
        val escR = coreR * 0.58f
        escapementArcRect.set(cx - escR, cy - escR, cx + escR, cy + escR)
        canvas.save()
        canvas.rotate(-cageAngle * 1.35f + oscillation * 0.45f, cx, cy)
        bridgePaint.strokeWidth = max(1.05f, coreR * 0.022f * scFactor)
        bridgePaint.color = withColorAlpha(silver, StealthVisualPalette.scaleAlpha(205, stealth))
        canvas.drawArc(escapementArcRect, 15f, 130f, false, bridgePaint)
        canvas.drawArc(escapementArcRect, 195f, 130f, false, bridgePaint)
        for (sIdx in 0 until 4) {
            val sa = (sIdx * 90.0) * Math.PI / 180.0
            val sx = kotlin.math.cos(sa).toFloat()
            val sy = kotlin.math.sin(sa).toFloat()
            canvas.drawLine(cx + sx * coreR * 0.22f, cy + sy * coreR * 0.22f, cx + sx * escR, cy + sy * escR, bridgePaint)
        }
        canvas.restore()

        // Rotating Champagne Gold Tourbillon balance bridge (3-arm lyre carriage)
        val balR = coreR * 0.44f
        balanceArcRect.set(cx - balR, cy - balR, cx + balR, cy + balR)
        canvas.save()
        canvas.rotate(cageAngle + oscillation, cx, cy)
        bridgePaint.strokeWidth = max(1.35f, coreR * 0.030f * scFactor)
        bridgePaint.color = withColorAlpha(champagne, StealthVisualPalette.scaleAlpha(235, stealth))
        canvas.drawCircle(cx, cy, balR, bridgePaint)
        for (bIdx in 0 until 3) {
            val ba = (bIdx * 120.0 - 90.0) * Math.PI / 180.0
            val bx = kotlin.math.cos(ba).toFloat()
            val by = kotlin.math.sin(ba).toFloat()
            canvas.drawLine(cx + bx * coreR * 0.12f, cy + by * coreR * 0.12f, cx + bx * balR, cy + by * balR, bridgePaint)
            // Balance wheel poise screw highlight
            jewelPaint.color = withColorAlpha(silver, StealthVisualPalette.scaleAlpha(230, stealth))
            canvas.drawCircle(cx + bx * balR, cy + by * balR, max(1.2f, coreR * 0.028f), jewelPaint)
        }
        canvas.restore()

        // Central Tourbillon Collet & Horology Ruby Jewel Pivot
        jewelPaint.color = withColorAlpha(champagne, StealthVisualPalette.scaleAlpha(240, stealth))
        canvas.drawCircle(cx, cy, max(3.2f, coreR * 0.125f), jewelPaint)
        jewelPaint.color = if (stealth) {
            StealthVisualPalette.COLOR_STEALTH_CYAN_DIM
        } else {
            Color.parseColor("#9B2C4D")
        }
        canvas.drawCircle(cx, cy, max(2.0f, coreR * 0.072f), jewelPaint)
        jewelPaint.color = withColorAlpha(silver, StealthVisualPalette.scaleAlpha(235, stealth))
        canvas.drawCircle(cx - coreR * 0.022f, cy - coreR * 0.022f, max(0.9f, coreR * 0.024f), jewelPaint)

        canvas.restore() // end dialClipPath

        // 4. Crisp double metallic outer bezel (Champagne Gold outer, Lunar Silver inner hairline)
        val rimW = state.scaledStroke(0.0070f, minPx = 1.35f)
        rimPaint.strokeWidth = rimW
        if (stealth) {
            rimPaint.shader = null
            rimPaint.color = withColorAlpha(StealthVisualPalette.COLOR_STEALTH_CYAN_DIM, 160)
        } else {
            rimPaint.shader = champagneBevelShader
            rimPaint.alpha = 244
        }
        canvas.drawCircle(cx, cy, coreR - rimW * 0.45f, rimPaint)
        rimPaint.shader = null

        if (!stealth) {
            val sweepDeg = (elapsedMs * 0.016f) % 360f
            sweepMatrix.setRotate(sweepDeg, cx, cy)
            silverSweepShader?.setLocalMatrix(sweepMatrix)
            rimPaint.shader = silverSweepShader
            rimPaint.strokeWidth = max(0.9f, rimW * 0.72f)
            rimPaint.alpha = 205
            canvas.drawCircle(cx, cy, coreR * 0.935f, rimPaint)
            rimPaint.shader = null
        }

        // 5. Crisp battery telemetry ring
        if (state.isCharging || state.batteryLevelPercent <= 15) {
            batteryAuraPaint.strokeWidth = state.scaledStroke(0.0070f, minPx = 1.1f)
            val baseA = if (state.isCharging) 70 + (42 * pulse).toInt() else 74 + (40 * pulse).toInt()
            val bColor = when {
                stealth && !state.isCharging -> StealthVisualPalette.COLOR_STEALTH_AMBER
                stealth -> StealthVisualPalette.COLOR_STEALTH_CYAN
                state.isCharging -> champagne
                else -> silver
            }
            batteryAuraPaint.color = withColorAlpha(bColor, StealthVisualPalette.scaleAlpha(baseA, stealth))
            canvas.drawCircle(cx, cy, coreR * 1.09f, batteryAuraPaint)
        }

        canvas.restore() // end breathScale
    }
}
