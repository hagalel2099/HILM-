package com.nossouniverso.launcher.ui.settings

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.util.AttributeSet
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.View
import com.nossouniverso.launcher.R
import com.nossouniverso.launcher.data.ShortcutStorage
import com.nossouniverso.launcher.data.ThemeWallpaperManager
import kotlin.math.max

class WallpaperFramingView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    var bitmap: Bitmap? = null
        set(value) {
            field = value
            invalidate()
        }

    var themeId: String = ShortcutStorage.THEME_DEFAULT
        set(value) {
            field = ThemeWallpaperManager.normalizeThemeId(value)
            invalidate()
        }

    var showHudGuides: Boolean = true
        set(value) {
            field = value
            invalidate()
        }

    var zoom: Float = ThemeWallpaperManager.MIN_ZOOM
        private set
    var panX: Float = 0f
        private set
    var panY: Float = 0f
        private set

    var onTransformChanged: ((zoom: Float, panX: Float, panY: Float) -> Unit)? = null

    private val drawMatrix = Matrix()
    private val bitmapPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

    private val guideCyanStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.5f * resources.displayMetrics.density
        color = Color.argb(145, 34, 211, 238)
        pathEffect = DashPathEffect(floatArrayOf(12f, 8f), 0f)
    }
    private val guideAmberStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.25f * resources.displayMetrics.density
        color = Color.argb(135, 251, 146, 60)
    }
    private val guideRoseGoldStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.5f * resources.displayMetrics.density
        color = Color.argb(168, 244, 162, 184)
        pathEffect = DashPathEffect(floatArrayOf(12f, 8f), 0f)
    }
    private val guideLavenderStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.25f * resources.displayMetrics.density
        color = Color.argb(150, 224, 170, 255)
    }
    private val guideRoseFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.argb(26, 244, 162, 184)
    }
    private val guideEmeraldStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.5f * resources.displayMetrics.density
        color = Color.argb(175, 0, 245, 155)
        pathEffect = DashPathEffect(floatArrayOf(12f, 8f), 0f)
    }
    private val guideCoralStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.25f * resources.displayMetrics.density
        color = Color.argb(156, 255, 138, 122)
    }
    private val guideFloraFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.argb(26, 0, 245, 155)
    }
    private val guideGoldStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.5f * resources.displayMetrics.density
        color = Color.argb(185, 230, 184, 92)
        pathEffect = DashPathEffect(floatArrayOf(12f, 8f), 0f)
    }
    private val guideIvoryStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.25f * resources.displayMetrics.density
        color = Color.argb(165, 245, 242, 235)
    }
    private val guideKintsugiFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.argb(28, 230, 184, 92)
    }
    private val guideChampagneStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.5f * resources.displayMetrics.density
        color = Color.argb(190, 242, 208, 169)
        pathEffect = DashPathEffect(floatArrayOf(12f, 8f), 0f)
    }
    private val guideLunarSilverStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.25f * resources.displayMetrics.density
        color = Color.argb(175, 216, 226, 220)
    }
    private val guideAstralFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.argb(30, 11, 19, 43)
    }
    private val guideFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.argb(24, 34, 211, 238)
    }
    private val guideLabelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(190, 236, 254, 255)
        textAlign = Paint.Align.CENTER
        textSize = 10.5f * resources.displayMetrics.density
        isFakeBoldText = true
    }

    private var activePointerId: Int = MotionEvent.INVALID_POINTER_ID
    private var lastTouchX: Float = 0f
    private var lastTouchY: Float = 0f

    private val scaleDetector = ScaleGestureDetector(
        context,
        object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
            override fun onScale(detector: ScaleGestureDetector): Boolean {
                val bmp = bitmap ?: return false
                val vw = width.toFloat()
                val vh = height.toFloat()
                if (vw <= 0f || vh <= 0f) return false

                val bw = bmp.width.toFloat()
                val bh = bmp.height.toFloat()
                val oldZoom = zoom
                val newZoom = (oldZoom * detector.scaleFactor)
                    .coerceIn(ThemeWallpaperManager.MIN_ZOOM, ThemeWallpaperManager.MAX_ZOOM)
                if (newZoom == oldZoom) return false

                val baseScale = max(vw / bw, vh / bh)
                val oldScale = baseScale * oldZoom
                val newScale = baseScale * newZoom

                val (oldMaxX, oldMaxY) = ThemeWallpaperManager.computeMaxOffsets(vw, vh, bw, bh, oldZoom)
                val oldTx = (vw - bw * oldScale) * 0.5f + panX * oldMaxX
                val oldTy = (vh - bh * oldScale) * 0.5f + panY * oldMaxY

                val fx = detector.focusX
                val fy = detector.focusY
                val imgX = (fx - oldTx) / oldScale
                val imgY = (fy - oldTy) / oldScale

                val desiredTx = fx - imgX * newScale
                val desiredTy = fy - imgY * newScale

                val (newMaxX, newMaxY) = ThemeWallpaperManager.computeMaxOffsets(vw, vh, bw, bh, newZoom)
                val centerTx = (vw - bw * newScale) * 0.5f
                val centerTy = (vh - bh * newScale) * 0.5f

                zoom = newZoom
                panX = if (newMaxX > 0.5f) {
                    ((desiredTx - centerTx) / newMaxX).coerceIn(-1f, 1f)
                } else {
                    0f
                }
                panY = if (newMaxY > 0.5f) {
                    ((desiredTy - centerTy) / newMaxY).coerceIn(-1f, 1f)
                } else {
                    0f
                }

                notifyTransformChanged()
                invalidate()
                return true
            }
        }
    )

    private val gestureDetector = GestureDetector(
        context,
        object : GestureDetector.SimpleOnGestureListener() {
            override fun onDoubleTap(e: MotionEvent): Boolean {
                if (zoom > 1.05f || kotlin.math.abs(panX) > 0.05f || kotlin.math.abs(panY) > 0.05f) {
                    resetFraming()
                } else {
                    setZoomKeepingCenter(1.5f)
                }
                return true
            }
        }
    )

    fun setTransform(zoom: Float, panX: Float, panY: Float) {
        this.zoom = zoom.coerceIn(ThemeWallpaperManager.MIN_ZOOM, ThemeWallpaperManager.MAX_ZOOM)
        this.panX = panX.coerceIn(-1f, 1f)
        this.panY = panY.coerceIn(-1f, 1f)
        notifyTransformChanged()
        invalidate()
    }

    fun setZoomKeepingCenter(newZoom: Float) {
        zoom = newZoom.coerceIn(ThemeWallpaperManager.MIN_ZOOM, ThemeWallpaperManager.MAX_ZOOM)
        panX = panX.coerceIn(-1f, 1f)
        panY = panY.coerceIn(-1f, 1f)
        notifyTransformChanged()
        invalidate()
    }

    fun resetFraming() {
        zoom = ThemeWallpaperManager.MIN_ZOOM
        panX = 0f
        panY = 0f
        notifyTransformChanged()
        invalidate()
    }

    private fun notifyTransformChanged() {
        onTransformChanged?.invoke(zoom, panX, panY)
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        val scaleHandled = scaleDetector.onTouchEvent(event)
        val gestureHandled = gestureDetector.onTouchEvent(event)

        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                activePointerId = event.getPointerId(0)
                lastTouchX = event.x
                lastTouchY = event.y
            }
            MotionEvent.ACTION_POINTER_DOWN -> {
                val idx = event.actionIndex
                activePointerId = event.getPointerId(idx)
                lastTouchX = event.getX(idx)
                lastTouchY = event.getY(idx)
            }
            MotionEvent.ACTION_MOVE -> {
                if (!scaleDetector.isInProgress && activePointerId != MotionEvent.INVALID_POINTER_ID) {
                    val idx = event.findPointerIndex(activePointerId)
                    if (idx >= 0) {
                        val x = event.getX(idx)
                        val y = event.getY(idx)
                        val dx = x - lastTouchX
                        val dy = y - lastTouchY
                        lastTouchX = x
                        lastTouchY = y

                        val bmp = bitmap
                        if (bmp != null && width > 0 && height > 0) {
                            val (maxOx, maxOy) = ThemeWallpaperManager.computeMaxOffsets(
                                width.toFloat(),
                                height.toFloat(),
                                bmp.width.toFloat(),
                                bmp.height.toFloat(),
                                zoom
                            )
                            if (maxOx > 0.5f) {
                                panX = ((panX * maxOx + dx) / maxOx).coerceIn(-1f, 1f)
                            }
                            if (maxOy > 0.5f) {
                                panY = ((panY * maxOy + dy) / maxOy).coerceIn(-1f, 1f)
                            }
                            notifyTransformChanged()
                            invalidate()
                        }
                    }
                }
            }
            MotionEvent.ACTION_POINTER_UP -> {
                val pointerIndex = event.actionIndex
                val pointerId = event.getPointerId(pointerIndex)
                if (pointerId == activePointerId) {
                    val newIndex = if (pointerIndex == 0) 1 else 0
                    if (newIndex < event.pointerCount) {
                        activePointerId = event.getPointerId(newIndex)
                        lastTouchX = event.getX(newIndex)
                        lastTouchY = event.getY(newIndex)
                    } else {
                        activePointerId = MotionEvent.INVALID_POINTER_ID
                    }
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                activePointerId = MotionEvent.INVALID_POINTER_ID
            }
        }
        return true || scaleHandled || gestureHandled
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val bmp = bitmap
        val vw = width.toFloat()
        val vh = height.toFloat()
        if (bmp != null && !bmp.isRecycled && vw > 0f && vh > 0f) {
            drawMatrix.set(
                ThemeWallpaperManager.computeCoverMatrix(
                    viewW = vw,
                    viewH = vh,
                    bmpW = bmp.width.toFloat(),
                    bmpH = bmp.height.toFloat(),
                    zoom = zoom,
                    panX = panX,
                    panY = panY
                )
            )
            canvas.drawBitmap(bmp, drawMatrix, bitmapPaint)
        }

        if (showHudGuides && vw > 0f && vh > 0f) {
            drawHudPlacementGuides(canvas, vw, vh)
        }
    }

    private fun drawHudPlacementGuides(canvas: Canvas, vw: Float, vh: Float) {
        val density = resources.displayMetrics.density

        // Core position guide matching each theme
        when (themeId) {
            ShortcutStorage.THEME_LUNA -> {
                val r = 21f * density
                val cx = vw - 37f * density
                val cy = 54f * density
                canvas.drawCircle(cx, cy, r, guideFillPaint)
                canvas.drawCircle(cx, cy, r, guideCyanStroke)
            }
            ShortcutStorage.THEME_HAGALEL -> {
                val half = 21f * density
                val cx = vw - 37f * density
                val cy = 54f * density
                val rect = RectF(cx - half, cy - half, cx + half, cy + half)
                canvas.drawRect(rect, guideFillPaint)
                canvas.drawRect(rect, guideAmberStroke)
            }
            ShortcutStorage.THEME_IRIS -> {
                val dW = 768f
                val dH = 1376f
                val s = max(vw / dW, vh / dH)
                val dx = (vw - dW * s) * 0.5f
                val dy = (vh - dH * s) * 0.5f
                val cx = dx + 0.3099f * dW * s
                val cy = dy + 0.2987f * dH * s
                val radius = (0.1475f * dW * s).coerceIn(60f * density, 94f * density)
                canvas.drawCircle(cx, cy, radius, guideFillPaint)
                canvas.drawCircle(cx, cy, radius, guideCyanStroke)
                canvas.drawText(context.getString(R.string.wallpaper_hud_core_guide), cx, cy + 4f * density, guideLabelPaint)
            }
            ShortcutStorage.THEME_AURA_QUARTZ -> {
                val cx = vw * 0.5f
                val cy = vh * 0.40f
                val radius = 84f * density
                canvas.drawCircle(cx, cy, radius, guideRoseFillPaint)
                canvas.drawCircle(cx, cy, radius, guideRoseGoldStroke)
                canvas.drawText(context.getString(R.string.wallpaper_hud_core_guide), cx, cy + 4f * density, guideLabelPaint)
            }
            ShortcutStorage.THEME_FLORA_ETEREA -> {
                val dW = 756f
                val dH = 1344f
                val s = max(vw / dW, vh / dH)
                val dx = (vw - dW * s) * 0.5f
                val dy = (vh - dH * s) * 0.5f
                val cx = dx + 0.4987f * dW * s
                val cy = dy + 0.3616f * dH * s
                val radius = (0.145f * dW * s).coerceIn(58f * density, 96f * density)
                canvas.drawCircle(cx, cy, radius, guideFloraFillPaint)
                canvas.drawCircle(cx, cy, radius, guideEmeraldStroke)
                canvas.drawText(context.getString(R.string.wallpaper_hud_core_guide), cx, cy + 4f * density, guideLabelPaint)
            }
            ShortcutStorage.THEME_KINTSUGI_LUNAR -> {
                val dW = 864f
                val dH = 1152f
                val s = kotlin.math.min(vw / dW, vh / dH)
                val dx = (vw - dW * s) * 0.5f
                val dy = (vh - dH * s) * 0.5f
                val cx = dx + 0.4959f * dW * s
                val cy = dy + 0.5030f * dH * s
                val radius = (0.185f * dW * s).coerceIn(66f * density, 104f * density)
                canvas.drawCircle(cx, cy, radius, guideKintsugiFillPaint)
                canvas.drawCircle(cx, cy, radius, guideGoldStroke)
                canvas.drawText(context.getString(R.string.wallpaper_hud_core_guide), cx, cy + 4f * density, guideLabelPaint)
            }
            ShortcutStorage.THEME_RELOJOARIA_ASTRAL -> {
                val dW = 756f
                val dH = 1344f
                val s = kotlin.math.min(vw / dW, vh / dH)
                val dx = (vw - dW * s) * 0.5f
                val dy = (vh - dH * s) * 0.5f
                val cx = dx + 0.4987f * dW * s
                val cy = dy + 0.4598f * dH * s
                val radius = (0.175f * dW * s).coerceIn(64f * density, 102f * density)
                canvas.drawCircle(cx, cy, radius, guideAstralFillPaint)
                canvas.drawCircle(cx, cy, radius, guideChampagneStroke)
                canvas.drawText(context.getString(R.string.wallpaper_hud_core_guide), cx, cy + 4f * density, guideLabelPaint)
            }
            else -> {
                val cx = vw * 0.5f
                val cy = vh * 0.40f
                val radius = 84f * density
                canvas.drawCircle(cx, cy, radius, guideFillPaint)
                canvas.drawCircle(cx, cy, radius, guideCyanStroke)
                canvas.drawText(context.getString(R.string.wallpaper_hud_core_guide), cx, cy + 4f * density, guideLabelPaint)
            }
        }

        // Bottom 5-slot dock guide
        val dockBottom = vh - 190f * density
        val dockH = 68f * density
        val dockRect = RectF(18f * density, dockBottom - dockH, vw - 18f * density, dockBottom)
        val isAuraQuartz = themeId == ShortcutStorage.THEME_AURA_QUARTZ
        val isFloraEterea = themeId == ShortcutStorage.THEME_FLORA_ETEREA
        val isKintsugiLunar = themeId == ShortcutStorage.THEME_KINTSUGI_LUNAR
        val isRelojoariaAstral = themeId == ShortcutStorage.THEME_RELOJOARIA_ASTRAL
        val dockFill = when {
            isAuraQuartz -> guideRoseFillPaint
            isFloraEterea -> guideFloraFillPaint
            isKintsugiLunar -> guideKintsugiFillPaint
            isRelojoariaAstral -> guideAstralFillPaint
            else -> guideFillPaint
        }
        val dockStroke = when {
            isAuraQuartz -> guideLavenderStroke
            isFloraEterea -> guideCoralStroke
            isKintsugiLunar -> guideIvoryStroke
            isRelojoariaAstral -> guideLunarSilverStroke
            else -> guideAmberStroke
        }
        canvas.drawRoundRect(dockRect, 18f * density, 18f * density, dockFill)
        canvas.drawRoundRect(dockRect, 18f * density, 18f * density, dockStroke)
        canvas.drawText(context.getString(R.string.wallpaper_dock_guide), vw * 0.5f, dockRect.centerY() + 4f * density, guideLabelPaint)
    }
}
