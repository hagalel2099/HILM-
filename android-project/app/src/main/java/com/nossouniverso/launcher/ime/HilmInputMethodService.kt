package com.nossouniverso.launcher.ime

import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.inputmethodservice.InputMethodService
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.FrameLayout
import android.widget.Toast
import com.nossouniverso.launcher.R
import com.nossouniverso.launcher.data.HilmCommandContract
import com.nossouniverso.launcher.data.HilmKeyboardSnippet
import com.nossouniverso.launcher.data.KeyboardTargetChip
import com.nossouniverso.launcher.data.ShortcutStorage
import com.nossouniverso.launcher.i18n.HilmLanguageId
import com.nossouniverso.launcher.i18n.HilmLocaleManager
import com.nossouniverso.launcher.i18n.withHilmLocale
import com.nossouniverso.launcher.ui.settings.LauncherSettingsActivity
import java.text.BreakIterator

class HilmInputMethodService : InputMethodService(),
    HilmKeyboardView.Listener,
    HilmTranslatorBarView.Listener {

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(newBase.withHilmLocale(ShortcutStorage(newBase)))
    }

    private var rootContainer: FrameLayout? = null
    private var keyboardView: HilmKeyboardView? = null
    private var translatorBarView: HilmTranslatorBarView? = null
    private lateinit var shortcutStorage: ShortcutStorage
    private lateinit var wordSuggester: HilmWordSuggester
    private lateinit var clipboardHelper: HilmClipboardHelper
    private lateinit var translatorManager: HilmTranslatorManager
    private var appPrefs: SharedPreferences? = null
    private var systemClipboard: ClipboardManager? = null
    private var currentEditorInfo: EditorInfo? = null
    private var activeLanguage: HilmLanguageId = HilmLanguageId.PT_BR
    private var localizedContext: Context = this

    private val composingWord = StringBuilder()
    private var currentAutoCorrectTarget: String? = null
    private var lastAutoCorrection: Pair<String, String>? = null
    private var suppressAutoCorrectForCurrentWord = false
    private var isPasswordField = false
    private var isNumericOrPhoneField = false
    private var suggestionsEnabledForField = true
    private var personalizedLearningAllowed = true
    private var commandHudMode = false
    private var commandHudTargets: List<KeyboardTargetChip> = emptyList()
    private var activeSnippetMatches: List<HilmKeyboardSnippet> = emptyList()
    private var activeUnicodeFont: HilmUnicodeFont = HilmUnicodeFont.NORMAL

    // Instant translator session state (kept ephemeral in RAM only; zero disk logging or history)
    private var isTranslatorOpen = false
    private var activeTranslatorPair: TranslatorLanguagePair = HilmTranslatorCatalog.findById(null)
    private val translatorInputBuffer = StringBuilder()
    private var translatorPreviewText: String = ""

    private val clipChangedListener = ClipboardManager.OnPrimaryClipChangedListener {
        if (clipboardHelper.captureCurrentClip()) {
            val entries = clipboardHelper.getEntries()
            keyboardView?.setClipboardEntries(entries)
            translatorBarView?.setClipboardAvailable(entries.isNotEmpty())
        }
    }

    private val prefsListener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        when (key) {
            ShortcutStorage.KEY_APP_LANGUAGE -> syncLocaleAndDictionary()
            ShortcutStorage.KEY_KEYBOARD_DEDICATED_CEDILLA,
            ShortcutStorage.KEY_KEYBOARD_STYLE,
            ShortcutStorage.KEY_KEYBOARD_SHAPE,
            ShortcutStorage.KEY_KEYBOARD_AUTOCORRECT,
            ShortcutStorage.KEY_KEYBOARD_PRESS_EFFECT,
            ShortcutStorage.KEY_KEYBOARD_UNICODE_FONT -> syncKeyboardAppearanceAndPrefs()
        }
    }

    override fun onCreate() {
        super.onCreate()
        shortcutStorage = ShortcutStorage(applicationContext)
        activeLanguage = HilmLocaleManager.resolveEffectiveLanguage(shortcutStorage)
        localizedContext = applicationContext.withHilmLocale(activeLanguage)
        wordSuggester = HilmWordSuggester(applicationContext, activeLanguage)
        clipboardHelper = HilmClipboardHelper(applicationContext, shortcutStorage)
        translatorManager = HilmTranslatorManager(applicationContext)
        activeTranslatorPair = HilmTranslatorCatalog.findById(shortcutStorage.getKeyboardTranslatorPairId())
        activeUnicodeFont = HilmUnicodeFont.fromId(shortcutStorage.getKeyboardUnicodeFontId())
        appPrefs = applicationContext.getSharedPreferences(ShortcutStorage.PREFS_NAME, Context.MODE_PRIVATE)
        appPrefs?.registerOnSharedPreferenceChangeListener(prefsListener)
        systemClipboard = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        try {
            systemClipboard?.addPrimaryClipChangedListener(clipChangedListener)
        } catch (_: Exception) {
            // Ignored on restricted devices
        }
    }

    private fun syncLocaleAndDictionary() {
        if (!::shortcutStorage.isInitialized) return
        val nextLang = HilmLocaleManager.resolveEffectiveLanguage(shortcutStorage)
        activeLanguage = nextLang
        localizedContext = applicationContext.withHilmLocale(nextLang)
        wordSuggester.setLanguage(nextLang, async = true)
        keyboardView?.setLocaleContext(localizedContext, nextLang)
        translatorBarView?.setLocaleContext(localizedContext)
    }

    private fun syncKeyboardAppearanceAndPrefs() {
        if (!::shortcutStorage.isInitialized) return
        val storedFont = HilmUnicodeFont.fromId(shortcutStorage.getKeyboardUnicodeFontId())
        activeUnicodeFont = storedFont
        val view = keyboardView ?: return
        val effectiveTheme = shortcutStorage.resolveEffectiveKeyboardThemeForPackage(currentEditorInfo?.packageName)
        val palette = HilmKeyboardThemeProvider.forTheme(effectiveTheme)
        val shape = shortcutStorage.getKeyboardKeyShape()
        val dedicatedCedilla = shortcutStorage.isKeyboardDedicatedCedillaEnabled()
        val autocorrect = shortcutStorage.isKeyboardAutocorrectEnabled()
        val pressEffect = shortcutStorage.isKeyboardPressEffectEnabled()

        view.applyTheme(effectiveTheme, shape)
        view.setQuickStyleState(
            stylePref = shortcutStorage.getKeyboardStyle(),
            shapePref = shape,
            dedicatedCedilla = dedicatedCedilla,
            autocorrectEnabled = autocorrect,
            pressEffect = pressEffect
        )
        view.setActiveUnicodeFont(storedFont)
        view.setSnippets(shortcutStorage.getKeyboardSnippets())
        translatorBarView?.applyPalette(palette)
    }

    override fun onCreateInputView(): View {
        val root = FrameLayout(localizedContext)
        val effectiveTheme = shortcutStorage.resolveEffectiveKeyboardThemeForPackage(currentEditorInfo?.packageName)
        val palette = HilmKeyboardThemeProvider.forTheme(effectiveTheme)
        activeUnicodeFont = HilmUnicodeFont.fromId(shortcutStorage.getKeyboardUnicodeFontId())

        val view = HilmKeyboardView(localizedContext).apply {
            listener = this@HilmInputMethodService
            setLocaleContext(localizedContext, activeLanguage)
            applyTheme(effectiveTheme, shortcutStorage.getKeyboardKeyShape())
            setQuickStyleState(
                stylePref = shortcutStorage.getKeyboardStyle(),
                shapePref = shortcutStorage.getKeyboardKeyShape(),
                dedicatedCedilla = shortcutStorage.isKeyboardDedicatedCedillaEnabled(),
                autocorrectEnabled = shortcutStorage.isKeyboardAutocorrectEnabled(),
                pressEffect = shortcutStorage.isKeyboardPressEffectEnabled()
            )
            setActiveUnicodeFont(activeUnicodeFont)
            setRecentEmojis(shortcutStorage.getRecentEmojis())
            setClipboardEntries(clipboardHelper.getEntries())
            setSnippets(shortcutStorage.getKeyboardSnippets())
        }

        val translatorBar = HilmTranslatorBarView(localizedContext).apply {
            listener = this@HilmInputMethodService
            setLocaleContext(localizedContext)
            applyPalette(palette)
            visibility = View.GONE
        }

        root.addView(
            view,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        )
        root.addView(
            translatorBar,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.TOP
            )
        )

        keyboardView = view
        translatorBarView = translatorBar
        rootContainer = root
        return root
    }

    override fun onStartInputView(info: EditorInfo?, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        currentEditorInfo = info
        closeTranslator(restoreKeyboardBar = false)
        resetComposingState()
        syncLocaleAndDictionary()

        val view = keyboardView ?: return
        syncKeyboardAppearanceAndPrefs()
        clipboardHelper.captureCurrentClip()
        val entries = clipboardHelper.getEntries()
        view.setRecentEmojis(shortcutStorage.getRecentEmojis())
        view.setClipboardEntries(entries)
        translatorBarView?.setClipboardAvailable(entries.isNotEmpty())

        val inputType = info?.inputType ?: InputType.TYPE_NULL
        val inputClass = inputType and InputType.TYPE_MASK_CLASS
        val variation = inputType and InputType.TYPE_MASK_VARIATION
        val flags = info?.inputType ?: 0
        val imeOptions = info?.imeOptions ?: 0

        isPasswordField =
            variation == InputType.TYPE_TEXT_VARIATION_PASSWORD ||
                variation == InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD ||
                variation == InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD

        isNumericOrPhoneField =
            inputClass == InputType.TYPE_CLASS_NUMBER ||
                inputClass == InputType.TYPE_CLASS_PHONE

        val isPasswordOrPrivate =
            isPasswordField ||
                variation == InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS ||
                variation == InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS ||
                variation == InputType.TYPE_TEXT_VARIATION_URI ||
                (flags and InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS) != 0

        commandHudMode =
            info?.privateImeOptions?.contains(HilmCommandContract.PRIVATE_IME_OPT_COMMAND_HUD) == true
        commandHudTargets = emptyList()
        view.setCommandHudActive(commandHudMode)

        suggestionsEnabledForField =
            !commandHudMode &&
                (inputClass == InputType.TYPE_CLASS_TEXT || inputClass == InputType.TYPE_NULL) &&
                !isPasswordOrPrivate

        personalizedLearningAllowed =
            suggestionsEnabledForField &&
                (imeOptions and EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING) == 0

        val mode = when (inputClass) {
            InputType.TYPE_CLASS_NUMBER,
            InputType.TYPE_CLASS_PHONE -> KeyboardMode.NUMERIC
            else -> KeyboardMode.ALPHA
        }

        val enterLabel = if (commandHudMode) {
            localizedContext.getString(R.string.drawer_cmd_action_execute)
        } else {
            resolveEnterLabel(info)
        }
        val shouldAutoShift = !commandHudMode && shouldAutoCapitalize(info)
        view.configureInput(mode, enterLabel, shouldAutoShift)
        view.setSuggestions(emptyList())
    }

    override fun onAppPrivateCommand(action: String?, data: Bundle?) {
        super.onAppPrivateCommand(action, data)
        if (!commandHudMode || action != HilmCommandContract.ACTION_HUD_TARGETS || data == null) return

        val labels = data.getStringArrayList(HilmCommandContract.EXTRA_LABELS).orEmpty()
        val ids = data.getStringArrayList(HilmCommandContract.EXTRA_IDS).orEmpty()
        val kinds = data.getStringArrayList(HilmCommandContract.EXTRA_KINDS).orEmpty()

        val count = minOf(labels.size, ids.size, kinds.size, 3)
        val nextTargets = ArrayList<KeyboardTargetChip>(count)
        for (i in 0 until count) {
            nextTargets.add(
                KeyboardTargetChip(
                    id = ids[i],
                    kind = kinds[i],
                    chipLabel = labels[i]
                )
            )
        }
        commandHudTargets = nextTargets
        keyboardView?.setSuggestions(
            nextTargets.mapIndexed { idx, item ->
                WordSuggestion(text = item.chipLabel, isPrimaryCorrection = (idx == 0))
            }
        )
    }

    override fun onUpdateSelection(
        oldSelStart: Int,
        oldSelEnd: Int,
        newSelStart: Int,
        newSelEnd: Int,
        candidatesStart: Int,
        candidatesEnd: Int
    ) {
        super.onUpdateSelection(
            oldSelStart,
            oldSelEnd,
            newSelStart,
            newSelEnd,
            candidatesStart,
            candidatesEnd
        )
        val ic = currentInputConnection

        // User selected a text range -> never keep composing or undo state active
        if (newSelStart != newSelEnd) {
            composingWord.clear()
            currentAutoCorrectTarget = null
            lastAutoCorrection = null
            suppressAutoCorrectForCurrentWord = false
            activeSnippetMatches = emptyList()
            keyboardView?.setSuggestions(emptyList())
            keyboardView?.updateAutoShift(shouldAutoCapitalize(currentEditorInfo))
            return
        }

        if (composingWord.isNotEmpty()) {
            val expectedStyled = styleForOutput(composingWord.toString())
            if (candidatesStart == -1 || candidatesEnd == -1) {
                // Guard against stale async callbacks when user already typed the next word
                val before = ic?.getTextBeforeCursor(expectedStyled.length, 0)?.toString()
                if (before != null && before != expectedStyled) {
                    composingWord.clear()
                    currentAutoCorrectTarget = null
                    suppressAutoCorrectForCurrentWord = false
                    keyboardView?.setSuggestions(emptyList())
                }
            } else if (newSelStart < candidatesStart || newSelStart > candidatesEnd) {
                // Cursor jumped outside the active composing span
                ic?.finishComposingText()
                composingWord.clear()
                currentAutoCorrectTarget = null
                suppressAutoCorrectForCurrentWord = false
                keyboardView?.setSuggestions(emptyList())
            } else if (newSelStart < candidatesEnd) {
                // User manually moved cursor inside the composing word to edit it
                ic?.finishComposingText()
                composingWord.clear()
                currentAutoCorrectTarget = null
                suppressAutoCorrectForCurrentWord = true
                keyboardView?.setSuggestions(emptyList())
            }
        }

        // Clear stale auto-correction undo state if cursor moved away from where it was committed
        if (lastAutoCorrection != null && ic != null) {
            val expected = lastAutoCorrection!!.second
            val before = ic.getTextBeforeCursor(expected.length, 0)?.toString()
            if (before != expected) {
                lastAutoCorrection = null
            }
        }

        keyboardView?.updateAutoShift(shouldAutoCapitalize(currentEditorInfo))
    }

    override fun onFinishInputView(finishingInput: Boolean) {
        closeTranslator(restoreKeyboardBar = false)
        currentInputConnection?.finishComposingText()
        resetComposingState()
        commandHudMode = false
        commandHudTargets = emptyList()
        keyboardView?.setCommandHudActive(false)
        keyboardView?.resetToKeysPanel()
        keyboardView?.setSuggestions(emptyList())
        keyboardView?.cancelPendingGestures()
        super.onFinishInputView(finishingInput)
    }

    override fun onDestroy() {
        appPrefs?.unregisterOnSharedPreferenceChangeListener(prefsListener)
        appPrefs = null
        wordSuggester.shutdown()
        if (::translatorManager.isInitialized) {
            translatorManager.shutdown()
        }
        try {
            systemClipboard?.removePrimaryClipChangedListener(clipChangedListener)
        } catch (_: Exception) {
            // Ignored
        }
        translatorBarView?.listener = null
        translatorBarView = null
        keyboardView?.listener = null
        keyboardView = null
        rootContainer = null
        super.onDestroy()
    }

    override fun onCommitText(text: String) {
        if (isTranslatorOpen) {
            appendToTranslatorBuffer(text)
            return
        }

        val ic = currentInputConnection ?: return
        val plainText = HilmUnicodeFontStyler.toPlainText(text)

        if (!suggestionsEnabledForField) {
            lastAutoCorrection = null
            activeSnippetMatches = emptyList()
            ic.commitText(styleForOutput(plainText), 1)
            return
        }

        if (isSingleCodePoint(plainText)) {
            val inputCp = Character.codePointAt(plainText, 0)
            val afterSlashCheck = ic.getTextAfterCursor(4, 0)?.toString().orEmpty()
            val afterCp = firstCodePointOrNull(afterSlashCheck)
            val insideWord = afterCp != null && isSnippetTriggerCodePoint(afterCp)
            val existingSlash = if (!insideWord) readTrailingSlashToken(ic) else ""
            if (inputCp == '/'.code && !insideWord && existingSlash.isEmpty()) {
                val beforePrev = ic.getTextBeforeCursor(4, 0)?.toString().orEmpty()
                val prevCp = lastCodePointOrNull(beforePrev)
                if (prevCp == null || Character.isWhitespace(prevCp) || prevCp == '\n'.code) {
                    lastAutoCorrection = null
                    ic.beginBatchEdit()
                    try {
                        if (composingWord.isNotEmpty()) {
                            ic.finishComposingText()
                            composingWord.clear()
                        }
                        ic.commitText(plainText, 1)
                    } finally {
                        ic.endBatchEdit()
                    }
                    currentAutoCorrectTarget = null
                    suppressAutoCorrectForCurrentWord = true
                    refreshSlashSnippetSuggestions(ic)
                    return
                }
            } else if (existingSlash.isNotEmpty() && isSnippetTriggerCodePoint(inputCp)) {
                lastAutoCorrection = null
                ic.beginBatchEdit()
                try {
                    if (composingWord.isNotEmpty()) {
                        ic.finishComposingText()
                        composingWord.clear()
                    }
                    ic.commitText(plainText, 1)
                } finally {
                    ic.endBatchEdit()
                }
                currentAutoCorrectTarget = null
                suppressAutoCorrectForCurrentWord = true
                refreshSlashSnippetSuggestions(ic)
                return
            }
        }

        activeSnippetMatches = emptyList()

        val afterText = ic.getTextAfterCursor(4, 0)?.toString().orEmpty()
        if (isComposingInputText(plainText, afterText)) {
            lastAutoCorrection = null

            val editingMiddleOfWord = isCharInsideExistingWord(afterText)

            if (editingMiddleOfWord) {
                // Cursor is inside an existing word (manual edit) -> commit cleanly without composing overwrite
                ic.beginBatchEdit()
                try {
                    if (composingWord.isNotEmpty()) {
                        ic.finishComposingText()
                        composingWord.clear()
                    }
                    ic.commitText(styleForOutput(plainText), 1)
                } finally {
                    ic.endBatchEdit()
                }
                currentAutoCorrectTarget = null
                suppressAutoCorrectForCurrentWord = true
                keyboardView?.setSuggestions(emptyList())
                return
            }

            if (composingWord.isEmpty()) {
                val trailingRaw = readTrailingWordBeforeCursor(ic)
                if (trailingRaw.isNotEmpty()) {
                    // User returned to the end of an already-committed word and is editing it manually:
                    // keep plain text for suggestions and output styled text at cursor.
                    suppressAutoCorrectForCurrentWord = true
                    ic.commitText(styleForOutput(plainText), 1)
                    val trailingPlain = HilmUnicodeFontStyler.toPlainText(trailingRaw)
                    refreshReadOnlySuggestions(trailingPlain + plainText)
                    return
                }
                // Starting a brand-new word at a clean boundary: internal buffer stays plain, editor sees styled text
                composingWord.append(plainText)
                ic.setComposingText(styleForOutput(composingWord.toString()), 1)
                refreshSuggestions(suppressAutoCorrect = suppressAutoCorrectForCurrentWord)
                return
            }

            // Verify composing buffer still matches editor text (comparing styled output) before mutating it
            val expectedStyled = styleForOutput(composingWord.toString())
            val before = ic.getTextBeforeCursor(expectedStyled.length, 0)?.toString()
            if (before == expectedStyled) {
                composingWord.append(plainText)
                ic.setComposingText(styleForOutput(composingWord.toString()), 1)
                refreshSuggestions(suppressAutoCorrect = suppressAutoCorrectForCurrentWord)
            } else {
                // Editor was modified externally -> detach safely & keep user text intact
                ic.beginBatchEdit()
                try {
                    ic.finishComposingText()
                    composingWord.clear()
                    ic.commitText(styleForOutput(plainText), 1)
                } finally {
                    ic.endBatchEdit()
                }
                currentAutoCorrectTarget = null
                suppressAutoCorrectForCurrentWord = true
                refreshReadOnlySuggestions(HilmUnicodeFontStyler.toPlainText(readTrailingWordBeforeCursor(ic)))
            }
            return
        }

        // Delimiter / Space / Punctuation
        val styledDelimiter = styleForOutput(plainText)
        if (composingWord.isNotEmpty()) {
            val originalWord = composingWord.toString()
            val expectedStyled = styleForOutput(originalWord)
            val autoTarget = currentAutoCorrectTarget
            val isAutoCorrectDelimiter =
                plainText == " " || plainText == "." || plainText == "," ||
                    plainText == "!" || plainText == "?" || plainText == ";" || plainText == ":"
            val before = ic.getTextBeforeCursor(expectedStyled.length, 0)?.toString()
            val bufferMatches = before == expectedStyled
            val shouldAutoCorrect =
                bufferMatches &&
                    !suppressAutoCorrectForCurrentWord &&
                    shortcutStorage.isKeyboardAutocorrectEnabled() &&
                    isAutoCorrectDelimiter &&
                    !autoTarget.isNullOrEmpty() &&
                    autoTarget != originalWord

            ic.beginBatchEdit()
            try {
                if (shouldAutoCorrect && autoTarget != null) {
                    val styledReplaced = styleForOutput(autoTarget + plainText)
                    ic.commitText(styledReplaced, 1)
                    // Keep plain original+delimiter paired with exact editor UTF-16 styled string for undo
                    lastAutoCorrection = (originalWord + plainText) to styledReplaced
                    if (personalizedLearningAllowed) {
                        wordSuggester.recordUserWord(autoTarget)
                    }
                } else {
                    ic.finishComposingText()
                    ic.commitText(styledDelimiter, 1)
                    lastAutoCorrection = null
                    if (personalizedLearningAllowed && plainText == " ") {
                        val wordToLearn = if (bufferMatches) {
                            originalWord
                        } else {
                            HilmUnicodeFontStyler.toPlainText(readWordBeforeDelimiter(ic, styledDelimiter))
                        }
                        if (wordToLearn.codePointCount(0, wordToLearn.length) >= 2) {
                            wordSuggester.recordUserWord(wordToLearn)
                        }
                    }
                }
            } finally {
                ic.endBatchEdit()
            }
            composingWord.clear()
            currentAutoCorrectTarget = null
            suppressAutoCorrectForCurrentWord = false
            keyboardView?.setSuggestions(emptyList())
        } else {
            // User manually edited an existing word (composingWord is empty) -> preserve text and insert space/punctuation
            ic.beginBatchEdit()
            try {
                ic.finishComposingText()
                if (personalizedLearningAllowed && plainText == " ") {
                    val manualWord = HilmUnicodeFontStyler.toPlainText(readTrailingWordBeforeCursor(ic))
                    if (manualWord.codePointCount(0, manualWord.length) >= 2) {
                        wordSuggester.recordUserWord(manualWord)
                    }
                }
                ic.commitText(styledDelimiter, 1)
            } finally {
                ic.endBatchEdit()
            }
            lastAutoCorrection = null
            currentAutoCorrectTarget = null
            suppressAutoCorrectForCurrentWord = false
            keyboardView?.setSuggestions(emptyList())
        }
    }

    override fun onCommitRawText(text: String) {
        if (isTranslatorOpen) {
            appendToTranslatorBuffer(text)
            return
        }

        val ic = currentInputConnection ?: return
        ic.beginBatchEdit()
        try {
            if (composingWord.isNotEmpty()) {
                ic.finishComposingText()
                composingWord.clear()
            }
            ic.commitText(text, 1)
        } finally {
            ic.endBatchEdit()
        }
        currentAutoCorrectTarget = null
        suppressAutoCorrectForCurrentWord = false
        lastAutoCorrection = null
        activeSnippetMatches = emptyList()
        keyboardView?.setSuggestions(emptyList())
    }

    override fun onEmojiSelected(emoji: String) {
        onCommitRawText(emoji)
        shortcutStorage.recordRecentEmoji(emoji)
        keyboardView?.setRecentEmojis(shortcutStorage.getRecentEmojis())
    }

    override fun onRequestClipboardRefresh() {
        clipboardHelper.captureCurrentClip()
        keyboardView?.setClipboardEntries(clipboardHelper.getEntries())
    }

    override fun onClipboardTogglePin(id: String) {
        if (clipboardHelper.togglePin(id)) {
            keyboardView?.setClipboardEntries(clipboardHelper.getEntries())
        }
    }

    override fun onClipboardRemove(id: String) {
        if (clipboardHelper.removeEntry(id)) {
            keyboardView?.setClipboardEntries(clipboardHelper.getEntries())
        }
    }

    override fun onClipboardClearUnpinned() {
        if (clipboardHelper.clearUnpinned()) {
            keyboardView?.setClipboardEntries(clipboardHelper.getEntries())
        }
    }

    override fun onSuggestionSelected(index: Int, word: String) {
        val ic = currentInputConnection ?: return
        if (commandHudMode) {
            val target = commandHudTargets.getOrNull(index) ?: return
            val bundle = Bundle().apply {
                putInt(HilmCommandContract.EXTRA_INDEX, index)
                putString(HilmCommandContract.EXTRA_ID, target.id)
                putString(HilmCommandContract.EXTRA_KIND, target.kind)
            }
            ic.performPrivateCommand(HilmCommandContract.ACTION_HUD_EXECUTE_TARGET, bundle)
            return
        }
        val matchedSnippet = activeSnippetMatches.getOrNull(index)
        if (matchedSnippet != null) {
            val slashToken = readTrailingSlashToken(ic)
            ic.beginBatchEdit()
            try {
                if (composingWord.isNotEmpty()) {
                    ic.finishComposingText()
                    composingWord.clear()
                }
                if (slashToken.isNotEmpty()) {
                    ic.deleteSurroundingText(slashToken.length, 0)
                }
                ic.commitText(matchedSnippet.text, 1)
            } finally {
                ic.endBatchEdit()
            }
            activeSnippetMatches = emptyList()
            currentAutoCorrectTarget = null
            suppressAutoCorrectForCurrentWord = false
            lastAutoCorrection = null
            keyboardView?.setSuggestions(emptyList())
            keyboardView?.updateAutoShift(shouldAutoCapitalize(currentEditorInfo))
            return
        }
        val plainWord = HilmUnicodeFontStyler.toPlainText(word)
        val styledCommitted = styleForOutput(plainWord) + " "
        ic.beginBatchEdit()
        try {
            if (composingWord.isNotEmpty()) {
                val expectedStyled = styleForOutput(composingWord.toString())
                val before = ic.getTextBeforeCursor(expectedStyled.length, 0)?.toString()
                if (before == expectedStyled) {
                    ic.commitText(styledCommitted, 1)
                } else {
                    ic.finishComposingText()
                    replaceTrailingWordWith(ic, styledCommitted)
                }
            } else {
                ic.finishComposingText()
                replaceTrailingWordWith(ic, styledCommitted)
            }
        } finally {
            ic.endBatchEdit()
        }
        if (personalizedLearningAllowed) {
            wordSuggester.recordUserWord(plainWord)
        }
        composingWord.clear()
        currentAutoCorrectTarget = null
        suppressAutoCorrectForCurrentWord = false
        lastAutoCorrection = null
        activeSnippetMatches = emptyList()
        keyboardView?.setSuggestions(emptyList())
        keyboardView?.updateAutoShift(shouldAutoCapitalize(currentEditorInfo))
    }

    override fun onBackspace() {
        if (isTranslatorOpen) {
            backspaceTranslatorBuffer()
            return
        }

        val ic = currentInputConnection ?: return

        val undoPair = lastAutoCorrection
        if (undoPair != null) {
            lastAutoCorrection = null
            val before = ic.getTextBeforeCursor(undoPair.second.length, 0)
            if (before != null && before.toString() == undoPair.second) {
                ic.beginBatchEdit()
                try {
                    ic.deleteSurroundingText(undoPair.second.length, 0)
                    val restoredWord = dropLastCodePoint(undoPair.first)
                    composingWord.clear()
                    composingWord.append(restoredWord)
                    suppressAutoCorrectForCurrentWord = true
                    ic.setComposingText(styleForOutput(composingWord.toString()), 1)
                } finally {
                    ic.endBatchEdit()
                }
                refreshSuggestions(suppressAutoCorrect = true)
                return
            }
        }

        if (composingWord.isNotEmpty()) {
            val expectedStyled = styleForOutput(composingWord.toString())
            val before = ic.getTextBeforeCursor(expectedStyled.length, 0)?.toString()
            val afterText = ic.getTextAfterCursor(4, 0)?.toString().orEmpty()
            val cursorInsideWord = isCharInsideExistingWord(afterText)

            if (before == expectedStyled && !cursorInsideWord) {
                deleteLastCodePoint(composingWord)
                if (composingWord.isNotEmpty()) {
                    // Deleting inside a word suppresses aggressive auto-correction if user already undid it
                    ic.setComposingText(styleForOutput(composingWord.toString()), 1)
                    refreshSuggestions(suppressAutoCorrect = suppressAutoCorrectForCurrentWord)
                } else {
                    ic.setComposingText("", 1)
                    ic.finishComposingText()
                    currentAutoCorrectTarget = null
                    suppressAutoCorrectForCurrentWord = false
                    keyboardView?.setSuggestions(emptyList())
                }
                return
            } else {
                // Diverged or cursor moved mid-word: detach composing safely and delete full grapheme/code point
                ic.finishComposingText()
                composingWord.clear()
                currentAutoCorrectTarget = null
                suppressAutoCorrectForCurrentWord = true
            }
        }

        val selected = ic.getSelectedText(0)
        if (!selected.isNullOrEmpty()) {
            ic.commitText("", 1)
            suppressAutoCorrectForCurrentWord = false
            activeSnippetMatches = emptyList()
            keyboardView?.setSuggestions(emptyList())
        } else {
            val before = ic.getTextBeforeCursor(32, 0)
            if (!before.isNullOrEmpty()) {
                val deleteCount = computeTrailingBackspaceDeleteCount(before.toString())
                ic.deleteSurroundingText(deleteCount, 0)
                val afterText = ic.getTextAfterCursor(4, 0)?.toString().orEmpty()
                val afterCursorCp = firstCodePointOrNull(afterText)
                val slashAfterDelete = if (afterCursorCp == null || !isSnippetTriggerCodePoint(afterCursorCp)) {
                    readTrailingSlashToken(ic)
                } else {
                    ""
                }
                if (slashAfterDelete.isNotEmpty() && suggestionsEnabledForField) {
                    suppressAutoCorrectForCurrentWord = true
                    refreshSlashSnippetSuggestions(ic)
                } else {
                    activeSnippetMatches = emptyList()
                    val trailingAfterDelete = HilmUnicodeFontStyler.toPlainText(readTrailingWordBeforeCursor(ic))
                    if (trailingAfterDelete.isNotEmpty() && !isCharInsideExistingWord(afterText)) {
                        suppressAutoCorrectForCurrentWord = true
                        refreshReadOnlySuggestions(trailingAfterDelete)
                    } else {
                        keyboardView?.setSuggestions(emptyList())
                    }
                }
            } else {
                activeSnippetMatches = emptyList()
                sendDownUpKeyEvents(KeyEvent.KEYCODE_DEL)
                keyboardView?.setSuggestions(emptyList())
            }
        }
    }

    override fun onEnter() {
        if (isTranslatorOpen) {
            if (translatorPreviewText.isNotEmpty()) {
                onConfirmInsertTranslation()
            } else if (translatorInputBuffer.isNotBlank()) {
                onTriggerTranslate()
            }
            return
        }

        val ic = currentInputConnection ?: return
        if (composingWord.isNotEmpty()) {
            val originalWord = composingWord.toString()
            val expectedStyled = styleForOutput(originalWord)
            val autoTarget = currentAutoCorrectTarget
            val before = ic.getTextBeforeCursor(expectedStyled.length, 0)?.toString()
            ic.beginBatchEdit()
            try {
                if (before == expectedStyled &&
                    !suppressAutoCorrectForCurrentWord &&
                    shortcutStorage.isKeyboardAutocorrectEnabled() &&
                    !autoTarget.isNullOrEmpty() &&
                    autoTarget != originalWord
                ) {
                    ic.commitText(styleForOutput(autoTarget), 1)
                } else {
                    ic.finishComposingText()
                }
            } finally {
                ic.endBatchEdit()
            }
            composingWord.clear()
            currentAutoCorrectTarget = null
            suppressAutoCorrectForCurrentWord = false
            keyboardView?.setSuggestions(emptyList())
        } else {
            ic.finishComposingText()
            currentAutoCorrectTarget = null
            suppressAutoCorrectForCurrentWord = false
            if (activeSnippetMatches.isNotEmpty()) {
                keyboardView?.setSuggestions(emptyList())
            }
        }
        activeSnippetMatches = emptyList()
        lastAutoCorrection = null

        if (commandHudMode) {
            if (!ic.performEditorAction(EditorInfo.IME_ACTION_SEARCH)) {
                sendDownUpKeyEvents(KeyEvent.KEYCODE_ENTER)
            }
            return
        }

        val info = currentEditorInfo
        val imeOptions = info?.imeOptions ?: 0
        val action = imeOptions and EditorInfo.IME_MASK_ACTION
        val noEnterAction = (imeOptions and EditorInfo.IME_FLAG_NO_ENTER_ACTION) != 0

        if (!noEnterAction && action != EditorInfo.IME_ACTION_NONE && action != EditorInfo.IME_ACTION_UNSPECIFIED) {
            if (ic.performEditorAction(action)) return
        }
        sendDownUpKeyEvents(KeyEvent.KEYCODE_ENTER)
    }

    override fun onSwitchIme() {
        val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager ?: return
        imm.showInputMethodPicker()
    }

    override fun onHideKeyboard() {
        closeTranslator(restoreKeyboardBar = false)
        requestHideSelf(0)
    }

    override fun onOpenTranslator() {
        if (isTranslatorOpen) {
            closeTranslator(restoreKeyboardBar = true)
            return
        }
        val bar = translatorBarView ?: return
        val view = keyboardView ?: return
        val ic = currentInputConnection

        if (ic != null) {
            ic.beginBatchEdit()
            try {
                if (composingWord.isNotEmpty()) {
                    ic.finishComposingText()
                }
            } finally {
                ic.endBatchEdit()
            }
        }
        resetComposingState()
        if (!commandHudMode) {
            view.setSuggestions(emptyList())
        }

        val selected = ic?.getSelectedText(0)?.toString()?.trim().orEmpty()
        translatorInputBuffer.clear()
        if (selected.isNotEmpty()) {
            translatorInputBuffer.append(selected.take(600))
        }
        translatorPreviewText = ""
        activeTranslatorPair = HilmTranslatorCatalog.findById(shortcutStorage.getKeyboardTranslatorPairId())
        isTranslatorOpen = true

        val palette = HilmKeyboardThemeProvider.forTheme(
            shortcutStorage.resolveEffectiveKeyboardThemeForPackage(currentEditorInfo?.packageName)
        )
        bar.applyPalette(palette)
        bar.setLocaleContext(localizedContext)
        bar.resetSession(
            pair = activeTranslatorPair,
            initialSource = translatorInputBuffer.toString(),
            hasClipboard = clipboardHelper.getEntries().isNotEmpty()
        )
        bar.visibility = View.VISIBLE
        view.setTranslatorActive(true, bar.getPreferredHeightPx())
        checkSelectedPairAvailability()
    }

    override fun onOpenKeyboardSettings() {
        val intent = Intent(applicationContext, LauncherSettingsActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        try {
            startActivity(intent)
        } catch (_: Exception) {
            // Ignored
        }
    }

    override fun onQuickSelectKeyboardStyle(styleId: String) {
        shortcutStorage.setKeyboardStyle(styleId)
        syncKeyboardAppearanceAndPrefs()
    }

    override fun onQuickSelectKeyShape(shapeId: String) {
        shortcutStorage.setKeyboardKeyShape(shapeId)
        syncKeyboardAppearanceAndPrefs()
    }

    override fun onToggleDedicatedCedilla() {
        shortcutStorage.setKeyboardDedicatedCedillaEnabled(!shortcutStorage.isKeyboardDedicatedCedillaEnabled())
        syncKeyboardAppearanceAndPrefs()
    }

    override fun onToggleAutocorrect() {
        shortcutStorage.setKeyboardAutocorrectEnabled(!shortcutStorage.isKeyboardAutocorrectEnabled())
        syncKeyboardAppearanceAndPrefs()
    }

    override fun onTogglePressEffect() {
        shortcutStorage.setKeyboardPressEffectEnabled(!shortcutStorage.isKeyboardPressEffectEnabled())
        syncKeyboardAppearanceAndPrefs()
    }

    override fun onHeaderBackFromSuggestions() {
        // Text & composingWord remain intact while user views the 6 quick shortcuts
    }

    override fun onSelectUnicodeFont(font: HilmUnicodeFont) {
        val previousStyled = styleForOutput(composingWord.toString())
        activeUnicodeFont = font
        shortcutStorage.setKeyboardUnicodeFontId(font.id)
        keyboardView?.setActiveUnicodeFont(font)

        if (!isTranslatorOpen && composingWord.isNotEmpty()) {
            val ic = currentInputConnection ?: return
            val before = ic.getTextBeforeCursor(previousStyled.length, 0)?.toString()
            if (before == previousStyled) {
                ic.setComposingText(styleForOutput(composingWord.toString()), 1)
            }
        }
    }

    // HilmTranslatorBarView.Listener
    override fun onSelectPair(pair: TranslatorLanguagePair) {
        if (pair.id == activeTranslatorPair.id) return
        translatorManager.cancelPending()
        activeTranslatorPair = pair
        shortcutStorage.setKeyboardTranslatorPairId(pair.id)
        translatorPreviewText = ""
        translatorBarView?.setPair(pair)
        translatorBarView?.setStage(TranslatorJobStage.CHECKING_MODEL)
        checkSelectedPairAvailability()
    }

    override fun onTriggerTranslate() {
        if (!isTranslatorOpen) return
        val source = translatorInputBuffer.toString().trim()
        if (source.isEmpty()) return
        translatorPreviewText = ""

        translatorManager.translate(
            pair = activeTranslatorPair,
            rawText = source,
            callback = object : HilmTranslatorManager.Callback {
                override fun onStageChanged(stage: TranslatorJobStage, detailTag: String) {
                    if (!isTranslatorOpen) return
                    translatorBarView?.setStage(stage, detailTag)
                }

                override fun onTranslationSuccess(pair: TranslatorLanguagePair, translatedText: String) {
                    if (!isTranslatorOpen || pair.id != activeTranslatorPair.id) return
                    translatorPreviewText = translatedText
                    translatorBarView?.setPreviewResult(translatedText)
                }

                override fun onTranslationError(error: TranslatorErrorKind) {
                    if (!isTranslatorOpen) return
                    translatorPreviewText = ""
                    translatorBarView?.setError(error)
                }
            }
        )
    }

    override fun onConfirmInsertTranslation() {
        val textToInsert = translatorPreviewText.trim()
        if (textToInsert.isEmpty()) return
        val ic = currentInputConnection
        val editor = currentEditorInfo
        if (ic == null || editor == null) {
            Toast.makeText(localizedContext, R.string.ime_translator_err_no_connection, Toast.LENGTH_SHORT).show()
            closeTranslator(restoreKeyboardBar = true)
            return
        }

        ic.beginBatchEdit()
        val committed = try {
            ic.finishComposingText()
            ic.commitText(textToInsert, 1)
        } finally {
            ic.endBatchEdit()
        }
        if (!committed) {
            Toast.makeText(localizedContext, R.string.ime_translator_err_no_connection, Toast.LENGTH_SHORT).show()
        }

        closeTranslator(restoreKeyboardBar = true)
        keyboardView?.updateAutoShift(shouldAutoCapitalize(currentEditorInfo))
    }

    override fun onEditSourceRequested() {
        translatorManager.cancelPending()
        translatorPreviewText = ""
        translatorBarView?.setSourceBuffer(translatorInputBuffer.toString())
        checkSelectedPairAvailability()
    }

    override fun onClearSourceBuffer() {
        translatorManager.cancelPending()
        translatorInputBuffer.clear()
        translatorPreviewText = ""
        translatorBarView?.setSourceBuffer("")
    }

    override fun onPasteClipboardIntoTranslator() {
        clipboardHelper.captureCurrentClip()
        val recent = clipboardHelper.getEntries().firstOrNull()?.text?.trim().orEmpty()
        if (recent.isEmpty()) {
            translatorBarView?.setClipboardAvailable(false)
            return
        }
        appendToTranslatorBuffer(recent)
    }

    override fun onDownloadMissingModel() {
        if (!isTranslatorOpen) return
        translatorManager.ensureModelsDownloaded(
            pair = activeTranslatorPair,
            callback = object : HilmTranslatorManager.Callback {
                override fun onStageChanged(stage: TranslatorJobStage, detailTag: String) {
                    if (!isTranslatorOpen) return
                    translatorBarView?.setStage(stage, detailTag)
                }

                override fun onTranslationSuccess(pair: TranslatorLanguagePair, translatedText: String) = Unit

                override fun onTranslationError(error: TranslatorErrorKind) {
                    if (!isTranslatorOpen) return
                    translatorBarView?.setError(error)
                }
            }
        )
    }

    override fun onCancelTranslator() {
        closeTranslator(restoreKeyboardBar = true)
    }

    private fun checkSelectedPairAvailability() {
        val checkedPairId = activeTranslatorPair.id
        translatorManager.checkPairAvailability(activeTranslatorPair) { result ->
            if (!isTranslatorOpen || result.pairId != activeTranslatorPair.id || checkedPairId != activeTranslatorPair.id) {
                return@checkPairAvailability
            }
            translatorBarView?.setModelAvailability(result.offlineReady)
        }
    }

    private fun appendToTranslatorBuffer(addition: String) {
        if (addition.isEmpty()) return
        if (translatorPreviewText.isNotEmpty()) {
            translatorPreviewText = ""
        }
        if (translatorInputBuffer.length + addition.length <= MAX_TRANSLATOR_CHARS) {
            translatorInputBuffer.append(addition)
        } else {
            val avail = (MAX_TRANSLATOR_CHARS - translatorInputBuffer.length).coerceAtLeast(0)
            if (avail > 0) {
                translatorInputBuffer.append(addition.take(avail))
            }
        }
        translatorBarView?.setSourceBuffer(translatorInputBuffer.toString())
    }

    private fun backspaceTranslatorBuffer() {
        if (translatorPreviewText.isNotEmpty()) {
            onEditSourceRequested()
            return
        }
        if (translatorInputBuffer.isEmpty()) return
        val str = translatorInputBuffer.toString()
        val breakIt = BreakIterator.getCharacterInstance()
        breakIt.setText(str)
        val end = breakIt.last()
        val prev = breakIt.previous()
        val cut = if (prev != BreakIterator.DONE && end > prev) prev else str.length - 1
        translatorInputBuffer.setLength(cut.coerceAtLeast(0))
        translatorBarView?.setSourceBuffer(translatorInputBuffer.toString())
    }

    private fun closeTranslator(restoreKeyboardBar: Boolean) {
        if (::translatorManager.isInitialized) {
            translatorManager.cancelPending()
        }
        translatorInputBuffer.clear()
        translatorPreviewText = ""
        if (!isTranslatorOpen) return
        isTranslatorOpen = false
        translatorBarView?.visibility = View.GONE
        keyboardView?.setTranslatorActive(false, 0f)
        if (restoreKeyboardBar && commandHudMode && commandHudTargets.isNotEmpty()) {
            keyboardView?.unpinShortcutsBar()
        }
    }

    private fun shouldApplyUnicodeFont(): Boolean {
        return activeUnicodeFont != HilmUnicodeFont.NORMAL &&
            !isPasswordField &&
            !isNumericOrPhoneField
    }

    private fun styleForOutput(plainText: String): String {
        if (plainText.isEmpty() || !shouldApplyUnicodeFont()) return plainText
        return HilmUnicodeFontStyler.styleText(plainText, activeUnicodeFont)
    }

    private fun isSingleCodePoint(text: String): Boolean {
        if (text.isEmpty()) return false
        return Character.charCount(Character.codePointAt(text, 0)) == text.length
    }

    private fun firstCodePointOrNull(text: String): Int? {
        return if (text.isEmpty()) null else Character.codePointAt(text, 0)
    }

    private fun lastCodePointOrNull(text: String): Int? {
        return if (text.isEmpty()) null else Character.codePointBefore(text, text.length)
    }

    private fun deleteLastCodePoint(sb: StringBuilder) {
        if (sb.isEmpty()) return
        val newEnd = Character.offsetByCodePoints(sb, sb.length, -1)
        sb.setLength(newEnd.coerceAtLeast(0))
    }

    private fun dropLastCodePoint(text: String): String {
        if (text.isEmpty()) return ""
        val cut = Character.offsetByCodePoints(text, text.length, -1)
        return text.substring(0, cut.coerceAtLeast(0))
    }

    private fun computeTrailingBackspaceDeleteCount(beforeText: String): Int {
        if (beforeText.isEmpty()) return 0
        val lastCp = Character.codePointBefore(beforeText, beforeText.length)
        val lastCpLen = Character.charCount(lastCp)

        val breakIt = BreakIterator.getCharacterInstance()
        breakIt.setText(beforeText)
        val end = breakIt.last()
        val prev = breakIt.previous()
        if (prev != BreakIterator.DONE && end > prev) {
            var clusterStart = prev
            if (clusterStart > 0 &&
                Character.isLowSurrogate(beforeText[clusterStart]) &&
                Character.isHighSurrogate(beforeText[clusterStart - 1])
            ) {
                clusterStart--
            }
            return (end - clusterStart).coerceAtLeast(lastCpLen).coerceAtMost(beforeText.length)
        }

        val targetOffset = Character.offsetByCodePoints(beforeText, beforeText.length, -1)
        return (beforeText.length - targetOffset).coerceAtLeast(lastCpLen)
    }

    private fun isComposingInputText(plainText: String, afterText: String): Boolean {
        if (!isSingleCodePoint(plainText)) return false
        val cp = Character.codePointAt(plainText, 0)
        if (Character.isLetter(cp)) return true
        if (activeLanguage == HilmLanguageId.EN_US &&
            (cp == '\''.code || cp == '’'.code) &&
            composingWord.isNotEmpty()
        ) {
            val lastCp = Character.codePointBefore(composingWord, composingWord.length)
            val afterCp = firstCodePointOrNull(afterText)
            if (Character.isLetter(lastCp) &&
                !composingWord.contains('\'') &&
                !composingWord.contains('’') &&
                (afterCp == null || !Character.isLetter(afterCp))
            ) {
                return true
            }
        }
        return false
    }

    private fun isCharInsideExistingWord(afterText: String): Boolean {
        val firstCp = firstCodePointOrNull(afterText) ?: return false
        if (Character.isLetter(firstCp)) return true
        val firstLen = Character.charCount(firstCp)
        if (activeLanguage == HilmLanguageId.EN_US &&
            (firstCp == '\''.code || firstCp == '’'.code) &&
            afterText.length > firstLen
        ) {
            val secondCp = Character.codePointAt(afterText, firstLen)
            if (Character.isLetter(secondCp)) return true
        }
        return false
    }

    private fun extractTrailingWordToken(text: String): String {
        if (text.isEmpty()) return ""
        var idx = text.length
        while (idx > 0) {
            val cp = Character.codePointBefore(text, idx)
            val count = Character.charCount(cp)
            val cpStart = idx - count
            val isLetter = Character.isLetter(cp)
            val isEnApostrophe =
                activeLanguage == HilmLanguageId.EN_US &&
                    (cp == '\''.code || cp == '’'.code) &&
                    cpStart > 0 &&
                    idx < text.length &&
                    Character.isLetter(Character.codePointBefore(text, cpStart)) &&
                    Character.isLetter(Character.codePointAt(text, idx))
            if (!isLetter && !isEnApostrophe) {
                break
            }
            idx = cpStart
        }
        return text.substring(idx)
    }

    private fun readTrailingWordBeforeCursor(ic: android.view.inputmethod.InputConnection): String {
        val before = ic.getTextBeforeCursor(64, 0)?.toString() ?: return ""
        return extractTrailingWordToken(before)
    }

    private fun readWordBeforeDelimiter(ic: android.view.inputmethod.InputConnection, delimiter: String): String {
        val before = ic.getTextBeforeCursor(68, 0)?.toString() ?: return ""
        val withoutDelim = if (before.endsWith(delimiter)) before.dropLast(delimiter.length) else before
        return extractTrailingWordToken(withoutDelim)
    }

    private fun replaceTrailingWordWith(ic: android.view.inputmethod.InputConnection, committed: String) {
        val afterText = ic.getTextAfterCursor(4, 0)?.toString().orEmpty()
        if (isCharInsideExistingWord(afterText)) {
            ic.commitText(committed, 1)
            return
        }
        val trailing = readTrailingWordBeforeCursor(ic)
        if (trailing.isNotEmpty()) {
            ic.deleteSurroundingText(trailing.length, 0)
        }
        ic.commitText(committed, 1)
    }

    private fun refreshReadOnlySuggestions(word: String) {
        if (word.isEmpty() || !suggestionsEnabledForField) {
            currentAutoCorrectTarget = null
            keyboardView?.setSuggestions(emptyList())
            return
        }
        val suggestions = wordSuggester.suggest(HilmUnicodeFontStyler.toPlainText(word))
        currentAutoCorrectTarget = null
        keyboardView?.setSuggestions(suggestions.map { it.copy(isPrimaryCorrection = false) })
    }

    private fun refreshSuggestions(suppressAutoCorrect: Boolean = false) {
        val query = composingWord.toString()
        if (query.isEmpty() || !suggestionsEnabledForField) {
            currentAutoCorrectTarget = null
            keyboardView?.setSuggestions(emptyList())
            return
        }
        val suggestions = wordSuggester.suggest(query)
        val allowAuto = !suppressAutoCorrect && shortcutStorage.isKeyboardAutocorrectEnabled()
        currentAutoCorrectTarget = if (allowAuto) {
            suggestions.firstOrNull { it.isPrimaryCorrection }?.text
        } else {
            null
        }
        val displayList = if (allowAuto) {
            suggestions
        } else {
            suggestions.map { it.copy(isPrimaryCorrection = false) }
        }
        keyboardView?.setSuggestions(displayList)
    }

    private fun isSnippetTriggerCodePoint(cp: Int): Boolean {
        if (cp > 127) return false
        val lower = cp.toChar().lowercaseChar()
        return (lower in 'a'..'z') || (lower in '0'..'9') || lower == '_' || lower == '-'
    }

    private fun readTrailingSlashToken(ic: android.view.inputmethod.InputConnection): String {
        val before = ic.getTextBeforeCursor(26, 0)?.toString() ?: return ""
        if (before.isEmpty()) return ""
        var idx = before.length
        while (idx > 0) {
            val cp = Character.codePointBefore(before, idx)
            if (!isSnippetTriggerCodePoint(cp)) break
            idx -= Character.charCount(cp)
        }
        if (idx <= 0 || before[idx - 1] != '/') return ""
        val slashPos = idx - 1
        if (slashPos > 0) {
            val prevCp = Character.codePointBefore(before, slashPos)
            if (!Character.isWhitespace(prevCp) && prevCp != '\n'.code) {
                return ""
            }
        }
        return before.substring(slashPos)
    }

    private fun refreshSlashSnippetSuggestions(ic: android.view.inputmethod.InputConnection) {
        if (!suggestionsEnabledForField) {
            activeSnippetMatches = emptyList()
            keyboardView?.setSuggestions(emptyList())
            return
        }
        val token = readTrailingSlashToken(ic)
        if (token.isEmpty()) {
            activeSnippetMatches = emptyList()
            keyboardView?.setSuggestions(emptyList())
            return
        }
        val query = token.removePrefix("/").lowercase()
        val all = shortcutStorage.getKeyboardSnippets()
        val matches = if (query.isEmpty()) {
            all.take(3)
        } else {
            all.filter { it.trigger.startsWith(query) || it.trigger.contains(query) }
                .sortedBy { if (it.trigger == query) 0 else if (it.trigger.startsWith(query)) 1 else 2 }
                .take(3)
        }
        activeSnippetMatches = matches
        currentAutoCorrectTarget = null
        keyboardView?.setSuggestions(
            matches.mapIndexed { idx, snip ->
                val cleanPreview = snip.text.replace('\n', ' ').trim()
                val preview = if (cleanPreview.length > 18) "${cleanPreview.take(18)}…" else cleanPreview
                WordSuggestion(
                    text = "/${snip.trigger} · $preview",
                    isPrimaryCorrection = (idx == 0)
                )
            }
        )
    }

    private fun resetComposingState() {
        composingWord.clear()
        currentAutoCorrectTarget = null
        lastAutoCorrection = null
        suppressAutoCorrectForCurrentWord = false
        activeSnippetMatches = emptyList()
    }

    private fun shouldAutoCapitalize(info: EditorInfo?): Boolean {
        if (info == null) return false
        val ic = currentInputConnection ?: return false
        val inputClass = info.inputType and InputType.TYPE_MASK_CLASS
        if (inputClass != InputType.TYPE_CLASS_TEXT) return false
        val variation = info.inputType and InputType.TYPE_MASK_VARIATION
        if (variation == InputType.TYPE_TEXT_VARIATION_PASSWORD ||
            variation == InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD ||
            variation == InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD ||
            variation == InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS ||
            variation == InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS ||
            variation == InputType.TYPE_TEXT_VARIATION_URI
        ) {
            return false
        }
        return ic.getCursorCapsMode(info.inputType) != 0
    }

    private fun resolveEnterLabel(info: EditorInfo?): String {
        val imeOptions = info?.imeOptions ?: 0
        if ((imeOptions and EditorInfo.IME_FLAG_NO_ENTER_ACTION) != 0) {
            return "↵"
        }
        return when (imeOptions and EditorInfo.IME_MASK_ACTION) {
            EditorInfo.IME_ACTION_SEARCH -> localizedContext.getString(R.string.ime_enter_search)
            EditorInfo.IME_ACTION_SEND -> localizedContext.getString(R.string.ime_enter_send)
            EditorInfo.IME_ACTION_NEXT -> localizedContext.getString(R.string.ime_enter_next)
            EditorInfo.IME_ACTION_GO -> localizedContext.getString(R.string.ime_enter_go)
            EditorInfo.IME_ACTION_DONE -> localizedContext.getString(R.string.ime_enter_ok)
            else -> "↵"
        }
    }

    companion object {
        private const val MAX_TRANSLATOR_CHARS = 800
    }
}
