package com.nossouniverso.launcher.ui.views

import android.animation.ValueAnimator
import android.app.WallpaperManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.util.AttributeSet
import android.view.View
import androidx.annotation.DrawableRes
import com.nossouniverso.launcher.R
import com.nossouniverso.launcher.data.ThemeWallpaperManager
import com.nossouniverso.launcher.data.ThemeWallpaperConfig
import java.util.concurrent.Executors
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Full-screen distortable wallpaper layer exclusively linked to the SINGULARIDADE ABISSAL core skin.
 *
 * - Loads the current system wallpaper via WallpaperManager (gracefully catching SecurityException
 *   when READ_WALLPAPER_IMAGES / storage permission is denied or live wallpaper is active, falling
 *   back to the dark launcher default backdrop).
 * - Applies an AGSL RuntimeShader (API 33+) or pre-allocated drawBitmapMesh warp (API < 33)
 *   performing gravitational lensing + inward pinch + spiral swirl centered at the exact
 *   HilmCoreView event-horizon coordinates while threatLevel > 0.
 * - Completely disables the full-screen shader and continuous redraws when threatLevel == 0 or
 *   when the host Activity enters onPause(), preserving 60/120fps rest battery efficiency.
 */
class SingularityGravitationalBackdropView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private var singularityActive: Boolean = false
    private var hostResumed: Boolean = true
    private var stealthLowPowerMode: Boolean = false

    private var currentThreatLevel: Float = 0f
    private var currentShockwaveLevel: Float = 0f
    private var phaseAccumulator: Float = 0f
    private var horizonWinX: Float = -1f
    private var horizonWinY: Float = -1f

    @DrawableRes
    private var fallbackDrawableRes: Int = R.drawable.wallpaper_hilm_command_core
    private var fallbackBgColor: Int = Color.parseColor("#080A10")
    private var customWallpaperConfig: ThemeWallpaperConfig? = null
    private var currentThemeKey: String = ""

    private val loadExecutor = Executors.newSingleThreadExecutor()
    private val mainHandler = Handler(Looper.getMainLooper())
    private var loadGeneration: Int = 0

    private var backdropBitmap: Bitmap? = null
    private var backdropBitmapShader: BitmapShader? = null
    private var usingSystemWallpaper: Boolean = false
    private var loadedWidth: Int = 0
    private var loadedHeight: Int = 0
    private var loadedThemeKey: String = ""

    private var lensingShader: Any? = null // RuntimeShader on API 33+
    private val shaderPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val staticBitmapPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val shaderLocalMatrix = Matrix()
    private val drawDestRect = RectF()
    private val viewWinLoc = IntArray(2)

    // Pre-allocated API < 33 mesh fallback grid (zero allocations inside onDraw)
    private val meshCols = 10
    private val meshRows = 16
    private val meshVerts = FloatArray((meshCols + 1) * (meshRows + 1) * 2)

    init {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            lensingShader = try {
                RuntimeShader(AGSL_FULLSCREEN_LENSING)
            } catch (_: Throwable) {
                null
            }
        }
    }

    fun configureForSingularity(
        active: Boolean,
        stealth: Boolean,
        @DrawableRes fallbackRes: Int,
        fallbackColor: Int,
        customConfig: ThemeWallpaperConfig?,
        themeKey: String
    ) {
        val configChanged = fallbackDrawableRes != fallbackRes ||
            fallbackBgColor != fallbackColor ||
            customWallpaperConfig != customConfig ||
            currentThemeKey != themeKey

        singularityActive = active
        stealthLowPowerMode = stealth
        fallbackDrawableRes = fallbackRes
        fallbackBgColor = fallbackColor
        customWallpaperConfig = customConfig
        currentThemeKey = themeKey

        if (!active || stealth) {
            clearActiveDistortionState()
            if (visibility != GONE) {
                visibility = GONE
            }
            if (!active) {
                releaseLoadedBackdrop()
            }
            return
        }

        if (visibility != VISIBLE) {
            visibility = VISIBLE
        }
        if (configChanged || backdropBitmap == null) {
            scheduleBackdropLoadIfReady()
        }
        invalidate()
    }

    fun setHostResumed(resumed: Boolean) {
        if (hostResumed == resumed) return
        hostResumed = resumed
        if (!resumed) {
            // Immediately shut off full-screen shader on onPause()
            clearActiveDistortionState()
            invalidate()
        } else if (singularityActive && !stealthLowPowerMode) {
            scheduleBackdropLoadIfReady()
            invalidate()
        }
    }

    fun updateGravitationalField(
        active: Boolean,
        threatLevel: Float,
        shockwave: Float,
        coreHorizonWinX: Float,
        coreHorizonWinY: Float
    ) {
        if (!active || !singularityActive || !hostResumed || stealthLowPowerMode || isReducedMotionEnabled()) {
            val hadThreat = currentThreatLevel > 0.004f || currentShockwaveLevel > 0.004f
            clearActiveDistortionState()
            if (hadThreat) {
                invalidate()
            }
            return
        }

        val clampedThreat = threatLevel.coerceIn(0f, 1f)
        val clampedShockwave = shockwave.coerceIn(0f, 1f)
        val isDistorting = clampedThreat > 0.004f || clampedShockwave > 0.004f
        val wasDistorting = currentThreatLevel > 0.004f || currentShockwaveLevel > 0.004f

        currentThreatLevel = if (isDistorting) clampedThreat else 0f
        currentShockwaveLevel = if (isDistorting) clampedShockwave else 0f
        horizonWinX = coreHorizonWinX
        horizonWinY = coreHorizonWinY

        if (isDistorting) {
            phaseAccumulator = (phaseAccumulator + 0.022f + clampedThreat * 0.045f + clampedShockwave * 0.055f) % 1000f
            invalidate()
        } else if (wasDistorting) {
            phaseAccumulator = 0f
            invalidate()
        }
    }

    fun releaseResources() {
        loadGeneration++
        clearActiveDistortionState()
        releaseLoadedBackdrop()
        loadExecutor.shutdownNow()
    }

    private fun clearActiveDistortionState() {
        currentThreatLevel = 0f
        currentShockwaveLevel = 0f
        phaseAccumulator = 0f
        shaderPaint.shader = null
    }

    private fun releaseLoadedBackdrop() {
        backdropBitmapShader = null
        shaderPaint.shader = null
        val old = backdropBitmap
        backdropBitmap = null
        usingSystemWallpaper = false
        loadedWidth = 0
        loadedHeight = 0
        loadedThemeKey = ""
        if (old != null && !old.isRecycled) {
            old.recycle()
        }
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (w > 0 && h > 0 && singularityActive && !stealthLowPowerMode) {
            scheduleBackdropLoadIfReady()
        }
    }

    private fun scheduleBackdropLoadIfReady() {
        val vw = width
        val vh = height
        if (vw <= 0 || vh <= 0 || !singularityActive || stealthLowPowerMode) return

        val (targetW, targetH) = computeScaledBackdropSize(vw, vh)
        val current = backdropBitmap
        if (current != null &&
            !current.isRecycled &&
            loadedWidth == targetW &&
            loadedHeight == targetH &&
            loadedThemeKey == currentThemeKey
        ) {
            return
        }

        val gen = ++loadGeneration
        val fallbackRes = fallbackDrawableRes
        val bgCol = fallbackBgColor
        val cfg = customWallpaperConfig
        val themeKeySnapshot = currentThemeKey
        val appCtx = context.applicationContext

        loadExecutor.execute {
            val result = buildBackdropBitmapOffThread(
                appContext = appCtx,
                targetW = targetW,
                targetH = targetH,
                viewW = vw.toFloat(),
                viewH = vh.toFloat(),
                fallbackRes = fallbackRes,
                fallbackBgColor = bgCol,
                customConfig = cfg
            )
            mainHandler.post {
                            if (gen != loadGeneration || !singularityActive) {
                val bmp = result.first
                if (bmp != null && !bmp.isRecycled) {
                    bmp.recycle()
                }
                return@post
            }

                val newBmp = result.first
                if (newBmp == null || newBmp.isRecycled) return@post
                val old = backdropBitmap
                backdropBitmap = newBmp
                backdropBitmapShader = BitmapShader(newBmp, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
                usingSystemWallpaper = result.second
                loadedWidth = targetW
                loadedHeight = targetH
                loadedThemeKey = themeKeySnapshot
                if (old != null && old !== newBmp && !old.isRecycled) {
                    old.recycle()
                }
                invalidate()
            }
        }
    }

    private fun computeScaledBackdropSize(vw: Int, vh: Int): Pair<Int, Int> {
        val maxSide = max(vw, vh).toFloat()
        val scale = if (maxSide > MAX_BACKDROP_DIM_PX) MAX_BACKDROP_DIM_PX / maxSide else 1f
        val tw = (vw * scale).toInt().coerceAtLeast(64)
        val th = (vh * scale).toInt().coerceAtLeast(64)
        return tw to th
    }

    private fun buildBackdropBitmapOffThread(
        appContext: Context,
        targetW: Int,
        targetH: Int,
        viewW: Float,
        viewH: Float,
        @DrawableRes fallbackRes: Int,
        fallbackBgColor: Int,
        customConfig: ThemeWallpaperConfig?
    ): Pair<Bitmap?, Boolean> {
        // 1. Try system wallpaper via WallpaperManager with graceful SecurityException fallback
        var systemDrawable: Drawable? = null
        try {
            val wm = WallpaperManager.getInstance(appContext)
            if (wm != null && wm.wallpaperInfo == null) {
                @Suppress("MissingPermission")
                systemDrawable = wm.drawable
            }
        } catch (_: SecurityException) {
            systemDrawable = null
        } catch (_: Throwable) {
            systemDrawable = null
        }

        if (systemDrawable != null) {
            val renderedSystem = renderDrawableCenterCrop(
                drawable = systemDrawable,
                targetW = targetW,
                targetH = targetH,
                bgColor = fallbackBgColor
            )
            if (renderedSystem != null) {
                return renderedSystem to true
            }
        }

        // 2. Fallback: custom launcher wallpaper or dark default theme wallpaper over #080A10
        val out = Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        canvas.drawColor(fallbackBgColor)

        val customBmp = if (customConfig != null) {
            ThemeWallpaperManager.decodeWallpaperBitmap(customConfig.filePath, MAX_BACKDROP_DIM_PX.toInt())
        } else {
            null
        }
        if (customConfig != null && customBmp != null && !customBmp.isRecycled) {
            val m = ThemeWallpaperManager.computeCoverMatrix(
                viewW = viewW,
                viewH = viewH,
                bmpW = customBmp.width.toFloat(),
                bmpH = customBmp.height.toFloat(),
                zoom = customConfig.zoom,
                panX = customConfig.panX,
                panY = customConfig.panY
            )
            m.postScale(targetW / max(1f, viewW), targetH / max(1f, viewH))
            val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
            canvas.drawBitmap(customBmp, m, p)
            customBmp.recycle()
            return out to false
        }

        val fallbackBmp = try {
            BitmapFactory.decodeResource(appContext.resources, fallbackRes)
        } catch (_: Throwable) {
            null
        }
        if (fallbackBmp != null && !fallbackBmp.isRecycled) {
            drawBitmapCenterCrop(canvas, fallbackBmp, targetW.toFloat(), targetH.toFloat())
            fallbackBmp.recycle()
        }
        return out to false
    }

    private fun renderDrawableCenterCrop(
        drawable: Drawable,
        targetW: Int,
        targetH: Int,
        bgColor: Int
    ): Bitmap? {
        return try {
            val out = Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(out)
            canvas.drawColor(bgColor)
            if (drawable is BitmapDrawable && drawable.bitmap != null && !drawable.bitmap.isRecycled) {
                drawBitmapCenterCrop(canvas, drawable.bitmap, targetW.toFloat(), targetH.toFloat())
            } else {
                val iw = drawable.intrinsicWidth
                val ih = drawable.intrinsicHeight
                if (iw > 0 && ih > 0) {
                    val scale = max(targetW.toFloat() / iw, targetH.toFloat() / ih)
                    val dw = (iw * scale).toInt()
                    val dh = (ih * scale).toInt()
                    val left = (targetW - dw) / 2
                    val top = (targetH - dh) / 2
                    drawable.setBounds(left, top, left + dw, top + dh)
                } else {
                    drawable.setBounds(0, 0, targetW, targetH)
                }
                drawable.draw(canvas)
            }
            out
        } catch (_: Throwable) {
            null
        }
    }

    private fun drawBitmapCenterCrop(canvas: Canvas, src: Bitmap, dstW: Float, dstH: Float) {
        val sw = src.width.toFloat().coerceAtLeast(1f)
        val sh = src.height.toFloat().coerceAtLeast(1f)
        val scale = max(dstW / sw, dstH / sh)
        val dx = (dstW - sw * scale) * 0.5f
        val dy = (dstH - sh * scale) * 0.5f
        val matrix = Matrix().apply {
            setScale(scale, scale)
            postTranslate(dx, dy)
        }
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        canvas.drawBitmap(src, matrix, paint)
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

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (!singularityActive || stealthLowPowerMode) return

        val bmp = backdropBitmap?.takeIf { !it.isRecycled } ?: return
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        drawDestRect.set(0f, 0f, w, h)

        val shouldRunShader = hostResumed &&
            !isReducedMotionEnabled() &&
            (currentThreatLevel > 0.004f || currentShockwaveLevel > 0.004f)

        if (!shouldRunShader) {
            // Battery & 60/120fps rest mode: full-screen shader completely disabled
            shaderPaint.shader = null
            if (usingSystemWallpaper) {
                canvas.drawBitmap(bmp, null, drawDestRect, staticBitmapPaint)
            }
            return
        }

        getLocationInWindow(viewWinLoc)
        val coreX = if (horizonWinX >= 0f) (horizonWinX - viewWinLoc[0]) else w * 0.5f
        val coreY = if (horizonWinY >= 0f) (horizonWinY - viewWinLoc[1]) else h * 0.40f
        val maxRadius = hypot(max(coreX, w - coreX), max(coreY, h - coreY)).coerceAtLeast(1f)

        val agsl = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            lensingShader as? RuntimeShader
        } else {
            null
        }
        val bmpShader = backdropBitmapShader

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && agsl != null && bmpShader != null) {
            shaderLocalMatrix.setScale(
                w / max(1f, bmp.width.toFloat()),
                h / max(1f, bmp.height.toFloat())
            )
            bmpShader.setLocalMatrix(shaderLocalMatrix)

            agsl.setInputShader("uTex", bmpShader)
            agsl.setFloatUniform("uResolution", w, h)
            agsl.setFloatUniform("uCoreCenter", coreX, coreY)
            agsl.setFloatUniform("uMaxRadius", maxRadius)
            agsl.setFloatUniform("uThreatLevel", currentThreatLevel)
            agsl.setFloatUniform("uShockwave", currentShockwaveLevel)
            agsl.setFloatUniform("uPhase", phaseAccumulator)

            shaderPaint.shader = agsl
            canvas.drawRect(drawDestRect, shaderPaint)
            shaderPaint.shader = null
        } else {
            // API < 33 fallback: smooth pre-allocated pinch + swirl vertex mesh warp
            drawMeshFallbackWarp(canvas, bmp, w, h, coreX, coreY, maxRadius)
        }
    }

    private fun drawMeshFallbackWarp(
        canvas: Canvas,
        bmp: Bitmap,
        w: Float,
        h: Float,
        coreX: Float,
        coreY: Float,
        maxRadius: Float
    ) {
        val pulseDrive = (currentThreatLevel * 0.85f + currentShockwaveLevel * 0.65f).coerceIn(0f, 1.25f)
        var idx = 0
        for (row in 0..meshRows) {
            val baseY = (row / meshRows.toFloat()) * h
            for (col in 0..meshCols) {
                val baseX = (col / meshCols.toFloat()) * w
                val dx = baseX - coreX
                val dy = baseY - coreY
                val r = sqrt(dx * dx + dy * dy)
                if (r > 1f && row in 1 until meshRows && col in 1 until meshCols) {
                    val normR = (r / maxRadius).coerceIn(0f, 1f)
                    val well = (1f - normR).pow(1.45f)
                    val horizon = exp(-normR * 4.5f)
                    val pull = min(r * 0.42f, maxRadius * (0.095f * well + 0.040f * horizon) * pulseDrive)
                    val swirl = -(0.24f * currentThreatLevel + 0.16f * currentShockwaveLevel) * (0.30f * well + 0.70f * horizon)

                    val ux = dx / r
                    val uy = dy / r
                    val c = cos(swirl)
                    val s = sin(swirl)
                    val tx = ux * c - uy * s
                    val ty = ux * s + uy * c
                    val targetR = (r - pull).coerceAtLeast(2f)
                    meshVerts[idx++] = (coreX + tx * targetR).coerceIn(0f, w)
                    meshVerts[idx++] = (coreY + ty * targetR).coerceIn(0f, h)
                } else {
                    meshVerts[idx++] = baseX
                    meshVerts[idx++] = baseY
                }
            }
        }
        canvas.drawBitmapMesh(bmp, meshCols, meshRows, meshVerts, 0, null, 0, staticBitmapPaint)
    }

    companion object {
        private const val MAX_BACKDROP_DIM_PX = 1280f

        private const val AGSL_FULLSCREEN_LENSING = """
            uniform shader uTex;
            uniform float2 uResolution;
            uniform float2 uCoreCenter;
            uniform float uMaxRadius;
            uniform float uThreatLevel;
            uniform float uShockwave;
            uniform float uPhase;

            half4 main(float2 fragCoord) {
                float2 rel = fragCoord - uCoreCenter;
                float r = length(rel);
                float safeR = max(r, 0.5);
                float normR = clamp(r / max(uMaxRadius, 1.0), 0.0, 1.0);

                // Gravitational well spanning the whole screen + intensified lensing close to the horizon
                float well = pow(max(0.0, 1.0 - normR), 1.45);
                float horizonLens = exp(-normR * 4.8);
                float pulseDrive = clamp(uThreatLevel * 0.85 + uShockwave * 0.65, 0.0, 1.25);

                // Outward sample displacement pulls wallpaper stars and lines strongly inward toward the horizon
                float pinchDisplacement = uMaxRadius * (0.145 * well + 0.055 * horizonLens) * pulseDrive;
                float rippleWave = sin(normR * 18.0 - uPhase * 7.5) * exp(-normR * 3.0) * (0.018 * uShockwave) * uMaxRadius;
                float sampleR = r + pinchDisplacement + rippleWave;

                // Continuous spiral suction rotation without atan branch-cut artifacts
                float swirlAngle = (0.36 * uThreatLevel + 0.24 * uShockwave) * (0.28 * well + 0.72 * horizonLens);
                float2 unitDir = rel / safeR;
                float c = cos(swirlAngle);
                float s = sin(swirlAngle);
                float2 twistedDir = float2(
                    unitDir.x * c - unitDir.y * s,
                    unitDir.x * s + unitDir.y * c
                );

                float2 sampleCoord = uCoreCenter + twistedDir * sampleR;
                sampleCoord = clamp(sampleCoord, float2(0.5, 0.5), uResolution - float2(0.5, 0.5));
                half4 color = uTex.eval(sampleCoord);

                // Deepen gravitational shadow very slightly near the sucking throat during surges
                float shadowTint = clamp(horizonLens * uThreatLevel * 0.28, 0.0, 0.35);
                color.rgb *= half(1.0 - shadowTint);
                return color;
            }
        """
    }
}
