package com.nossouniverso.launcher.ime

import android.content.ClipboardManager
import android.content.Context
import android.inputmethodservice.InputMethodService
import android.text.InputType
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import com.nossouniverso.launcher.data.ShortcutStorage
import java.text.BreakIterator

class HilmInputMethodService : InputMethodService(), HilmKeyboardView.Listener {

    private var keyboardView: HilmKeyboardView? = null
    private lateinit var shortcutStorage: ShortcutStorage
    private lateinit var wordSuggester: HilmWordSuggester
    private lateinit var clipboardHelper: HilmClipboardHelper
    private var systemClipboard: ClipboardManager? = null
    private var currentEditorInfo: EditorInfo? = null

    private val composingWord = StringBuilder()
    private var currentAutoCorrectTarget: String? = null
    private var lastAutoCorrection: Pair<String, String>? = null
    private var suggestionsEnabledForField = true
    private var personalizedLearningAllowed = true

    private val clipChangedListener = ClipboardManager.OnPrimaryClipChangedListener {
        if (clipboardHelper.captureCurrentClip()) {
            keyboardView?.setClipboardEntries(clipboardHelper.getEntries())
        }
    }

    override fun onCreate() {
        super.onCreate()
        shortcutStorage = ShortcutStorage(applicationContext)
        wordSuggester = HilmWordSuggester(applicationContext)
        clipboardHelper = HilmClipboardHelper(applicationContext, shortcutStorage)
        systemClipboard = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        try {
            systemClipboard?.addPrimaryClipChangedListener(clipChangedListener)
        } catch (_: Exception) {
            // Ignored on restricted devices
        }
    }

    override fun onCreateInputView(): View {
        val view = HilmKeyboardView(this).apply {
            listener = this@HilmInputMethodService
            applyTheme(
                shortcutStorage.getEffectiveKeyboardTheme(),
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

        val view = keyboardView ?: return
        view.applyTheme(
            shortcutStorage.getEffectiveKeyboardTheme(),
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

        suggestionsEnabledForField =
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

        val enterLabel = resolveEnterLabel(info)
        val shouldAutoShift = shouldAutoCapitalize(info)
        view.configureInput(mode, enterLabel, shouldAutoShift)
        view.setSuggestions(emptyList())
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
        if (composingWord.isNotEmpty() && (candidatesStart == -1 || candidatesEnd == -1)) {
            composingWord.clear()
            currentAutoCorrectTarget = null
            keyboardView?.setSuggestions(emptyList())
        }
        keyboardView?.updateAutoShift(shouldAutoCapitalize(currentEditorInfo))
    }

    override fun onFinishInputView(finishingInput: Boolean) {
        currentInputConnection?.finishComposingText()
        resetComposingState()
        keyboardView?.resetToKeysPanel()
        keyboardView?.setSuggestions(emptyList())
        keyboardView?.cancelPendingGestures()
        super.onFinishInputView(finishingInput)
    }

    override fun onDestroy() {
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
            ic.commitText(text, 1)
            return
        }

        if (text.length == 1 && Character.isLetter(text[0])) {
            lastAutoCorrection = null
            composingWord.append(text)
            ic.setComposingText(composingWord, 1)
            refreshSuggestions()
            return
        }

        // Delimiter / Space / Punctuation
        if (composingWord.isNotEmpty()) {
            val originalWord = composingWord.toString()
            val autoTarget = currentAutoCorrectTarget
            val isAutoCorrectTrigger =
                shortcutStorage.isKeyboardAutocorrectEnabled() &&
                    (text == " " || text == "." || text == "," || text == "!" || text == "?" || text == ";" || text == ":")

            if (isAutoCorrectTrigger && autoTarget != null && autoTarget != originalWord) {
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
                    wordSuggester.recordUserWord(originalWord)
                }
            }
            composingWord.clear()
            currentAutoCorrectTarget = null
            keyboardView?.setSuggestions(emptyList())
        } else {
            lastAutoCorrection = null
            ic.commitText(text, 1)
        }
    }

    override fun onCommitRawText(text: String) {
        val ic = currentInputConnection ?: return
        if (composingWord.isNotEmpty()) {
            ic.finishComposingText()
            composingWord.clear()
            currentAutoCorrectTarget = null
            keyboardView?.setSuggestions(emptyList())
        }
        lastAutoCorrection = null
        ic.commitText(text, 1)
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

    override fun onSuggestionSelected(word: String) {
        val ic = currentInputConnection ?: return
        val committed = "$word "
        ic.commitText(committed, 1)
        if (personalizedLearningAllowed) {
            wordSuggester.recordUserWord(word)
        }
        composingWord.clear()
        currentAutoCorrectTarget = null
        lastAutoCorrection = null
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
                ic.deleteSurroundingText(undoPair.second.length, 0)
                val restoredWord = undoPair.first.dropLast(1)
                composingWord.clear()
                composingWord.append(restoredWord)
                ic.setComposingText(composingWord, 1)
                refreshSuggestions(suppressAutoCorrect = true)
                return
            }
        }

        if (composingWord.isNotEmpty()) {
            composingWord.deleteCharAt(composingWord.length - 1)
            if (composingWord.isNotEmpty()) {
                ic.setComposingText(composingWord, 1)
                refreshSuggestions()
            } else {
                ic.setComposingText("", 1)
                ic.finishComposingText()
                currentAutoCorrectTarget = null
                keyboardView?.setSuggestions(emptyList())
            }
            return
        }

        val selected = ic.getSelectedText(0)
        if (!selected.isNullOrEmpty()) {
            ic.commitText("", 1)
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
            } else {
                sendDownUpKeyEvents(KeyEvent.KEYCODE_DEL)
            }
        }
    }

    override fun onEnter() {
        val ic = currentInputConnection ?: return
        if (composingWord.isNotEmpty()) {
            val originalWord = composingWord.toString()
            val autoTarget = currentAutoCorrectTarget
            if (shortcutStorage.isKeyboardAutocorrectEnabled() &&
                autoTarget != null &&
                autoTarget != originalWord
            ) {
                ic.commitText(autoTarget, 1)
            } else {
                ic.finishComposingText()
            }
            composingWord.clear()
            currentAutoCorrectTarget = null
            keyboardView?.setSuggestions(emptyList())
        }
        lastAutoCorrection = null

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

    private fun refreshSuggestions(suppressAutoCorrect: Boolean = false) {
        val query = composingWord.toString()
        if (query.isEmpty() || !suggestionsEnabledForField) {
            currentAutoCorrectTarget = null
            keyboardView?.setSuggestions(emptyList())
            return
        }
        val result = wordSuggester.suggest(query)
        val allowAuto = !suppressAutoCorrect && shortcutStorage.isKeyboardAutocorrectEnabled()
        currentAutoCorrectTarget = if (allowAuto) result.autoCorrectTarget else null
        val displayList = if (allowAuto) {
            result.suggestions
        } else {
            result.suggestions.map { it.copy(isPrimaryCorrection = false) }
        }
        keyboardView?.setSuggestions(displayList)
    }

    private fun resetComposingState() {
        composingWord.clear()
        currentAutoCorrectTarget = null
        lastAutoCorrection = null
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
            EditorInfo.IME_ACTION_SEARCH -> "BUSCAR"
            EditorInfo.IME_ACTION_SEND -> "ENVIAR"
            EditorInfo.IME_ACTION_NEXT -> "PRÓX"
            EditorInfo.IME_ACTION_GO -> "IR"
            EditorInfo.IME_ACTION_DONE -> "OK"
            else -> "↵"
        }
    }
}
