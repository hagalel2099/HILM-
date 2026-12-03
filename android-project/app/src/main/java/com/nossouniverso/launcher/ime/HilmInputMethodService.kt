package com.nossouniverso.launcher.ime

import android.content.ClipboardManager
import android.content.Context
import android.content.SharedPreferences
import android.inputmethodservice.InputMethodService
import android.os.Bundle
import android.text.InputType
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import com.nossouniverso.launcher.R
import com.nossouniverso.launcher.data.HilmCommandContract
import com.nossouniverso.launcher.data.HilmKeyboardSnippet
import com.nossouniverso.launcher.data.KeyboardTargetChip
import com.nossouniverso.launcher.data.ShortcutStorage
import com.nossouniverso.launcher.i18n.HilmLanguageId
import com.nossouniverso.launcher.i18n.HilmLocaleManager
import com.nossouniverso.launcher.i18n.withHilmLocale
import java.text.BreakIterator

class HilmInputMethodService : InputMethodService(), HilmKeyboardView.Listener {

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(newBase.withHilmLocale(ShortcutStorage(newBase)))
    }

    private var keyboardView: HilmKeyboardView? = null
    private lateinit var shortcutStorage: ShortcutStorage
    private lateinit var wordSuggester: HilmWordSuggester
    private lateinit var clipboardHelper: HilmClipboardHelper
    private var appPrefs: SharedPreferences? = null
    private var systemClipboard: ClipboardManager? = null
    private var currentEditorInfo: EditorInfo? = null
    private var activeLanguage: HilmLanguageId = HilmLanguageId.PT_BR
    private var localizedContext: Context = this

    private val composingWord = StringBuilder()
    private var currentAutoCorrectTarget: String? = null
    private var lastAutoCorrection: Pair<String, String>? = null
    private var suppressAutoCorrectForCurrentWord = false
    private var suggestionsEnabledForField = true
    private var personalizedLearningAllowed = true
    private var commandHudMode = false
    private var commandHudTargets: List<KeyboardTargetChip> = emptyList()
    private var activeSnippetMatches: List<HilmKeyboardSnippet> = emptyList()

    private val clipChangedListener = ClipboardManager.OnPrimaryClipChangedListener {
        if (clipboardHelper.captureCurrentClip()) {
            keyboardView?.setClipboardEntries(clipboardHelper.getEntries())
        }
    }

    private val prefsListener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key == ShortcutStorage.KEY_APP_LANGUAGE) {
            syncLocaleAndDictionary()
        }
    }

    override fun onCreate() {
        super.onCreate()
        shortcutStorage = ShortcutStorage(applicationContext)
        activeLanguage = HilmLocaleManager.resolveEffectiveLanguage(shortcutStorage)
        localizedContext = applicationContext.withHilmLocale(activeLanguage)
        wordSuggester = HilmWordSuggester(applicationContext, activeLanguage)
        clipboardHelper = HilmClipboardHelper(applicationContext, shortcutStorage)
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
    }

    override fun onCreateInputView(): View {
        val view = HilmKeyboardView(localizedContext).apply {
            listener = this@HilmInputMethodService
            setLocaleContext(localizedContext, activeLanguage)
            applyTheme(
                shortcutStorage.resolveEffectiveKeyboardThemeForPackage(currentEditorInfo?.packageName),
                shortcutStorage.getKeyboardKeyShape()
            )
            setPressEffectEnabled(shortcutStorage.isKeyboardPressEffectEnabled())
            setRecentEmojis(shortcutStorage.getRecentEmojis())
            setClipboardEntries(clipboardHelper.getEntries())
        }
        keyboardView = view
        return view
    }

    override fun onStartInputView(info: EditorInfo?, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        currentEditorInfo = info
        resetComposingState()
        syncLocaleAndDictionary()

        val view = keyboardView ?: return
        view.applyTheme(
            shortcutStorage.resolveEffectiveKeyboardThemeForPackage(info?.packageName),
            shortcutStorage.getKeyboardKeyShape()
        )
        view.setPressEffectEnabled(shortcutStorage.isKeyboardPressEffectEnabled())
        clipboardHelper.captureCurrentClip()
        view.setRecentEmojis(shortcutStorage.getRecentEmojis())
        view.setClipboardEntries(clipboardHelper.getEntries())

        val inputType = info?.inputType ?: InputType.TYPE_NULL
        val inputClass = inputType and InputType.TYPE_MASK_CLASS
        val variation = inputType and InputType.TYPE_MASK_VARIATION
        val flags = info?.inputType ?: 0
        val imeOptions = info?.imeOptions ?: 0

        val isPasswordOrPrivate =
            variation == InputType.TYPE_TEXT_VARIATION_PASSWORD ||
                variation == InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD ||
                variation == InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD ||
                variation == InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS ||
                variation == InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS ||
                variation == InputType.TYPE_TEXT_VARIATION_URI ||
                (flags and InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS) != 0

        commandHudMode =
            info?.privateImeOptions?.contains(HilmCommandContract.PRIVATE_IME_OPT_COMMAND_HUD) == true
        commandHudTargets = emptyList()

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
            if (candidatesStart == -1 || candidatesEnd == -1) {
                // Guard against stale async callbacks when user already typed the next word
                val before = ic?.getTextBeforeCursor(composingWord.length, 0)?.toString()
                if (before != null && before != composingWord.toString()) {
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
        currentInputConnection?.finishComposingText()
        resetComposingState()
        commandHudMode = false
        commandHudTargets = emptyList()
        keyboardView?.resetToKeysPanel()
        keyboardView?.setSuggestions(emptyList())
        keyboardView?.cancelPendingGestures()
        super.onFinishInputView(finishingInput)
    }

    override fun onDestroy() {
        appPrefs?.unregisterOnSharedPreferenceChangeListener(prefsListener)
        appPrefs = null
        wordSuggester.shutdown()
        try {
            systemClipboard?.removePrimaryClipChangedListener(clipChangedListener)
        } catch (_: Exception) {
            // Ignored
        }
        keyboardView?.listener = null
        keyboardView = null
        super.onDestroy()
    }

    override fun onCommitText(text: String) {
        val ic = currentInputConnection ?: return

        if (!suggestionsEnabledForField) {
            lastAutoCorrection = null
            activeSnippetMatches = emptyList()
            ic.commitText(text, 1)
            return
        }

        if (text.length == 1) {
            val ch = text[0]
            val afterChar = ic.getTextAfterCursor(1, 0)?.firstOrNull()
            val insideWord = afterChar != null && isSnippetTriggerChar(afterChar)
            val existingSlash = if (!insideWord) readTrailingSlashToken(ic) else ""
            if (ch == '/' && !insideWord && existingSlash.isEmpty()) {
                val prevChar = ic.getTextBeforeCursor(1, 0)?.firstOrNull()
                if (prevChar == null || prevChar.isWhitespace() || prevChar == '\n') {
                    lastAutoCorrection = null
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
                    suppressAutoCorrectForCurrentWord = true
                    refreshSlashSnippetSuggestions(ic)
                    return
                }
            } else if (existingSlash.isNotEmpty() && isSnippetTriggerChar(ch)) {
                lastAutoCorrection = null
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
                suppressAutoCorrectForCurrentWord = true
                refreshSlashSnippetSuggestions(ic)
                return
            }
        }

        activeSnippetMatches = emptyList()

        val afterText = ic.getTextAfterCursor(2, 0)?.toString().orEmpty()
        val afterFirst = afterText.firstOrNull()
        if (text.length == 1 && isComposingInputChar(text[0], afterFirst)) {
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
                    ic.commitText(text, 1)
                } finally {
                    ic.endBatchEdit()
                }
                currentAutoCorrectTarget = null
                suppressAutoCorrectForCurrentWord = true
                keyboardView?.setSuggestions(emptyList())
                return
            }

            if (composingWord.isEmpty()) {
                val trailingWord = readTrailingWordBeforeCursor(ic)
                if (trailingWord.isNotEmpty()) {
                    // User returned to the end of an already-committed word and is editing it manually:
                    // never overwrite it with auto-correction when Space is pressed.
                    suppressAutoCorrectForCurrentWord = true
                    ic.commitText(text, 1)
                    refreshReadOnlySuggestions(trailingWord + text)
                    return
                }
                // Starting a brand-new word at a clean boundary
                composingWord.append(text)
                ic.setComposingText(composingWord, 1)
                refreshSuggestions(suppressAutoCorrect = suppressAutoCorrectForCurrentWord)
                return
            }

            // Verify composing buffer still matches editor text before mutating it
            val before = ic.getTextBeforeCursor(composingWord.length, 0)?.toString()
            if (before == composingWord.toString()) {
                composingWord.append(text)
                ic.setComposingText(composingWord, 1)
                refreshSuggestions(suppressAutoCorrect = suppressAutoCorrectForCurrentWord)
            } else {
                // Editor was modified externally -> detach safely & keep user text intact
                ic.beginBatchEdit()
                try {
                    ic.finishComposingText()
                    composingWord.clear()
                    ic.commitText(text, 1)
                } finally {
                    ic.endBatchEdit()
                }
                currentAutoCorrectTarget = null
                suppressAutoCorrectForCurrentWord = true
                refreshReadOnlySuggestions(readTrailingWordBeforeCursor(ic))
            }
            return
        }

        // Delimiter / Space / Punctuation
        if (composingWord.isNotEmpty()) {
            val originalWord = composingWord.toString()
            val autoTarget = currentAutoCorrectTarget
            val isAutoCorrectDelimiter =
                text == " " || text == "." || text == "," || text == "!" || text == "?" || text == ";" || text == ":"
            val before = ic.getTextBeforeCursor(originalWord.length, 0)?.toString()
            val bufferMatches = before == originalWord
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
                    val replaced = autoTarget + text
                    ic.commitText(replaced, 1)
                    lastAutoCorrection = (originalWord + text) to replaced
                    if (personalizedLearningAllowed) {
                        wordSuggester.recordUserWord(autoTarget)
                    }
                } else {
                    ic.finishComposingText()
                    ic.commitText(text, 1)
                    lastAutoCorrection = null
                    if (personalizedLearningAllowed && text == " ") {
                        val wordToLearn = if (bufferMatches) originalWord else readWordBeforeDelimiter(ic, text)
                        if (wordToLearn.length >= 2) {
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
                if (personalizedLearningAllowed && text == " ") {
                    val manualWord = readTrailingWordBeforeCursor(ic)
                    if (manualWord.length >= 2) {
                        wordSuggester.recordUserWord(manualWord)
                    }
                }
                ic.commitText(text, 1)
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
        val committed = "$word "
        ic.beginBatchEdit()
        try {
            if (composingWord.isNotEmpty()) {
                val expected = composingWord.toString()
                val before = ic.getTextBeforeCursor(expected.length, 0)?.toString()
                if (before == expected) {
                    ic.commitText(committed, 1)
                } else {
                    ic.finishComposingText()
                    replaceTrailingWordWith(ic, committed)
                }
            } else {
                ic.finishComposingText()
                replaceTrailingWordWith(ic, committed)
            }
        } finally {
            ic.endBatchEdit()
        }
        if (personalizedLearningAllowed) {
            wordSuggester.recordUserWord(word)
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
        val ic = currentInputConnection ?: return

        val undoPair = lastAutoCorrection
        if (undoPair != null) {
            lastAutoCorrection = null
            val before = ic.getTextBeforeCursor(undoPair.second.length, 0)
            if (before != null && before.toString() == undoPair.second) {
                ic.beginBatchEdit()
                try {
                    ic.deleteSurroundingText(undoPair.second.length, 0)
                    val restoredWord = undoPair.first.dropLast(1)
                    composingWord.clear()
                    composingWord.append(restoredWord)
                    suppressAutoCorrectForCurrentWord = true
                    ic.setComposingText(composingWord, 1)
                } finally {
                    ic.endBatchEdit()
                }
                refreshSuggestions(suppressAutoCorrect = true)
                return
            }
        }

        if (composingWord.isNotEmpty()) {
            val expected = composingWord.toString()
            val before = ic.getTextBeforeCursor(expected.length, 0)?.toString()
            val afterText = ic.getTextAfterCursor(2, 0)?.toString().orEmpty()
            val cursorInsideWord = isCharInsideExistingWord(afterText)

            if (before == expected && !cursorInsideWord) {
                composingWord.deleteCharAt(composingWord.length - 1)
                if (composingWord.isNotEmpty()) {
                    // Deleting inside a word suppresses aggressive auto-correction if user already undid it
                    ic.setComposingText(composingWord, 1)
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
                // Diverged or cursor moved mid-word: detach composing safely and delete single char before cursor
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
            val before = ic.getTextBeforeCursor(16, 0)
            if (!before.isNullOrEmpty()) {
                val str = before.toString()
                val breakIt = BreakIterator.getCharacterInstance()
                breakIt.setText(str)
                val end = breakIt.last()
                val prev = breakIt.previous()
                val deleteCount = if (prev != BreakIterator.DONE && end > prev) {
                    end - prev
                } else {
                    1
                }
                ic.deleteSurroundingText(deleteCount, 0)
                val afterText = ic.getTextAfterCursor(2, 0)?.toString().orEmpty()
                val afterCursorChar = afterText.firstOrNull()
                val slashAfterDelete = if (afterCursorChar == null || !isSnippetTriggerChar(afterCursorChar)) {
                    readTrailingSlashToken(ic)
                } else {
                    ""
                }
                if (slashAfterDelete.isNotEmpty() && suggestionsEnabledForField) {
                    suppressAutoCorrectForCurrentWord = true
                    refreshSlashSnippetSuggestions(ic)
                } else {
                    activeSnippetMatches = emptyList()
                    val trailingAfterDelete = readTrailingWordBeforeCursor(ic)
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
        val ic = currentInputConnection ?: return
        if (composingWord.isNotEmpty()) {
            val originalWord = composingWord.toString()
            val autoTarget = currentAutoCorrectTarget
            val before = ic.getTextBeforeCursor(originalWord.length, 0)?.toString()
            ic.beginBatchEdit()
            try {
                if (before == originalWord &&
                    !suppressAutoCorrectForCurrentWord &&
                    shortcutStorage.isKeyboardAutocorrectEnabled() &&
                    !autoTarget.isNullOrEmpty() &&
                    autoTarget != originalWord
                ) {
                    ic.commitText(autoTarget, 1)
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
        requestHideSelf(0)
    }

    private fun isComposingInputChar(ch: Char, afterChar: Char?): Boolean {
        if (Character.isLetter(ch)) return true
        if (activeLanguage == HilmLanguageId.EN_US &&
            (ch == '\'' || ch == '’') &&
            composingWord.isNotEmpty() &&
            Character.isLetter(composingWord.last()) &&
            !composingWord.contains('\'') &&
            !composingWord.contains('’') &&
            (afterChar == null || !Character.isLetter(afterChar))
        ) {
            return true
        }
        return false
    }

    private fun isCharInsideExistingWord(afterText: String): Boolean {
        val ch = afterText.firstOrNull() ?: return false
        if (Character.isLetter(ch)) return true
        if (activeLanguage == HilmLanguageId.EN_US &&
            (ch == '\'' || ch == '’') &&
            afterText.length >= 2 &&
            Character.isLetter(afterText[1])
        ) {
            return true
        }
        return false
    }

    private fun readTrailingWordBeforeCursor(ic: android.view.inputmethod.InputConnection): String {
        val before = ic.getTextBeforeCursor(32, 0)?.toString() ?: return ""
        if (before.isEmpty()) return ""
        var idx = before.length
        while (idx > 0 && HilmWordSuggester.isWordTokenChar(before[idx - 1], before, idx - 1, activeLanguage)) {
            idx--
        }
        return before.substring(idx)
    }

    private fun readWordBeforeDelimiter(ic: android.view.inputmethod.InputConnection, delimiter: String): String {
        val before = ic.getTextBeforeCursor(36, 0)?.toString() ?: return ""
        val withoutDelim = if (before.endsWith(delimiter)) before.dropLast(delimiter.length) else before
        var idx = withoutDelim.length
        while (idx > 0 && HilmWordSuggester.isWordTokenChar(withoutDelim[idx - 1], withoutDelim, idx - 1, activeLanguage)) {
            idx--
        }
        return withoutDelim.substring(idx)
    }

    private fun replaceTrailingWordWith(ic: android.view.inputmethod.InputConnection, committed: String) {
        val afterText = ic.getTextAfterCursor(2, 0)?.toString().orEmpty()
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
        val suggestions = wordSuggester.suggest(word)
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


    private fun isSnippetTriggerChar(ch: Char): Boolean {
        val lower = ch.lowercaseChar()
        return (lower in 'a'..'z') || (lower in '0'..'9') || lower == '_' || lower == '-'
    }

    private fun readTrailingSlashToken(ic: android.view.inputmethod.InputConnection): String {
        val before = ic.getTextBeforeCursor(26, 0)?.toString() ?: return ""
        if (before.isEmpty()) return ""
        var idx = before.length
        while (idx > 0 && isSnippetTriggerChar(before[idx - 1])) {
            idx--
        }
        if (idx <= 0 || before[idx - 1] != '/') return ""
        val slashPos = idx - 1
        if (slashPos > 0) {
            val charBeforeSlash = before[slashPos - 1]
            if (!charBeforeSlash.isWhitespace() && charBeforeSlash != '\n') {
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
}
