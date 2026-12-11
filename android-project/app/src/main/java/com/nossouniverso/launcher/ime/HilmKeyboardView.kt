package com.nossouniverso.launcher.ime

import android.content.Context
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.AttributeSet
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import com.nossouniverso.launcher.R
import com.nossouniverso.launcher.data.ShortcutStorage
import com.nossouniverso.launcher.i18n.HilmLanguageId
import com.nossouniverso.launcher.i18n.HilmLocaleManager
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min

class HilmKeyboardView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    interface Listener {
        fun onCommitText(text: String)
        fun onCommitRawText(text: String)
        fun onBackspace()
        fun onEnter()
        fun onSwitchIme()
        fun onHideKeyboard()
        fun onSuggestionSelected(index: Int, word: String)
        fun onEmojiSelected(emoji: String)
        fun onRequestClipboardRefresh()
        fun onClipboardTogglePin(id: String)
        fun onClipboardRemove(id: String)
        fun onClipboardClearUnpinned()
    }

    private enum class KeyboardPanel {
        KEYS,
        EMOJI,
        CLIPBOARD
    }

    private data class KeySlot(
        val key: KeyboardKey,
        val rect: RectF
    )

    private data class KeyAnimSlot(
        var slotIndex: Int = -1,
        var downTimeMs: Long = 0L,
        var releaseTimeMs: Long = 0L,
        var active: Boolean = false
    )

    private data class AccentPopupState(
        val anchorRect: RectF,
        val variants: List<String>,
        val popupRect: RectF,
        val cellWidth: Float,
        var selectedIndex: Int
    )

    var listener: Listener? = null

    private var palette: HilmKeyboardPalette =
        HilmKeyboardThemeProvider.forTheme("default")
    private var activeKeyShape: HilmKeyShape = HilmKeyShape.ROUNDED
    private var pressEffectEnabled: Boolean = true
    private var activePanel: KeyboardPanel = KeyboardPanel.KEYS
    private var mode: KeyboardMode = KeyboardMode.ALPHA
    private var shiftState: ShiftState = ShiftState.OFF
    private var enterLabel: String = "↵"
    private var localizedContext: Context = context
    private var activeLanguage: HilmLanguageId =
        HilmLocaleManager.resolveEffectiveLanguage(ShortcutStorage(context))
    private var spaceLabel: String = context.getString(R.string.ime_space_label)

    private val density = resources.displayMetrics.density
    private var headerHeightPx = 48f * density
    private var rowHeightPx = 65f * density
    private var bottomPaddingPx = 14f * density
    private val topGridGapPx = 7f * density
    private val horizontalPaddingPx = 6f * density
    private var keyGapX = 6.2f * density
    private var keyGapY = 9.5f * density
    private var keyCornerRadius = 7.5f * density

    private val keySlots = ArrayList<KeySlot>(44)
    private val keyAnimPool = Array(MAX_ANIM_SLOTS) { KeyAnimSlot() }

    private val headerEmojiRect = RectF()
    private val headerClipboardRect = RectF()
    private val headerSwitchRect = RectF()
    private val headerHideRect = RectF()
    private val scratchRect = RectF()
    private val previewRect = RectF()
    private val animRect = RectF()
    private val shadowRect = RectF()
    private val insetRect = RectF()
    private val bevelRect = RectF()
    private val dishRect = RectF()
    private val keyPath = Path()
    private val shadowPath = Path()
    private val clipPath = Path()
    private val shaderMatrix = Matrix()

    // Panel shared bottom bar & subheader rects
    private val panelAbcRect = RectF()
    private val panelMiddleRect = RectF()
    private val panelBackspaceRect = RectF()
    private val clipClearRect = RectF()
    private val emojiTabRects = Array(HilmEmojiCatalog.categories.size) { RectF() }

    // Panel state
    private var emojiCategoryIndex = 1
    private var recentEmojis: List<String> = HilmEmojiCatalog.defaultRecents
    private var emojiScrollY = 0f
    private var clipboardEntries: List<HilmClipboardEntry> = emptyList()
    private var clipboardScrollY = 0f

    private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val bgAuraPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val bgPatternPaint = Paint()
    private val keySurfacePatternPaint = Paint()
    private val topLinePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val keyFillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val keyStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.15f * density
    }
    private val depthPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val innerRimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.1f * density
    }
    private val pressHaloPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2.4f * density
    }
    private val tickPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.5f * density
        strokeCap = Paint.Cap.ROUND
    }
    private val primaryTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    }
    private val leftTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.LEFT
        typeface = Typeface.create("sans-serif", Typeface.NORMAL)
    }
    private val altTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.RIGHT
        textSize = 10f * density
        typeface = Typeface.create("sans-serif", Typeface.NORMAL)
    }
    private val badgeTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.LEFT
        textSize = 10.2f * density
        letterSpacing = 0.06f
        typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
    }
    private val popupFillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val popupStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.4f * density
    }

    private var bgShaderHeight = -1
    private var bgAuraShaderWidth = -1
    private var cachedPatternThemeId: String = ""
    private var normalKeyShader: Shader? = null
    private var specialKeyShader: Shader? = null
    private var actionKeyShader: Shader? = null
    private var pressedKeyShader: Shader? = null

    private var activeSlot: KeySlot? = null
    private var activeSlotIndex: Int = -1
    private var activePointerId: Int = MotionEvent.INVALID_POINTER_ID
    private var pressedHeaderButton: Int = 0 // 1=switch, 2=hide, 3=emoji, 4=clipboard
    private var pressedSuggestionIndex: Int = -1
    private var pressedPanelTarget: Int = 0
    private var downX = 0f
    private var downY = 0f
    private var lastDragY = 0f
    private var isDraggingPanel = false
    private var lastShiftTapTime = 0L
    private var longPressConsumed = false
    private var accentPopup: AccentPopupState? = null
    private var suggestions: List<WordSuggestion> = emptyList()
    private val suggestionRects = arrayOf(RectF(), RectF(), RectF())
    private val suggestionTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        textSize = 13.2f * density
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    }

    private val mainHandler = Handler(Looper.getMainLooper())

    private val longPressRunnable = Runnable {
        if (activePanel != KeyboardPanel.KEYS && pressedPanelTarget == 3) {
            longPressConsumed = true
            performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
            listener?.onBackspace()
            mainHandler.postDelayed(backspaceRepeatRunnable, 55L)
            return@Runnable
        }

        val slot = activeSlot ?: return@Runnable
        when (slot.key.action) {
            KeyAction.Backspace -> {
                longPressConsumed = true
                performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                listener?.onBackspace()
                mainHandler.postDelayed(backspaceRepeatRunnable, 55L)
            }
            KeyAction.Space -> {
                longPressConsumed = true
                performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                releaseKeyAnim(activeSlotIndex)
                activeSlot = null
                activeSlotIndex = -1
                activePointerId = MotionEvent.INVALID_POINTER_ID
                invalidate()
                listener?.onSwitchIme()
            }
            is KeyAction.Character -> {
                val variants = slot.key.longPressVariants
                if (variants.isNotEmpty()) {
                    longPressConsumed = true
                    performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                    openAccentPopup(slot, variants)
                    invalidate()
                }
            }
            else -> Unit
        }
    }

    private val backspaceRepeatRunnable = object : Runnable {
        override fun run() {
            val isRepeatingKey = activePanel == KeyboardPanel.KEYS && activeSlot?.key?.action == KeyAction.Backspace
            val isRepeatingPanel = activePanel != KeyboardPanel.KEYS && pressedPanelTarget == 3
            if (isRepeatingKey || isRepeatingPanel) {
                listener?.onBackspace()
                mainHandler.postDelayed(this, 52L)
            }
        }
    }

    fun setLocaleContext(localeCtx: Context, language: HilmLanguageId) {
        val effective = HilmLocaleManager.resolveEffectiveLanguage(language)
        localizedContext = localeCtx
        activeLanguage = effective
        spaceLabel = localeCtx.getString(R.string.ime_space_label)
        rebuildKeySlots()
        invalidate()
    }

    fun applyTheme(themeId: String, shapeOverride: String = ShortcutStorage.KEY_SHAPE_AUTO) {
        val next = HilmKeyboardThemeProvider.forTheme(themeId)
        val nextShape = HilmKeyboardThemeProvider.resolveShape(shapeOverride, next)
        if (next != palette || nextShape != activeKeyShape) {
            palette = next
            activeKeyShape = nextShape
            keyCornerRadius = next.cornerRadiusDp * density
            val primaryFace = if (next.useMonospace) {
                Typeface.MONOSPACE
            } else {
                Typeface.create("sans-serif-medium", Typeface.NORMAL)
            }
            val secondaryFace = if (next.useMonospace) {
                Typeface.MONOSPACE
            } else {
                Typeface.create("sans-serif", Typeface.NORMAL)
            }
            primaryTextPaint.typeface = primaryFace
            suggestionTextPaint.typeface = primaryFace
            leftTextPaint.typeface = secondaryFace
            altTextPaint.typeface = secondaryFace
            bgShaderHeight = -1
            bgAuraShaderWidth = -1
            cachedPatternThemeId = ""
            rebuildMaterialShaders()
            invalidate()
        }
    }

    fun setPressEffectEnabled(enabled: Boolean) {
        if (pressEffectEnabled != enabled) {
            pressEffectEnabled = enabled
            if (!enabled) {
                clearAllKeyAnims()
            }
            invalidate()
        }
    }

    fun setSuggestions(next: List<WordSuggestion>) {
        suggestions = next.take(3)
        rebuildSuggestionRects()
        invalidate()
    }

    fun setRecentEmojis(items: List<String>) {
        recentEmojis = if (items.isNotEmpty()) items else HilmEmojiCatalog.defaultRecents
        if (activePanel == KeyboardPanel.EMOJI && emojiCategoryIndex == 0) {
            invalidate()
        }
    }

    fun setClipboardEntries(items: List<HilmClipboardEntry>) {
        clipboardEntries = items
        clampPanelScroll()
        invalidate()
    }

    fun resetToKeysPanel() {
        if (activePanel != KeyboardPanel.KEYS) {
            activePanel = KeyboardPanel.KEYS
            invalidate()
        }
    }

    fun configureInput(newMode: KeyboardMode, newEnterLabel: String, autoShift: Boolean) {
        mode = newMode
        enterLabel = newEnterLabel
        activePanel = KeyboardPanel.KEYS
        if (newMode == KeyboardMode.ALPHA) {
            if (shiftState != ShiftState.CAPS_LOCK) {
                shiftState = if (autoShift) ShiftState.SHIFTED else ShiftState.OFF
            }
        } else {
            shiftState = ShiftState.OFF
        }
        cancelPendingGestures()
        rebuildKeySlots()
        invalidate()
    }

    fun updateAutoShift(shouldShift: Boolean) {
        if (mode != KeyboardMode.ALPHA || shiftState == ShiftState.CAPS_LOCK) return
        val target = if (shouldShift) ShiftState.SHIFTED else ShiftState.OFF
        if (shiftState != target) {
            shiftState = target
            rebuildKeySlots()
            invalidate()
        }
    }

    private fun computeDesiredDimensions(): Triple<Float, Float, Float> {
        val isLandscape = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        return if (isLandscape) {
            Triple(40f * density, 48f * density, 10f * density)
        } else {
            Triple(48f * density, 65f * density, 14f * density)
        }
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val desiredWidth = MeasureSpec.getSize(widthMeasureSpec)
        val isLandscape = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        val (baseHeader, baseRow, baseBottom) = computeDesiredDimensions()
        val rawDesired = (baseHeader + topGridGapPx + baseRow * 4f + baseBottom).toInt()
        val maxRatio = if (isLandscape) 0.58f else 0.52f
        val maxAllowed = (resources.displayMetrics.heightPixels * maxRatio).toInt().coerceAtLeast(rawDesired.coerceAtMost((236f * density).toInt()))
        val desiredHeight = min(rawDesired, maxAllowed)
        setMeasuredDimension(desiredWidth, resolveSize(desiredHeight, heightMeasureSpec))
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        val isLandscape = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        val (baseHeader, baseRow, baseBottom) = computeDesiredDimensions()
        val baseGapY = if (isLandscape) 6.5f * density else 9.5f * density
        keyGapX = if (isLandscape) 5.5f * density else 6.2f * density
        val rawDesired = baseHeader + topGridGapPx + baseRow * 4f + baseBottom
        if (h > 0 && h < rawDesired) {
            val scale = (h.toFloat() / rawDesired).coerceIn(0.72f, 1f)
            headerHeightPx = baseHeader * scale
            bottomPaddingPx = baseBottom * scale
            keyGapY = baseGapY * scale
            rowHeightPx = ((h.toFloat() - headerHeightPx - topGridGapPx - bottomPaddingPx) / 4f).coerceAtLeast(38f * density)
        } else {
            headerHeightPx = baseHeader
            rowHeightPx = baseRow
            bottomPaddingPx = baseBottom
            keyGapY = baseGapY
        }
        bgShaderHeight = -1
        rebuildHeaderRects(w.toFloat())
        rebuildPanelRects(w.toFloat(), h.toFloat())
        rebuildKeySlots()
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        cancelPendingGestures()
    }

    fun cancelPendingGestures() {
        mainHandler.removeCallbacks(longPressRunnable)
        mainHandler.removeCallbacks(backspaceRepeatRunnable)
        releaseKeyAnim(activeSlotIndex)
        activeSlot = null
        activeSlotIndex = -1
        activePointerId = MotionEvent.INVALID_POINTER_ID
        pressedHeaderButton = 0
        pressedSuggestionIndex = -1
        pressedPanelTarget = 0
        isDraggingPanel = false
        longPressConsumed = false
        accentPopup = null
        invalidate()
    }

    private fun clearAllKeyAnims() {
        for (i in keyAnimPool.indices) {
            keyAnimPool[i].active = false
            keyAnimPool[i].slotIndex = -1
        }
    }

    private fun startKeyAnim(slotIndex: Int) {
        if (!pressEffectEnabled || slotIndex < 0) return
        val now = SystemClock.uptimeMillis()
        var target: KeyAnimSlot? = null
        var oldestIdx = 0
        var oldestTime = Long.MAX_VALUE

        for (i in keyAnimPool.indices) {
            val item = keyAnimPool[i]
            if (item.active && item.slotIndex == slotIndex) {
                target = item
                break
            }
            if (!item.active) {
                target = item
                break
            }
            if (item.downTimeMs < oldestTime) {
                oldestTime = item.downTimeMs
                oldestIdx = i
            }
        }
        val chosen = target ?: keyAnimPool[oldestIdx]
        chosen.slotIndex = slotIndex
        chosen.downTimeMs = now
        chosen.releaseTimeMs = 0L
        chosen.active = true
        postInvalidateOnAnimation()
    }

    private fun releaseKeyAnim(slotIndex: Int) {
        if (slotIndex < 0) return
        val now = SystemClock.uptimeMillis()
        for (i in keyAnimPool.indices) {
            val item = keyAnimPool[i]
            if (item.active && item.slotIndex == slotIndex && item.releaseTimeMs == 0L) {
                item.releaseTimeMs = now
                postInvalidateOnAnimation()
            }
        }
    }

    private fun rebuildHeaderRects(viewWidth: Float) {
        val btnW = 36f * density
        val btnH = headerHeightPx - 10f * density
        val top = 5f * density
        val gap = 5f * density
        val rightEdge = viewWidth - 8f * density

        headerHideRect.set(rightEdge - btnW, top, rightEdge, top + btnH)
        headerSwitchRect.set(headerHideRect.left - gap - btnW, top, headerHideRect.left - gap, top + btnH)
        headerClipboardRect.set(headerSwitchRect.left - gap - btnW, top, headerSwitchRect.left - gap, top + btnH)
        headerEmojiRect.set(headerClipboardRect.left - gap - btnW, top, headerClipboardRect.left - gap, top + btnH)

        rebuildSuggestionRects()
    }

    private fun rebuildPanelRects(viewWidth: Float, viewHeight: Float) {
        val pad = 7f * density
        val subTop = headerHeightPx + 4f * density
        val subBottom = subTop + 34f * density

        val catCount = emojiTabRects.size
        val catGap = 4f * density
        val catW = ((viewWidth - pad * 2f - catGap * (catCount - 1)) / catCount).coerceAtLeast(24f * density)
        for (i in 0 until catCount) {
            val l = pad + i * (catW + catGap)
            emojiTabRects[i].set(l, subTop, l + catW, subBottom)
        }

        val clearW = 86f * density
        clipClearRect.set(viewWidth - pad - clearW, subTop + 1f * density, viewWidth - pad, subBottom - 1f * density)

        val botBottom = viewHeight - bottomPaddingPx
        val botTop = botBottom - 48f * density
        val usableW = (viewWidth - pad * 2f - 10f * density).coerceAtLeast(80f * density)
        val abcW = usableW * 0.22f
        val backW = usableW * 0.22f
        val midW = usableW - abcW - backW

        panelAbcRect.set(pad, botTop, pad + abcW, botBottom)
        panelMiddleRect.set(panelAbcRect.right + 5f * density, botTop, panelAbcRect.right + 5f * density + midW, botBottom)
        panelBackspaceRect.set(panelMiddleRect.right + 5f * density, botTop, viewWidth - pad, botBottom)
    }

    private fun rebuildSuggestionRects() {
        val count = suggestions.size.coerceAtMost(3)
        if (count == 0 || width <= 0) return
        val startX = 8f * density
        val endX = (headerEmojiRect.left - 7f * density).coerceAtLeast(startX + 40f * density)
        val gap = 4f * density
        val totalW = endX - startX
        val chipW = ((totalW - gap * (count - 1)) / count).coerceAtLeast(20f * density)
        val top = 5f * density
        val bottom = headerHeightPx - 5f * density
        for (i in 0 until count) {
            val left = startX + i * (chipW + gap)
            suggestionRects[i].set(left, top, left + chipW, bottom)
        }
    }

    private fun rebuildKeySlots() {
        keySlots.clear()
        clearAllKeyAnims()
        val totalW = width.toFloat()
        if (totalW <= 0f) return

        val rows = HilmKeyboardLayoutBuilder.buildRows(
            mode = mode,
            shiftState = shiftState,
            enterLabel = enterLabel,
            language = activeLanguage,
            spaceLabel = spaceLabel
        )
        val usableW = totalW - horizontalPaddingPx * 2f
        val startY = headerHeightPx + topGridGapPx

        rows.forEachIndexed { rowIndex, row ->
            val totalWeight = row.sumOf { it.weight.toDouble() }.toFloat().coerceAtLeast(1f)
            val totalGapW = keyGapX * (row.size - 1).coerceAtLeast(0)
            val contentW = (usableW - totalGapW).coerceAtLeast(10f)

            val rowTop = startY + rowIndex * rowHeightPx
            val rowBottom = rowTop + rowHeightPx - keyGapY
            var cursorX = horizontalPaddingPx

            row.forEach { key ->
                val keyW = contentW * (key.weight / totalWeight)
                keySlots.add(
                    KeySlot(
                        key = key,
                        rect = RectF(cursorX, rowTop, cursorX + keyW, rowBottom)
                    )
                )
                cursorX += keyW + keyGapX
            }
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        ensureMaterialAssets(w, h)

        canvas.drawRect(0f, 0f, w, h, bgPaint)
        if (bgAuraPaint.shader != null) {
            canvas.drawRect(0f, 0f, w, h, bgAuraPaint)
        }
        if (bgPatternPaint.shader != null) {
            canvas.drawRect(0f, 0f, w, h, bgPatternPaint)
        }

        drawTopHorizonRail(canvas, w)
        drawHeaderStrip(canvas)

        when (activePanel) {
            KeyboardPanel.KEYS -> drawKeysPanel(canvas)
            KeyboardPanel.EMOJI -> drawEmojiPanel(canvas, w)
            KeyboardPanel.CLIPBOARD -> drawClipboardPanel(canvas, w)
        }
    }

    private fun drawKeysPanel(canvas: Canvas) {
        val now = SystemClock.uptimeMillis()
        var anyAnimActive = false

        for (i in 0 until keySlots.size) {
            val slot = keySlots[i]
            val isPressed = activeSlotIndex == i
            var pressDepth = 0f
            var glowStrength = 0f

            if (pressEffectEnabled) {
                for (aIdx in keyAnimPool.indices) {
                    val anim = keyAnimPool[aIdx]
                    if (!anim.active || anim.slotIndex != i) continue
                    if (anim.releaseTimeMs == 0L) {
                        val downT = ((now - anim.downTimeMs) / PRESS_DOWN_MS).coerceIn(0f, 1f)
                        val easedDown = 1f - (1f - downT) * (1f - downT)
                        pressDepth = max(pressDepth, easedDown)
                        glowStrength = max(glowStrength, 0.72f * easedDown + 0.28f)
                        anyAnimActive = true
                    } else {
                        val relElapsed = (now - anim.releaseTimeMs).toFloat()
                        if (relElapsed < PRESS_RELEASE_MS) {
                            val relT = (relElapsed / PRESS_RELEASE_MS).coerceIn(0f, 1f)
                            val inv = 1f - relT
                            pressDepth = max(pressDepth, inv * inv)
                            glowStrength = max(glowStrength, inv)
                            anyAnimActive = true
                        } else {
                            anim.active = false
                            anim.slotIndex = -1
                        }
                    }
                }
            } else if (isPressed) {
                pressDepth = 0.35f
            }

            drawKey(canvas, slot, isPressed, pressDepth, glowStrength)
        }

        val popup = accentPopup
        if (popup != null) {
            drawAccentPopup(canvas, popup)
        } else {
            val pressed = activeSlot
            if (pressed != null && pressed.key.action is KeyAction.Character) {
                drawKeyPreview(canvas, pressed)
            }
        }

        if (anyAnimActive && pressEffectEnabled) {
            postInvalidateOnAnimation()
        }
    }

    private fun drawHeaderStrip(canvas: Canvas) {
        if (activePanel != KeyboardPanel.KEYS || suggestions.isEmpty()) {
            val badgeLabel = when (activePanel) {
                KeyboardPanel.EMOJI -> localizedContext.getString(
                    R.string.ime_header_emojis_format,
                    localizedContext.getString(HilmEmojiCatalog.categories[emojiCategoryIndex].labelRes)
                        .uppercase(activeLanguage.locale)
                )
                KeyboardPanel.CLIPBOARD -> localizedContext.getString(
                    R.string.ime_header_clipboard_format,
                    clipboardEntries.size
                )
                KeyboardPanel.KEYS -> localizedContext.getString(palette.badgeTextRes)
            }
            val badgeLeft = 8f * density
            val badgeTop = 7f * density
            val badgeBottom = headerHeightPx - 7f * density
            val maxBadgeW = (headerEmojiRect.left - badgeLeft - 6f * density).coerceAtLeast(48f * density)
            val measured = badgeTextPaint.measureText(badgeLabel) + 16f * density
            val badgeWidth = min(measured, maxBadgeW)
            scratchRect.set(badgeLeft, badgeTop, badgeLeft + badgeWidth, badgeBottom)

            drawStyledContainer(
                canvas = canvas,
                rect = scratchRect,
                fillColor = palette.keySpecialFill,
                strokeColor = if (activePanel == KeyboardPanel.KEYS) palette.keyBorder else palette.accentPrimary,
                isActive = activePanel != KeyboardPanel.KEYS
            )

            badgeTextPaint.color = palette.accentPrimary
            val badgeCy = scratchRect.centerY() - (badgeTextPaint.descent() + badgeTextPaint.ascent()) * 0.5f
            canvas.save()
            canvas.clipRect(scratchRect.left + 4f * density, scratchRect.top, scratchRect.right - 4f * density, scratchRect.bottom)
            canvas.drawText(badgeLabel, badgeLeft + 8f * density, badgeCy, badgeTextPaint)
            canvas.restore()
        } else {
            for (i in 0 until suggestions.size.coerceAtMost(3)) {
                val item = suggestions[i]
                val rect = suggestionRects[i]
                val isPressed = pressedSuggestionIndex == i

                val fillColor = when {
                    isPressed -> palette.keyPressedFill
                    item.isPrimaryCorrection -> palette.keyActionFill
                    else -> palette.keySpecialFill
                }
                val strokeColor = when {
                    isPressed -> palette.keyPressedBorder
                    item.isPrimaryCorrection -> palette.accentPrimary
                    else -> palette.keyBorder
                }
                drawStyledContainer(
                    canvas = canvas,
                    rect = rect,
                    fillColor = fillColor,
                    strokeColor = strokeColor,
                    isActive = isPressed || item.isPrimaryCorrection
                )

                val maxTextW = (rect.width() - 8f * density).coerceAtLeast(14f * density)
                suggestionTextPaint.textSize = if (suggestionTextPaint.measureText(item.text) > maxTextW) {
                    11f * density
                } else {
                    13.2f * density
                }
                suggestionTextPaint.isFakeBoldText = item.isPrimaryCorrection
                suggestionTextPaint.color = if (item.isPrimaryCorrection) palette.accentPrimary else palette.textPrimary
                val baseline = rect.centerY() - (suggestionTextPaint.descent() + suggestionTextPaint.ascent()) * 0.5f
                val displayText = truncateText(item.text, maxTextW, suggestionTextPaint)
                canvas.drawText(displayText, rect.centerX(), baseline, suggestionTextPaint)
            }
            suggestionTextPaint.isFakeBoldText = false
        }

        // Emoji button (smiley vector)
        val emojiActive = activePanel == KeyboardPanel.EMOJI
        drawHeaderButtonFrame(canvas, headerEmojiRect, pressedHeaderButton == 3 || emojiActive, emojiActive)
        val ex = headerEmojiRect.centerX()
        val ey = headerEmojiRect.centerY()
        val er = 6.2f * density
        tickPaint.color = if (emojiActive) palette.accentPrimary else palette.textSecondary
        tickPaint.style = Paint.Style.STROKE
        canvas.drawCircle(ex, ey, er, tickPaint)
        keyFillPaint.color = tickPaint.color
        canvas.drawCircle(ex - 2.1f * density, ey - 1.5f * density, 0.95f * density, keyFillPaint)
        canvas.drawCircle(ex + 2.1f * density, ey - 1.5f * density, 0.95f * density, keyFillPaint)
        scratchRect.set(ex - 3.2f * density, ey - 2.2f * density, ex + 3.2f * density, ey + 3.4f * density)
        canvas.drawArc(scratchRect, 20f, 140f, false, tickPaint)

        // Clipboard button (vector clipboard)
        val clipActive = activePanel == KeyboardPanel.CLIPBOARD
        drawHeaderButtonFrame(canvas, headerClipboardRect, pressedHeaderButton == 4 || clipActive, clipActive)
        val clx = headerClipboardRect.centerX()
        val cly = headerClipboardRect.centerY()
        tickPaint.color = if (clipActive) palette.accentPrimary else palette.textSecondary
        scratchRect.set(clx - 4.8f * density, cly - 5f * density, clx + 4.8f * density, cly + 6f * density)
        canvas.drawRoundRect(scratchRect, 1.5f * density, 1.5f * density, tickPaint)
        canvas.drawLine(clx - 2.2f * density, cly - 6f * density, clx + 2.2f * density, cly - 6f * density, tickPaint)
        canvas.drawLine(clx - 2.4f * density, cly - 0.8f * density, clx + 2.4f * density, cly - 0.8f * density, tickPaint)
        canvas.drawLine(clx - 2.4f * density, cly + 2.5f * density, clx + 1.5f * density, cly + 2.5f * density, tickPaint)
        if (clipboardEntries.isNotEmpty() && !clipActive) {
            keyFillPaint.color = palette.accentPrimary
            canvas.drawCircle(headerClipboardRect.right - 4.5f * density, headerClipboardRect.top + 4.5f * density, 2f * density, keyFillPaint)
        }

        // Switch IME button (globe icon)
        drawHeaderButtonFrame(canvas, headerSwitchRect, pressedHeaderButton == 1, false)
        val cx = headerSwitchRect.centerX()
        val cy = headerSwitchRect.centerY()
        val r = 6f * density
        tickPaint.color = palette.accentPrimary
        tickPaint.style = Paint.Style.STROKE
        canvas.drawCircle(cx, cy, r, tickPaint)
        canvas.drawLine(cx - r, cy, cx + r, cy, tickPaint)
        scratchRect.set(cx - r * 0.48f, cy - r, cx + r * 0.48f, cy + r)
        canvas.drawOval(scratchRect, tickPaint)

        // Hide keyboard button (chevron down)
        drawHeaderButtonFrame(canvas, headerHideRect, pressedHeaderButton == 2, false)
        val hx = headerHideRect.centerX()
        val hy = headerHideRect.centerY()
        val hw = 5f * density
        val hh = 3f * density
        tickPaint.color = palette.textSecondary
        canvas.drawLine(hx - hw, hy - hh * 0.5f, hx, hy + hh, tickPaint)
        canvas.drawLine(hx, hy + hh, hx + hw, hy - hh * 0.5f, tickPaint)
    }

    private fun drawHeaderButtonFrame(canvas: Canvas, rect: RectF, pressed: Boolean, active: Boolean) {
        drawStyledContainer(
            canvas = canvas,
            rect = rect,
            fillColor = when {
                active -> palette.keyActionFill
                pressed -> palette.keyPressedFill
                else -> palette.keySpecialFill
            },
            strokeColor = if (pressed || active) palette.accentPrimary else palette.keyBorder,
            isActive = pressed || active
        )
    }

    private fun currentEmojiList(): List<String> {
        return if (emojiCategoryIndex == 0) {
            recentEmojis
        } else {
            HilmEmojiCatalog.categories[emojiCategoryIndex].emojis
        }
    }

    private fun emojiGridBounds(): Pair<Float, Float> {
        val gridTop = emojiTabRects[0].bottom + 6f * density
        val gridBottom = panelAbcRect.top - 6f * density
        return gridTop to gridBottom
    }

    private fun maxEmojiScroll(): Float {
        val (top, bottom) = emojiGridBounds()
        val visibleH = (bottom - top).coerceAtLeast(1f)
        val rows = ceil(currentEmojiList().size / EMOJI_COLUMNS.toDouble()).toInt()
        val contentH = rows * EMOJI_ROW_DP * density
        return (contentH - visibleH).coerceAtLeast(0f)
    }

    private fun clipboardListBounds(): Pair<Float, Float> {
        val listTop = clipClearRect.bottom + 7f * density
        val listBottom = panelAbcRect.top - 6f * density
        return listTop to listBottom
    }

    private fun maxClipboardScroll(): Float {
        val (top, bottom) = clipboardListBounds()
        val visibleH = (bottom - top).coerceAtLeast(1f)
        val cardStep = (CLIP_CARD_DP + CLIP_GAP_DP) * density
        val contentH = clipboardEntries.size * cardStep
        return (contentH - visibleH).coerceAtLeast(0f)
    }

    private fun clampPanelScroll() {
        emojiScrollY = emojiScrollY.coerceIn(0f, maxEmojiScroll())
        clipboardScrollY = clipboardScrollY.coerceIn(0f, maxClipboardScroll())
    }

    private fun drawEmojiPanel(canvas: Canvas, viewWidth: Float) {
        HilmEmojiCatalog.categories.forEachIndexed { idx, category ->
            val rect = emojiTabRects[idx]
            val selected = idx == emojiCategoryIndex
            val pressed = pressedPanelTarget == 10 + idx
            drawStyledContainer(
                canvas = canvas,
                rect = rect,
                fillColor = when {
                    pressed -> palette.keyPressedFill
                    selected -> palette.keyActionFill
                    else -> palette.keySpecialFill
                },
                strokeColor = if (selected || pressed) palette.accentPrimary else palette.keyBorder,
                isActive = selected || pressed
            )
            primaryTextPaint.textSize = 16f * density
            primaryTextPaint.color = palette.textPrimary
            val cy = rect.centerY() - (primaryTextPaint.descent() + primaryTextPaint.ascent()) * 0.5f
            canvas.drawText(category.icon, rect.centerX(), cy, primaryTextPaint)
        }

        val (gridTop, gridBottom) = emojiGridBounds()
        val emojis = currentEmojiList()
        val padX = 7f * density
        val cellW = (viewWidth - padX * 2f) / EMOJI_COLUMNS
        val cellH = EMOJI_ROW_DP * density

        canvas.save()
        canvas.clipRect(0f, gridTop, viewWidth, gridBottom)
        primaryTextPaint.textSize = 25f * density
        primaryTextPaint.color = palette.textPrimary

        for (i in emojis.indices) {
            val col = i % EMOJI_COLUMNS
            val row = i / EMOJI_COLUMNS
            val left = padX + col * cellW
            val top = gridTop + row * cellH - emojiScrollY
            val bottom = top + cellH
            if (bottom < gridTop || top > gridBottom) continue

            if (pressedPanelTarget == 100 + i) {
                scratchRect.set(left + 2f * density, top + 2f * density, left + cellW - 2f * density, bottom - 2f * density)
                keyFillPaint.color = palette.keyPressedFill
                canvas.drawRoundRect(scratchRect, 8f * density, 8f * density, keyFillPaint)
            }
            val cy = (top + bottom) * 0.5f - (primaryTextPaint.descent() + primaryTextPaint.ascent()) * 0.5f
            canvas.drawText(emojis[i], left + cellW * 0.5f, cy, primaryTextPaint)
        }
        canvas.restore()

        drawPanelBottomBar(
            canvas = canvas,
            middleLabel = spaceLabel,
            middleEnabled = true
        )
    }

    private fun drawClipboardPanel(canvas: Canvas, viewWidth: Float) {
        val pad = 8f * density
        val subCenterY = clipClearRect.centerY() - (badgeTextPaint.descent() + badgeTextPaint.ascent()) * 0.5f
        badgeTextPaint.color = palette.textSecondary
        val hintMaxW = (clipClearRect.left - pad - 8f * density).coerceAtLeast(60f * density)
        val pasteHint = truncateText(
            localizedContext.getString(R.string.ime_clipboard_tap_to_paste),
            hintMaxW,
            badgeTextPaint
        )
        canvas.drawText(pasteHint, pad, subCenterY, badgeTextPaint)

        val hasUnpinned = clipboardEntries.any { !it.pinned }
        drawStyledContainer(
            canvas = canvas,
            rect = clipClearRect,
            fillColor = if (pressedPanelTarget == 4) palette.keyPressedFill else palette.keySpecialFill,
            strokeColor = if (hasUnpinned) palette.keySpecialBorder else palette.keyBorder,
            isActive = pressedPanelTarget == 4
        )
        primaryTextPaint.textSize = 11f * density
        primaryTextPaint.color = if (hasUnpinned) palette.accentSecondary else palette.textSecondary
        val clearCy = clipClearRect.centerY() - (primaryTextPaint.descent() + primaryTextPaint.ascent()) * 0.5f
        canvas.drawText(
            localizedContext.getString(R.string.ime_clipboard_clear),
            clipClearRect.centerX(),
            clearCy,
            primaryTextPaint
        )

        val (listTop, listBottom) = clipboardListBounds()
        canvas.save()
        canvas.clipRect(0f, listTop, viewWidth, listBottom)

        if (clipboardEntries.isEmpty()) {
            primaryTextPaint.textSize = 12.5f * density
            primaryTextPaint.color = palette.textSecondary
            val emptyY = (listTop + listBottom) * 0.5f - 6f * density
            val emptyMaxW = (viewWidth - pad * 2f).coerceAtLeast(80f * density)
            val emptyTitle = truncateText(
                localizedContext.getString(R.string.ime_clipboard_empty_title),
                emptyMaxW,
                primaryTextPaint
            )
            val emptySub = truncateText(
                localizedContext.getString(R.string.ime_clipboard_empty_subtitle),
                emptyMaxW,
                primaryTextPaint
            )
            canvas.drawText(emptyTitle, viewWidth * 0.5f, emptyY, primaryTextPaint)
            canvas.drawText(emptySub, viewWidth * 0.5f, emptyY + 18f * density, primaryTextPaint)
        } else {
            val cardH = CLIP_CARD_DP * density
            val step = (CLIP_CARD_DP + CLIP_GAP_DP) * density
            val btnSize = 28f * density
            leftTextPaint.textSize = 12.5f * density

            for (i in clipboardEntries.indices) {
                val top = listTop + i * step - clipboardScrollY
                val bottom = top + cardH
                if (bottom < listTop || top > listBottom) continue

                val entry = clipboardEntries[i]
                val isCardPressed = pressedPanelTarget == 200 + i * 3
                val isPinPressed = pressedPanelTarget == 200 + i * 3 + 1
                val isDelPressed = pressedPanelTarget == 200 + i * 3 + 2

                scratchRect.set(pad, top, viewWidth - pad, bottom)
                drawStyledContainer(
                    canvas = canvas,
                    rect = scratchRect,
                    fillColor = when {
                        isCardPressed -> palette.keyPressedFill
                        entry.pinned -> palette.keyActionFill
                        else -> palette.keyFill
                    },
                    strokeColor = when {
                        isCardPressed -> palette.keyPressedBorder
                        entry.pinned -> palette.accentPrimary
                        else -> palette.keyBorder
                    },
                    isActive = isCardPressed || entry.pinned
                )

                val delLeft = scratchRect.right - 6f * density - btnSize
                val pinLeft = delLeft - 4f * density - btnSize
                val btnTop = scratchRect.centerY() - btnSize * 0.5f

                val textLeft = scratchRect.left + 10f * density
                val textMaxW = (pinLeft - textLeft - 8f * density).coerceAtLeast(30f * density)
                val singleLine = entry.text.replace('\n', ' ').replace('\r', ' ').trim()
                val shown = truncateText(singleLine, textMaxW, leftTextPaint)

                leftTextPaint.color = if (entry.pinned) palette.accentPrimary else palette.textPrimary
                val textCy = scratchRect.centerY() - (leftTextPaint.descent() + leftTextPaint.ascent()) * 0.5f
                canvas.drawText(shown, textLeft, textCy, leftTextPaint)

                previewRect.set(pinLeft, btnTop, pinLeft + btnSize, btnTop + btnSize)
                keyFillPaint.color = if (isPinPressed || entry.pinned) palette.keyPressedFill else palette.keySpecialFill
                canvas.drawRoundRect(previewRect, 6f * density, 6f * density, keyFillPaint)
                primaryTextPaint.textSize = 12.5f * density
                primaryTextPaint.color = if (entry.pinned) palette.accentPrimary else palette.textSecondary
                val pinCy = previewRect.centerY() - (primaryTextPaint.descent() + primaryTextPaint.ascent()) * 0.5f
                canvas.drawText("📌", previewRect.centerX(), pinCy, primaryTextPaint)

                previewRect.set(delLeft, btnTop, delLeft + btnSize, btnTop + btnSize)
                keyFillPaint.color = if (isDelPressed) palette.keyPressedFill else palette.keySpecialFill
                canvas.drawRoundRect(previewRect, 6f * density, 6f * density, keyFillPaint)
                primaryTextPaint.textSize = 12f * density
                primaryTextPaint.color = palette.textSecondary
                val delCy = previewRect.centerY() - (primaryTextPaint.descent() + primaryTextPaint.ascent()) * 0.5f
                canvas.drawText("✕", previewRect.centerX(), delCy, primaryTextPaint)
            }
        }
        canvas.restore()

        val hasTop = clipboardEntries.isNotEmpty()
        val rawMid = localizedContext.getString(
            if (hasTop) R.string.ime_clipboard_paste_recent else R.string.ime_clipboard_title
        )
        primaryTextPaint.textSize = 11f * density
        val midLabel = truncateText(
            rawMid,
            (panelMiddleRect.width() - 12f * density).coerceAtLeast(24f * density),
            primaryTextPaint
        )
        drawPanelBottomBar(
            canvas = canvas,
            middleLabel = midLabel,
            middleEnabled = hasTop
        )
    }

    private fun drawPanelBottomBar(canvas: Canvas, middleLabel: String, middleEnabled: Boolean) {
        drawStyledContainer(
            canvas = canvas,
            rect = panelAbcRect,
            fillColor = if (pressedPanelTarget == 1) palette.keyPressedFill else palette.keySpecialFill,
            strokeColor = if (pressedPanelTarget == 1) palette.keyPressedBorder else palette.keySpecialBorder,
            isActive = pressedPanelTarget == 1
        )
        primaryTextPaint.textSize = 13f * density
        primaryTextPaint.color = palette.accentPrimary
        val abcCy = panelAbcRect.centerY() - (primaryTextPaint.descent() + primaryTextPaint.ascent()) * 0.5f
        canvas.drawText("ABC", panelAbcRect.centerX(), abcCy, primaryTextPaint)

        drawStyledContainer(
            canvas = canvas,
            rect = panelMiddleRect,
            fillColor = when {
                pressedPanelTarget == 2 && middleEnabled -> palette.keyPressedFill
                middleEnabled -> palette.keySpecialFill
                else -> palette.backgroundBottom
            },
            strokeColor = if (pressedPanelTarget == 2 && middleEnabled) palette.accentPrimary else palette.keyBorder,
            isActive = pressedPanelTarget == 2 && middleEnabled
        )
        primaryTextPaint.textSize = 11f * density
        primaryTextPaint.color = if (middleEnabled) palette.textSecondary else palette.keyBorder
        val midCy = panelMiddleRect.centerY() - (primaryTextPaint.descent() + primaryTextPaint.ascent()) * 0.5f
        canvas.drawText(middleLabel, panelMiddleRect.centerX(), midCy, primaryTextPaint)

        drawStyledContainer(
            canvas = canvas,
            rect = panelBackspaceRect,
            fillColor = if (pressedPanelTarget == 3) palette.keyPressedFill else palette.keySpecialFill,
            strokeColor = if (pressedPanelTarget == 3) palette.keyPressedBorder else palette.keySpecialBorder,
            isActive = pressedPanelTarget == 3
        )
        primaryTextPaint.textSize = 16f * density
        primaryTextPaint.color = palette.textPrimary
        val backCy = panelBackspaceRect.centerY() - (primaryTextPaint.descent() + primaryTextPaint.ascent()) * 0.5f
        canvas.drawText("⌫", panelBackspaceRect.centerX(), backCy, primaryTextPaint)
    }

    private fun drawStyledContainer(
        canvas: Canvas,
        rect: RectF,
        fillColor: Int,
        strokeColor: Int,
        isActive: Boolean
    ) {
        drawKeyShapeVolume(
            canvas = canvas,
            rect = rect,
            fillColor = fillColor,
            strokeColor = strokeColor,
            roleShader = if (isActive) actionKeyShader else specialKeyShader,
            isPressed = isActive,
            pressDepth = if (isActive) 0.55f else 0f,
            glowStrength = 0f,
            isSpaceBar = false,
            isActionKey = isActive
        )
    }

    private fun drawKey(
        canvas: Canvas,
        slot: KeySlot,
        isPressed: Boolean,
        pressDepth: Float,
        glowStrength: Float
    ) {
        val key = slot.key
        val baseRect = slot.rect
        val isShiftActive = key.action == KeyAction.Shift && shiftState != ShiftState.OFF
        val isActionKey = key.isAction || isShiftActive

        val fillColor = when {
            isPressed -> palette.keyPressedFill
            key.isAction -> palette.keyActionFill
            isShiftActive -> palette.keyPressedFill
            key.isSpecial -> palette.keySpecialFill
            else -> palette.keyFill
        }
        val strokeColor = when {
            isPressed -> palette.keyPressedBorder
            isActionKey -> palette.accentPrimary
            key.isSpecial -> palette.keySpecialBorder
            else -> palette.keyBorder
        }

        val isHardPixel = palette.materialFinish == HilmMaterialFinish.HARD_PIXEL
        val scale = when {
            !pressEffectEnabled -> 1f
            isHardPixel -> 1f
            else -> 1f - 0.036f * pressDepth
        }
        val sinkY = when {
            !pressEffectEnabled -> 0f
            isHardPixel -> if (pressDepth > 0.25f) 2.0f * density else 0f
            else -> 1.55f * density * pressDepth
        }
        val halfW = baseRect.width() * 0.5f * scale
        val halfH = baseRect.height() * 0.5f * scale
        val cx = baseRect.centerX()
        val cy = baseRect.centerY() + sinkY
        animRect.set(cx - halfW, cy - halfH, cx + halfW, cy + halfH)

        val roleShader = when {
            isPressed -> pressedKeyShader
            isActionKey -> actionKeyShader
            key.isSpecial -> specialKeyShader
            else -> normalKeyShader
        }

        drawKeyShapeVolume(
            canvas = canvas,
            rect = animRect,
            fillColor = fillColor,
            strokeColor = strokeColor,
            roleShader = roleShader,
            isPressed = isPressed,
            pressDepth = pressDepth,
            glowStrength = glowStrength,
            isSpaceBar = key.action == KeyAction.Space,
            isActionKey = isActionKey
        )

        // Subtle shape-aware HUD accent ticks for TACTICAL_HUD, CARBON_TACTICAL & VECTOR_WIREFRAME on action/space/shift
        if ((palette.materialFinish == HilmMaterialFinish.TACTICAL_HUD ||
                palette.materialFinish == HilmMaterialFinish.CARBON_TACTICAL ||
                palette.materialFinish == HilmMaterialFinish.VECTOR_WIREFRAME) &&
            (isActionKey || key.action == KeyAction.Space)
        ) {
            drawHudKeyAccentTicks(canvas, animRect, isActionKey)
        }

        // Caps lock indicator dot
        if (key.action == KeyAction.Shift && shiftState == ShiftState.CAPS_LOCK) {
            keyFillPaint.color = palette.accentPrimary
            val dotInset = if (activeKeyShape == HilmKeyShape.PILL || activeKeyShape == HilmKeyShape.HEXAGON) 9.5f * density else 7f * density
            canvas.drawCircle(animRect.right - dotInset, animRect.top + 7f * density, 2.4f * density, keyFillPaint)
        }

        // Main key label
        val labelLen = key.label.length
        val textScale = (rowHeightPx / (65f * density)).coerceIn(0.76f, 1.04f)
        primaryTextPaint.textSize = when {
            key.action == KeyAction.Space -> 12.2f * density * textScale
            key.isAction && labelLen > 2 -> 13.2f * density * textScale
            labelLen > 2 -> 13.8f * density * textScale
            else -> 22.5f * density * textScale
        }
        val labelColor = when {
            key.isAction -> palette.actionTextColor
            key.action == KeyAction.Space -> palette.textSecondary
            isShiftActive -> palette.accentPrimary
            else -> palette.textPrimary
        }

        val textBaseline = animRect.centerY() - (primaryTextPaint.descent() + primaryTextPaint.ascent()) * 0.5f

        // Phosphor text glow pass for Terminal Retro
        if (palette.materialFinish == HilmMaterialFinish.CRT_PHOSPHOR) {
            primaryTextPaint.color = withAlpha(palette.accentPrimary, if (isPressed) 115 else 68)
            primaryTextPaint.style = Paint.Style.FILL_AND_STROKE
            primaryTextPaint.strokeWidth = 1.6f * density
            canvas.drawText(key.label, animRect.centerX(), textBaseline, primaryTextPaint)
            primaryTextPaint.style = Paint.Style.FILL
            primaryTextPaint.strokeWidth = 0f
        } else if (palette.materialFinish == HilmMaterialFinish.HARD_PIXEL) {
            // Crisp 1px hard drop shadow behind 8-bit glyph
            primaryTextPaint.color = palette.dropShadowColor
            canvas.drawText(key.label, animRect.centerX() + 1f * density, textBaseline + 1f * density, primaryTextPaint)
        }

        primaryTextPaint.color = labelColor
        canvas.drawText(key.label, animRect.centerX(), textBaseline, primaryTextPaint)

        val hint = key.altHint
        if (!hint.isNullOrEmpty()) {
            altTextPaint.color = palette.textSecondary
            val hintInsetX = when (activeKeyShape) {
                HilmKeyShape.PILL, HilmKeyShape.HEXAGON -> 7.5f * density
                HilmKeyShape.SQUARE -> 5.5f * density
                else -> 4.5f * density
            }
            val hintTop = if (activeKeyShape == HilmKeyShape.SQUARE) 12.2f * density else 11.5f * density
            canvas.drawText(hint, animRect.right - hintInsetX, animRect.top + hintTop, altTextPaint)
        }
    }

    private fun drawHudKeyAccentTicks(canvas: Canvas, rect: RectF, isActionKey: Boolean) {
        val prevWidth = tickPaint.strokeWidth
        tickPaint.color = if (isActionKey) palette.accentPrimary else palette.accentSecondary
        tickPaint.strokeWidth = 1.3f * density
        when (activeKeyShape) {
            HilmKeyShape.UNDERLINE -> {
                val y = rect.bottom - 4.2f * density
                canvas.drawLine(rect.left + 6f * density, y, rect.left + 6f * density, y + 2.5f * density, tickPaint)
                canvas.drawLine(rect.right - 6f * density, y, rect.right - 6f * density, y + 2.5f * density, tickPaint)
            }
            HilmKeyShape.PILL -> {
                canvas.drawLine(rect.centerX() - 5f * density, rect.top + 2.2f * density, rect.centerX() + 5f * density, rect.top + 2.2f * density, tickPaint)
            }
            HilmKeyShape.CHAMFERED, HilmKeyShape.HEXAGON -> {
                val inset = if (activeKeyShape == HilmKeyShape.HEXAGON) 7f * density else 5.5f * density
                canvas.drawLine(rect.left + inset, rect.top + 2.2f * density, rect.left + inset + 4f * density, rect.top + 2.2f * density, tickPaint)
                canvas.drawLine(rect.right - inset - 4f * density, rect.bottom - 2.2f * density, rect.right - inset, rect.bottom - 2.2f * density, tickPaint)
            }
            HilmKeyShape.PIXEL -> {
                keyFillPaint.color = tickPaint.color
                val s = 2f * density
                canvas.drawRect(rect.left + 4f * density, rect.top + 3.5f * density, rect.left + 4f * density + s, rect.top + 3.5f * density + s, keyFillPaint)
                canvas.drawRect(rect.right - 4f * density - s, rect.bottom - 3.5f * density - s, rect.right - 4f * density, rect.bottom - 3.5f * density, keyFillPaint)
            }
            else -> {
                val tickLen = 4.5f * density
                val inset = if (activeKeyShape == HilmKeyShape.SQUARE) 4.0f * density else 2.8f * density
                canvas.drawLine(rect.left + inset, rect.top + inset + tickLen, rect.left + inset, rect.top + inset, tickPaint)
                canvas.drawLine(rect.left + inset, rect.top + inset, rect.left + inset + tickLen, rect.top + inset, tickPaint)
                canvas.drawLine(rect.right - inset - tickLen, rect.bottom - inset, rect.right - inset, rect.bottom - inset, tickPaint)
                canvas.drawLine(rect.right - inset, rect.bottom - inset - tickLen, rect.right - inset, rect.bottom - inset, tickPaint)
            }
        }
        tickPaint.strokeWidth = prevWidth
    }

    private fun drawKeyShapeVolume(
        canvas: Canvas,
        rect: RectF,
        fillColor: Int,
        strokeColor: Int,
        roleShader: Shader? = null,
        isPressed: Boolean,
        pressDepth: Float,
        glowStrength: Float,
        isSpaceBar: Boolean,
        isActionKey: Boolean
    ) {
        val finish = palette.materialFinish
        val isHardPixel = finish == HilmMaterialFinish.HARD_PIXEL || activeKeyShape == HilmKeyShape.PIXEL
        setGeometryAntiAlias(!isHardPixel)

        val cut = (min(rect.width(), rect.height()) * 0.21f).coerceIn(4f * density, 8.5f * density)
        val hexCut = min(rect.width() * 0.20f, rect.height() * 0.34f).coerceAtLeast(4f * density)
        val pxStep = (min(rect.width(), rect.height()) * 0.14f).coerceIn(2.2f * density, 4f * density)
        val pillR = min(rect.width(), rect.height()) * 0.48f
        val sqR = if (finish == HilmMaterialFinish.HARD_PIXEL) 0f else 2.5f * density
        val radius = when (activeKeyShape) {
            HilmKeyShape.PILL -> pillR
            HilmKeyShape.SQUARE -> sqR
            else -> if (finish == HilmMaterialFinish.HARD_PIXEL) 0f else keyCornerRadius
        }
        val isCustomPolygon = activeKeyShape == HilmKeyShape.CHAMFERED ||
            activeKeyShape == HilmKeyShape.HEXAGON ||
            activeKeyShape == HilmKeyShape.PIXEL

        if (activeKeyShape == HilmKeyShape.UNDERLINE) {
            drawUnderlineKeyMaterial(
                canvas = canvas,
                rect = rect,
                fillColor = fillColor,
                strokeColor = strokeColor,
                isPressed = isPressed,
                pressDepth = pressDepth,
                glowStrength = glowStrength,
                isSpaceBar = isSpaceBar,
                isActionKey = isActionKey
            )
            setGeometryAntiAlias(true)
            return
        }

        // 1. Outer drop shadow (solid offset pixel block for 8-bit; ambient bed shadow for others)
        if (isHardPixel) {
            val offsetScale = 1f - 0.85f * pressDepth
            if (offsetScale > 0.15f) {
                val dx = 1.6f * density * offsetScale
                val dy = 2.2f * density * offsetScale
                depthPaint.color = palette.dropShadowColor
                shadowRect.set(rect.left + dx, rect.top + dy, rect.right + dx, rect.bottom + dy)
                if (isCustomPolygon) {
                    buildActivePolygonPath(shadowRect, cut, hexCut, pxStep, shadowPath)
                    canvas.drawPath(shadowPath, depthPaint)
                } else {
                    canvas.drawRoundRect(shadowRect, radius, radius, depthPaint)
                }
            }
        } else if (finish != HilmMaterialFinish.STEALTH_OLED) {
            val shadowDrop = (1.9f * density) * (1f - 0.72f * pressDepth)
            if (shadowDrop > 0.25f) {
                depthPaint.color = palette.dropShadowColor
                shadowRect.set(rect.left + 0.4f * density, rect.top + shadowDrop, rect.right - 0.4f * density, rect.bottom + shadowDrop)
                if (isCustomPolygon) {
                    buildActivePolygonPath(shadowRect, cut, hexCut, pxStep, shadowPath)
                    canvas.drawPath(shadowPath, depthPaint)
                } else {
                    canvas.drawRoundRect(shadowRect, radius, radius, depthPaint)
                }
            }
        }

        // 2. Theme press halo behind keycap border (when active & animating)
        if (pressEffectEnabled && glowStrength > 0.02f) {
            drawThemePressOuterEffect(canvas, rect, cut, hexCut, pxStep, radius, glowStrength)
        }

        // 3. Sculpted mechanical outer housing for SQUARE (Bloco Mecânico)
        val faceRect: RectF
        val faceRadius: Float
        if (activeKeyShape == HilmKeyShape.SQUARE) {
            // Outer base skirt
            keyFillPaint.shader = null
            keyFillPaint.color = blendColor(fillColor, palette.innerShadowColor, 0.56f)
            canvas.drawRoundRect(rect, radius, radius, keyFillPaint)

            // Crisp outer mechanical base border
            keyStrokePaint.strokeWidth = 1.0f * density
            keyStrokePaint.color = withAlpha(strokeColor, 145)
            canvas.drawRoundRect(rect, radius, radius, keyStrokePaint)

            val bottomWall = (2.9f * density) * (1f - 0.45f * pressDepth)
            val sideInset = 1.5f * density
            val topWall = 0.85f * density + 0.65f * density * pressDepth
            dishRect.set(
                rect.left + sideInset,
                rect.top + topWall,
                rect.right - sideInset,
                rect.bottom - bottomWall
            )
            faceRect = dishRect
            faceRadius = max(0f, radius - 0.5f * density)
        } else {
            faceRect = rect
            faceRadius = radius
        }

        // 4. Material face fill (unit-mapped zero-alloc shader OR pure 8-bit solid)
        if (finish == HilmMaterialFinish.HARD_PIXEL) {
            keyFillPaint.shader = null
            keyFillPaint.color = fillColor
        } else if (roleShader != null) {
            shaderMatrix.reset()
            shaderMatrix.setScale(max(1f, faceRect.width()), max(1f, faceRect.height()))
            shaderMatrix.postTranslate(faceRect.left, faceRect.top)
            roleShader.setLocalMatrix(shaderMatrix)
            keyFillPaint.shader = roleShader
            keyFillPaint.color = Color.WHITE
        } else {
            keyFillPaint.shader = null
            keyFillPaint.color = if (glowStrength > 0.05f && palette.pressEffectKind == HilmPressEffectKind.SOLAR_PULSE) {
                blendColor(fillColor, palette.pressGlowColor, 0.22f * glowStrength)
            } else {
                fillColor
            }
        }

        if (isCustomPolygon) {
            buildActivePolygonPath(faceRect, cut, hexCut, pxStep, keyPath)
            canvas.drawPath(keyPath, keyFillPaint)
        } else {
            canvas.drawRoundRect(faceRect, faceRadius, faceRadius, keyFillPaint)
        }
        keyFillPaint.shader = null

        // 5. Clipped interior texture, lighting, bevels & press FX
        canvas.save()
        if (isCustomPolygon) {
            canvas.clipPath(keyPath)
        } else {
            clipPath.reset()
            clipPath.addRoundRect(faceRect, faceRadius, faceRadius, Path.Direction.CW)
            canvas.clipPath(clipPath)
        }

        // Clipped material surface micro-texture (Brushed Metal grain, CRT scanlines, Pixel dither, Honeycomb shimmer)
        if (keySurfacePatternPaint.shader != null) {
            canvas.drawRect(faceRect, keySurfacePatternPaint)
        }

        if (finish == HilmMaterialFinish.HARD_PIXEL) {
            // Hard-edge L-shaped pixel art highlight & shadow ledges (zero soft gradient!)
            val pxW = 1.8f * density
            depthPaint.color = if (pressDepth > 0.25f) palette.innerShadowColor else palette.surfaceHighlight
            canvas.drawRect(faceRect.left, faceRect.top, faceRect.right, faceRect.top + pxW, depthPaint)
            canvas.drawRect(faceRect.left, faceRect.top, faceRect.left + pxW, faceRect.bottom, depthPaint)

            depthPaint.color = if (pressDepth > 0.25f) palette.surfaceHighlight else palette.innerShadowColor
            canvas.drawRect(faceRect.left, faceRect.bottom - pxW, faceRect.right, faceRect.bottom, depthPaint)
            canvas.drawRect(faceRect.right - pxW, faceRect.top, faceRect.right, faceRect.bottom, depthPaint)

            if (pressEffectEnabled && glowStrength > 0.05f) {
                depthPaint.color = withAlpha(palette.pressGlowColor, (glowStrength * 85).toInt())
                canvas.drawRect(faceRect, depthPaint)
            }
        } else {
            // Subtle upper dome/metallic sheen band (skipped for stealth OLED, wireframe, matte carbon & kintsugi porcelain)
            if (finish != HilmMaterialFinish.STEALTH_OLED &&
                finish != HilmMaterialFinish.VECTOR_WIREFRAME &&
                finish != HilmMaterialFinish.CARBON_TACTICAL &&
                finish != HilmMaterialFinish.KINTSUGI_PORCELAIN &&
                finish != HilmMaterialFinish.ASTRAL_HOROLOGY
            ) {
                val sheenRatio = when (finish) {
                    HilmMaterialFinish.BRUSHED_METAL -> 0.52f
                    HilmMaterialFinish.PRISM_GLASS,
                    HilmMaterialFinish.BOTANICAL_GLASS -> 0.45f
                    HilmMaterialFinish.SATIN_CERAMIC -> 0.36f
                    else -> 0.42f
                }
                bevelRect.set(faceRect.left, faceRect.top, faceRect.right, faceRect.top + faceRect.height() * sheenRatio)
                depthPaint.color = palette.surfaceTopTint
                canvas.drawRect(bevelRect, depthPaint)
            }

            // Theme press interior animation (liquid metal glint, laser scan, solar bloom, etc.)
            if (pressEffectEnabled && glowStrength > 0.03f) {
                drawThemePressInteriorEffect(canvas, faceRect, glowStrength)
            }

            // Faceted bevel lighting for CHAMFERED / HEXAGON vs curved inner depth for others
            if (activeKeyShape == HilmKeyShape.CHAMFERED || activeKeyShape == HilmKeyShape.HEXAGON) {
                drawPolygonFacetBevels(canvas, faceRect, cut, hexCut, pressDepth)
            } else if (finish != HilmMaterialFinish.STEALTH_OLED) {
                val bottomInsetShift = if (activeKeyShape == HilmKeyShape.SQUARE) 2.2f * density else 1.7f * density
                innerRimPaint.color = palette.innerShadowColor
                innerRimPaint.strokeWidth = if (finish == HilmMaterialFinish.BRUSHED_METAL) 2.3f * density else 1.9f * density
                if (pressDepth > 0.2f) {
                    insetRect.set(
                        faceRect.left + 0.6f * density,
                        faceRect.top + 1.2f * density * pressDepth,
                        faceRect.right - 0.6f * density,
                        faceRect.bottom + 2f * density
                    )
                } else {
                    insetRect.set(
                        faceRect.left + 0.4f * density,
                        faceRect.top - 2f * density,
                        faceRect.right - 0.4f * density,
                        faceRect.bottom - bottomInsetShift * 0.55f
                    )
                }
                if (isCustomPolygon) {
                    buildActivePolygonPath(
                        insetRect,
                        max(2f * density, cut - 0.8f * density),
                        max(3f * density, hexCut - 0.8f * density),
                        max(1.5f * density, pxStep - 0.4f * density),
                        shadowPath
                    )
                    canvas.drawPath(shadowPath, innerRimPaint)
                } else {
                    canvas.drawRoundRect(insetRect, max(0f, faceRadius - 0.8f * density), max(0f, faceRadius - 0.8f * density), innerRimPaint)
                }
            }

            // Top specular rim edge highlight
            val highlightAlphaScale = 1f - 0.55f * pressDepth
            innerRimPaint.color = scaleAlpha(palette.surfaceHighlight, highlightAlphaScale)
            innerRimPaint.strokeWidth = when (finish) {
                HilmMaterialFinish.BRUSHED_METAL -> 1.45f * density
                HilmMaterialFinish.STEALTH_OLED -> 0.8f * density
                else -> 1.0f * density
            }
            insetRect.set(
                faceRect.left + 0.7f * density,
                faceRect.top + 0.75f * density,
                faceRect.right - 0.7f * density,
                faceRect.bottom + 3f * density
            )
            if (isCustomPolygon) {
                buildActivePolygonPath(
                    insetRect,
                    max(2f * density, cut - 0.7f * density),
                    max(3f * density, hexCut - 0.7f * density),
                    max(1.5f * density, pxStep - 0.4f * density),
                    shadowPath
                )
                canvas.drawPath(shadowPath, innerRimPaint)
            } else {
                canvas.drawRoundRect(insetRect, max(0f, faceRadius - 0.7f * density), max(0f, faceRadius - 0.7f * density), innerRimPaint)
            }
        }

        // Vector Wireframe, Holo Glass, Prism Glass, Botanical Glass, Kintsugi Porcelain & Astral Horology inner trace
        if (finish == HilmMaterialFinish.VECTOR_WIREFRAME ||
            finish == HilmMaterialFinish.HOLO_GLASS ||
            finish == HilmMaterialFinish.PRISM_GLASS ||
            finish == HilmMaterialFinish.BOTANICAL_GLASS ||
            finish == HilmMaterialFinish.KINTSUGI_PORCELAIN ||
            finish == HilmMaterialFinish.ASTRAL_HOROLOGY
        ) {
            val insetAmt = if (finish == HilmMaterialFinish.PRISM_GLASS ||
                finish == HilmMaterialFinish.BOTANICAL_GLASS ||
                finish == HilmMaterialFinish.KINTSUGI_PORCELAIN ||
                finish == HilmMaterialFinish.ASTRAL_HOROLOGY
            ) {
                1.9f * density
            } else {
                2.4f * density
            }
            insetRect.set(
                faceRect.left + insetAmt,
                faceRect.top + insetAmt,
                faceRect.right - insetAmt,
                faceRect.bottom - insetAmt
            )
            innerRimPaint.strokeWidth = if (finish == HilmMaterialFinish.PRISM_GLASS ||
                finish == HilmMaterialFinish.BOTANICAL_GLASS ||
                finish == HilmMaterialFinish.KINTSUGI_PORCELAIN ||
                finish == HilmMaterialFinish.ASTRAL_HOROLOGY
            ) {
                0.7f * density
            } else {
                0.85f * density
            }
            innerRimPaint.color = when (finish) {
                HilmMaterialFinish.VECTOR_WIREFRAME -> withAlpha(strokeColor, if (isPressed) 200 else 108)
                HilmMaterialFinish.KINTSUGI_PORCELAIN -> withAlpha(
                    if (isPressed) palette.keyPressedBorder else palette.accentPrimary,
                    if (isPressed) 185 else 48
                )
                HilmMaterialFinish.ASTRAL_HOROLOGY -> withAlpha(
                    if (isPressed) palette.keyPressedBorder else palette.accentPrimary,
                    if (isPressed) 195 else 72
                )
                HilmMaterialFinish.PRISM_GLASS,
                HilmMaterialFinish.BOTANICAL_GLASS -> withAlpha(
                    if (isPressed) palette.surfaceHighlight else palette.secondaryGlowColor,
                    if (isPressed) 185 else 92
                )
                else -> withAlpha(palette.secondaryGlowColor, if (isPressed) 180 else 95)
            }
            if (isCustomPolygon) {
                buildActivePolygonPath(
                    insetRect,
                    max(1.5f * density, cut - insetAmt * 0.7f),
                    max(2.5f * density, hexCut - insetAmt * 0.7f),
                    max(1.2f * density, pxStep - insetAmt * 0.4f),
                    shadowPath
                )
                canvas.drawPath(shadowPath, innerRimPaint)
            } else {
                canvas.drawRoundRect(insetRect, max(0f, faceRadius - insetAmt), max(0f, faceRadius - insetAmt), innerRimPaint)
            }
        }

        canvas.restore()

        // 6. Outer border tailored to material finish
        keyStrokePaint.strokeWidth = when (finish) {
            HilmMaterialFinish.STEALTH_OLED -> if (isPressed || isActionKey) 1.05f * density else 0.75f * density
            HilmMaterialFinish.CARBON_TACTICAL -> if (isPressed || isActionKey) 1.35f * density else 1.1f * density
            HilmMaterialFinish.KINTSUGI_PORCELAIN -> if (isPressed || isActionKey) 1.25f * density else 0.95f * density
            HilmMaterialFinish.ASTRAL_HOROLOGY -> if (isPressed || isActionKey) 1.2f * density else 0.9f * density
            HilmMaterialFinish.HONEYCOMB_WAX -> 1.4f * density
            HilmMaterialFinish.HARD_PIXEL -> 1.45f * density
            HilmMaterialFinish.VECTOR_WIREFRAME -> 1.25f * density
            else -> 1.15f * density
        }
        keyStrokePaint.color = if (glowStrength > 0.05f) {
            blendColor(strokeColor, palette.keyPressedBorder, glowStrength * 0.85f)
        } else {
            strokeColor
        }
        if (isCustomPolygon) {
            canvas.drawPath(keyPath, keyStrokePaint)
        } else {
            canvas.drawRoundRect(faceRect, faceRadius, faceRadius, keyStrokePaint)
        }
        setGeometryAntiAlias(true)
    }

    private fun drawUnderlineKeyMaterial(
        canvas: Canvas,
        rect: RectF,
        fillColor: Int,
        strokeColor: Int,
        isPressed: Boolean,
        pressDepth: Float,
        glowStrength: Float,
        isSpaceBar: Boolean,
        isActionKey: Boolean
    ) {
        val finish = palette.materialFinish
        val wellAlpha = when (finish) {
            HilmMaterialFinish.STEALTH_OLED -> if (isPressed) 28 else 0
            HilmMaterialFinish.HARD_PIXEL -> if (isPressed || isActionKey) 72 else 34
            else -> if (isPressed || isActionKey || pressDepth > 0f) (42 + (pressDepth * 44).toInt()).coerceIn(0, 115) else 22
        }
        if (wellAlpha > 0) {
            depthPaint.color = withAlpha(fillColor, wellAlpha)
            if (finish == HilmMaterialFinish.HARD_PIXEL) {
                canvas.drawRect(rect, depthPaint)
            } else {
                canvas.drawRoundRect(rect, 4.5f * density, 4.5f * density, depthPaint)
            }
        }

        val barInset = if (isSpaceBar) 10f * density else 4.5f * density
        val barLeft = rect.left + barInset
        val barRight = rect.right - barInset
        val barY = rect.bottom - 1.8f * density
        val prevWidth = tickPaint.strokeWidth
        val prevCap = tickPaint.strokeCap

        if (glowStrength > 0.02f &&
            finish != HilmMaterialFinish.HARD_PIXEL &&
            finish != HilmMaterialFinish.CARBON_TACTICAL &&
            finish != HilmMaterialFinish.ASTRAL_HOROLOGY
        ) {
            pressHaloPaint.color = withAlpha(palette.pressGlowColor, (glowStrength * 165).toInt())
            pressHaloPaint.strokeWidth = (3.4f + glowStrength * 1.6f) * density
            canvas.drawLine(barLeft, barY, barRight, barY, pressHaloPaint)
        }

        when (finish) {
            HilmMaterialFinish.HARD_PIXEL -> {
                tickPaint.strokeCap = Paint.Cap.SQUARE
                val span = (barRight - barLeft).coerceAtLeast(8f * density)
                val segs = if (isSpaceBar) 7 else 4
                val gap = 1.6f * density
                val segW = ((span - gap * (segs - 1)) / segs).coerceAtLeast(2f * density)
                keyFillPaint.color = if (isPressed || isActionKey) palette.keyPressedBorder else strokeColor
                var x = barLeft
                for (s in 0 until segs) {
                    canvas.drawRect(x, barY - 1.2f * density, min(barRight, x + segW), barY + 1.1f * density, keyFillPaint)
                    x += segW + gap
                }
            }
            HilmMaterialFinish.VECTOR_WIREFRAME -> {
                tickPaint.strokeCap = Paint.Cap.SQUARE
                tickPaint.color = strokeColor
                tickPaint.strokeWidth = if (isPressed || isActionKey) 1.9f * density else 1.4f * density
                canvas.drawLine(barLeft, barY, barRight, barY, tickPaint)
                tickPaint.color = withAlpha(palette.secondaryGlowColor, 175)
                tickPaint.strokeWidth = 0.85f * density
                canvas.drawLine(barLeft + 2f * density, barY - 2.6f * density, barRight - 2f * density, barY - 2.6f * density, tickPaint)
            }
            HilmMaterialFinish.BRUSHED_METAL -> {
                tickPaint.strokeCap = Paint.Cap.BUTT
                tickPaint.color = palette.innerShadowColor
                tickPaint.strokeWidth = 3.0f * density
                canvas.drawLine(barLeft, barY + 0.6f * density, barRight, barY + 0.6f * density, tickPaint)
                tickPaint.color = strokeColor
                tickPaint.strokeWidth = 1.9f * density
                canvas.drawLine(barLeft, barY, barRight, barY, tickPaint)
                tickPaint.color = palette.surfaceHighlight
                tickPaint.strokeWidth = 0.9f * density
                canvas.drawLine(barLeft + 1.5f * density, barY - 0.6f * density, barRight - 1.5f * density, barY - 0.6f * density, tickPaint)
            }
            HilmMaterialFinish.HOLO_GLASS,
            HilmMaterialFinish.PRISM_GLASS,
            HilmMaterialFinish.BOTANICAL_GLASS -> {
                tickPaint.strokeCap = Paint.Cap.ROUND
                tickPaint.color = withAlpha(palette.secondaryGlowColor, if (isPressed) 185 else 110)
                tickPaint.strokeWidth = 3.4f * density
                canvas.drawLine(barLeft, barY, barRight, barY, tickPaint)
                tickPaint.color = strokeColor
                tickPaint.strokeWidth = 1.6f * density
                canvas.drawLine(barLeft, barY, barRight, barY, tickPaint)
            }
            HilmMaterialFinish.KINTSUGI_PORCELAIN -> {
                tickPaint.strokeCap = Paint.Cap.BUTT
                tickPaint.color = strokeColor
                tickPaint.strokeWidth = if (isPressed || isActionKey) 1.6f * density else 1.1f * density
                canvas.drawLine(barLeft, barY, barRight, barY, tickPaint)
                keyFillPaint.color = palette.accentSecondary
                canvas.drawCircle(barLeft + 1.5f * density, barY, 1.0f * density, keyFillPaint)
                canvas.drawCircle(barRight - 1.5f * density, barY, 1.0f * density, keyFillPaint)
            }
            HilmMaterialFinish.ASTRAL_HOROLOGY -> {
                tickPaint.strokeCap = Paint.Cap.BUTT
                tickPaint.color = strokeColor
                tickPaint.strokeWidth = if (isPressed || isActionKey) 1.5f * density else 1.0f * density
                canvas.drawLine(barLeft, barY, barRight, barY, tickPaint)
                tickPaint.color = palette.accentSecondary
                tickPaint.strokeWidth = 0.85f * density
                canvas.drawLine(barLeft, barY - 2.2f * density, barLeft, barY + 1.2f * density, tickPaint)
                canvas.drawLine(barRight, barY - 2.2f * density, barRight, barY + 1.2f * density, tickPaint)
            }
            HilmMaterialFinish.STEALTH_OLED -> {
                tickPaint.strokeCap = Paint.Cap.ROUND
                tickPaint.color = if (isPressed || isActionKey) strokeColor else withAlpha(palette.surfaceHighlight, 95)
                tickPaint.strokeWidth = if (isPressed || isActionKey) 1.7f * density else 0.95f * density
                canvas.drawLine(barLeft + 2f * density, barY, barRight - 2f * density, barY, tickPaint)
            }
            HilmMaterialFinish.HONEYCOMB_WAX -> {
                tickPaint.strokeCap = Paint.Cap.BUTT
                tickPaint.color = strokeColor
                tickPaint.strokeWidth = 2.2f * density
                canvas.drawLine(barLeft + 2f * density, barY, barRight - 2f * density, barY, tickPaint)
                keyFillPaint.color = palette.accentPrimary
                canvas.drawCircle(barLeft + 1.5f * density, barY, 1.3f * density, keyFillPaint)
                canvas.drawCircle(barRight - 1.5f * density, barY, 1.3f * density, keyFillPaint)
            }
            else -> {
                tickPaint.color = palette.innerShadowColor
                tickPaint.strokeWidth = 2.6f * density
                canvas.drawLine(barLeft, barY + 0.9f * density, barRight, barY + 0.9f * density, tickPaint)

                tickPaint.color = strokeColor
                tickPaint.strokeWidth = if (isPressed || isActionKey) 2.2f * density else 1.5f * density
                canvas.drawLine(barLeft, barY, barRight, barY, tickPaint)

                tickPaint.color = palette.surfaceHighlight
                tickPaint.strokeWidth = 0.8f * density
                canvas.drawLine(barLeft + 2f * density, barY - 0.5f * density, barRight - 2f * density, barY - 0.5f * density, tickPaint)
            }
        }

        tickPaint.strokeWidth = prevWidth
        tickPaint.strokeCap = prevCap
    }

    private fun drawPolygonFacetBevels(
        canvas: Canvas,
        rect: RectF,
        cut: Float,
        hexCut: Float,
        pressDepth: Float
    ) {
        val alphaScale = 1f - 0.45f * pressDepth
        val prevCap = tickPaint.strokeCap
        val prevWidth = tickPaint.strokeWidth
        tickPaint.strokeCap = Paint.Cap.ROUND
        tickPaint.strokeWidth = if (palette.materialFinish == HilmMaterialFinish.BRUSHED_METAL) 1.7f * density else 1.35f * density

        if (activeKeyShape == HilmKeyShape.HEXAGON) {
            val cx = hexCut.coerceAtMost(rect.width() * 0.38f)
            val midY = rect.centerY()
            val inset = 0.8f * density

            // Top + upper-left diagonal light facets
            tickPaint.color = scaleAlpha(palette.surfaceHighlight, alphaScale)
            canvas.drawLine(rect.left + inset, midY, rect.left + cx, rect.top + inset, tickPaint)
            canvas.drawLine(rect.left + cx, rect.top + inset, rect.right - cx, rect.top + inset, tickPaint)

            // Bottom + lower-right diagonal shadow facets
            tickPaint.color = palette.innerShadowColor
            canvas.drawLine(rect.right - inset, midY, rect.right - cx, rect.bottom - inset, tickPaint)
            canvas.drawLine(rect.left + cx, rect.bottom - inset, rect.right - cx, rect.bottom - inset, tickPaint)
        } else {
            val inset = 0.8f * density
            // Upper-left + top + upper-left chamfer highlight
            tickPaint.color = scaleAlpha(palette.surfaceHighlight, alphaScale)
            canvas.drawLine(rect.left + inset, rect.bottom - cut, rect.left + inset, rect.top + cut, tickPaint)
            canvas.drawLine(rect.left + inset, rect.top + cut, rect.left + cut, rect.top + inset, tickPaint)
            canvas.drawLine(rect.left + cut, rect.top + inset, rect.right - cut, rect.top + inset, tickPaint)

            // Bottom + lower-right chamfer + right wall shadow
            tickPaint.color = palette.innerShadowColor
            canvas.drawLine(rect.right - inset, rect.top + cut, rect.right - inset, rect.bottom - cut, tickPaint)
            canvas.drawLine(rect.right - inset, rect.bottom - cut, rect.right - cut, rect.bottom - inset, tickPaint)
            canvas.drawLine(rect.left + cut, rect.bottom - inset, rect.right - cut, rect.bottom - inset, tickPaint)
        }

        tickPaint.strokeWidth = prevWidth
        tickPaint.strokeCap = prevCap
    }

    private fun drawThemePressOuterEffect(
        canvas: Canvas,
        rect: RectF,
        cut: Float,
        hexCut: Float,
        pxStep: Float,
        radius: Float,
        glowStrength: Float
    ) {
        if (palette.materialFinish == HilmMaterialFinish.HARD_PIXEL ||
            palette.materialFinish == HilmMaterialFinish.CARBON_TACTICAL ||
            palette.materialFinish == HilmMaterialFinish.ASTRAL_HOROLOGY
        ) return
        val expand = when (palette.pressEffectKind) {
            HilmPressEffectKind.SOLAR_PULSE -> (1.0f + (1f - glowStrength) * 2.4f) * density
            HilmPressEffectKind.ORBITAL_GLOW -> (1.2f + (1f - glowStrength) * 1.4f) * density
            HilmPressEffectKind.TECH_SCAN -> 1.1f * density
            HilmPressEffectKind.METALLIC_SHEEN -> 0.8f * density
            HilmPressEffectKind.CRT_FLASH -> 0.6f * density
        }
        shadowRect.set(rect.left - expand, rect.top - expand, rect.right + expand, rect.bottom + expand)
        val haloAlpha = when (palette.pressEffectKind) {
            HilmPressEffectKind.SOLAR_PULSE -> (glowStrength * 185).toInt()
            HilmPressEffectKind.ORBITAL_GLOW -> (glowStrength * 155).toInt()
            HilmPressEffectKind.TECH_SCAN -> (glowStrength * 170).toInt()
            HilmPressEffectKind.METALLIC_SHEEN -> (glowStrength * 130).toInt()
            HilmPressEffectKind.CRT_FLASH -> (glowStrength * 165).toInt()
        }
        pressHaloPaint.color = withAlpha(palette.pressGlowColor, haloAlpha)
        pressHaloPaint.strokeWidth = when (palette.pressEffectKind) {
            HilmPressEffectKind.SOLAR_PULSE -> (2.2f + glowStrength * 1.8f) * density
            HilmPressEffectKind.CRT_FLASH -> 1.8f * density
            else -> 2.1f * density
        }

        when (activeKeyShape) {
            HilmKeyShape.CHAMFERED, HilmKeyShape.HEXAGON, HilmKeyShape.PIXEL -> {
                buildActivePolygonPath(
                    shadowRect,
                    cut + expand * 0.5f,
                    hexCut + expand * 0.5f,
                    pxStep + expand * 0.35f,
                    shadowPath
                )
                canvas.drawPath(shadowPath, pressHaloPaint)
            }
            else -> {
                canvas.drawRoundRect(shadowRect, radius + expand, radius + expand, pressHaloPaint)
            }
        }
    }

    private fun drawThemePressInteriorEffect(
        canvas: Canvas,
        rect: RectF,
        glowStrength: Float
    ) {
        when (palette.pressEffectKind) {
            HilmPressEffectKind.METALLIC_SHEEN -> {
                val sweep = 1f - glowStrength
                val stripeX = rect.left - rect.width() * 0.2f + rect.width() * 1.4f * sweep
                val stripeW = rect.width() * 0.34f
                depthPaint.color = withAlpha(Color.WHITE, (glowStrength * 88).toInt())
                shadowPath.reset()
                shadowPath.moveTo(stripeX, rect.top)
                shadowPath.lineTo(stripeX + stripeW, rect.top)
                shadowPath.lineTo(stripeX + stripeW - rect.height() * 0.45f, rect.bottom)
                shadowPath.lineTo(stripeX - rect.height() * 0.45f, rect.bottom)
                shadowPath.close()
                canvas.drawPath(shadowPath, depthPaint)
            }
            HilmPressEffectKind.TECH_SCAN -> {
                val scanY = rect.top + rect.height() * (1f - glowStrength)
                depthPaint.color = withAlpha(palette.pressGlowColor, (glowStrength * 105).toInt())
                bevelRect.set(rect.left, scanY - 1.5f * density, rect.right, scanY + 1.5f * density)
                canvas.drawRect(bevelRect, depthPaint)
            }
            HilmPressEffectKind.SOLAR_PULSE -> {
                depthPaint.color = withAlpha(palette.accentSecondary, (glowStrength * 58).toInt())
                canvas.drawRect(rect, depthPaint)
            }
            HilmPressEffectKind.ORBITAL_GLOW -> {
                depthPaint.color = withAlpha(palette.pressGlowColor, (glowStrength * 48).toInt())
                canvas.drawRect(rect, depthPaint)
            }
            HilmPressEffectKind.CRT_FLASH -> {
                depthPaint.color = withAlpha(palette.pressGlowColor, (glowStrength * 42).toInt())
                canvas.drawRect(rect, depthPaint)
            }
        }
    }

    private fun setGeometryAntiAlias(enabled: Boolean) {
        keyFillPaint.isAntiAlias = enabled
        keyStrokePaint.isAntiAlias = enabled
        depthPaint.isAntiAlias = enabled
        innerRimPaint.isAntiAlias = enabled
        pressHaloPaint.isAntiAlias = enabled
        tickPaint.isAntiAlias = enabled
    }

    private fun rebuildMaterialShaders() {
        val finish = palette.materialFinish
        normalKeyShader = createUnitRoleShader(finish, palette.keyFill, palette.keyFillCenter, palette.keyFillBottom)
        specialKeyShader = createUnitRoleShader(
            finish,
            palette.keySpecialFill,
            blendColor(palette.keySpecialFill, palette.keyFillCenter, 0.42f),
            blendColor(palette.keySpecialFill, palette.innerShadowColor, 0.48f)
        )
        actionKeyShader = createUnitRoleShader(
            finish,
            palette.keyActionFill,
            blendColor(palette.keyActionFill, palette.accentPrimary, 0.24f),
            blendColor(palette.keyActionFill, palette.innerShadowColor, 0.45f)
        )
        pressedKeyShader = createUnitRoleShader(
            finish,
            palette.keyPressedFill,
            blendColor(palette.keyPressedFill, palette.pressGlowColor, 0.28f),
            blendColor(palette.keyPressedFill, palette.innerShadowColor, 0.35f)
        )
    }

    private fun createUnitRoleShader(
        finish: HilmMaterialFinish,
        mid: Int,
        center: Int,
        bottom: Int
    ): Shader? {
        return when (finish) {
            HilmMaterialFinish.HARD_PIXEL -> null
            HilmMaterialFinish.BRUSHED_METAL -> LinearGradient(
                0f, 0f, 0f, 1f,
                intArrayOf(
                    blendColor(center, Color.WHITE, 0.22f),
                    center,
                    mid,
                    bottom,
                    blendColor(mid, Color.WHITE, 0.08f)
                ),
                floatArrayOf(0f, 0.24f, 0.56f, 0.86f, 1f),
                Shader.TileMode.CLAMP
            )
            HilmMaterialFinish.HOLO_GLASS -> LinearGradient(
                0f, 0f, 1f, 1f,
                intArrayOf(mid, center, bottom),
                floatArrayOf(0f, 0.48f, 1f),
                Shader.TileMode.CLAMP
            )
            HilmMaterialFinish.PRISM_GLASS,
            HilmMaterialFinish.BOTANICAL_GLASS -> LinearGradient(
                0f, 0f, 1f, 1f,
                intArrayOf(
                    blendColor(mid, palette.surfaceHighlight, 0.12f),
                    center,
                    bottom
                ),
                floatArrayOf(0f, 0.45f, 1f),
                Shader.TileMode.CLAMP
            )
            HilmMaterialFinish.SOLAR_CORE,
            HilmMaterialFinish.HONEYCOMB_WAX,
            HilmMaterialFinish.SATIN_CERAMIC,
            HilmMaterialFinish.TACTICAL_HUD -> RadialGradient(
                0.5f, 0.45f, 0.72f,
                intArrayOf(center, mid, bottom),
                floatArrayOf(0f, 0.58f, 1f),
                Shader.TileMode.CLAMP
            )
            HilmMaterialFinish.VECTOR_WIREFRAME,
            HilmMaterialFinish.CRT_PHOSPHOR,
            HilmMaterialFinish.CARBON_TACTICAL,
            HilmMaterialFinish.KINTSUGI_PORCELAIN,
            HilmMaterialFinish.ASTRAL_HOROLOGY,
            HilmMaterialFinish.STEALTH_OLED -> LinearGradient(
                0f, 0f, 0f, 1f,
                intArrayOf(center, mid, bottom),
                floatArrayOf(0f, 0.5f, 1f),
                Shader.TileMode.CLAMP
            )
        }
    }

    private fun ensureMaterialAssets(w: Float, h: Float) {
        if (bgShaderHeight != height) {
            bgPaint.shader = LinearGradient(
                0f, 0f, 0f, h,
                palette.backgroundTop,
                palette.backgroundBottom,
                Shader.TileMode.CLAMP
            )
            bgShaderHeight = height
        }

        if (bgAuraShaderWidth != width) {
            bgAuraPaint.shader = when (palette.materialFinish) {
                HilmMaterialFinish.HOLO_GLASS,
                HilmMaterialFinish.PRISM_GLASS,
                HilmMaterialFinish.BOTANICAL_GLASS,
                HilmMaterialFinish.SOLAR_CORE,
                HilmMaterialFinish.HONEYCOMB_WAX -> RadialGradient(
                    w * 0.5f,
                    0f,
                    max(w * 0.7f, 120f),
                    intArrayOf(
                        withAlpha(palette.accentPrimary, 42),
                        withAlpha(palette.secondaryGlowColor, 20),
                        Color.TRANSPARENT
                    ),
                    floatArrayOf(0f, 0.52f, 1f),
                    Shader.TileMode.CLAMP
                )
                else -> null
            }
            bgAuraShaderWidth = width
        }

        if (cachedPatternThemeId != palette.id || normalKeyShader == null) {
            rebuildMaterialShaders()
            buildBackgroundAndKeyPatterns()
            cachedPatternThemeId = palette.id
        }
    }

    private fun buildBackgroundAndKeyPatterns() {
        val finish = palette.materialFinish
        bgPatternPaint.shader = null
        keySurfacePatternPaint.shader = null

        when (finish) {
            HilmMaterialFinish.VECTOR_WIREFRAME -> {
                val sz = (18f * density).toInt().coerceAtLeast(16)
                val bmp = Bitmap.createBitmap(sz, sz, Bitmap.Config.ARGB_8888)
                val c = Canvas(bmp)
                val p = Paint().apply {
                    color = palette.bgPatternColor
                    strokeWidth = max(1f, 0.8f * density)
                }
                c.drawLine(0f, 0f, sz.toFloat(), 0f, p)
                c.drawLine(0f, 0f, 0f, sz.toFloat(), p)
                bgPatternPaint.shader = BitmapShader(bmp, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)
            }
            HilmMaterialFinish.BRUSHED_METAL -> {
                val tw = (44f * density).toInt().coerceAtLeast(24)
                val th = (12f * density).toInt().coerceAtLeast(10)
                val bmp = Bitmap.createBitmap(tw, th, Bitmap.Config.ARGB_8888)
                val c = Canvas(bmp)
                val p = Paint().apply { strokeWidth = 1f }
                for (row in 0 until th step 2) {
                    p.color = if (row % 4 == 0) Color.argb(18, 255, 255, 255) else Color.argb(18, 0, 0, 0)
                    c.drawLine(0f, row.toFloat(), tw.toFloat(), row.toFloat(), p)
                }
                val shader = BitmapShader(bmp, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)
                bgPatternPaint.shader = shader
                keySurfacePatternPaint.shader = shader
            }
            HilmMaterialFinish.CRT_PHOSPHOR -> {
                val sz = (4f * density).toInt().coerceAtLeast(4)
                val bmp = Bitmap.createBitmap(sz, sz, Bitmap.Config.ARGB_8888)
                val c = Canvas(bmp)
                val p = Paint().apply { color = Color.argb(48, 0, 0, 0) }
                c.drawRect(0f, 0f, sz.toFloat(), sz * 0.45f, p)
                val pGlow = Paint().apply { color = withAlpha(palette.bgPatternColor, 18) }
                c.drawRect(0f, sz * 0.45f, sz.toFloat(), sz * 0.72f, pGlow)
                val shader = BitmapShader(bmp, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)
                bgPatternPaint.shader = shader
                keySurfacePatternPaint.shader = shader
            }
            HilmMaterialFinish.HONEYCOMB_WAX -> {
                val tw = (24f * density).toInt().coerceAtLeast(20)
                val th = (18f * density).toInt().coerceAtLeast(16)
                val bmp = Bitmap.createBitmap(tw, th, Bitmap.Config.ARGB_8888)
                val c = Canvas(bmp)
                val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.STROKE
                    strokeWidth = max(1f, 0.9f * density)
                    color = palette.bgPatternColor
                }
                val wF = tw.toFloat()
                val hF = th.toFloat()
                val path = Path().apply {
                    moveTo(0f, hF * 0.5f)
                    lineTo(wF * 0.25f, 0f)
                    lineTo(wF * 0.75f, 0f)
                    lineTo(wF, hF * 0.5f)
                    lineTo(wF * 0.75f, hF)
                    lineTo(wF * 0.25f, hF)
                    close()
                }
                c.drawPath(path, p)
                bgPatternPaint.shader = BitmapShader(bmp, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)
            }
            HilmMaterialFinish.HARD_PIXEL -> {
                val sz = (6f * density).toInt().coerceAtLeast(6)
                val bmp = Bitmap.createBitmap(sz, sz, Bitmap.Config.ARGB_8888)
                val c = Canvas(bmp)
                val half = sz / 2f
                val p = Paint().apply { color = palette.bgPatternColor }
                c.drawRect(0f, 0f, half, half, p)
                c.drawRect(half, half, sz.toFloat(), sz.toFloat(), p)
                val shader = BitmapShader(bmp, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)
                bgPatternPaint.isFilterBitmap = false
                bgPatternPaint.shader = shader
            }
            HilmMaterialFinish.CARBON_TACTICAL -> {
                val sz = (8f * density).toInt().coerceAtLeast(8)
                val bmp = Bitmap.createBitmap(sz, sz, Bitmap.Config.ARGB_8888)
                val c = Canvas(bmp)
                val darkWeave = Paint().apply {
                    color = Color.argb(38, 0, 0, 0)
                    strokeWidth = max(1f, 0.9f * density)
                }
                val lightWeave = Paint().apply {
                    color = Color.argb(22, 244, 246, 249)
                    strokeWidth = max(1f, 0.8f * density)
                }
                val s = sz.toFloat()
                c.drawLine(0f, s, s, 0f, darkWeave)
                c.drawLine(0f, 0f, s, s, lightWeave)
                val shader = BitmapShader(bmp, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)
                bgPatternPaint.shader = shader
                keySurfacePatternPaint.shader = shader
            }
            HilmMaterialFinish.TACTICAL_HUD -> {
                val sz = (20f * density).toInt().coerceAtLeast(16)
                val bmp = Bitmap.createBitmap(sz, sz, Bitmap.Config.ARGB_8888)
                val c = Canvas(bmp)
                val p = Paint().apply { color = palette.bgPatternColor }
                val dot = max(1f, 1.2f * density)
                c.drawRect(0f, 0f, dot, dot, p)
                bgPatternPaint.shader = BitmapShader(bmp, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)
            }
            HilmMaterialFinish.SATIN_CERAMIC -> {
                val sz = (10f * density).toInt().coerceAtLeast(8)
                val bmp = Bitmap.createBitmap(sz, sz, Bitmap.Config.ARGB_8888)
                val c = Canvas(bmp)
                val p = Paint().apply {
                    color = palette.bgPatternColor
                    strokeWidth = 1f
                }
                c.drawLine(0f, sz.toFloat(), sz.toFloat(), 0f, p)
                bgPatternPaint.shader = BitmapShader(bmp, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)
            }
            HilmMaterialFinish.PRISM_GLASS -> {
                val sz = (20f * density).toInt().coerceAtLeast(16)
                val bmp = Bitmap.createBitmap(sz, sz, Bitmap.Config.ARGB_8888)
                val c = Canvas(bmp)
                val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = palette.bgPatternColor
                    strokeWidth = max(0.8f, 0.7f * density)
                }
                val s = sz.toFloat()
                c.drawLine(0f, s * 0.5f, s * 0.5f, 0f, p)
                c.drawLine(s * 0.5f, 0f, s, s * 0.5f, p)
                c.drawLine(s, s * 0.5f, s * 0.5f, s, p)
                c.drawLine(s * 0.5f, s, 0f, s * 0.5f, p)
                bgPatternPaint.shader = BitmapShader(bmp, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)
            }
            HilmMaterialFinish.BOTANICAL_GLASS -> {
                val sz = (24f * density).toInt().coerceAtLeast(18)
                val bmp = Bitmap.createBitmap(sz, sz, Bitmap.Config.ARGB_8888)
                val c = Canvas(bmp)
                val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.STROKE
                    color = palette.bgPatternColor
                    strokeWidth = max(0.8f, 0.75f * density)
                }
                val s = sz.toFloat()
                val leafPath = Path().apply {
                    moveTo(0f, s * 0.75f)
                    quadTo(s * 0.45f, s * 0.18f, s, s * 0.25f)
                    moveTo(0f, s * 0.25f)
                    quadTo(s * 0.52f, s * 0.82f, s, s * 0.75f)
                }
                c.drawPath(leafPath, p)
                val sporePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = withAlpha(palette.accentSecondary, 34)
                }
                c.drawCircle(s * 0.5f, s * 0.5f, max(1f, 1.1f * density), sporePaint)
                bgPatternPaint.shader = BitmapShader(bmp, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)
            }
            HilmMaterialFinish.KINTSUGI_PORCELAIN -> {
                val sz = (28f * density).toInt().coerceAtLeast(22)
                val bmp = Bitmap.createBitmap(sz, sz, Bitmap.Config.ARGB_8888)
                val c = Canvas(bmp)
                val seamPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.STROKE
                    color = palette.bgPatternColor
                    strokeWidth = max(0.8f, 0.75f * density)
                }
                val s = sz.toFloat()
                val crackPath = Path().apply {
                    moveTo(0f, s * 0.68f)
                    lineTo(s * 0.28f, s * 0.52f)
                    lineTo(s * 0.44f, s * 0.28f)
                    lineTo(s * 0.74f, s * 0.36f)
                    lineTo(s, s * 0.16f)
                    moveTo(s * 0.44f, s * 0.28f)
                    lineTo(s * 0.56f, s * 0.76f)
                    lineTo(s, s * 0.88f)
                }
                c.drawPath(crackPath, seamPaint)
                val fleckPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = withAlpha(palette.accentPrimary, 56)
                }
                c.drawCircle(s * 0.44f, s * 0.28f, max(1f, 1.15f * density), fleckPaint)
                c.drawCircle(s * 0.56f, s * 0.76f, max(0.9f, 0.9f * density), fleckPaint)
                bgPatternPaint.shader = BitmapShader(bmp, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)
            }
            HilmMaterialFinish.ASTRAL_HOROLOGY -> {
                val sz = (30f * density).toInt().coerceAtLeast(24)
                val bmp = Bitmap.createBitmap(sz, sz, Bitmap.Config.ARGB_8888)
                val c = Canvas(bmp)
                val arcPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.STROKE
                    color = palette.bgPatternColor
                    strokeWidth = max(0.75f, 0.68f * density)
                }
                val s = sz.toFloat()
                c.drawCircle(s * 0.5f, s * 0.5f, s * 0.42f, arcPaint)
                c.drawLine(0f, s * 0.5f, s * 0.16f, s * 0.5f, arcPaint)
                c.drawLine(s * 0.84f, s * 0.5f, s, s * 0.5f, arcPaint)
                val starPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = withAlpha(palette.accentSecondary, 42)
                }
                c.drawCircle(s * 0.5f, s * 0.08f, max(0.85f, 0.85f * density), starPaint)
                c.drawCircle(s * 0.5f, s * 0.92f, max(0.85f, 0.85f * density), starPaint)
                bgPatternPaint.shader = BitmapShader(bmp, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)
            }
            else -> Unit
        }
    }

    private fun drawTopHorizonRail(canvas: Canvas, w: Float) {
        topLinePaint.color = palette.topBarBorder
        topLinePaint.strokeWidth = 1.6f * density
        canvas.drawLine(0f, 1f * density, w, 1f * density, topLinePaint)

        when (palette.materialFinish) {
            HilmMaterialFinish.VECTOR_WIREFRAME,
            HilmMaterialFinish.CARBON_TACTICAL,
            HilmMaterialFinish.TACTICAL_HUD -> {
                topLinePaint.color = withAlpha(palette.accentSecondary, 145)
                topLinePaint.strokeWidth = 0.85f * density
                canvas.drawLine(12f * density, 3.2f * density, w - 12f * density, 3.2f * density, topLinePaint)
            }
            HilmMaterialFinish.SATIN_CERAMIC -> {
                topLinePaint.color = withAlpha(palette.accentSecondary, 175)
                topLinePaint.strokeWidth = 1.4f * density
                canvas.drawLine(w * 0.34f, 1f * density, w * 0.66f, 1f * density, topLinePaint)
            }
            HilmMaterialFinish.PRISM_GLASS,
            HilmMaterialFinish.BOTANICAL_GLASS -> {
                topLinePaint.color = withAlpha(palette.accentSecondary, 165)
                topLinePaint.strokeWidth = 1.25f * density
                canvas.drawLine(w * 0.24f, 1f * density, w * 0.76f, 1f * density, topLinePaint)
                topLinePaint.color = withAlpha(palette.surfaceHighlight, 200)
                topLinePaint.strokeWidth = 0.9f * density
                canvas.drawLine(w * 0.41f, 2.2f * density, w * 0.59f, 2.2f * density, topLinePaint)
            }
            HilmMaterialFinish.KINTSUGI_PORCELAIN -> {
                topLinePaint.color = withAlpha(palette.accentSecondary, 185)
                topLinePaint.strokeWidth = 0.9f * density
                canvas.drawLine(w * 0.32f, 1f * density, w * 0.68f, 1f * density, topLinePaint)
                topLinePaint.color = withAlpha(palette.accentPrimary, 210)
                topLinePaint.strokeWidth = 0.85f * density
                canvas.drawLine(10f * density, 2.5f * density, 28f * density, 2.5f * density, topLinePaint)
                canvas.drawLine(w - 28f * density, 2.5f * density, w - 10f * density, 2.5f * density, topLinePaint)
            }
            HilmMaterialFinish.ASTRAL_HOROLOGY -> {
                topLinePaint.color = withAlpha(palette.accentSecondary, 185)
                topLinePaint.strokeWidth = 0.85f * density
                canvas.drawLine(w * 0.30f, 1f * density, w * 0.70f, 1f * density, topLinePaint)
                topLinePaint.color = withAlpha(palette.accentPrimary, 210)
                topLinePaint.strokeWidth = 0.85f * density
                for (i in 0..3) {
                    val tx = (12f + i * 5f) * density
                    val tickH = if (i == 0 || i == 3) 4.0f * density else 2.6f * density
                    canvas.drawLine(tx, 1f * density, tx, 1f * density + tickH, topLinePaint)
                    canvas.drawLine(w - tx, 1f * density, w - tx, 1f * density + tickH, topLinePaint)
                }
            }
            HilmMaterialFinish.BRUSHED_METAL -> {
                topLinePaint.color = palette.surfaceHighlight
                topLinePaint.strokeWidth = 0.9f * density
                canvas.drawLine(0f, 2.2f * density, w, 2.2f * density, topLinePaint)
            }
            else -> Unit
        }
    }

    private fun withAlpha(color: Int, alpha: Int): Int {
        return (color and 0x00FFFFFF) or (alpha.coerceIn(0, 255) shl 24)
    }

    private fun scaleAlpha(color: Int, factor: Float): Int {
        val baseA = (color ushr 24) and 0xFF
        val scaled = (baseA * factor).toInt().coerceIn(0, 255)
        return (color and 0x00FFFFFF) or (scaled shl 24)
    }

    private fun blendColor(c1: Int, c2: Int, ratio: Float): Int {
        val t = ratio.coerceIn(0f, 1f)
        val inv = 1f - t
        val a = ((Color.alpha(c1) * inv) + (Color.alpha(c2) * t)).toInt().coerceIn(0, 255)
        val r = ((Color.red(c1) * inv) + (Color.red(c2) * t)).toInt().coerceIn(0, 255)
        val g = ((Color.green(c1) * inv) + (Color.green(c2) * t)).toInt().coerceIn(0, 255)
        val b = ((Color.blue(c1) * inv) + (Color.blue(c2) * t)).toInt().coerceIn(0, 255)
        return Color.argb(a, r, g, b)
    }

    private fun truncateText(input: String, maxWidth: Float, paint: Paint): String {
        if (input.isEmpty() || paint.measureText(input) <= maxWidth) return input
        val ellipsis = "…"
        val ellW = paint.measureText(ellipsis)
        val avail = (maxWidth - ellW).coerceAtLeast(8f * density)
        val count = paint.breakText(input, true, avail, null)
        return if (count > 0) input.substring(0, count).trimEnd() + ellipsis else ellipsis
    }

    private fun buildActivePolygonPath(
        rect: RectF,
        cut: Float,
        hexCut: Float,
        pxStep: Float,
        out: Path
    ) {
        when (activeKeyShape) {
            HilmKeyShape.HEXAGON -> buildHexagonPath(rect, hexCut, out)
            HilmKeyShape.PIXEL -> buildPixelPath(rect, pxStep, out)
            else -> buildChamferPath(rect, cut, out)
        }
    }

    private fun buildChamferPath(rect: RectF, cut: Float, out: Path) {
        out.reset()
        out.moveTo(rect.left + cut, rect.top)
        out.lineTo(rect.right - cut, rect.top)
        out.lineTo(rect.right, rect.top + cut)
        out.lineTo(rect.right, rect.bottom - cut)
        out.lineTo(rect.right - cut, rect.bottom)
        out.lineTo(rect.left + cut, rect.bottom)
        out.lineTo(rect.left, rect.bottom - cut)
        out.lineTo(rect.left, rect.top + cut)
        out.close()
    }

    private fun buildHexagonPath(rect: RectF, cutX: Float, out: Path) {
        val cx = cutX.coerceAtMost(rect.width() * 0.38f)
        val midY = rect.centerY()
        out.reset()
        out.moveTo(rect.left + cx, rect.top)
        out.lineTo(rect.right - cx, rect.top)
        out.lineTo(rect.right, midY)
        out.lineTo(rect.right - cx, rect.bottom)
        out.lineTo(rect.left + cx, rect.bottom)
        out.lineTo(rect.left, midY)
        out.close()
    }

    private fun buildPixelPath(rect: RectF, step: Float, out: Path) {
        val s = step.coerceAtMost(min(rect.width(), rect.height()) * 0.3f)
        out.reset()
        out.moveTo(rect.left + s, rect.top)
        out.lineTo(rect.right - s, rect.top)
        out.lineTo(rect.right - s, rect.top + s)
        out.lineTo(rect.right, rect.top + s)
        out.lineTo(rect.right, rect.bottom - s)
        out.lineTo(rect.right - s, rect.bottom - s)
        out.lineTo(rect.right - s, rect.bottom)
        out.lineTo(rect.left + s, rect.bottom)
        out.lineTo(rect.left + s, rect.bottom - s)
        out.lineTo(rect.left, rect.bottom - s)
        out.lineTo(rect.left, rect.top + s)
        out.lineTo(rect.left + s, rect.top + s)
        out.close()
    }

    private fun drawKeyPreview(canvas: Canvas, slot: KeySlot) {
        val r = slot.rect
        val previewW = max(r.width() * 1.18f, 38f * density)
        val previewH = 44f * density
        val left = (r.centerX() - previewW * 0.5f).coerceIn(4f * density, width - previewW - 4f * density)
        val bottom = r.top - 4f * density
        val top = max(2f * density, bottom - previewH)
        previewRect.set(left, top, left + previewW, top + previewH)

        popupFillPaint.color = palette.popupFill
        canvas.drawRoundRect(previewRect, 8f * density, 8f * density, popupFillPaint)
        popupStrokePaint.color = palette.popupBorder
        canvas.drawRoundRect(previewRect, 8f * density, 8f * density, popupStrokePaint)

        primaryTextPaint.textSize = 22f * density
        primaryTextPaint.color = palette.accentPrimary
        val baseline = previewRect.centerY() - (primaryTextPaint.descent() + primaryTextPaint.ascent()) * 0.5f
        canvas.drawText(slot.key.label, previewRect.centerX(), baseline, primaryTextPaint)
    }

    private fun openAccentPopup(slot: KeySlot, variants: List<String>) {
        val cellW = 38f * density
        val popupW = variants.size * cellW + 10f * density
        val popupH = 44f * density
        val maxLeft = (width - popupW - 4f * density).coerceAtLeast(4f * density)
        val left = (slot.rect.centerX() - popupW * 0.5f).coerceIn(4f * density, maxLeft)
        val top = (slot.rect.top - popupH - 4f * density).coerceAtLeast(2f * density)
        accentPopup = AccentPopupState(
            anchorRect = slot.rect,
            variants = variants,
            popupRect = RectF(left, top, left + popupW, top + popupH),
            cellWidth = cellW,
            selectedIndex = 0
        )
    }

    private fun drawAccentPopup(canvas: Canvas, popup: AccentPopupState) {
        popupFillPaint.color = palette.popupFill
        canvas.drawRoundRect(popup.popupRect, 9f * density, 9f * density, popupFillPaint)
        popupStrokePaint.color = palette.popupBorder
        canvas.drawRoundRect(popup.popupRect, 9f * density, 9f * density, popupStrokePaint)

        val padX = 5f * density
        val cellTop = popup.popupRect.top + 4f * density
        val cellBottom = popup.popupRect.bottom - 4f * density
        primaryTextPaint.textSize = 18f * density

        popup.variants.forEachIndexed { index, ch ->
            val cLeft = popup.popupRect.left + padX + index * popup.cellWidth
            val cRight = cLeft + popup.cellWidth
            if (index == popup.selectedIndex) {
                scratchRect.set(cLeft + 1.5f * density, cellTop, cRight - 1.5f * density, cellBottom)
                keyFillPaint.color = palette.popupHighlightFill
                canvas.drawRoundRect(scratchRect, 6f * density, 6f * density, keyFillPaint)
                primaryTextPaint.color = palette.backgroundTop
            } else {
                primaryTextPaint.color = palette.textPrimary
            }
            val cy = (cellTop + cellBottom) * 0.5f - (primaryTextPaint.descent() + primaryTextPaint.ascent()) * 0.5f
            canvas.drawText(ch, (cLeft + cRight) * 0.5f, cy, primaryTextPaint)
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                val x = event.x
                val y = event.y
                activePointerId = event.getPointerId(0)
                handlePointerDown(x, y)
                return true
            }

            MotionEvent.ACTION_POINTER_DOWN -> {
                if (activePanel == KeyboardPanel.KEYS) {
                    val current = activeSlot
                    if (current != null && !longPressConsumed && accentPopup == null &&
                        (current.key.action is KeyAction.Character || current.key.action == KeyAction.Space)
                    ) {
                        commitKeyAction(current.key)
                    }
                    releaseKeyAnim(activeSlotIndex)
                    mainHandler.removeCallbacks(longPressRunnable)
                    mainHandler.removeCallbacks(backspaceRepeatRunnable)
                    accentPopup = null
                    longPressConsumed = false

                    val index = event.actionIndex
                    activePointerId = event.getPointerId(index)
                    handlePointerDown(event.getX(index), event.getY(index))
                }
                return true
            }

            MotionEvent.ACTION_MOVE -> {
                val index = event.findPointerIndex(activePointerId)
                if (index < 0) return true
                val x = event.getX(index)
                val y = event.getY(index)

                if (activePanel != KeyboardPanel.KEYS) {
                    val dy = lastDragY - y
                    lastDragY = y
                    if (!isDraggingPanel && abs(y - downY) > 10f * density && pressedPanelTarget >= 100) {
                        isDraggingPanel = true
                        pressedPanelTarget = 0
                    }
                    if (isDraggingPanel) {
                        if (activePanel == KeyboardPanel.EMOJI) {
                            emojiScrollY = (emojiScrollY + dy).coerceIn(0f, maxEmojiScroll())
                        } else {
                            clipboardScrollY = (clipboardScrollY + dy).coerceIn(0f, maxClipboardScroll())
                        }
                        invalidate()
                    }
                    return true
                }

                val popup = accentPopup
                if (popup != null) {
                    val relX = x - (popup.popupRect.left + 5f * density)
                    val nextIdx = (relX / popup.cellWidth).toInt().coerceIn(0, popup.variants.lastIndex)
                    if (nextIdx != popup.selectedIndex) {
                        popup.selectedIndex = nextIdx
                        invalidate()
                    }
                    return true
                }

                if (!longPressConsumed && (abs(x - downX) > 22f * density || abs(y - downY) > 22f * density)) {
                    mainHandler.removeCallbacks(longPressRunnable)
                    val hoveredIdx = findKeyIndexAt(x, y)
                    if (hoveredIdx >= 0 && hoveredIdx != activeSlotIndex) {
                        releaseKeyAnim(activeSlotIndex)
                        activeSlotIndex = hoveredIdx
                        activeSlot = keySlots[hoveredIdx]
                        startKeyAnim(hoveredIdx)
                        invalidate()
                    }
                }
                return true
            }

            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP -> {
                val pointerIndex = event.actionIndex
                val pointerId = event.getPointerId(pointerIndex)
                if (pointerId != activePointerId) return true

                val x = event.getX(pointerIndex)
                val y = event.getY(pointerIndex)
                mainHandler.removeCallbacks(longPressRunnable)
                mainHandler.removeCallbacks(backspaceRepeatRunnable)
                releaseKeyAnim(activeSlotIndex)

                when {
                    pressedSuggestionIndex in 0 until suggestions.size && activePanel == KeyboardPanel.KEYS -> {
                        val idx = pressedSuggestionIndex
                        val rect = suggestionRects[idx]
                        if (x >= rect.left - 4f * density && x <= rect.right + 4f * density && y <= headerHeightPx + 10f * density) {
                            listener?.onSuggestionSelected(idx, suggestions[idx].text)
                        }
                    }
                    pressedHeaderButton == 1 -> if (headerSwitchRect.contains(x, y)) listener?.onSwitchIme()
                    pressedHeaderButton == 2 -> if (headerHideRect.contains(x, y)) listener?.onHideKeyboard()
                    pressedHeaderButton == 3 -> if (headerEmojiRect.contains(x, y)) togglePanel(KeyboardPanel.EMOJI)
                    pressedHeaderButton == 4 -> if (headerClipboardRect.contains(x, y)) togglePanel(KeyboardPanel.CLIPBOARD)
                    activePanel != KeyboardPanel.KEYS -> {
                        if (!isDraggingPanel && !longPressConsumed) {
                            handlePanelTapUp(x, y)
                        }
                    }
                    else -> {
                        val popup = accentPopup
                        if (popup != null) {
                            val chosen = popup.variants[popup.selectedIndex]
                            commitCharacter(chosen)
                        } else if (!longPressConsumed) {
                            activeSlot?.let { commitKeyAction(it.key) }
                        }
                    }
                }

                activeSlot = null
                activeSlotIndex = -1
                activePointerId = MotionEvent.INVALID_POINTER_ID
                pressedHeaderButton = 0
                pressedSuggestionIndex = -1
                pressedPanelTarget = 0
                isDraggingPanel = false
                longPressConsumed = false
                accentPopup = null
                invalidate()
                return true
            }

            MotionEvent.ACTION_CANCEL -> {
                cancelPendingGestures()
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    private fun togglePanel(target: KeyboardPanel) {
        activePanel = if (activePanel == target) KeyboardPanel.KEYS else target
        if (activePanel == KeyboardPanel.EMOJI) {
            emojiScrollY = 0f
            if (emojiCategoryIndex == 0 && recentEmojis.isEmpty()) {
                emojiCategoryIndex = 1
            }
        } else if (activePanel == KeyboardPanel.CLIPBOARD) {
            clipboardScrollY = 0f
            listener?.onRequestClipboardRefresh()
        }
    }

    private fun handlePointerDown(x: Float, y: Float) {
        downX = x
        downY = y
        lastDragY = y
        isDraggingPanel = false
        longPressConsumed = false
        accentPopup = null
        pressedSuggestionIndex = -1
        pressedPanelTarget = 0

        if (y <= headerHeightPx && activePanel == KeyboardPanel.KEYS) {
            for (i in 0 until suggestions.size.coerceAtMost(3)) {
                if (suggestionRects[i].contains(x, y)) {
                    pressedSuggestionIndex = i
                    pressedHeaderButton = 0
                    activeSlot = null
                    activeSlotIndex = -1
                    performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                    invalidate()
                    return
                }
            }
        }

        when {
            headerEmojiRect.contains(x, y) -> {
                pressedHeaderButton = 3
                activeSlot = null
                activeSlotIndex = -1
                performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                invalidate()
                return
            }
            headerClipboardRect.contains(x, y) -> {
                pressedHeaderButton = 4
                activeSlot = null
                activeSlotIndex = -1
                performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                invalidate()
                return
            }
            headerSwitchRect.contains(x, y) -> {
                pressedHeaderButton = 1
                activeSlot = null
                activeSlotIndex = -1
                performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                invalidate()
                return
            }
            headerHideRect.contains(x, y) -> {
                pressedHeaderButton = 2
                activeSlot = null
                activeSlotIndex = -1
                performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                invalidate()
                return
            }
        }

        pressedHeaderButton = 0

        if (activePanel != KeyboardPanel.KEYS) {
            handlePanelPointerDown(x, y)
            invalidate()
            return
        }

        val slotIdx = findKeyIndexAt(x, y)
        activeSlotIndex = slotIdx
        val slot = if (slotIdx >= 0) keySlots[slotIdx] else null
        activeSlot = slot
        if (slot != null) {
            performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
            startKeyAnim(slotIdx)
            when {
                slot.key.action == KeyAction.Backspace -> {
                    mainHandler.postDelayed(longPressRunnable, 360L)
                }
                slot.key.action == KeyAction.Space -> {
                    mainHandler.postDelayed(longPressRunnable, 480L)
                }
                slot.key.action is KeyAction.Character && slot.key.longPressVariants.isNotEmpty() -> {
                    mainHandler.postDelayed(longPressRunnable, 310L)
                }
            }
        }
        invalidate()
    }

    private fun handlePanelPointerDown(x: Float, y: Float) {
        when {
            panelAbcRect.contains(x, y) -> {
                pressedPanelTarget = 1
                performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                return
            }
            panelMiddleRect.contains(x, y) -> {
                pressedPanelTarget = 2
                performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                return
            }
            panelBackspaceRect.contains(x, y) -> {
                pressedPanelTarget = 3
                performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                mainHandler.postDelayed(longPressRunnable, 360L)
                return
            }
        }

        if (activePanel == KeyboardPanel.EMOJI) {
            for (i in emojiTabRects.indices) {
                if (emojiTabRects[i].contains(x, y)) {
                    pressedPanelTarget = 10 + i
                    performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                    return
                }
            }
            val (gridTop, gridBottom) = emojiGridBounds()
            if (y in gridTop..gridBottom) {
                val cellIndex = findEmojiIndexAt(x, y)
                if (cellIndex >= 0) {
                    pressedPanelTarget = 100 + cellIndex
                }
            }
        } else if (activePanel == KeyboardPanel.CLIPBOARD) {
            if (clipClearRect.contains(x, y)) {
                pressedPanelTarget = 4
                performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                return
            }
            val (listTop, listBottom) = clipboardListBounds()
            if (y in listTop..listBottom) {
                val hit = findClipboardTargetAt(x, y)
                if (hit >= 0) {
                    pressedPanelTarget = 200 + hit
                }
            }
        }
    }

    private fun handlePanelTapUp(x: Float, y: Float) {
        when {
            pressedPanelTarget == 1 && panelAbcRect.contains(x, y) -> {
                activePanel = KeyboardPanel.KEYS
                return
            }
            pressedPanelTarget == 2 && panelMiddleRect.contains(x, y) -> {
                if (activePanel == KeyboardPanel.EMOJI) {
                    listener?.onCommitRawText(" ")
                } else if (activePanel == KeyboardPanel.CLIPBOARD) {
                    val topClip = clipboardEntries.firstOrNull()
                    if (topClip != null) {
                        listener?.onCommitRawText(topClip.text)
                        activePanel = KeyboardPanel.KEYS
                    }
                }
                return
            }
            pressedPanelTarget == 3 && panelBackspaceRect.contains(x, y) -> {
                listener?.onBackspace()
                return
            }
        }

        if (activePanel == KeyboardPanel.EMOJI) {
            if (pressedPanelTarget in 10 until 10 + emojiTabRects.size) {
                val tabIdx = pressedPanelTarget - 10
                if (emojiTabRects[tabIdx].contains(x, y)) {
                    emojiCategoryIndex = tabIdx
                    emojiScrollY = 0f
                }
                return
            }
            if (pressedPanelTarget >= 100) {
                val idx = pressedPanelTarget - 100
                val list = currentEmojiList()
                if (idx in list.indices) {
                    performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                    listener?.onEmojiSelected(list[idx])
                }
            }
        } else if (activePanel == KeyboardPanel.CLIPBOARD) {
            if (pressedPanelTarget == 4 && clipClearRect.contains(x, y)) {
                listener?.onClipboardClearUnpinned()
                return
            }
            if (pressedPanelTarget >= 200) {
                val encoded = pressedPanelTarget - 200
                val entryIdx = encoded / 3
                val actionKind = encoded % 3
                val entry = clipboardEntries.getOrNull(entryIdx) ?: return
                performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                when (actionKind) {
                    0 -> {
                        listener?.onCommitRawText(entry.text)
                        activePanel = KeyboardPanel.KEYS
                    }
                    1 -> listener?.onClipboardTogglePin(entry.id)
                    2 -> listener?.onClipboardRemove(entry.id)
                }
            }
        }
    }

    private fun findEmojiIndexAt(x: Float, y: Float): Int {
        val (gridTop, gridBottom) = emojiGridBounds()
        if (y < gridTop || y > gridBottom || width <= 0) return -1
        val padX = 7f * density
        val cellW = (width - padX * 2f) / EMOJI_COLUMNS
        val cellH = EMOJI_ROW_DP * density
        val col = ((x - padX) / cellW).toInt()
        val row = ((y - gridTop + emojiScrollY) / cellH).toInt()
        if (col < 0 || col >= EMOJI_COLUMNS || row < 0) return -1
        val idx = row * EMOJI_COLUMNS + col
        return if (idx in currentEmojiList().indices) idx else -1
    }

    private fun findClipboardTargetAt(x: Float, y: Float): Int {
        val (listTop, listBottom) = clipboardListBounds()
        if (y < listTop || y > listBottom || width <= 0) return -1
        val pad = 8f * density
        val cardH = CLIP_CARD_DP * density
        val step = (CLIP_CARD_DP + CLIP_GAP_DP) * density
        val relY = y - listTop + clipboardScrollY
        val idx = (relY / step).toInt()
        if (idx !in clipboardEntries.indices) return -1
        val insideCardY = relY - idx * step
        if (insideCardY > cardH || x < pad || x > width - pad) return -1

        val btnSize = 28f * density
        val delLeft = (width - pad) - 6f * density - btnSize
        val pinLeft = delLeft - 4f * density - btnSize
        val kind = when {
            x >= delLeft -> 2
            x >= pinLeft -> 1
            else -> 0
        }
        return idx * 3 + kind
    }

    private fun findKeyIndexAt(x: Float, y: Float): Int {
        for (i in 0 until keySlots.size) {
            if (keySlots[i].rect.contains(x, y)) return i
        }
        var bestIdx = -1
        var bestDist = Float.MAX_VALUE
        val maxSnap = 12f * density
        for (i in 0 until keySlots.size) {
            val r = keySlots[i].rect
            val dx = when {
                x < r.left -> r.left - x
                x > r.right -> x - r.right
                else -> 0f
            }
            val dy = when {
                y < r.top -> r.top - y
                y > r.bottom -> y - r.bottom
                else -> 0f
            }
            val dist = dx + dy
            if (dist <= maxSnap && dist < bestDist) {
                bestDist = dist
                bestIdx = i
            }
        }
        return bestIdx
    }

    private fun commitKeyAction(key: KeyboardKey) {
        when (val action = key.action) {
            is KeyAction.Character -> commitCharacter(action.value)
            KeyAction.Space -> listener?.onCommitText(" ")
            KeyAction.Backspace -> listener?.onBackspace()
            KeyAction.Enter -> listener?.onEnter()
            KeyAction.Shift -> handleShiftTap()
            KeyAction.ToggleSymbols -> {
                mode = when (mode) {
                    KeyboardMode.ALPHA -> KeyboardMode.SYMBOLS_1
                    else -> KeyboardMode.ALPHA
                }
                rebuildKeySlots()
            }
            KeyAction.ToggleAltSymbols -> {
                mode = if (mode == KeyboardMode.SYMBOLS_1) KeyboardMode.SYMBOLS_2 else KeyboardMode.SYMBOLS_1
                rebuildKeySlots()
            }
        }
    }

    private fun commitCharacter(value: String) {
        listener?.onCommitText(value)
        if (mode == KeyboardMode.ALPHA && shiftState == ShiftState.SHIFTED) {
            shiftState = ShiftState.OFF
            rebuildKeySlots()
        }
    }

    private fun handleShiftTap() {
        if (mode != KeyboardMode.ALPHA) return
        val now = System.currentTimeMillis()
        val isDoubleTap = (now - lastShiftTapTime) <= 320L
        lastShiftTapTime = now

        shiftState = when {
            isDoubleTap && shiftState != ShiftState.CAPS_LOCK -> ShiftState.CAPS_LOCK
            shiftState == ShiftState.OFF -> ShiftState.SHIFTED
            else -> ShiftState.OFF
        }
        rebuildKeySlots()
    }

    companion object {
        private const val EMOJI_COLUMNS = 8
        private const val EMOJI_ROW_DP = 46f
        private const val CLIP_CARD_DP = 52f
        private const val CLIP_GAP_DP = 6f
        private const val MAX_ANIM_SLOTS = 8
        private const val PRESS_DOWN_MS = 48f
        private const val PRESS_RELEASE_MS = 145f
    }
}
