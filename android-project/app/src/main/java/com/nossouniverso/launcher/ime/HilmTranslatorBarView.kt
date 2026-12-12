package com.nossouniverso.launcher.ime

import android.content.Context
import android.content.res.Configuration
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.util.AttributeSet
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import com.nossouniverso.launcher.R
import kotlin.math.roundToInt

class HilmTranslatorBarView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : LinearLayout(context, attrs) {

    interface Listener {
        fun onSelectPair(pair: TranslatorLanguagePair)
        fun onTriggerTranslate()
        fun onConfirmInsertTranslation()
        fun onEditSourceRequested()
        fun onClearSourceBuffer()
        fun onPasteClipboardIntoTranslator()
        fun onDownloadMissingModel()
        fun onCancelTranslator()
    }

    var listener: Listener? = null

    private val density = resources.displayMetrics.density
    private var localizedContext: Context = context
    private var palette: HilmKeyboardPalette = HilmKeyboardThemeProvider.forTheme("default")
    private var activePair: TranslatorLanguagePair = HilmTranslatorCatalog.findById(null)
    private var currentStage: TranslatorJobStage = TranslatorJobStage.IDLE
    private var lastErrorKind: TranslatorErrorKind? = null
    private var currentStageDetail: String = ""
    private var sourceBufferText: String = ""
    private var translatedResultText: String = ""
    private var canPasteFromClipboard: Boolean = false
    private var currentModelOfflineReady: Boolean? = null

    private val pairButtons = LinkedHashMap<String, TextView>()
    private val morePairsButton: TextView
    private val closeButton: TextView

    private val textBoxContainer: LinearLayout
    private val txtBufferDisplay: TextView
    private val btnInlinePaste: TextView
    private val btnInlineClear: TextView

    private val progressBusy: ProgressBar
    private val btnPrimaryAction: TextView
    private val btnSecondaryEdit: TextView
    private val txtStatusLine: TextView
    private val btnErrorAction: TextView

    init {
        orientation = VERTICAL
        val padH = dp(8)
        val padV = dp(4)
        setPadding(padH, padV, padH, padV)

        // Row 1: Language pair selector + extended toggle + cancel button
        val topRow = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, 0, 1.0f)
        }

        val pairsScroll = HorizontalScrollView(context).apply {
            isHorizontalScrollBarEnabled = false
            layoutParams = LayoutParams(0, LayoutParams.MATCH_PARENT, 1f)
        }
        val pairsStrip = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        HilmTranslatorCatalog.primaryPairs.forEach { pair ->
            val btn = createChipTextView(pair.compactLabel).apply {
                setOnClickListener { listener?.onSelectPair(pair) }
            }
            pairButtons[pair.id] = btn
            pairsStrip.addView(btn, LayoutParams(LayoutParams.WRAP_CONTENT, dp(24)).apply {
                marginEnd = dp(4)
            })
        }

        morePairsButton = createChipTextView("⋯").apply {
            contentDescription = localizedContext.getString(R.string.ime_translator_more_pairs_cd)
            setOnClickListener {
                val next = HilmTranslatorCatalog.nextExtraPair(activePair)
                listener?.onSelectPair(next)
            }
        }
        pairsStrip.addView(morePairsButton, LayoutParams(LayoutParams.WRAP_CONTENT, dp(24)).apply {
            marginEnd = dp(4)
        })
        pairsScroll.addView(pairsStrip)
        topRow.addView(pairsScroll)

        closeButton = TextView(context).apply {
            text = "✕"
            gravity = Gravity.CENTER
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            contentDescription = localizedContext.getString(R.string.ime_translator_cancel_cd)
            setOnClickListener { listener?.onCancelTranslator() }
        }
        topRow.addView(closeButton, LayoutParams(dp(34), dp(26)).apply {
            marginStart = dp(4)
        })
        addView(topRow)

        // Row 2: Source / Preview display box + Action buttons
        val middleRow = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, 0, 1.45f).apply {
                topMargin = dp(3)
                bottomMargin = dp(2)
            }
        }

        textBoxContainer = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(8), dp(2), dp(6), dp(2))
            layoutParams = LayoutParams(0, LayoutParams.MATCH_PARENT, 1f)
        }

        txtBufferDisplay = TextView(context).apply {
            maxLines = 2
            ellipsize = TextUtils.TruncateAt.START
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f)
        }
        textBoxContainer.addView(txtBufferDisplay)

        btnInlinePaste = createInlineChipButton(localizedContext.getString(R.string.ime_translator_btn_paste)).apply {
            setOnClickListener { listener?.onPasteClipboardIntoTranslator() }
        }
        textBoxContainer.addView(btnInlinePaste, LayoutParams(LayoutParams.WRAP_CONTENT, dp(24)).apply {
            marginStart = dp(4)
        })

        btnInlineClear = TextView(context).apply {
            text = "⌫"
            gravity = Gravity.CENTER
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            contentDescription = localizedContext.getString(R.string.ime_translator_btn_clear_cd)
            setOnClickListener { listener?.onClearSourceBuffer() }
        }
        textBoxContainer.addView(btnInlineClear, LayoutParams(dp(26), dp(26)).apply {
            marginStart = dp(3)
        })

        middleRow.addView(textBoxContainer)

        progressBusy = ProgressBar(context, null, android.R.attr.progressBarStyleSmall).apply {
            isIndeterminate = true
            visibility = View.GONE
        }
        middleRow.addView(progressBusy, LayoutParams(dp(20), dp(20)).apply {
            marginStart = dp(6)
        })

        btnSecondaryEdit = createChipTextView(localizedContext.getString(R.string.ime_translator_btn_edit)).apply {
            visibility = View.GONE
            setOnClickListener { listener?.onEditSourceRequested() }
        }
        middleRow.addView(btnSecondaryEdit, LayoutParams(LayoutParams.WRAP_CONTENT, dp(32)).apply {
            marginStart = dp(5)
        })

        btnPrimaryAction = createChipTextView(localizedContext.getString(R.string.ime_translator_btn_translate)).apply {
            setOnClickListener {
                if (currentStage == TranslatorJobStage.PREVIEW_READY) {
                    listener?.onConfirmInsertTranslation()
                } else {
                    listener?.onTriggerTranslate()
                }
            }
        }
        middleRow.addView(btnPrimaryAction, LayoutParams(LayoutParams.WRAP_CONTENT, dp(32)).apply {
            marginStart = dp(5)
        })
        addView(middleRow)

        // Row 3: Offline / privacy / error status + retry/download chip
        val bottomRow = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, 0, 0.72f)
        }

        txtStatusLine = TextView(context).apply {
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.2f)
            layoutParams = LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f)
        }
        bottomRow.addView(txtStatusLine)

        btnErrorAction = TextView(context).apply {
            maxLines = 1
            gravity = Gravity.CENTER
            setPadding(dp(7), dp(1), dp(7), dp(1))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f)
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            visibility = View.GONE
            setOnClickListener {
                if (lastErrorKind == TranslatorErrorKind.NO_INTERNET_FOR_FIRST_DOWNLOAD ||
                    lastErrorKind == TranslatorErrorKind.DOWNLOAD_INTERRUPTED ||
                    currentStage == TranslatorJobStage.MODEL_MISSING
                ) {
                    listener?.onDownloadMissingModel()
                } else {
                    listener?.onTriggerTranslate()
                }
            }
        }
        bottomRow.addView(btnErrorAction, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply {
            marginStart = dp(6)
        })

        addView(bottomRow)
        renderState()
    }

    fun getPreferredHeightPx(): Float {
        val isLandscape = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        return if (isLandscape) 86f * density else 104f * density
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val desiredH = getPreferredHeightPx().roundToInt()
        val fixedHeightSpec = MeasureSpec.makeMeasureSpec(desiredH, MeasureSpec.EXACTLY)
        super.onMeasure(widthMeasureSpec, fixedHeightSpec)
    }

    fun setLocaleContext(localeCtx: Context) {
        localizedContext = localeCtx
        closeButton.contentDescription = localeCtx.getString(R.string.ime_translator_cancel_cd)
        morePairsButton.contentDescription = localeCtx.getString(R.string.ime_translator_more_pairs_cd)
        btnInlinePaste.text = localeCtx.getString(R.string.ime_translator_btn_paste)
        btnInlineClear.contentDescription = localeCtx.getString(R.string.ime_translator_btn_clear_cd)
        btnSecondaryEdit.text = localeCtx.getString(R.string.ime_translator_btn_edit)
        renderState()
    }

    fun applyPalette(nextPalette: HilmKeyboardPalette) {
        palette = nextPalette
        renderState()
    }

    fun setPair(pair: TranslatorLanguagePair) {
        activePair = pair
        renderState()
    }

    fun setClipboardAvailable(available: Boolean) {
        if (canPasteFromClipboard != available) {
            canPasteFromClipboard = available
            renderState()
        }
    }

    fun setModelAvailability(offlineReady: Boolean?) {
        currentModelOfflineReady = offlineReady
        if (currentStage == TranslatorJobStage.IDLE ||
            currentStage == TranslatorJobStage.CHECKING_MODEL ||
            currentStage == TranslatorJobStage.OFFLINE_READY ||
            currentStage == TranslatorJobStage.MODEL_MISSING
        ) {
            currentStage = when (offlineReady) {
                true -> TranslatorJobStage.OFFLINE_READY
                false -> TranslatorJobStage.MODEL_MISSING
                null -> TranslatorJobStage.CHECKING_MODEL
            }
            lastErrorKind = null
            renderState()
        }
    }

    fun setSourceBuffer(text: String) {
        sourceBufferText = text
        if (currentStage == TranslatorJobStage.PREVIEW_READY || currentStage == TranslatorJobStage.ERROR) {
            translatedResultText = ""
            lastErrorKind = null
            currentStage = when (currentModelOfflineReady) {
                true -> TranslatorJobStage.OFFLINE_READY
                false -> TranslatorJobStage.MODEL_MISSING
                null -> TranslatorJobStage.IDLE
            }
        }
        renderState()
    }

    fun setStage(stage: TranslatorJobStage, detailTag: String = "") {
        currentStage = stage
        currentStageDetail = detailTag
        if (stage != TranslatorJobStage.ERROR) {
            lastErrorKind = null
        }
        if (stage == TranslatorJobStage.OFFLINE_READY) {
            currentModelOfflineReady = true
        }
        renderState()
    }

    fun setPreviewResult(translated: String) {
        translatedResultText = translated
        currentStage = TranslatorJobStage.PREVIEW_READY
        currentModelOfflineReady = true
        lastErrorKind = null
        renderState()
    }

    fun setError(kind: TranslatorErrorKind) {
        lastErrorKind = kind
        currentStage = TranslatorJobStage.ERROR
        renderState()
    }

    fun resetSession(pair: TranslatorLanguagePair, initialSource: String, hasClipboard: Boolean) {
        activePair = pair
        sourceBufferText = initialSource
        translatedResultText = ""
        lastErrorKind = null
        currentModelOfflineReady = null
        currentStage = TranslatorJobStage.CHECKING_MODEL
        currentStageDetail = ""
        canPasteFromClipboard = hasClipboard
        renderState()
    }

    private fun renderState() {
        setBackgroundColor(palette.backgroundTop)

        val cornerPx = palette.cornerRadiusDp.coerceIn(3f, 10f) * density
        val monoFace = if (palette.useMonospace) Typeface.MONOSPACE else Typeface.create("sans-serif", Typeface.NORMAL)
        val medFace = if (palette.useMonospace) Typeface.MONOSPACE else Typeface.create("sans-serif-medium", Typeface.BOLD)

        // Pair chips
        pairButtons.forEach { (id, view) ->
            val selected = activePair.id == id
            view.typeface = medFace
            view.background = roundedDrawable(
                fillColor = if (selected) palette.keyActionFill else palette.keySpecialFill,
                strokeColor = if (selected) palette.accentPrimary else palette.keyBorder,
                radiusPx = cornerPx
            )
            view.setTextColor(if (selected) palette.accentPrimary else palette.textSecondary)
        }

        val isExtendedActive = !activePair.isPrimary
        morePairsButton.text = if (isExtendedActive) activePair.compactLabel else "⋯"
        morePairsButton.typeface = medFace
        morePairsButton.background = roundedDrawable(
            fillColor = if (isExtendedActive) palette.keyActionFill else palette.keySpecialFill,
            strokeColor = if (isExtendedActive) palette.accentPrimary else palette.keyBorder,
            radiusPx = cornerPx
        )
        morePairsButton.setTextColor(if (isExtendedActive) palette.accentPrimary else palette.textSecondary)

        closeButton.typeface = medFace
        closeButton.background = roundedDrawable(
            fillColor = palette.keySpecialFill,
            strokeColor = palette.keyBorder,
            radiusPx = cornerPx
        )
        closeButton.setTextColor(palette.textSecondary)

        val isPreview = currentStage == TranslatorJobStage.PREVIEW_READY
        val isBusy = currentStage == TranslatorJobStage.DOWNLOADING_MODEL ||
            currentStage == TranslatorJobStage.TRANSLATING

        textBoxContainer.background = roundedDrawable(
            fillColor = if (isPreview) palette.keyActionFill else palette.keyFill,
            strokeColor = if (isPreview) palette.accentPrimary else palette.keyBorder,
            radiusPx = cornerPx
        )

        txtBufferDisplay.typeface = monoFace
        if (isPreview) {
            txtBufferDisplay.text = translatedResultText
            txtBufferDisplay.setTextColor(palette.textPrimary)
            btnInlinePaste.visibility = View.GONE
            btnInlineClear.visibility = View.GONE
        } else {
            if (sourceBufferText.isEmpty()) {
                txtBufferDisplay.text = localizedContext.getString(R.string.ime_translator_input_hint)
                txtBufferDisplay.setTextColor(palette.textSecondary)
                btnInlinePaste.visibility = if (canPasteFromClipboard && !isBusy) View.VISIBLE else View.GONE
                btnInlineClear.visibility = View.GONE
            } else {
                txtBufferDisplay.text = "$sourceBufferText|"
                txtBufferDisplay.setTextColor(palette.textPrimary)
                btnInlinePaste.visibility = View.GONE
                btnInlineClear.visibility = if (!isBusy) View.VISIBLE else View.GONE
            }
        }

        btnInlinePaste.typeface = medFace
        btnInlinePaste.background = roundedDrawable(
            fillColor = palette.keySpecialFill,
            strokeColor = palette.accentPrimary,
            radiusPx = cornerPx * 0.8f
        )
        btnInlinePaste.setTextColor(palette.accentPrimary)
        btnInlineClear.setTextColor(palette.textSecondary)

        progressBusy.visibility = if (isBusy) View.VISIBLE else View.GONE
        btnSecondaryEdit.visibility = if (isPreview) View.VISIBLE else View.GONE
        btnSecondaryEdit.typeface = medFace
        btnSecondaryEdit.background = roundedDrawable(
            fillColor = palette.keySpecialFill,
            strokeColor = palette.keyBorder,
            radiusPx = cornerPx
        )
        btnSecondaryEdit.setTextColor(palette.textSecondary)

        val hasSource = sourceBufferText.trim().isNotEmpty()
        btnPrimaryAction.typeface = medFace
        btnPrimaryAction.text = localizedContext.getString(
            if (isPreview) R.string.ime_translator_btn_insert else R.string.ime_translator_btn_translate
        )
        btnPrimaryAction.isEnabled = if (isPreview) translatedResultText.isNotBlank() else (hasSource && !isBusy)
        val primaryEnabled = btnPrimaryAction.isEnabled
        btnPrimaryAction.background = roundedDrawable(
            fillColor = if (primaryEnabled) palette.keyActionFill else palette.keySpecialFill,
            strokeColor = if (primaryEnabled) palette.accentPrimary else palette.keyBorder,
            radiusPx = cornerPx
        )
        btnPrimaryAction.setTextColor(if (primaryEnabled) palette.actionTextColor else palette.textSecondary)

        txtStatusLine.typeface = monoFace
        val err = lastErrorKind
        if (currentStage == TranslatorJobStage.ERROR && err != null) {
            val errRes = when (err) {
                TranslatorErrorKind.NO_INTERNET_FOR_FIRST_DOWNLOAD -> R.string.ime_translator_err_no_internet_model
                TranslatorErrorKind.DOWNLOAD_INTERRUPTED -> R.string.ime_translator_err_download_interrupted
                TranslatorErrorKind.INCOMPATIBLE_LANGUAGE_OR_INPUT -> R.string.ime_translator_err_incompatible
                TranslatorErrorKind.INSUFFICIENT_STORAGE -> R.string.ime_translator_err_no_space
                TranslatorErrorKind.TRANSLATION_FAILED -> R.string.ime_translator_err_failed
            }
            txtStatusLine.text = localizedContext.getString(errRes)
            txtStatusLine.setTextColor(palette.accentSecondary)
            val showAction = err != TranslatorErrorKind.INSUFFICIENT_STORAGE &&
                err != TranslatorErrorKind.INCOMPATIBLE_LANGUAGE_OR_INPUT
            btnErrorAction.visibility = if (showAction) View.VISIBLE else View.GONE
            btnErrorAction.text = localizedContext.getString(
                if (err == TranslatorErrorKind.NO_INTERNET_FOR_FIRST_DOWNLOAD) {
                    R.string.ime_translator_btn_download
                } else {
                    R.string.ime_translator_btn_retry
                }
            )
            btnErrorAction.background = roundedDrawable(
                fillColor = palette.keySpecialFill,
                strokeColor = palette.accentSecondary,
                radiusPx = cornerPx * 0.7f
            )
            btnErrorAction.setTextColor(palette.accentSecondary)
        } else {
            val statusText = when (currentStage) {
                TranslatorJobStage.CHECKING_MODEL -> localizedContext.getString(R.string.ime_translator_status_checking)
                TranslatorJobStage.OFFLINE_READY -> localizedContext.getString(R.string.ime_translator_status_offline_ready)
                TranslatorJobStage.MODEL_MISSING -> localizedContext.getString(R.string.ime_translator_status_needs_download)
                TranslatorJobStage.DOWNLOADING_MODEL -> localizedContext.getString(
                    R.string.ime_translator_status_downloading,
                    currentStageDetail.ifBlank { activePair.compactLabel }
                )
                TranslatorJobStage.TRANSLATING -> localizedContext.getString(R.string.ime_translator_status_translating)
                TranslatorJobStage.PREVIEW_READY -> localizedContext.getString(R.string.ime_translator_status_preview)
                TranslatorJobStage.IDLE, TranslatorJobStage.ERROR -> localizedContext.getString(R.string.ime_translator_status_offline_ready)
            }
            txtStatusLine.text = statusText
            txtStatusLine.setTextColor(
                when (currentStage) {
                    TranslatorJobStage.OFFLINE_READY, TranslatorJobStage.PREVIEW_READY -> palette.accentPrimary
                    TranslatorJobStage.MODEL_MISSING -> palette.accentSecondary
                    else -> palette.textSecondary
                }
            )
            if (currentStage == TranslatorJobStage.MODEL_MISSING) {
                btnErrorAction.visibility = View.VISIBLE
                btnErrorAction.text = localizedContext.getString(R.string.ime_translator_btn_download)
                btnErrorAction.background = roundedDrawable(
                    fillColor = palette.keySpecialFill,
                    strokeColor = palette.accentPrimary,
                    radiusPx = cornerPx * 0.7f
                )
                btnErrorAction.setTextColor(palette.accentPrimary)
            } else {
                btnErrorAction.visibility = View.GONE
            }
        }
    }

    private fun createChipTextView(initialText: String): TextView {
        return TextView(context).apply {
            text = initialText
            gravity = Gravity.CENTER
            maxLines = 1
            setPadding(dp(8), 0, dp(8), 0)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            minWidth = dp(42)
        }
    }

    private fun createInlineChipButton(initialText: String): TextView {
        return TextView(context).apply {
            text = initialText
            gravity = Gravity.CENTER
            maxLines = 1
            setPadding(dp(7), 0, dp(7), 0)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
        }
    }

    private fun roundedDrawable(fillColor: Int, strokeColor: Int, radiusPx: Float): GradientDrawable {
        return GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = radiusPx
            setColor(fillColor)
            setStroke(maxOf(1, (1f * density).roundToInt()), strokeColor)
        }
    }

    private fun dp(value: Int): Int = (value * density).roundToInt()
}
