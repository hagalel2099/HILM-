package com.nossouniverso.launcher.ui.views

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.os.Build
import android.provider.Settings
import android.util.AttributeSet
import android.view.Choreographer
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.nossouniverso.launcher.model.CoreSkinSpec
import java.util.Locale
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * Self-contained holographic HUD stage for IRIUNAYA entity core skins (Íris, Luna, Maya).
 * Renders a deep-space backdrop, subtle holographic grid, static starfield, cybernetic frame,
 * top-left HILM emblem, interactive top-right entity selector, live voice waveform & tagline panel,
 * contextual greeting box, and base projection emitter rings synchronized with [HilmCoreView].
 *
 * Kept strictly [View.GONE] for Amore Holográfica, non-entity skins, or when disabled in settings.
 */
class IriunayaHudOverlayView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private data class EntityOption(
        val key: String,
        val label: String,
        val skinId: String
    )

    private data class StarSeed(
        val xNorm: Float,
        val yNorm: Float,
        val radiusDp: Float,
        val baseAlpha: Int,
        val isAmber: Boolean,
        val twinklePhase: Float,
        val twinkleFreq: Float
    )

    private val entities = arrayOf(
        EntityOption(KEY_HAGALEL, "HAGALEL", SKIN_ID_HAGALEL),
        EntityOption(KEY_LUNA, "LUNA", SKIN_ID_LUNA),
        EntityOption(KEY_IRIS, "ÍRIS", SKIN_ID_IRIS),
        EntityOption(KEY_MAYA, "MAYA", SKIN_ID_MAYA)
    )

    private val starfield = Array(STAR_COUNT) { i ->
        val fx = ((i * 0.6180339887f) % 1f)
        val fy = (((i * 0.3819660113f) + (i % 7) * 0.053f) % 1f)
        StarSeed(
            xNorm = 0.04f + fx * 0.92f,
            yNorm = 0.04f + fy * 0.88f,
            radiusDp = 0.55f + (i % 4) * 0.34f,
            baseAlpha = 48 + (i % 5) * 30,
            isAmber = i % 11 == 0,
            twinklePhase = (i * 0.71f) % (2f * PI.toFloat()),
            twinkleFreq = 0.8f + (i % 5) * 0.25f
        )
    }

    private val density = resources.displayMetrics.density
    private val touchSlopSq = ViewConfiguration.get(context).scaledTouchSlop.let { it * it }.toFloat()

    // WindowInsets (compensated against parent padding so we never double-pad)
    private var rawInsetLeft = 0f
    private var rawInsetTop = 0f
    private var rawInsetRight = 0f
    private var rawInsetBottom = 0f

    // Pre-allocated geometry & paths (zero allocations inside onDraw)
    private val safeRect = RectF()
    private val logoBoxRect = RectF()
    private val menuBoxRect = RectF()
    private val waveBoxRect = RectF()
    private val greetingBoxRect = RectF()
    private val emitterOvalRect = RectF()
    private val orbitalRingRect = RectF()
    private val entityHitRects = Array(entities.size) { RectF() }
    private val framePath = Path()
    private val menuBoxPath = Path()
    private val waveBoxPath = Path()
    private val greetingBoxPath = Path()
    private val shaderMatrix = Matrix()

    // Pre-allocated paints
    private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val emitterBloomPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(25, 28, 128, 214)
        style = Paint.Style.STROKE
        strokeWidth = max(1f, 0.9f * density)
    }
    private val starPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val panelFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(176, 3, 10, 22)
        style = Paint.Style.FILL
    }
    private val panelStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(195, 0, 216, 255)
        style = Paint.Style.STROKE
        strokeJoin = Paint.Join.MITER
    }
    private val panelGlowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(46, 0, 216, 255)
        style = Paint.Style.STROKE
        strokeJoin = Paint.Join.MITER
    }
    private val accentStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val accentFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val dashedRingPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        pathEffect = DashPathEffect(floatArrayOf(9f * density, 6f * density), 0f)
    }
    private val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        letterSpacing = 0.14f
    }
    private val subTitlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.create(Typeface.MONOSPACE, Typeface.NORMAL)
        letterSpacing = 0.08f
    }
    private val menuTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        letterSpacing = 0.07f
    }
    private val greetingTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
        color = COLOR_TEXT_SOFT
    }
    private val taglinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.ITALIC)
        color = COLOR_TEXT_LIGHT
    }

    // Shaders rebuilt only on size/emitter change
    private var backdropShader: LinearGradient? = null
    private var centerAmbientShader: RadialGradient? = null
    private var emitterBloomShader: RadialGradient? = null
    private var cachedBgW = 0
    private var cachedBgH = 0

    // State
    private var activeSkinId: String = ""
    private var activeEntityKey: String = ""
    private var activeEntityDisplay: String = ""
    private var activeTagline: String = ""
    private var activeGreeting: String = ""
    private var voiceStatusOverride: String? = null
    private val greetingLines = ArrayList<String>(4)
    private var availableSkinIds: Set<String> = DEFAULT_AVAILABLE_ENTITY_SKINS
    private var isInteractiveSelectorEnabled: Boolean = true

    // Synced core geometry
    private var syncedCoreCenterX: Float = 0f
    private var syncedCoreBottomY: Float = 0f
    private var syncedCoreWidth: Float = 0f
    private var hasSyncedCoreBounds: Boolean = false

    // Voice & Animation loop
    private var targetVoiceAmp: Float = 0f
    private var smoothedVoiceAmp: Float = 0f
    private var isHostResumed: Boolean = true
    private var isLoopRunning: Boolean = false
    private var lastFrameMs: Double = -1.0
    private var animTimeSec: Float = 0f
    private var compactUiScale: Float = 1f

    // Touch state
    private var pressedEntityIndex: Int = -1
    private var touchDownX: Float = 0f
    private var touchDownY: Float = 0f

    var stealthLowPowerMode: Boolean = false
        set(value) {
            if (field != value) {
                field = value
                syncAnimationLoop()
                invalidate()
            }
        }

    var onEntitySelected: ((skinId: String) -> Unit)? = null

    private val frameCallback = object : Choreographer.FrameCallback {
        override fun doFrame(frameTimeNanos: Long) {
            if (!isLoopRunning) return
            val nowMs = frameTimeNanos / 1_000_000.0
            if (lastFrameMs >= 0.0) {
                val deltaSec = ((nowMs - lastFrameMs).coerceIn(0.0, 90.0) / 1000.0).toFloat()
                animTimeSec = (animTimeSec + deltaSec) % 3600f
                val alpha = (deltaSec * 12f).coerceIn(0.08f, 0.55f)
                smoothedVoiceAmp += (targetVoiceAmp - smoothedVoiceAmp) * alpha
                if (smoothedVoiceAmp < 0.002f && targetVoiceAmp <= 0f) {
                    smoothedVoiceAmp = 0f
                }
            }
            lastFrameMs = nowMs
            invalidate()
            Choreographer.getInstance().postFrameCallback(this)
        }
    }

    init {
        setBackgroundColor(Color.TRANSPARENT)
        isClickable = false
        isFocusable = false
        ViewCompat.setOnApplyWindowInsetsListener(this) { _, insets ->
            val bars = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
            )
            rawInsetLeft = bars.left.toFloat()
            rawInsetTop = bars.top.toFloat()
            rawInsetRight = bars.right.toFloat()
            rawInsetBottom = bars.bottom.toFloat()
            recomputeLayoutGeometry()
            invalidate()
            insets
        }
    }

    fun setInteractiveSelectorEnabled(enabled: Boolean) {
        if (isInteractiveSelectorEnabled != enabled) {
            isInteractiveSelectorEnabled = enabled
            invalidate()
        }
    }

    fun setAvailableEntitySkins(skinIds: Set<String>) {
        availableSkinIds = if (skinIds.isEmpty()) {
            DEFAULT_AVAILABLE_ENTITY_SKINS
        } else {
            skinIds.map { it.trim().lowercase(Locale.US) }.toSet()
        }
        invalidate()
    }

    fun updateActiveSkin(spec: CoreSkinSpec?, entityHudEnabled: Boolean) {
        val shouldShow = spec != null && spec.hasIriunayaEntityHud && entityHudEnabled
        if (!shouldShow || spec == null) {
            if (visibility != GONE) {
                visibility = GONE
            }
            activeSkinId = ""
            activeEntityKey = ""
            syncAnimationLoop()
            invalidate()
            return
        }

        val cleanId = spec.skinId.trim().lowercase(Locale.US)
        val nextKey = when (cleanId) {
            SKIN_ID_HAGALEL -> KEY_HAGALEL
            SKIN_ID_IRIS -> KEY_IRIS
            SKIN_ID_LUNA -> KEY_LUNA
            SKIN_ID_MAYA -> KEY_MAYA
            else -> when {
                spec.displayName.contains("hagalel", ignoreCase = true) -> KEY_HAGALEL
                spec.displayName.contains("íris", ignoreCase = true) ||
                    spec.displayName.contains("iris", ignoreCase = true) -> KEY_IRIS
                spec.displayName.contains("luna", ignoreCase = true) -> KEY_LUNA
                else -> KEY_MAYA
            }
        }
        val nextDisplay = when (nextKey) {
            KEY_HAGALEL -> "HAGALEL"
            KEY_IRIS -> "ÍRIS"
            KEY_LUNA -> "LUNA"
            else -> "MAYA"
        }
        val nextTagline = spec.hudTagline.trim().ifEmpty {
            when (nextKey) {
                KEY_HAGALEL -> "Canal tático ativo. ⚡"
                KEY_IRIS -> "Sempre com você. ♡"
                KEY_LUNA -> "Em sintonia. ♡"
                else -> "Sempre aqui. ♡"
            }
        }
        val nextGreeting = when (nextKey) {
            KEY_HAGALEL -> "Núcleo IRIUNAYA online... Qual é a próxima diretriz?"
            KEY_MAYA -> "Olá, viajante... O que vamos explorar hoje?"
            KEY_LUNA -> "Sob a luz lunar... Qual mistério vamos desvendar?"
            else -> "Luz e prisma... Como posso ajudar hoje?"
        }

        val changed = activeSkinId != cleanId ||
            activeEntityKey != nextKey ||
            activeTagline != nextTagline

        activeSkinId = cleanId
        activeEntityKey = nextKey
        activeEntityDisplay = nextDisplay
        activeTagline = nextTagline
        activeGreeting = nextGreeting

        if (visibility != VISIBLE) {
            visibility = VISIBLE
        }
        if (changed) {
            recomputeLayoutGeometry()
        }
        syncAnimationLoop()
        invalidate()
    }

    fun setVoiceStatusText(text: String?) {
        val clean = text?.trim()?.takeIf { it.isNotEmpty() }
        if (voiceStatusOverride == clean) return
        voiceStatusOverride = clean
        recomputeGreetingBoxGeometry()
        invalidate()
    }

    fun setVoiceAmplitude(amplitude: Float) {
        val clean = amplitude.coerceIn(0f, 1f)
        if (targetVoiceAmp != clean) {
            targetVoiceAmp = clean
            if (isReducedMotionEnabled() || stealthLowPowerMode || !isLoopRunning) {
                smoothedVoiceAmp = if (isReducedMotionEnabled() || stealthLowPowerMode) 0f else clean
            }
            if (visibility == VISIBLE) {
                invalidate()
            }
        }
    }

    fun syncCoreBounds(coreCenterX: Float, coreBottomY: Float, coreWidth: Float) {
        if (coreWidth <= 0f) return
        val changed = !hasSyncedCoreBounds ||
            kotlin.math.abs(syncedCoreCenterX - coreCenterX) > 0.5f ||
            kotlin.math.abs(syncedCoreBottomY - coreBottomY) > 0.5f ||
            kotlin.math.abs(syncedCoreWidth - coreWidth) > 0.5f
        if (changed) {
            syncedCoreCenterX = coreCenterX
            syncedCoreBottomY = coreBottomY
            syncedCoreWidth = coreWidth
            hasSyncedCoreBounds = true
            if (visibility == VISIBLE) {
                invalidate()
            }
        }
    }

    fun setHostResumed(resumed: Boolean) {
        isHostResumed = resumed
        syncAnimationLoop()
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

    private fun shouldRunLoop(): Boolean {
        return isHostResumed &&
            !stealthLowPowerMode &&
            isAttachedToWindow &&
            windowVisibility == VISIBLE &&
            visibility == VISIBLE &&
            isShown &&
            !isReducedMotionEnabled()
    }

    private fun syncAnimationLoop() {
        if (shouldRunLoop()) {
            if (!isLoopRunning) {
                isLoopRunning = true
                lastFrameMs = -1.0
                Choreographer.getInstance().postFrameCallback(frameCallback)
            }
        } else {
            if (isLoopRunning) {
                isLoopRunning = false
                lastFrameMs = -1.0
                Choreographer.getInstance().removeFrameCallback(frameCallback)
            }
            if (isAttachedToWindow && visibility == VISIBLE) {
                invalidate()
            }
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        ViewCompat.requestApplyInsets(this)
        syncAnimationLoop()
    }

    override fun onDetachedFromWindow() {
        if (isLoopRunning) {
            isLoopRunning = false
            lastFrameMs = -1.0
            Choreographer.getInstance().removeFrameCallback(frameCallback)
        }
        super.onDetachedFromWindow()
    }

    override fun onVisibilityChanged(changedView: View, visibility: Int) {
        super.onVisibilityChanged(changedView, visibility)
        syncAnimationLoop()
    }

    override fun onWindowVisibilityChanged(visibility: Int) {
        super.onWindowVisibilityChanged(visibility)
        syncAnimationLoop()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        rebuildBackgroundShaders(w, h)
        recomputeLayoutGeometry()
    }

    private fun rebuildBackgroundShaders(w: Int, h: Int) {
        if (w <= 0 || h <= 0) return
        if (cachedBgW == w && cachedBgH == h && backdropShader != null) return
        cachedBgW = w
        cachedBgH = h

        backdropShader = LinearGradient(
            0f,
            0f,
            0f,
            h.toFloat(),
            intArrayOf(
                Color.parseColor("#02050B"),
                Color.parseColor("#030814"),
                Color.parseColor("#061224")
            ),
            floatArrayOf(0f, 0.54f, 1f),
            Shader.TileMode.CLAMP
        )

        centerAmbientShader = RadialGradient(
            w * 0.5f,
            h * 0.46f,
            max(w, h) * 0.58f,
            intArrayOf(
                Color.argb(40, 0, 118, 212),
                Color.argb(18, 6, 18, 36),
                Color.TRANSPARENT
            ),
            floatArrayOf(0f, 0.55f, 1f),
            Shader.TileMode.CLAMP
        )

        emitterBloomShader = RadialGradient(
            0f,
            0f,
            100f,
            intArrayOf(
                Color.argb(135, 0, 216, 255),
                Color.argb(54, 0, 148, 255),
                Color.TRANSPARENT
            ),
            floatArrayOf(0f, 0.48f, 1f),
            Shader.TileMode.CLAMP
        )
    }

    private fun recomputeLayoutGeometry() {
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        val parentView = parent as? View
        val extraLeft = max(0f, rawInsetLeft - (parentView?.paddingLeft ?: 0))
        val extraTop = max(0f, rawInsetTop - (parentView?.paddingTop ?: 0))
        val extraRight = max(0f, rawInsetRight - (parentView?.paddingRight ?: 0))
        val extraBottom = max(0f, rawInsetBottom - (parentView?.paddingBottom ?: 0))

        val isCompactStage = h < 410f * density
        compactUiScale = if (isCompactStage) (h / (410f * density)).coerceIn(0.68f, 0.90f) else 1f
        val sc = compactUiScale
        val pad = (if (isCompactStage) 8f else 11f) * density

        safeRect.set(
            extraLeft + pad,
            extraTop + pad,
            w - extraRight - pad,
            h - extraBottom - pad
        )
        if (safeRect.width() < 40f || safeRect.height() < 40f) return

        val chamferOuter = 13f * density * sc
        buildOctagonPath(framePath, safeRect, chamferOuter)

        val innerPad = 10f * density * sc
        val safeW = safeRect.width()

        // 1. Top-left orbital HILM emblem + label bounds
        val logoH = 38f * density * sc
        val logoW = min(safeW * 0.44f, 152f * density * sc)
        logoBoxRect.set(
            safeRect.left + innerPad,
            safeRect.top + innerPad * 0.85f,
            safeRect.left + innerPad + logoW,
            safeRect.top + innerPad * 0.85f + logoH
        )

        // 2. Top-right interactive entity selector octagonal box
        val menuW = min(safeW * 0.34f, 108f * density * sc)
        val rowH = (if (isCompactStage) 15.5f else 18.5f) * density
        val menuPadV = 6f * density * sc
        val menuH = menuPadV * 2f + rowH * entities.size
        menuBoxRect.set(
            safeRect.right - innerPad - menuW,
            safeRect.top + innerPad * 0.85f,
            safeRect.right - innerPad,
            safeRect.top + innerPad * 0.85f + menuH
        )
        buildOctagonPath(menuBoxPath, menuBoxRect, 8f * density * sc)

        val rowTouchPad = 4f * density
        for (i in entities.indices) {
            val rTop = menuBoxRect.top + menuPadV + i * rowH
            entityHitRects[i].set(
                menuBoxRect.left - rowTouchPad,
                rTop - 1f * density,
                menuBoxRect.right + rowTouchPad,
                rTop + rowH + 1f * density
            )
        }

        // 3. Left-side audio waveform & tagline octagonal box
        val leftBoxW = min(safeW * (if (isCompactStage) 0.30f else 0.34f), 124f * density * sc)
        val leftBoxH = (if (isCompactStage) 64f else 78f) * density * sc
        val leftBoxTop = logoBoxRect.bottom + 8f * density * sc
        waveBoxRect.set(
            safeRect.left + innerPad,
            leftBoxTop,
            safeRect.left + innerPad + leftBoxW,
            leftBoxTop + leftBoxH
        )
        buildOctagonPath(waveBoxPath, waveBoxRect, 8f * density * sc)

        // 4. Right-side contextual greeting octagonal box
        recomputeGreetingBoxGeometry()
    }

    private fun recomputeGreetingBoxGeometry() {
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f || safeRect.width() < 40f || menuBoxRect.isEmpty) return

        val isCompactStage = h < 410f * density
        val sc = compactUiScale
        val innerPad = 10f * density * sc
        val safeW = safeRect.width()
        val displayGreeting = voiceStatusOverride ?: activeGreeting

        val rightBoxW = min(safeW * (if (isCompactStage) 0.31f else 0.35f), 132f * density * sc)
        greetingTextPaint.textSize = (if (isCompactStage) 8.4f else 9.6f) * density
        wrapTextIntoLines(
            text = displayGreeting,
            paint = greetingTextPaint,
            maxWidth = max(20f, rightBoxW - 14f * density * sc),
            outLines = greetingLines
        )
        val lineH = greetingTextPaint.fontSpacing
        val rightBoxPadV = 8f * density * sc
        val rightBoxH = max(
            (if (isCompactStage) 42f else 54f) * density * sc,
            rightBoxPadV * 2f + max(1, greetingLines.size) * lineH + 2f * density
        )
        val rightBoxTop = menuBoxRect.bottom + 8f * density * sc
        greetingBoxRect.set(
            safeRect.right - innerPad - rightBoxW,
            rightBoxTop,
            safeRect.right - innerPad,
            rightBoxTop + rightBoxH
        )
        buildOctagonPath(greetingBoxPath, greetingBoxRect, 8f * density * sc)
    }

    private fun buildOctagonPath(outPath: Path, rect: RectF, chamfer: Float) {
        val c = min(chamfer, min(rect.width(), rect.height()) * 0.42f).coerceAtLeast(1f)
        outPath.reset()
        outPath.moveTo(rect.left + c, rect.top)
        outPath.lineTo(rect.right - c, rect.top)
        outPath.lineTo(rect.right, rect.top + c)
        outPath.lineTo(rect.right, rect.bottom - c)
        outPath.lineTo(rect.right - c, rect.bottom)
        outPath.lineTo(rect.left + c, rect.bottom)
        outPath.lineTo(rect.left, rect.bottom - c)
        outPath.lineTo(rect.left, rect.top + c)
        outPath.close()
    }

    private fun wrapTextIntoLines(
        text: String,
        paint: Paint,
        maxWidth: Float,
        outLines: MutableList<String>
    ) {
        outLines.clear()
        if (text.isBlank()) return
        val words = text.split(' ')
        val sb = StringBuilder(text.length)
        for (word in words) {
            if (word.isEmpty()) continue
            val candidate = if (sb.isEmpty()) word else "$sb $word"
            if (paint.measureText(candidate) <= maxWidth || sb.isEmpty()) {
                sb.clear()
                sb.append(candidate)
            } else {
                outLines.add(sb.toString())
                sb.clear()
                sb.append(word)
            }
        }
        if (sb.isNotEmpty()) {
            outLines.add(sb.toString())
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (visibility != VISIBLE || !isInteractiveSelectorEnabled) return false

        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                val idx = findHitEntityIndex(event.x, event.y)
                if (idx >= 0) {
                    pressedEntityIndex = idx
                    touchDownX = event.x
                    touchDownY = event.y
                    return true
                }
                pressedEntityIndex = -1
                return false
            }
            MotionEvent.ACTION_MOVE -> {
                if (pressedEntityIndex < 0) return false
                val dx = event.x - touchDownX
                val dy = event.y - touchDownY
                if (dx * dx + dy * dy > touchSlopSq) {
                    pressedEntityIndex = -1
                }
                return true
            }
            MotionEvent.ACTION_UP -> {
                val idx = pressedEntityIndex
                pressedEntityIndex = -1
                if (idx < 0) return false
                val dx = event.x - touchDownX
                val dy = event.y - touchDownY
                if (dx * dx + dy * dy <= touchSlopSq && findHitEntityIndex(event.x, event.y) == idx) {
                    val option = entities[idx]
                    if (option.skinId in availableSkinIds) {
                        performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
                        onEntitySelected?.invoke(option.skinId)
                    }
                }
                return true
            }
            MotionEvent.ACTION_CANCEL -> {
                pressedEntityIndex = -1
                return false
            }
            else -> return pressedEntityIndex >= 0
        }
    }

    private fun findHitEntityIndex(x: Float, y: Float): Int {
        for (i in entities.indices) {
            if (entityHitRects[i].contains(x, y) && entities[i].skinId in availableSkinIds) {
                return i
            }
        }
        return -1
    }

    override fun onDraw(canvas: Canvas) {
        if (visibility != VISIBLE) return
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        val staticFrame = stealthLowPowerMode || isReducedMotionEnabled()
        val voiceAmp = if (staticFrame) 0f else smoothedVoiceAmp.coerceIn(0f, 1f)
        val t = if (staticFrame) 0f else animTimeSec
        val sc = compactUiScale

        // 1. Self-contained deep-space gradient backdrop
        bgPaint.shader = backdropShader
        canvas.drawRect(0f, 0f, w, h, bgPaint)
        bgPaint.shader = centerAmbientShader
        canvas.drawRect(0f, 0f, w, h, bgPaint)
        bgPaint.shader = null

        // 2. Subtle dark-blue holographic grid (alpha ~25)
        drawHoloGrid(canvas, w, h)

        // 3. Pre-allocated static starfield microparticles
        drawStarfield(canvas, w, h, t, staticFrame)

        // 4. Outer cybernetic frame
        drawOuterCyberFrame(canvas, sc)

        // 5. Synchronized base projection emitter disc (aligned under portrait)
        drawBaseEmitterDisc(canvas, w, h, t, voiceAmp, staticFrame)

        // 6. Top-left orbital HILM emblem & NÚCLEO IRIUNAYA header
        drawTopLeftBrand(canvas, t, sc, staticFrame)

        // 7. Top-right interactive octagonal entity selector
        drawTopRightEntityMenu(canvas, sc)

        // 8. Left-side octagonal voice waveform & tagline panel
        drawLeftWaveformPanel(canvas, t, voiceAmp, sc, staticFrame)

        // 9. Right-side octagonal contextual greeting panel
        drawRightGreetingPanel(canvas, sc)
    }

    private fun drawHoloGrid(canvas: Canvas, w: Float, h: Float) {
        val step = 28f * density
        gridPaint.color = if (stealthLowPowerMode) {
            withAlpha(StealthVisualPalette.COLOR_STEALTH_CYAN, StealthVisualPalette.scaleAlpha(20, true))
        } else {
            Color.argb(25, 24, 138, 224)
        }
        var x = (w % step) * 0.5f
        while (x < w) {
            canvas.drawLine(x, 0f, x, h, gridPaint)
            x += step
        }
        var y = (h % step) * 0.5f
        while (y < h) {
            canvas.drawLine(0f, y, w, y, gridPaint)
            y += step
        }
    }

    private fun drawStarfield(
        canvas: Canvas,
        w: Float,
        h: Float,
        t: Float,
        staticFrame: Boolean
    ) {
        for (i in starfield.indices) {
            val s = starfield[i]
            val shimmer = if (staticFrame) 0.85f else 0.65f + 0.35f * sin(t * s.twinkleFreq + s.twinklePhase)
            val alpha = StealthVisualPalette.scaleAlpha((s.baseAlpha * shimmer).toInt(), stealthLowPowerMode)
                .coerceIn(12, 220)
            starPaint.color = if (stealthLowPowerMode) {
                Color.argb(alpha, 150, 232, 255)
            } else if (s.isAmber) {
                Color.argb(alpha, 255, 184, 96)
            } else {
                Color.argb(alpha, 198, 238, 255)
            }
            canvas.drawCircle(s.xNorm * w, s.yNorm * h, s.radiusDp * density, starPaint)
        }
    }

    private fun drawOuterCyberFrame(canvas: Canvas, sc: Float) {
        if (safeRect.isEmpty) return
        val cyan = effectiveCyan()
        val amber = effectiveAmber()

        // Outer soft glow + crisp cybernetic frame
        panelGlowPaint.color = withAlpha(cyan, if (stealthLowPowerMode) 22 else 46)
        panelGlowPaint.strokeWidth = 3.2f * density * sc
        canvas.drawPath(framePath, panelGlowPaint)

        panelStrokePaint.color = withAlpha(cyan, if (stealthLowPowerMode) 110 else 175)
        panelStrokePaint.strokeWidth = 1.15f * density * sc
        canvas.drawPath(framePath, panelStrokePaint)

        // Corner amber tactical bracket ticks
        val inset = 4f * density * sc
        val tick = 14f * density * sc
        accentStrokePaint.color = withAlpha(amber, if (stealthLowPowerMode) 110 else 210)
        accentStrokePaint.strokeWidth = 1.6f * density * sc

        // Top-left & Top-right subtle horizontal ticks
        val topY = safeRect.top + inset
        val leftX = safeRect.left + inset + 12f * density * sc
        val rightX = safeRect.right - inset - 12f * density * sc
        canvas.drawLine(leftX, topY, leftX + tick, topY, accentStrokePaint)
        canvas.drawLine(rightX - tick, topY, rightX, topY, accentStrokePaint)

        // Bottom-left & Bottom-right subtle horizontal ticks
        val botY = safeRect.bottom - inset
        canvas.drawLine(leftX, botY, leftX + tick, botY, accentStrokePaint)
        canvas.drawLine(rightX - tick, botY, rightX, botY, accentStrokePaint)
    }

    private fun drawBaseEmitterDisc(
        canvas: Canvas,
        w: Float,
        h: Float,
        t: Float,
        voiceAmp: Float,
        staticFrame: Boolean
    ) {
        val cx = if (hasSyncedCoreBounds) syncedCoreCenterX else w * 0.5f
        val baseY = if (hasSyncedCoreBounds) syncedCoreBottomY else h * 0.62f
        val baseW = if (hasSyncedCoreBounds && syncedCoreWidth > 1f) syncedCoreWidth else min(w, h) * 0.56f

        val cyan = effectiveCyan()
        val amber = effectiveAmber()
        val pulse = if (staticFrame) 0.5f else 0.5f + 0.5f * sin(t * 2.1f)
        val maxHalfW = max(24f, safeRect.width() * 0.46f)
        val rx = min(maxHalfW, baseW * (0.45f + 0.03f * pulse + 0.06f * voiceAmp))
        val ry = max(6f * density, rx * 0.22f)
        val discCy = (baseY - ry * 0.14f).coerceIn(safeRect.top + ry, safeRect.bottom - ry * 0.35f)

        // Radial glow disc anchored under the hologram
        val bloom = emitterBloomShader
        if (bloom != null) {
            shaderMatrix.setScale(rx / 100f * 1.24f, ry / 100f * 1.35f)
            shaderMatrix.postTranslate(cx, discCy)
            bloom.setLocalMatrix(shaderMatrix)
            emitterBloomPaint.shader = bloom
            emitterBloomPaint.alpha = StealthVisualPalette.scaleAlpha(
                (125 + 45 * pulse + 75 * voiceAmp).toInt().coerceIn(40, 235),
                stealthLowPowerMode
            )
            emitterOvalRect.set(cx - rx * 1.24f, discCy - ry * 1.35f, cx + rx * 1.24f, discCy + ry * 1.35f)
            canvas.drawOval(emitterOvalRect, emitterBloomPaint)
            emitterBloomPaint.shader = null
        }

        // Outer emitter ring
        accentStrokePaint.color = withAlpha(
            cyan,
            StealthVisualPalette.scaleAlpha((120 + 40 * pulse + 75 * voiceAmp).toInt().coerceIn(40, 230), stealthLowPowerMode)
        )
        accentStrokePaint.strokeWidth = 1.4f * density
        emitterOvalRect.set(cx - rx, discCy - ry, cx + rx, discCy + ry)
        canvas.drawOval(emitterOvalRect, accentStrokePaint)

        // Segmented dashed orbital ring
        dashedRingPaint.color = withAlpha(
            cyan,
            StealthVisualPalette.scaleAlpha((165 + 60 * voiceAmp).toInt().coerceIn(50, 240), stealthLowPowerMode)
        )
        dashedRingPaint.strokeWidth = 1.7f * density
        val midRx = rx * 0.78f
        val midRy = ry * 0.78f
        emitterOvalRect.set(cx - midRx, discCy - midRy, cx + midRx, discCy + midRy)
        canvas.save()
        if (!staticFrame) {
            canvas.rotate(sin(t * 0.45f) * 4f, cx, discCy)
        }
        canvas.drawOval(emitterOvalRect, dashedRingPaint)
        canvas.restore()

        // Inner bright anchor ring + amber accent nodes on left/right
        accentStrokePaint.color = withAlpha(
            Color.WHITE,
            StealthVisualPalette.scaleAlpha((140 + 85 * voiceAmp).toInt().coerceIn(55, 245), stealthLowPowerMode)
        )
        accentStrokePaint.strokeWidth = 1.2f * density
        val innerRx = rx * 0.50f
        val innerRy = ry * 0.50f
        emitterOvalRect.set(cx - innerRx, discCy - innerRy, cx + innerRx, discCy + innerRy)
        canvas.drawOval(emitterOvalRect, accentStrokePaint)

        val nodeR = (2.1f + 0.9f * voiceAmp) * density
        accentFillPaint.color = withAlpha(amber, StealthVisualPalette.scaleAlpha(215, stealthLowPowerMode))
        canvas.drawCircle(cx - rx * 0.88f, discCy, nodeR, accentFillPaint)
        canvas.drawCircle(cx + rx * 0.88f, discCy, nodeR, accentFillPaint)
    }

    private fun drawTopLeftBrand(canvas: Canvas, t: Float, sc: Float, staticFrame: Boolean) {
        val cyan = effectiveCyan()
        val amber = effectiveAmber()

        val iconR = 13f * density * sc
        val icx = logoBoxRect.left + iconR + 2f * density * sc
        val icy = logoBoxRect.centerY()

        // Dual orbital HILM emblem
        accentStrokePaint.color = withAlpha(cyan, StealthVisualPalette.scaleAlpha(210, stealthLowPowerMode))
        accentStrokePaint.strokeWidth = 1.25f * density * sc
        orbitalRingRect.set(icx - iconR, icy - iconR * 0.44f, icx + iconR, icy + iconR * 0.44f)

        val rotBase = if (staticFrame) 0f else (t * 16f) % 360f
        canvas.save()
        canvas.rotate(28f + rotBase * 0.25f, icx, icy)
        canvas.drawOval(orbitalRingRect, accentStrokePaint)
        canvas.restore()

        canvas.save()
        canvas.rotate(-28f - rotBase * 0.20f, icx, icy)
        accentStrokePaint.color = withAlpha(cyan, StealthVisualPalette.scaleAlpha(165, stealthLowPowerMode))
        canvas.drawOval(orbitalRingRect, accentStrokePaint)
        canvas.restore()

        // Glowing central node
        accentFillPaint.color = withAlpha(amber, StealthVisualPalette.scaleAlpha(230, stealthLowPowerMode))
        canvas.drawCircle(icx, icy, 3.1f * density * sc, accentFillPaint)
        accentFillPaint.color = withAlpha(Color.WHITE, StealthVisualPalette.scaleAlpha(220, stealthLowPowerMode))
        canvas.drawCircle(icx, icy, 1.5f * density * sc, accentFillPaint)

        // "HILM" + "NÚCLEO IRIUNAYA"
        val textX = icx + iconR + 7f * density * sc
        titlePaint.color = withAlpha(cyan, StealthVisualPalette.scaleAlpha(240, stealthLowPowerMode))
        titlePaint.textSize = 12.2f * density * sc
        val titleY = icy - 1.5f * density * sc
        canvas.drawText("HILM", textX, titleY, titlePaint)

        subTitlePaint.color = withAlpha(COLOR_TEXT_LIGHT, StealthVisualPalette.scaleAlpha(195, stealthLowPowerMode))
        subTitlePaint.textSize = 7.4f * density * sc
        canvas.drawText("NÚCLEO IRIUNAYA", textX, titleY + 10.5f * density * sc, subTitlePaint)
    }

    private fun drawTopRightEntityMenu(canvas: Canvas, sc: Float) {
        val cyan = effectiveCyan()
        val amber = effectiveAmber()

        // Octagonal panel fill + border
        panelFillPaint.color = Color.argb(182, 3, 10, 22)
        canvas.drawPath(menuBoxPath, panelFillPaint)

        panelGlowPaint.color = withAlpha(cyan, StealthVisualPalette.scaleAlpha(45, stealthLowPowerMode))
        panelGlowPaint.strokeWidth = 2.6f * density * sc
        canvas.drawPath(menuBoxPath, panelGlowPaint)

        panelStrokePaint.color = withAlpha(cyan, StealthVisualPalette.scaleAlpha(190, stealthLowPowerMode))
        panelStrokePaint.strokeWidth = 1.05f * density * sc
        canvas.drawPath(menuBoxPath, panelStrokePaint)

        val rowH = (menuBoxRect.height() - 12f * density * sc) / entities.size.toFloat()
        val startTop = menuBoxRect.top + 6f * density * sc
        val dotX = menuBoxRect.left + 11f * density * sc
        val textX = dotX + 7.5f * density * sc
        menuTextPaint.textSize = 9.0f * density * sc
        val fm = menuTextPaint.fontMetrics
        val baselineOffset = -(fm.ascent + fm.descent) * 0.5f

        for (i in entities.indices) {
            val opt = entities[i]
            val isActive = opt.key == activeEntityKey
            val isAvailable = opt.skinId in availableSkinIds
            val rowCy = startTop + (i + 0.5f) * rowH

            if (isActive) {
                accentFillPaint.color = withAlpha(amber, StealthVisualPalette.scaleAlpha(36, stealthLowPowerMode))
                canvas.drawRect(
                    menuBoxRect.left + 4f * density * sc,
                    rowCy - rowH * 0.44f,
                    menuBoxRect.right - 4f * density * sc,
                    rowCy + rowH * 0.44f,
                    accentFillPaint
                )
                // Glowing amber dot
                accentFillPaint.color = withAlpha(amber, StealthVisualPalette.scaleAlpha(85, stealthLowPowerMode))
                canvas.drawCircle(dotX, rowCy, 4.4f * density * sc, accentFillPaint)
                accentFillPaint.color = withAlpha(amber, StealthVisualPalette.scaleAlpha(245, stealthLowPowerMode))
                canvas.drawCircle(dotX, rowCy, 2.3f * density * sc, accentFillPaint)

                menuTextPaint.color = withAlpha(amber, StealthVisualPalette.scaleAlpha(250, stealthLowPowerMode))
            } else if (isAvailable) {
                accentStrokePaint.color = withAlpha(cyan, StealthVisualPalette.scaleAlpha(205, stealthLowPowerMode))
                accentStrokePaint.strokeWidth = 1.0f * density * sc
                canvas.drawCircle(dotX, rowCy, 2.1f * density * sc, accentStrokePaint)
                menuTextPaint.color = withAlpha(cyan, StealthVisualPalette.scaleAlpha(210, stealthLowPowerMode))
            } else {
                accentStrokePaint.color = withAlpha(cyan, StealthVisualPalette.scaleAlpha(95, stealthLowPowerMode))
                accentStrokePaint.strokeWidth = 0.9f * density * sc
                canvas.drawCircle(dotX, rowCy, 1.9f * density * sc, accentStrokePaint)
                menuTextPaint.color = withAlpha(cyan, StealthVisualPalette.scaleAlpha(115, stealthLowPowerMode))
            }

            canvas.drawText(opt.label, textX, rowCy + baselineOffset, menuTextPaint)
        }
    }

    private fun drawLeftWaveformPanel(
        canvas: Canvas,
        t: Float,
        voiceAmp: Float,
        sc: Float,
        staticFrame: Boolean
    ) {
        val cyan = effectiveCyan()
        val amber = effectiveAmber()

        panelFillPaint.color = Color.argb(176, 3, 10, 22)
        canvas.drawPath(waveBoxPath, panelFillPaint)

        panelGlowPaint.color = withAlpha(cyan, StealthVisualPalette.scaleAlpha(42, stealthLowPowerMode))
        panelGlowPaint.strokeWidth = 2.4f * density * sc
        canvas.drawPath(waveBoxPath, panelGlowPaint)

        panelStrokePaint.color = withAlpha(cyan, StealthVisualPalette.scaleAlpha(185, stealthLowPowerMode))
        panelStrokePaint.strokeWidth = 1.05f * density * sc
        canvas.drawPath(waveBoxPath, panelStrokePaint)

        val padH = 9f * density * sc
        val headerY = waveBoxRect.top + 14.5f * density * sc

        // Active entity title + amber telemetry dot
        accentFillPaint.color = withAlpha(amber, StealthVisualPalette.scaleAlpha(240, stealthLowPowerMode))
        canvas.drawCircle(waveBoxRect.left + padH + 2.2f * density * sc, headerY - 3f * density * sc, 2.2f * density * sc, accentFillPaint)

        menuTextPaint.textSize = 9.4f * density * sc
        menuTextPaint.color = withAlpha(cyan, StealthVisualPalette.scaleAlpha(240, stealthLowPowerMode))
        canvas.drawText(
            activeEntityDisplay,
            waveBoxRect.left + padH + 7.5f * density * sc,
            headerY,
            menuTextPaint
        )

        // Real-time 14-bar voice waveform
        val waveLeft = waveBoxRect.left + padH
        val waveRight = waveBoxRect.right - padH
        val waveSpan = max(16f, waveRight - waveLeft)
        val waveCy = waveBoxRect.top + waveBoxRect.height() * 0.54f
        val maxHalfBar = max(4f, waveBoxRect.height() * 0.21f)
        val step = waveSpan / WAVE_BAR_COUNT.toFloat()
        accentStrokePaint.strokeWidth = max(1.4f, step * 0.46f)

        for (i in 0 until WAVE_BAR_COUNT) {
            val env = sin(((i + 0.5f) / WAVE_BAR_COUNT.toFloat()) * PI.toFloat()).coerceIn(0.18f, 1f)
            val idleWave = if (staticFrame) {
                0.22f
            } else {
                0.20f + 0.16f * sin(t * 3.4f + i * 0.72f)
            }
            val voiceRipple = if (staticFrame) {
                0f
            } else {
                voiceAmp * (0.58f + 0.42f * sin(t * 14.5f + i * 1.15f))
            }
            val amp = (idleWave + voiceRipple).coerceIn(0.12f, 1f) * env
            val barHalfH = max(1.5f * density, maxHalfBar * amp)
            val bx = waveLeft + (i + 0.5f) * step
            val isPeak = voiceAmp > 0.22f && i in 4..9
            accentStrokePaint.color = withAlpha(
                if (isPeak) amber else cyan,
                StealthVisualPalette.scaleAlpha((155 + 90 * voiceAmp).toInt().coerceIn(80, 245), stealthLowPowerMode)
            )
            canvas.drawLine(bx, waveCy - barHalfH, bx, waveCy + barHalfH, accentStrokePaint)
        }

        // Tagline footer ("Sempre com você. ♡" / "Em sintonia. ♡" / "Sempre aqui. ♡")
        taglinePaint.textSize = (if (sc < 0.9f) 7.8f else 8.8f) * density
        taglinePaint.color = withAlpha(COLOR_TEXT_LIGHT, StealthVisualPalette.scaleAlpha(225, stealthLowPowerMode))
        canvas.drawText(
            activeTagline,
            waveBoxRect.left + padH,
            waveBoxRect.bottom - 8f * density * sc,
            taglinePaint
        )
    }

    private fun drawRightGreetingPanel(canvas: Canvas, sc: Float) {
        if (greetingLines.isEmpty()) return
        val cyan = effectiveCyan()
        val amber = effectiveAmber()

        panelFillPaint.color = Color.argb(176, 3, 10, 22)
        canvas.drawPath(greetingBoxPath, panelFillPaint)

        panelGlowPaint.color = withAlpha(cyan, StealthVisualPalette.scaleAlpha(40, stealthLowPowerMode))
        panelGlowPaint.strokeWidth = 2.4f * density * sc
        canvas.drawPath(greetingBoxPath, panelGlowPaint)

        panelStrokePaint.color = withAlpha(cyan, StealthVisualPalette.scaleAlpha(180, stealthLowPowerMode))
        panelStrokePaint.strokeWidth = 1.0f * density * sc
        canvas.drawPath(greetingBoxPath, panelStrokePaint)

        // Small corner amber notch accent on left edge of greeting card
        accentStrokePaint.color = withAlpha(amber, StealthVisualPalette.scaleAlpha(215, stealthLowPowerMode))
        accentStrokePaint.strokeWidth = 1.8f * density * sc
        val accentLen = min(14f * density * sc, greetingBoxRect.height() * 0.34f)
        canvas.drawLine(
            greetingBoxRect.left + 2.5f * density * sc,
            greetingBoxRect.top + 8f * density * sc,
            greetingBoxRect.left + 2.5f * density * sc,
            greetingBoxRect.top + 8f * density * sc + accentLen,
            accentStrokePaint
        )

        greetingTextPaint.textSize = (if (sc < 0.9f) 8.4f else 9.6f) * density
        greetingTextPaint.color = withAlpha(COLOR_TEXT_SOFT, StealthVisualPalette.scaleAlpha(232, stealthLowPowerMode))
        val fm = greetingTextPaint.fontMetrics
        val lineH = greetingTextPaint.fontSpacing
        val totalTextH = greetingLines.size * lineH
        var baselineY = greetingBoxRect.centerY() - totalTextH * 0.5f - fm.ascent
        val textX = greetingBoxRect.left + 7.5f * density * sc
        for (i in greetingLines.indices) {
            canvas.drawText(greetingLines[i], textX, baselineY, greetingTextPaint)
            baselineY += lineH
        }
    }

    private fun effectiveCyan(): Int {
        return if (stealthLowPowerMode) StealthVisualPalette.COLOR_STEALTH_CYAN else COLOR_CYAN
    }

    private fun effectiveAmber(): Int {
        return if (stealthLowPowerMode) StealthVisualPalette.COLOR_STEALTH_AMBER else COLOR_AMBER
    }

    private fun withAlpha(color: Int, alpha: Int): Int {
        return Color.argb(
            alpha.coerceIn(0, 255),
            Color.red(color),
            Color.green(color),
            Color.blue(color)
        )
    }

    companion object {
        private const val STAR_COUNT = 56
        private const val WAVE_BAR_COUNT = 14

        private const val KEY_HAGALEL = "HAGALEL"
        private const val KEY_LUNA = "LUNA"
        private const val KEY_IRIS = "IRIS"
        private const val KEY_MAYA = "MAYA"

        const val SKIN_ID_HAGALEL = "hagalel"
        const val SKIN_ID_IRIS = "iris_holografica"
        const val SKIN_ID_LUNA = "luna_holografica"
        const val SKIN_ID_MAYA = "maya_holografica"

        private val DEFAULT_AVAILABLE_ENTITY_SKINS = setOf(
            SKIN_ID_HAGALEL,
            SKIN_ID_LUNA,
            SKIN_ID_IRIS,
            SKIN_ID_MAYA
        )

        private val COLOR_CYAN = Color.parseColor("#00D8FF")
        private val COLOR_AMBER = Color.parseColor("#FF9E2C")
        private val COLOR_TEXT_LIGHT = Color.parseColor("#D8F5FF")
        private val COLOR_TEXT_SOFT = Color.parseColor("#CBEFFF")
    }
}
