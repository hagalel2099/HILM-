package com.nossouniverso.launcher.ime

import android.content.Context
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.os.Handler
import android.os.Looper
import android.util.AttributeSet
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

class HilmKeyboardView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    interface Listener {
        fun onCommitText(text: String)
        fun onBackspace()
        fun onEnter()
        fun onSwitchIme()
        fun onHideKeyboard()
        fun onSuggestionSelected(word: String)
    }

    private data class KeySlot(
        val key: KeyboardKey,
        val rect: RectF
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
    private var mode: KeyboardMode = KeyboardMode.ALPHA
    private var shiftState: ShiftState = ShiftState.OFF
    private var enterLabel: String = "↵"

    private val density = resources.displayMetrics.density
    private val headerHeightPx = 38f * density
    private val rowHeightPx = 51f * density
    private val bottomPaddingPx = 10f * density
    private val horizontalPaddingPx = 5f * density
    private val keyGapX = 4.5f * density
    private val keyGapY = 6f * density
    private var keyCornerRadius = 7.5f * density

    private val keySlots = ArrayList<KeySlot>(44)
    private val headerSwitchRect = RectF()
    private val headerHideRect = RectF()
    private val scratchRect = RectF()
    private val previewRect = RectF()

    private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val topLinePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val keyFillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val keyStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.15f * density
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
    private val altTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.RIGHT
        textSize = 9.5f * density
        typeface = Typeface.create("sans-serif", Typeface.NORMAL)
    }
    private val badgeTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.LEFT
        textSize = 10.5f * density
        letterSpacing = 0.08f
        typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
    }
    private val popupFillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val popupStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.4f * density
    }

    private var bgShaderHeight = -1

    private var activeSlot: KeySlot? = null
    private var activePointerId: Int = MotionEvent.INVALID_POINTER_ID
    private var pressedHeaderButton: Int = 0 // 1 = switch, 2 = hide
    private var pressedSuggestionIndex: Int = -1
    private var downX = 0f
    private var downY = 0f
    private var lastShiftTapTime = 0L
    private var longPressConsumed = false
    private var accentPopup: AccentPopupState? = null
    private var suggestions: List<WordSuggestion> = emptyList()
    private val suggestionRects = arrayOf(RectF(), RectF(), RectF())
    private val suggestionTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        textSize = 12.5f * density
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    }

    private val mainHandler = Handler(Looper.getMainLooper())

    private val longPressRunnable = Runnable {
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
                activeSlot = null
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
            if (activeSlot?.key?.action == KeyAction.Backspace) {
                listener?.onBackspace()
                mainHandler.postDelayed(this, 52L)
            }
        }
    }

    fun applyTheme(themeId: String) {
        val next = HilmKeyboardThemeProvider.forTheme(themeId)
        if (next != palette) {
            palette = next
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
            altTextPaint.typeface = secondaryFace
            bgShaderHeight = -1
            invalidate()
        }
    }

    fun setSuggestions(next: List<WordSuggestion>) {
        suggestions = next.take(3)
        rebuildSuggestionRects()
        invalidate()
    }

    fun configureInput(newMode: KeyboardMode, newEnterLabel: String, autoShift: Boolean) {
        mode = newMode
        enterLabel = newEnterLabel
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

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val desiredWidth = MeasureSpec.getSize(widthMeasureSpec)
        val desiredHeight = (headerHeightPx + rowHeightPx * 4f + bottomPaddingPx).toInt()
        setMeasuredDimension(desiredWidth, resolveSize(desiredHeight, heightMeasureSpec))
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        bgShaderHeight = -1
        rebuildHeaderRects(w.toFloat())
        rebuildKeySlots()
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        cancelPendingGestures()
    }

    fun cancelPendingGestures() {
        mainHandler.removeCallbacks(longPressRunnable)
        mainHandler.removeCallbacks(backspaceRepeatRunnable)
        activeSlot = null
        activePointerId = MotionEvent.INVALID_POINTER_ID
        pressedHeaderButton = 0
        pressedSuggestionIndex = -1
        longPressConsumed = false
        accentPopup = null
        invalidate()
    }

    private fun rebuildHeaderRects(viewWidth: Float) {
        val btnW = 38f * density
        val btnH = headerHeightPx - 8f * density
        val top = 4f * density
        val rightEdge = viewWidth - 8f * density
        headerHideRect.set(rightEdge - btnW, top, rightEdge, top + btnH)
        headerSwitchRect.set(headerHideRect.left - 6f * density - btnW, top, headerHideRect.left - 6f * density, top + btnH)
        rebuildSuggestionRects()
    }

    private fun rebuildSuggestionRects() {
        val count = suggestions.size.coerceAtMost(3)
        if (count == 0 || width <= 0) return
        val startX = 8f * density
        val endX = (headerSwitchRect.left - 8f * density).coerceAtLeast(startX + 40f * density)
        val gap = 4.5f * density
        val totalW = endX - startX
        val chipW = ((totalW - gap * (count - 1)) / count).coerceAtLeast(24f * density)
        val top = 5f * density
        val bottom = headerHeightPx - 5f * density
        for (i in 0 until count) {
            val left = startX + i * (chipW + gap)
            suggestionRects[i].set(left, top, left + chipW, bottom)
        }
    }

    private fun rebuildKeySlots() {
        keySlots.clear()
        val totalW = width.toFloat()
        if (totalW <= 0f) return

        val rows = HilmKeyboardLayoutBuilder.buildRows(mode, shiftState, enterLabel)
        val usableW = totalW - horizontalPaddingPx * 2f
        val startY = headerHeightPx + 2f * density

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

        if (bgShaderHeight != height) {
            bgPaint.shader = LinearGradient(
                0f, 0f, 0f, h,
                palette.backgroundTop,
                palette.backgroundBottom,
                Shader.TileMode.CLAMP
            )
            bgShaderHeight = height
        }

        // Background + top HUD hairline
        canvas.drawRect(0f, 0f, w, h, bgPaint)
        topLinePaint.color = palette.topBarBorder
        topLinePaint.strokeWidth = 1.5f * density
        canvas.drawLine(0f, 1f * density, w, 1f * density, topLinePaint)

        drawHeaderStrip(canvas)

        for (i in 0 until keySlots.size) {
            val slot = keySlots[i]
            val isPressed = activeSlot === slot
            drawKey(canvas, slot, isPressed)
        }

        // Floating key preview or long-press accent selector
        val popup = accentPopup
        if (popup != null) {
            drawAccentPopup(canvas, popup)
        } else {
            val pressed = activeSlot
            if (pressed != null && pressed.key.action is KeyAction.Character) {
                drawKeyPreview(canvas, pressed)
            }
        }
    }

    private fun drawHeaderStrip(canvas: Canvas) {
        if (suggestions.isEmpty()) {
            // Left theme badge when idle
            val badgeLeft = 10f * density
            val badgeTop = 7f * density
            val badgeBottom = headerHeightPx - 7f * density
            val badgeWidth = badgeTextPaint.measureText(palette.badgeText) + 18f * density
            scratchRect.set(badgeLeft, badgeTop, badgeLeft + badgeWidth, badgeBottom)

            keyFillPaint.color = palette.keySpecialFill
            canvas.drawRoundRect(scratchRect, 5f * density, 5f * density, keyFillPaint)
            keyStrokePaint.color = palette.keyBorder
            canvas.drawRoundRect(scratchRect, 5f * density, 5f * density, keyStrokePaint)

            badgeTextPaint.color = palette.accentPrimary
            val badgeCy = scratchRect.centerY() - (badgeTextPaint.descent() + badgeTextPaint.ascent()) * 0.5f
            canvas.drawText(palette.badgeText, badgeLeft + 9f * density, badgeCy, badgeTextPaint)
        } else {
            // Up to 3 clickable PT-BR suggestion chips
            for (i in 0 until suggestions.size.coerceAtMost(3)) {
                val item = suggestions[i]
                val rect = suggestionRects[i]
                val isPressed = pressedSuggestionIndex == i

                keyFillPaint.color = when {
                    isPressed -> palette.keyPressedFill
                    item.isPrimaryCorrection -> palette.keyActionFill
                    else -> palette.keySpecialFill
                }
                canvas.drawRoundRect(rect, 6f * density, 6f * density, keyFillPaint)

                keyStrokePaint.color = when {
                    isPressed -> palette.keyPressedBorder
                    item.isPrimaryCorrection -> palette.accentPrimary
                    else -> palette.keyBorder
                }
                canvas.drawRoundRect(rect, 6f * density, 6f * density, keyStrokePaint)

                val maxTextW = (rect.width() - 10f * density).coerceAtLeast(16f * density)
                var textSize = 12.5f * density
                suggestionTextPaint.textSize = textSize
                if (suggestionTextPaint.measureText(item.text) > maxTextW) {
                    textSize = 10.5f * density
                    suggestionTextPaint.textSize = textSize
                }
                suggestionTextPaint.isFakeBoldText = item.isPrimaryCorrection
                suggestionTextPaint.color = when {
                    item.isPrimaryCorrection -> palette.accentPrimary
                    else -> palette.textPrimary
                }
                val baseline = rect.centerY() - (suggestionTextPaint.descent() + suggestionTextPaint.ascent()) * 0.5f
                canvas.drawText(item.text, rect.centerX(), baseline, suggestionTextPaint)
            }
            suggestionTextPaint.isFakeBoldText = false
        }

        // Switch IME button (globe icon)
        drawHeaderButtonFrame(canvas, headerSwitchRect, pressedHeaderButton == 1)
        val cx = headerSwitchRect.centerX()
        val cy = headerSwitchRect.centerY()
        val r = 6.5f * density
        tickPaint.color = palette.accentPrimary
        tickPaint.style = Paint.Style.STROKE
        canvas.drawCircle(cx, cy, r, tickPaint)
        canvas.drawLine(cx - r, cy, cx + r, cy, tickPaint)
        scratchRect.set(cx - r * 0.48f, cy - r, cx + r * 0.48f, cy + r)
        canvas.drawOval(scratchRect, tickPaint)

        // Hide keyboard button (chevron down)
        drawHeaderButtonFrame(canvas, headerHideRect, pressedHeaderButton == 2)
        val hx = headerHideRect.centerX()
        val hy = headerHideRect.centerY()
        val hw = 5.5f * density
        val hh = 3.2f * density
        tickPaint.color = palette.textSecondary
        canvas.drawLine(hx - hw, hy - hh * 0.5f, hx, hy + hh, tickPaint)
        canvas.drawLine(hx, hy + hh, hx + hw, hy - hh * 0.5f, tickPaint)
    }

    private fun drawHeaderButtonFrame(canvas: Canvas, rect: RectF, pressed: Boolean) {
        keyFillPaint.color = if (pressed) palette.keyPressedFill else palette.keySpecialFill
        canvas.drawRoundRect(rect, 5.5f * density, 5.5f * density, keyFillPaint)
        keyStrokePaint.color = if (pressed) palette.keyPressedBorder else palette.keyBorder
        canvas.drawRoundRect(rect, 5.5f * density, 5.5f * density, keyStrokePaint)
    }

    private fun drawKey(canvas: Canvas, slot: KeySlot, isPressed: Boolean) {
        val key = slot.key
        val rect = slot.rect
        val isShiftActive = key.action == KeyAction.Shift && shiftState != ShiftState.OFF

        keyFillPaint.color = when {
            isPressed -> palette.keyPressedFill
            key.isAction -> palette.keyActionFill
            isShiftActive -> palette.keyPressedFill
            key.isSpecial -> palette.keySpecialFill
            else -> palette.keyFill
        }
        canvas.drawRoundRect(rect, keyCornerRadius, keyCornerRadius, keyFillPaint)

        keyStrokePaint.color = when {
            isPressed -> palette.keyPressedBorder
            key.isAction || isShiftActive -> palette.accentPrimary
            key.isSpecial -> palette.keySpecialBorder
            else -> palette.keyBorder
        }
        canvas.drawRoundRect(rect, keyCornerRadius, keyCornerRadius, keyStrokePaint)

        // Subtle HUD corner ticks on action / special keys
        if (key.isAction || key.action == KeyAction.Space || isShiftActive) {
            tickPaint.color = if (key.isAction || isShiftActive) palette.accentPrimary else palette.accentSecondary
            val tickLen = 4.5f * density
            val inset = 2.5f * density
            canvas.drawLine(rect.left + inset, rect.top + inset + tickLen, rect.left + inset, rect.top + inset, tickPaint)
            canvas.drawLine(rect.left + inset, rect.top + inset, rect.left + inset + tickLen, rect.top + inset, tickPaint)
            canvas.drawLine(rect.right - inset - tickLen, rect.bottom - inset, rect.right - inset, rect.bottom - inset, tickPaint)
            canvas.drawLine(rect.right - inset, rect.bottom - inset - tickLen, rect.right - inset, rect.bottom - inset, tickPaint)
        }

        // Caps lock indicator dot
        if (key.action == KeyAction.Shift && shiftState == ShiftState.CAPS_LOCK) {
            keyFillPaint.color = palette.accentPrimary
            canvas.drawCircle(rect.right - 7f * density, rect.top + 7f * density, 2.4f * density, keyFillPaint)
        }

        // Main key label
        val labelLen = key.label.length
        primaryTextPaint.textSize = when {
            key.action == KeyAction.Space -> 11f * density
            key.isAction && labelLen > 2 -> 12.5f * density
            labelLen > 2 -> 13f * density
            else -> 18.5f * density
        }
        primaryTextPaint.color = when {
            key.isAction -> palette.actionTextColor
            key.action == KeyAction.Space -> palette.textSecondary
            isShiftActive -> palette.accentPrimary
            else -> palette.textPrimary
        }

        val textBaseline = rect.centerY() - (primaryTextPaint.descent() + primaryTextPaint.ascent()) * 0.5f
        canvas.drawText(key.label, rect.centerX(), textBaseline, primaryTextPaint)

        // Top-right alt hint (numbers on Q..P, punctuation alternates)
        val hint = key.altHint
        if (!hint.isNullOrEmpty()) {
            altTextPaint.color = palette.textSecondary
            canvas.drawText(hint, rect.right - 4.5f * density, rect.top + 11.5f * density, altTextPaint)
        }
    }

    private fun drawKeyPreview(canvas: Canvas, slot: KeySlot) {
        val r = slot.rect
        val previewW = max(r.width() * 1.18f, 36f * density)
        val previewH = 40f * density
        val left = (r.centerX() - previewW * 0.5f).coerceIn(4f * density, width - previewW - 4f * density)
        val bottom = r.top - 4f * density
        val top = max(2f * density, bottom - previewH)
        previewRect.set(left, top, left + previewW, top + previewH)

        popupFillPaint.color = palette.popupFill
        canvas.drawRoundRect(previewRect, 8f * density, 8f * density, popupFillPaint)
        popupStrokePaint.color = palette.popupBorder
        canvas.drawRoundRect(previewRect, 8f * density, 8f * density, popupStrokePaint)

        primaryTextPaint.textSize = 21f * density
        primaryTextPaint.color = palette.accentPrimary
        val baseline = previewRect.centerY() - (primaryTextPaint.descent() + primaryTextPaint.ascent()) * 0.5f
        canvas.drawText(slot.key.label, previewRect.centerX(), baseline, primaryTextPaint)
    }

    private fun openAccentPopup(slot: KeySlot, variants: List<String>) {
        val cellW = 36f * density
        val popupW = variants.size * cellW + 10f * density
        val popupH = 40f * density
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
                // Fast two-thumb typing: commit current character key immediately before switching pointer
                val current = activeSlot
                if (current != null && !longPressConsumed && accentPopup == null &&
                    (current.key.action is KeyAction.Character || current.key.action == KeyAction.Space)
                ) {
                    commitKeyAction(current.key)
                }
                mainHandler.removeCallbacks(longPressRunnable)
                mainHandler.removeCallbacks(backspaceRepeatRunnable)
                accentPopup = null
                longPressConsumed = false

                val index = event.actionIndex
                activePointerId = event.getPointerId(index)
                handlePointerDown(event.getX(index), event.getY(index))
                return true
            }

            MotionEvent.ACTION_MOVE -> {
                val index = event.findPointerIndex(activePointerId)
                if (index < 0) return true
                val x = event.getX(index)
                val y = event.getY(index)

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

                // Cancel long-press if user slides noticeably away from key
                if (!longPressConsumed && (abs(x - downX) > 22f * density || abs(y - downY) > 22f * density)) {
                    mainHandler.removeCallbacks(longPressRunnable)
                    val hovered = findKeyAt(x, y)
                    if (hovered != null && hovered !== activeSlot) {
                        activeSlot = hovered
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

                when {
                    pressedSuggestionIndex in 0 until suggestions.size -> {
                        val idx = pressedSuggestionIndex
                        val rect = suggestionRects[idx]
                        if (x >= rect.left - 4f * density && x <= rect.right + 4f * density && y <= headerHeightPx + 10f * density) {
                            listener?.onSuggestionSelected(suggestions[idx].text)
                        }
                    }
                    pressedHeaderButton == 1 -> if (headerSwitchRect.contains(x, y)) listener?.onSwitchIme()
                    pressedHeaderButton == 2 -> if (headerHideRect.contains(x, y)) listener?.onHideKeyboard()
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
                activePointerId = MotionEvent.INVALID_POINTER_ID
                pressedHeaderButton = 0
                pressedSuggestionIndex = -1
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

    private fun handlePointerDown(x: Float, y: Float) {
        downX = x
        downY = y
        longPressConsumed = false
        accentPopup = null
        pressedSuggestionIndex = -1

        if (y <= headerHeightPx) {
            for (i in 0 until suggestions.size.coerceAtMost(3)) {
                if (suggestionRects[i].contains(x, y)) {
                    pressedSuggestionIndex = i
                    pressedHeaderButton = 0
                    activeSlot = null
                    performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                    invalidate()
                    return
                }
            }
        }

        if (headerSwitchRect.contains(x, y)) {
            pressedHeaderButton = 1
            activeSlot = null
            performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
            invalidate()
            return
        }
        if (headerHideRect.contains(x, y)) {
            pressedHeaderButton = 2
            activeSlot = null
            performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
            invalidate()
            return
        }

        pressedHeaderButton = 0
        val slot = findKeyAt(x, y)
        activeSlot = slot
        if (slot != null) {
            performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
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

    private fun findKeyAt(x: Float, y: Float): KeySlot? {
        // Direct hit first
        for (i in 0 until keySlots.size) {
            if (keySlots[i].rect.contains(x, y)) return keySlots[i]
        }
        // Fallback: closest key within small gap tolerance so taps between keys never feel dead
        var best: KeySlot? = null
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
                best = keySlots[i]
            }
        }
        return best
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
}
