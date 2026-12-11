package com.nossouniverso.launcher.ui.views

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Outline
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.os.Build
import android.provider.Settings
import android.text.TextUtils
import android.util.AttributeSet
import android.view.Gravity
import android.view.View
import android.view.ViewOutlineProvider
import android.view.animation.LinearInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import com.nossouniverso.launcher.R
import kotlin.math.PI
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * Custom Holographic Media Deck HUD widget:
 * - Chamfered 45° tactical frame drawn on Canvas (never a generic Android card)
 * - Live harmonic audio spectrum bars that animate only while playback is active
 * - Real MediaSession album art, track/artist, source badge, and vector transport controls
 */
class HudMediaWidgetView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : FrameLayout(context, attrs, defStyleAttr) {

    var panelOpacityPercent: Int = 78
        set(value) {
            field = value.coerceIn(25, 95)
            invalidate()
        }

    var lunaThemeMode: Boolean = false
        set(value) {
            if (field != value) {
                field = value
                applyAccentColors()
                invalidate()
            }
        }

    var mayaThemeMode: Boolean = false
        set(value) {
            if (field != value) {
                field = value
                applyAccentColors()
                invalidate()
            }
        }

    var irisThemeMode: Boolean = false
        set(value) {
            if (field != value) {
                field = value
                applyAccentColors()
                invalidate()
            }
        }

    var hagalelThemeMode: Boolean = false
        set(value) {
            if (field != value) {
                field = value
                applyAccentColors()
                invalidate()
            }
        }

    var auraQuartzThemeMode: Boolean = false
        set(value) {
            if (field != value) {
                field = value
                applyAccentColors()
                invalidate()
            }
        }

    var floraEtereaThemeMode: Boolean = false
        set(value) {
            if (field != value) {
                field = value
                applyAccentColors()
                invalidate()
            }
        }

    var kintsugiLunarThemeMode: Boolean = false
        set(value) {
            if (field != value) {
                field = value
                applyAccentColors()
                invalidate()
            }
        }

    var relojoariaAstralThemeMode: Boolean = false
        set(value) {
            if (field != value) {
                field = value
                applyAccentColors()
                invalidate()
            }
        }

    var customAccentEnabled: Boolean = false
        set(value) {
            if (field != value) {
                field = value
                applyAccentColors()
                invalidate()
            }
        }

    var customPrimaryColor: Int = Color.parseColor("#22D3EE")
        set(value) {
            if (field != value) {
                field = value
                applyAccentColors()
                invalidate()
            }
        }

    var customSecondaryColor: Int = Color.parseColor("#F59E0B")
        set(value) {
            if (field != value) {
                field = value
                applyAccentColors()
                invalidate()
            }
        }

    var glowIntensityPercent: Int = 68
        set(value) {
            field = value.coerceIn(0, 100)
            invalidate()
        }

    var stealthLowPowerMode: Boolean = false
        set(value) {
            if (field != value) {
                field = value
                applyAccentColors()
                syncSpectrumAnimator()
                invalidate()
            }
        }

    var onOpenPlayer: (() -> Unit)? = null
    var onPrevious: (() -> Unit)? = null
    var onPlayPause: (() -> Unit)? = null
    var onNext: (() -> Unit)? = null

    private val density = resources.displayMetrics.density
    private val framePath = Path()
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeJoin = Paint.Join.MITER
    }
    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val bracketPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.SQUARE
    }
    private val eqPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }

    private val artView: ImageView
    private val sourceView: TextView
    private val titleView: TextView
    private val artistView: TextView
    private val btnPrev: HudTransportGlyphView
    private val btnPlayPause: HudTransportGlyphView
    private val btnNext: HudTransportGlyphView

    private var isPlaying: Boolean = false
    private var spectrumPhase: Float = 0f
    private var spectrumAnimator: ValueAnimator? = null

    init {
        setWillNotDraw(false)
        setBackgroundColor(Color.TRANSPARENT)
        val padH = (12f * density).toInt()
        val padV = (9f * density).toInt()
        setPadding(padH, padV, padH, (12f * density).toInt())

        val row = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT)
        }

        val artSize = (42f * density).toInt()
        artView = ImageView(context).apply {
            layoutParams = LinearLayout.LayoutParams(artSize, artSize).apply {
                marginEnd = (10f * density).toInt()
            }
            scaleType = ImageView.ScaleType.CENTER_CROP
            setBackgroundColor(Color.parseColor("#13233A"))
            clipToOutline = true
            outlineProvider = object : ViewOutlineProvider() {
                override fun getOutline(view: View, outline: Outline) {
                    outline.setRoundRect(0, 0, view.width, view.height, 8f * density)
                }
            }
        }

        val infoCol = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f).apply {
                marginEnd = (6f * density).toInt()
            }
        }

        sourceView = TextView(context).apply {
            textSize = 9f
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            letterSpacing = 0.08f
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }

        titleView = TextView(context).apply {
            textSize = 12.5f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.parseColor("#F8FAFC"))
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.MARQUEE
            marqueeRepeatLimit = -1
            isSingleLine = true
        }

        artistView = TextView(context).apply {
            textSize = 10.5f
            setTextColor(Color.parseColor("#94A3B8"))
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }

        infoCol.addView(sourceView)
        infoCol.addView(titleView)
        infoCol.addView(artistView)

        val openClick = OnClickListener { onOpenPlayer?.invoke() }
        artView.setOnClickListener(openClick)
        infoCol.setOnClickListener(openClick)

        val btnSize = (34f * density).toInt()
        btnPrev = HudTransportGlyphView(context, HudTransportGlyphView.GlyphType.PREV).apply {
            layoutParams = LinearLayout.LayoutParams(btnSize, btnSize)
            contentDescription = context.getString(R.string.widget_media_prev_desc)
            setOnClickListener { onPrevious?.invoke() }
        }
        btnPlayPause = HudTransportGlyphView(context, HudTransportGlyphView.GlyphType.PLAY).apply {
            layoutParams = LinearLayout.LayoutParams((38f * density).toInt(), btnSize).apply {
                marginStart = (2f * density).toInt()
                marginEnd = (2f * density).toInt()
            }
            contentDescription = context.getString(R.string.widget_media_play_pause_desc)
            setOnClickListener { onPlayPause?.invoke() }
        }
        btnNext = HudTransportGlyphView(context, HudTransportGlyphView.GlyphType.NEXT).apply {
            layoutParams = LinearLayout.LayoutParams(btnSize, btnSize)
            contentDescription = context.getString(R.string.widget_media_next_desc)
            setOnClickListener { onNext?.invoke() }
        }

        row.addView(artView)
        row.addView(infoCol)
        row.addView(btnPrev)
        row.addView(btnPlayPause)
        row.addView(btnNext)
        addView(row)

        applyAccentColors()
    }

    fun bindMedia(
        title: String,
        artist: String,
        sourceName: String,
        playing: Boolean,
        artwork: Bitmap?,
        appFallbackIcon: Drawable?
    ) {
        sourceView.text = if (playing) "▶ ${sourceName.uppercase()}" else "❚❚ ${sourceName.uppercase()}"
        titleView.text = title.ifBlank { context.getString(R.string.widget_media_active_audio) }
        titleView.isSelected = playing
        artistView.text = artist.ifBlank { sourceName }
        isPlaying = playing
        btnPlayPause.glyphType = if (playing) {
            HudTransportGlyphView.GlyphType.PAUSE
        } else {
            HudTransportGlyphView.GlyphType.PLAY
        }

        if (artwork != null) {
            artView.scaleType = ImageView.ScaleType.CENTER_CROP
            artView.setPadding(0, 0, 0, 0)
            artView.setImageBitmap(artwork)
        } else if (appFallbackIcon != null) {
            artView.scaleType = ImageView.ScaleType.FIT_CENTER
            val p = (6f * density).toInt()
            artView.setPadding(p, p, p, p)
            artView.setImageDrawable(appFallbackIcon)
        } else {
            artView.setImageDrawable(null)
        }

        syncSpectrumAnimator()
        invalidate()
    }

    private fun isReducedMotionEnabled(): Boolean {
        val scale = try {
            Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
        } catch (_: Exception) {
            1f
        }
        val sys = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            !ValueAnimator.areAnimatorsEnabled()
        } else {
            false
        }
        return scale == 0f || sys
    }

    private fun syncSpectrumAnimator() {
        val shouldRun = isAttachedToWindow &&
            visibility == VISIBLE &&
            isPlaying &&
            !stealthLowPowerMode &&
            !isReducedMotionEnabled()
        if (shouldRun) {
            if (spectrumAnimator == null) {
                spectrumAnimator = ValueAnimator.ofFloat(0f, (2.0 * PI).toFloat()).apply {
                    duration = 1400L
                    repeatCount = ValueAnimator.INFINITE
                    interpolator = LinearInterpolator()
                    addUpdateListener { anim ->
                        spectrumPhase = anim.animatedValue as Float
                        invalidate()
                    }
                    start()
                }
            }
        } else {
            spectrumAnimator?.cancel()
            spectrumAnimator = null
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        syncSpectrumAnimator()
    }

    override fun onDetachedFromWindow() {
        spectrumAnimator?.cancel()
        spectrumAnimator = null
        super.onDetachedFromWindow()
    }

    override fun onVisibilityChanged(changedView: View, visibility: Int) {
        super.onVisibilityChanged(changedView, visibility)
        syncSpectrumAnimator()
    }

    private fun primaryAccent(): Int = if (stealthLowPowerMode) {
        StealthVisualPalette.COLOR_STEALTH_CYAN
    } else when {
        customAccentEnabled -> customPrimaryColor
        hagalelThemeMode -> Color.parseColor("#FF6B00")
        auraQuartzThemeMode -> Color.parseColor("#F4A2B8")
        floraEtereaThemeMode -> Color.parseColor("#00F59B")
        kintsugiLunarThemeMode -> Color.parseColor("#E6B85C")
        relojoariaAstralThemeMode -> Color.parseColor("#F2D0A9")
        lunaThemeMode -> Color.parseColor("#00E5FF")
        mayaThemeMode -> Color.parseColor("#F5B942")
        irisThemeMode -> Color.parseColor("#22D3EE")
        else -> Color.parseColor("#22D3EE")
    }

    private fun secondaryAccent(): Int = if (stealthLowPowerMode) {
        StealthVisualPalette.COLOR_STEALTH_AMBER
    } else when {
        customAccentEnabled -> customSecondaryColor
        hagalelThemeMode -> Color.parseColor("#FF2E2E")
        auraQuartzThemeMode -> Color.parseColor("#E0AAFF")
        floraEtereaThemeMode -> Color.parseColor("#FF8A7A")
        kintsugiLunarThemeMode -> Color.parseColor("#F5F2EB")
        relojoariaAstralThemeMode -> Color.parseColor("#D8E2DC")
        lunaThemeMode -> Color.parseColor("#8B5CF6")
        mayaThemeMode -> Color.parseColor("#38BDF8")
        irisThemeMode -> Color.parseColor("#FB923C")
        else -> Color.parseColor("#F59E0B")
    }

    private fun withAlpha(color: Int, alpha: Int): Int {
        return Color.argb(alpha.coerceIn(0, 255), Color.red(color), Color.green(color), Color.blue(color))
    }

    private fun applyAccentColors() {
        val pri = primaryAccent()
        val sec = secondaryAccent()
        sourceView.setTextColor(sec)
        titleView.setTextColor(
            Color.parseColor(
                when {
                    hagalelThemeMode -> "#F4F6F9"
                    auraQuartzThemeMode -> "#FFF0F5"
                    floraEtereaThemeMode -> "#FFF8EE"
                    kintsugiLunarThemeMode -> "#F5F2EB"
                    relojoariaAstralThemeMode -> "#D8E2DC"
                    else -> "#F8FAFC"
                }
            )
        )
        artistView.setTextColor(
            Color.parseColor(
                when {
                    hagalelThemeMode -> "#B0B7C3"
                    auraQuartzThemeMode -> "#DFC4D6"
                    floraEtereaThemeMode -> "#A8C9BA"
                    kintsugiLunarThemeMode -> "#C9B282"
                    relojoariaAstralThemeMode -> "#B5946B"
                    else -> "#94A3B8"
                }
            )
        )
        artView.setBackgroundColor(
            Color.parseColor(
                when {
                    hagalelThemeMode -> "#161922"
                    auraQuartzThemeMode -> "#211325"
                    floraEtereaThemeMode -> "#0B1D17"
                    kintsugiLunarThemeMode -> "#18181D"
                    relojoariaAstralThemeMode -> "#121D3D"
                    else -> "#13233A"
                }
            )
        )
        btnPrev.accentColor = pri
        btnPlayPause.accentColor = sec
        btnNext.accentColor = pri
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 8f || h <= 8f) return

        val pad = 2f * density
        val left = pad
        val top = pad
        val right = w - pad
        val bottom = h - pad
        val cham = min(11f * density, (bottom - top) * 0.25f)

        framePath.reset()
        if (floraEtereaThemeMode) {
            val majorR = min(15f * density, (bottom - top) * 0.42f)
            val minorR = min(7.5f * density, (bottom - top) * 0.22f)
            framePath.moveTo(left + majorR, top)
            framePath.lineTo(right - minorR, top)
            framePath.quadTo(right, top, right, top + minorR)
            framePath.lineTo(right, bottom - majorR)
            framePath.quadTo(right, bottom, right - majorR, bottom)
            framePath.lineTo(left + minorR, bottom)
            framePath.quadTo(left, bottom, left, bottom - minorR)
            framePath.lineTo(left, top + majorR)
            framePath.quadTo(left, top, left + majorR, top)
            framePath.close()
        } else {
            framePath.moveTo(left + cham, top)
            framePath.lineTo(right - cham * 0.45f, top)
            framePath.lineTo(right, top + cham * 0.45f)
            framePath.lineTo(right, bottom - cham)
            framePath.lineTo(right - cham, bottom)
            framePath.lineTo(left + cham * 0.45f, bottom)
            framePath.lineTo(left, bottom - cham * 0.45f)
            framePath.lineTo(left, top + cham)
            framePath.close()
        }

        val pri = primaryAccent()
        val sec = secondaryAccent()
        val baseGlowScale = if (customAccentEnabled) (glowIntensityPercent / 68f).coerceIn(0f, 1.55f) else 1f
        val glowScale = if (stealthLowPowerMode) {
            baseGlowScale * StealthVisualPalette.GLOW_INTENSITY_FACTOR
        } else {
            baseGlowScale
        }
        val fillAlpha = if (hagalelThemeMode || kintsugiLunarThemeMode || relojoariaAstralThemeMode) {
            ((panelOpacityPercent / 100f) * 226f).toInt().coerceIn(145, 240)
        } else {
            ((panelOpacityPercent / 100f) * 208f).toInt().coerceIn(82, 232)
        }
        fillPaint.color = when {
            stealthLowPowerMode -> StealthVisualPalette.COLOR_OLED_BLACK
            hagalelThemeMode -> Color.argb(fillAlpha, 13, 14, 18)
            kintsugiLunarThemeMode -> Color.argb(fillAlpha, 17, 17, 20)
            relojoariaAstralThemeMode -> Color.argb(fillAlpha, 11, 19, 43)
            auraQuartzThemeMode -> Color.argb(fillAlpha, 22, 13, 24)
            floraEtereaThemeMode -> Color.argb(fillAlpha, 7, 20, 16)
            mayaThemeMode -> Color.argb(fillAlpha, 14, 18, 28)
            irisThemeMode -> Color.argb(fillAlpha, 7, 16, 34)
            lunaThemeMode -> Color.argb(fillAlpha, 8, 14, 26)
            else -> Color.argb(fillAlpha, 7, 12, 21)
        }
        canvas.drawPath(framePath, fillPaint)

        if (!hagalelThemeMode && !kintsugiLunarThemeMode && !relojoariaAstralThemeMode) {
            glowPaint.color = withAlpha(pri, (42 * glowScale).toInt().coerceIn(0, 180))
            glowPaint.strokeWidth = 3f * density
            canvas.drawPath(framePath, glowPaint)
        }

        strokePaint.color = withAlpha(
            pri,
            if (hagalelThemeMode || kintsugiLunarThemeMode || relojoariaAstralThemeMode) 225 else StealthVisualPalette.scaleAlpha(195, stealthLowPowerMode)
        )
        strokePaint.strokeWidth = max(1f, (if (hagalelThemeMode) 1.35f else if (kintsugiLunarThemeMode) 1.2f else if (relojoariaAstralThemeMode) 1.05f else 1.15f) * density)
        canvas.drawPath(framePath, strokePaint)

        if (kintsugiLunarThemeMode && !stealthLowPowerMode) {
            bracketPaint.color = Color.argb(205, 245, 242, 235)
            bracketPaint.strokeWidth = 1.05f * density
            canvas.drawLine(left + cham, top, left, top + cham, bracketPaint)
            canvas.drawLine(right, bottom - cham, right - cham, bottom, bracketPaint)
        } else if (relojoariaAstralThemeMode && !stealthLowPowerMode) {
            bracketPaint.color = Color.argb(205, 216, 226, 220)
            bracketPaint.strokeWidth = 0.9f * density
            canvas.drawLine(left + cham, top, left, top + cham, bracketPaint)
            canvas.drawLine(right, bottom - cham, right - cham, bottom, bracketPaint)
            canvas.drawLine(right - 14f * density, top + 1.5f * density, right - 14f * density, top + 4.5f * density, bracketPaint)
            canvas.drawLine(left + 14f * density, bottom - 4.5f * density, left + 14f * density, bottom - 1.5f * density, bracketPaint)
        }

        bracketPaint.color = withAlpha(
            sec,
            if (hagalelThemeMode || kintsugiLunarThemeMode || relojoariaAstralThemeMode) 228 else StealthVisualPalette.scaleAlpha(225, stealthLowPowerMode)
        )
        bracketPaint.strokeWidth = max(1.4f, 1.6f * density)
        canvas.drawLine(left + cham * 0.9f, top + 0.5f * density, left + cham * 2.4f, top + 0.5f * density, bracketPaint)
        canvas.drawLine(right - cham * 2.4f, bottom - 0.5f * density, right - cham * 0.9f, bottom - 0.5f * density, bracketPaint)

        // Harmonic spectrum strip along bottom edge
        val eqLeft = left + 14f * density
        val eqRight = right - 14f * density
        val barCount = 24
        val gap = 2.5f * density
        val barW = ((eqRight - eqLeft) - gap * (barCount - 1)) / barCount
        val baseY = bottom - 3.5f * density
        if (barW > 1f) {
            for (i in 0 until barCount) {
                val x = eqLeft + i * (barW + gap)
                val barH = if (isPlaying && !stealthLowPowerMode) {
                    val wave = 0.5f + 0.5f * sin(spectrumPhase + i * 0.65f)
                    (1.5f + wave * 3.8f) * density
                } else {
                    1.5f * density
                }
                eqPaint.color = if (isPlaying && !stealthLowPowerMode) {
                    if (i % 5 == 0) withAlpha(sec, 210) else withAlpha(pri, 185)
                } else {
                    withAlpha(pri, if (stealthLowPowerMode) 40 else 52)
                }
                canvas.drawRect(x, baseY - barH, x + barW, baseY, eqPaint)
            }
        }
    }

    private class HudTransportGlyphView(
        context: Context,
        type: GlyphType
    ) : View(context) {

        enum class GlyphType { PREV, PLAY, PAUSE, NEXT }

        var glyphType: GlyphType = type
            set(value) {
                if (field != value) {
                    field = value
                    invalidate()
                }
            }

        var accentColor: Int = Color.parseColor("#22D3EE")
            set(value) {
                field = value
                invalidate()
            }

        private val density = resources.displayMetrics.density
        private val path = Path()
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }

        init {
            isClickable = true
            isFocusable = true
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val cx = width * 0.5f
            val cy = height * 0.5f
            val r = min(width, height) * 0.36f

            if (glyphType == GlyphType.PLAY || glyphType == GlyphType.PAUSE) {
                ringPaint.color = Color.argb(145, Color.red(accentColor), Color.green(accentColor), Color.blue(accentColor))
                ringPaint.strokeWidth = 1.2f * density
                canvas.drawCircle(cx, cy, r * 1.15f, ringPaint)
            }

            paint.color = accentColor
            when (glyphType) {
                GlyphType.PLAY -> {
                    path.reset()
                    val s = r * 0.65f
                    path.moveTo(cx - s * 0.45f, cy - s * 0.78f)
                    path.lineTo(cx + s * 0.85f, cy)
                    path.lineTo(cx - s * 0.45f, cy + s * 0.78f)
                    path.close()
                    canvas.drawPath(path, paint)
                }
                GlyphType.PAUSE -> {
                    val barW = r * 0.28f
                    val halfH = r * 0.55f
                    val gap = r * 0.22f
                    canvas.drawRect(cx - gap - barW, cy - halfH, cx - gap, cy + halfH, paint)
                    canvas.drawRect(cx + gap, cy - halfH, cx + gap + barW, cy + halfH, paint)
                }
                GlyphType.PREV -> {
                    val s = r * 0.55f
                    canvas.drawRect(cx - s * 0.85f, cy - s * 0.65f, cx - s * 0.52f, cy + s * 0.65f, paint)
                    path.reset()
                    path.moveTo(cx + s * 0.75f, cy - s * 0.70f)
                    path.lineTo(cx - s * 0.35f, cy)
                    path.lineTo(cx + s * 0.75f, cy + s * 0.70f)
                    path.close()
                    canvas.drawPath(path, paint)
                }
                GlyphType.NEXT -> {
                    val s = r * 0.55f
                    canvas.drawRect(cx + s * 0.52f, cy - s * 0.65f, cx + s * 0.85f, cy + s * 0.65f, paint)
                    path.reset()
                    path.moveTo(cx - s * 0.75f, cy - s * 0.70f)
                    path.lineTo(cx + s * 0.35f, cy)
                    path.lineTo(cx - s * 0.75f, cy + s * 0.70f)
                    path.close()
                    canvas.drawPath(path, paint)
                }
            }
        }
    }
}
