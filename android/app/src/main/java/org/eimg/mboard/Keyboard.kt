package org.eimg.mboard

import android.content.Intent
import android.inputmethodservice.InputMethodService
import android.media.AudioManager
import android.os.SystemClock
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.EditorInfo.*
import android.view.inputmethod.InputMethodManager
import org.eimg.mboard.editor.AndroidEditor
import org.eimg.mboard.editor.Writing
import org.eimg.mboard.editor.fieldRules
import org.eimg.mboard.engine.*
import org.eimg.mboard.engine.VerifiedEdits.Result.STALE
import org.eimg.mboard.ui.*
import org.eimg.mboard.speech.canRecord
import java.text.DecimalFormatSymbols
import java.util.Locale
import kotlin.math.abs

internal class Keyboard : InputMethodService(), TouchTarget {
    private val prefs by lazy { Prefs(this) }
    private val editor = AndroidEditor({ currentInputConnection }) { sendDownUpKeyEvents(KeyEvent.KEYCODE_DEL) }
    private val session = Session(editor)
    private val edits = VerifiedEdits(editor)
    private val spaces = SpacePair()
    private var emoji: EmojiPanel? = null
    private var tray: Tray? = null
    private var listening: VoiceControls? = null
    private var anchored: Window? = null
    private var translation: TranslationReview? = null
    private var writing: Writing? = null
    private var surface: Keys? = null
    private var rules = FieldRules(Field.LITERAL, true)
    private var my = true
    private var shift = Shift.OFF
    private var layer = Layer.LETTERS
    private var lastShift = -1000L
    private var action = IME_ACTION_NONE
    private var customAction: Int? = null
    private var returnLabel = "↵"
    private var active = false
    private var previousTap: Tap? = null
    private var manualLower = false
    private var lowerI = false
    private class Tap(val time: Long, val key: Key, val window: Window)

    override fun onEvaluateFullscreenMode() = false
    override fun onCreateInputView(): View = Keys(this, prefs, this).also {
        closePanel()
        surface?.retire()
        surface = it
        render(true)
    }

    override fun onStartInput(info: EditorInfo, restarting: Boolean) {
        super.onStartInput(info, restarting)
        active = false
        clearInteractions()
        writing = null
        surface?.toolbar(emptyList())
        session.finish()
        rules = fieldRules(info.inputType, info.imeOptions)
        editor.restart(rules.prose)
        if (restarting || !editor.usable) editor.finish()
        session.begin(minOf(info.initialSelStart, info.initialSelEnd), rules.sensitive)
        my = when (rules.field) {
            Field.PASSWORD, Field.EMAIL, Field.URL -> false
            else -> prefs.myanmar
        }
        layer = Layer.LETTERS
        shift = Shift.OFF
        val enter = info.imeOptions and IME_FLAG_NO_ENTER_ACTION != 0
        action = if (enter) IME_ACTION_NONE else info.imeOptions and IME_MASK_ACTION
        customAction = info.actionId.takeIf { !enter && !info.actionLabel.isNullOrBlank() && it != 0 }
        returnLabel = if (customAction != null) info.actionLabel.toString().take(12) else when (action) {
            IME_ACTION_GO -> "Go"
            IME_ACTION_NEXT -> "Next"
            IME_ACTION_PREVIOUS -> "Prev"
            IME_ACTION_DONE -> "Done"
            IME_ACTION_SEARCH -> "Search"
            IME_ACTION_SEND -> "Send"
            else -> "↵"
        }
    }

    override fun onStartInputView(info: EditorInfo, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        clearInteractions()
        active = true
        editor.restart(rules.prose)
        writing?.clear()
        writing = if (rules.assist) Writing(this, prefs, editor, edits, session, ::toolbar) else null
        autoShift()
        render(true)
    }

    private fun closePanel() {
        translation?.dispose()
        translation = null
        listening?.dispose()
        listening = null
        anchored = null
        tray?.dispose()
        tray = null
        emoji?.dispose()
        emoji = null
        surface?.panel(null)
    }

    private fun dismiss() {
        closePanel()
        if (active) {
            autoShift()
            render()
        }
    }

    private fun clearInteractions() {
        closePanel()
        surface?.cancelTouch()
        writing?.clear()
        spaces.clear()
        edits.forget()
        previousTap = null
        lastShift = -1000L
        manualLower = false
        lowerI = false
    }

    private fun closeField() {
        active = false
        clearInteractions()
        writing = null
        session.finish()
        editor.disconnect()
        surface?.toolbar(emptyList())
    }

    override fun onFinishInputView(finishingInput: Boolean) {
        closeField()
        super.onFinishInputView(finishingInput)
    }

    override fun onFinishInput() {
        closeField()
        super.onFinishInput()
    }

    override fun onWindowHidden() {
        closeField()
        super.onWindowHidden()
    }

    override fun onDestroy() {
        closeField()
        surface = null
        super.onDestroy()
    }

    override fun onUpdateSelection(oldSelStart: Int, oldSelEnd: Int, newSelStart: Int,
        newSelEnd: Int, candidatesStart: Int, candidatesEnd: Int) {
        super.onUpdateSelection(oldSelStart, oldSelEnd, newSelStart, newSelEnd,
            candidatesStart, candidatesEnd)
        if (!active || emoji != null) return
        if (tray != null) {
            anchored?.let {
                if (newSelStart != it.position || newSelEnd != it.position) dismiss()
            }
            return
        }
        val changed = oldSelStart != newSelStart || oldSelEnd != newSelEnd
        val checkCaps = changed && !my && prefs.caps != Caps.OFF && rules.capitals != CapitalRequest.NONE && shift != Shift.LOCKED &&
            shift != Shift.ONCE && layer == Layer.LETTERS
        val disputed = session.composing &&
            !session.confirms(newSelStart, newSelEnd, candidatesStart, candidatesEnd)
        val live = if (disputed || checkCaps) editor.read(128) else null
        session.selection(newSelStart, newSelEnd, candidatesStart, candidatesEnd, live)
        if (live != null && (minOf(newSelStart, newSelEnd) != live.position ||
                maxOf(newSelStart, newSelEnd) != live.position + live.selected.length)) return
        if (checkCaps && live != null) {
            manualLower = false
            val next = if (Typing.upper(live, rules.capitals, prefs.caps)) Shift.AUTO else Shift.OFF
            if (next != shift) {
                shift = next
                render()
            }
        }
        if (newSelStart != newSelEnd) writing?.clear()
        writing?.request(my, shift, layer == Layer.LETTERS)
        toolbar()
        if (edits.canUndo && (newSelStart != newSelEnd || newSelEnd != edits.undoPosition)) {
            edits.forget()
            toolbar()
        }
        if (newSelStart != newSelEnd) {
            previousTap = null
            spaces.clear()
        }
    }

    private fun autoShift() {
        if (my || shift == Shift.LOCKED || layer != Layer.LETTERS) return
        shift = if (!manualLower && prefs.caps != Caps.OFF && rules.capitals != CapitalRequest.NONE &&
            Typing.upper(editor.read(128), rules.capitals, prefs.caps)) Shift.AUTO else Shift.OFF
    }

    private fun render(force: Boolean = false) {
        val decimal = DecimalFormatSymbols.getInstance(Locale.getDefault()).decimalSeparator.toString()
        surface?.render(Layout(my, layer, shift, rules, prefs.numbers, returnLabel, decimal), force)
        if (active) writing?.request(my, shift, layer == Layer.LETTERS)
        toolbar()
    }

    private fun openEmoji() {
        if (!active || rules.sensitive) return
        val board = surface ?: return
        session.finish()
        clearInteractions()
        lateinit var panel: EmojiPanel
        panel = EmojiPanel(this, prefs, my, board.boardHeight, { text ->
            active && emoji === panel && !rules.sensitive && editor.write(text)
        }, {
            if (emoji === panel) {
                clearInteractions()
                render()
            }
        }, ::feedback)
        emoji = panel
        board.panel(panel)
    }

    private fun openScreen(screen: Class<*>) {
        closePanel()
        startActivity(Intent(this, screen).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    private fun panel(title: String): Tray {
        session.finish()
        clearInteractions()
        return Tray(this, title, ::dismiss).also {
            tray = it
            surface?.panel(it)
        }
    }

    private fun tools() {
        if (!active) return
        with(panel("MBoard")) {
            if (!rules.sensitive) option(R.drawable.ic_smile, "Emoji") { openEmoji() }
            if (rules.assist) {
                option(R.drawable.ic_globe, "Translate draft") { translate(false) }
                option(R.drawable.ic_globe, "Translate clipboard") { translate(true) }
            }
            if (rules.assist) option(R.drawable.ic_mic, if (prefs.flag("voice") && canRecord())
                "Dictate in Burmese" else "Set up dictation") { dictate() }
            option(R.drawable.ic_gear, "Keyboard preferences") { openScreen(Preferences::class.java) }
            option(R.drawable.ic_brush, "Keyboard themes") { openScreen(Themes::class.java) }
            option(R.drawable.ic_keyboard, "Select keyboard") {
                dismiss()
                getSystemService(InputMethodManager::class.java).showInputMethodPicker()
            }
            option(R.drawable.ic_hide, "Hide keyboard") { requestHideSelf(0) }
        }
    }

    private fun translate(clipboard: Boolean) {
        if (!active || !rules.assist) return
        val panel = panel(if (clipboard) "Clipboard" else "Translate draft")
        val at = if (clipboard) editor.read(256) else editor.draft()
        if (at == null || !at.collapsed) {
            panel.message(if (clipboard) "Place the cursor in a readable field without selecting text."
                else "Place the cursor at the end of your draft. The editor must share the full text.")
            return
        }
        val text = if (clipboard) explicitPaste() else at.left
        if (text.isNullOrBlank()) {
            panel.message(if (clipboard) "Choose a single plain text item up to 2,000 units and 32 KiB."
                else "Type an English or Burmese draft first, or translate a copied passage.")
            if (!clipboard) panel.button("Translate clipboard", true) { if (tray === panel) translate(true) }
            return
        }
        anchored = at
        translation = TranslationReview(panel, at, text, clipboard, {
            openScreen(Models::class.java)
        }, ::applyReviewed).also { it.begin() }
    }

    private fun dictate() {
        if (!active || !rules.assist) return
        if (!prefs.flag("voice") || !canRecord()) return openScreen(VoiceNotes::class.java)
        val panel = panel("Burmese dictation")
        val at = editor.read(256)
        if (at == null || !at.collapsed) {
            panel.message("Place the cursor in a readable field without selecting text.")
            return
        }
        anchored = at
        val controls = VoiceControls(this, ::dismiss) { text ->
            if (tray === panel && active && prefs.flag("voice")) {
                panel.heading.setText(R.string.mic_review)
                panel.message(text)
                panel.button("Cancel", tap = ::dismiss)
                panel.button("Insert", true) {
                    if (panel === tray && prefs.flag("voice")) {
                        applyReviewed(at, 0, Transcript.insertion(at, text, prefs.spacing))
                    } else dismiss()
                }
            }
        }
        listening = controls
        panel.body.item(controls, 0)
        controls.listen()
    }

    private fun applyReviewed(at: Window, before: Int, text: String) {
        if (!active || !rules.assist || anchored !== at) return
        // Consume the review before calling the host. Never retry uncertain edits.
        anchored = null
        val result = if (at.whole && at.atEnd && !at.matches(editor.draft())) STALE
            else edits.apply(at, before, text)
        when (result) {
            VerifiedEdits.Result.VERIFIED -> {
                feedback(false)
                dismiss()
            }
            else -> {
                tray?.buttons?.removeAllViews()
                tray?.message(if (result == STALE) "The editor changed. No text was sent."
                    else "The editor could not confirm the change. Check your text before trying again.")
            }
        }
    }

    private fun toolbar() {
        val menu = Tool("", "Keyboard tools", icon = R.drawable.ic_tools) { tools() }
        val globe = if (rules.assist)
            listOf(Tool("", "Translate draft", icon = R.drawable.ic_globe) { translate(false) })
        else emptyList()
        val voice = if (rules.assist && prefs.flag("voice"))
            listOf(Tool("", "Burmese dictation", icon = R.drawable.ic_mic) { dictate() })
        else emptyList()
        val picker = Tool("", "Select keyboard", icon = R.drawable.ic_keyboard) {
            getSystemService(InputMethodManager::class.java).showInputMethodPicker()
        }
        val hide = Tool("", "Hide keyboard", icon = R.drawable.ic_hide) { requestHideSelf(0) }
        val smile = Tool("", "Emoji", icon = R.drawable.ic_smile) { openEmoji() }
        val undo = Tool("Undo", "Undo edit", 1.3f, true) { undo() }
        val offers = writing?.candidates().orEmpty()
        if (offers.isNotEmpty()) {
            // Strongest match in the center, exact spelling last.
            val buttons = offers.map { option ->
                Tool(option.title.take(32), option.title, 2f) {
                    if (active && writing?.accept(option, my) == true) {
                        lowerI = true
                        spaces.clear()
                        previousTap = null
                        autoShift()
                        render()
                    }
                }
            }
            val order = if (buttons.size == 3) listOf(buttons[1], buttons[0], buttons[2]) else buttons
            surface?.toolbar(listOf(menu) + order + voice + if (edits.canUndo) undo else hide)
            return
        }
        val middle = when {
            edits.canUndo -> listOf(undo)
            else -> listOf(Tool("←", "Cursor left") { moveCursor(-1) },
                Tool("→", "Cursor right") { moveCursor(1) })
        }
        surface?.toolbar(listOf(menu) + (if (rules.sensitive) emptyList() else listOf(smile)) +
            middle + globe + voice + listOf(picker, hide))
    }

    override fun accept(key: Key, alternate: String?) {
        if (!active || tray != null || emoji != null) return
        if (!editor.usable) {
            editor.finish()
            if (!editor.usable) return
        }
        if (alternate == null) feedback(false)
        val now = SystemClock.uptimeMillis()
        val last = previousTap
        previousTap = null
        if (key.command != Command.SPACE) spaces.clear()
        if (key.command != Command.SHIFT) lastShift = -1000L
        when (key.command) {
            Command.LANGUAGE -> return switchLanguage()
            Command.SHIFT -> {
                val double = !my && now - lastShift in 0..375
                shift = when {
                    double -> Shift.LOCKED
                    shift != Shift.OFF -> Shift.OFF
                    else -> Shift.ONCE
                }
                manualLower = shift == Shift.OFF
                lastShift = if (double) -1000L else now
            }
            Command.SYMBOLS -> {
                layer = if (layer == Layer.LETTERS) Layer.SYMBOLS else Layer.LETTERS
                shift = Shift.OFF
                autoShift()
            }
            Command.MORE -> layer = if (layer == Layer.MORE) Layer.SYMBOLS else Layer.MORE
            Command.DELETE -> {
                // Even a failed undo can leave a host-selected range. Never send a
                // second, destructive key to a selection we didn't ask to erase.
                if (edits.onDelete) return undo()
                writing?.clear()
                edits.forget()
                session.align(editor.read(96))
                session.backspace()
                manualLower = false
                autoShift()
            }
            Command.ENTER -> {
                writing?.clear()
                edits.forget()
                session.finish()
                if (!editor.usable) return
                val id = customAction ?: action
                if (customAction != null || id in IME_ACTION_GO..IME_ACTION_PREVIOUS) {
                    runCatching { currentInputConnection?.performEditorAction(id) }
                } else runCatching { sendDownUpKeyEvents(KeyEvent.KEYCODE_ENTER) }
                layer = Layer.LETTERS
                autoShift()
            }
            Command.SPACE, Command.TYPE -> {
                val space = key.command == Command.SPACE
                val value = if (space) " " else alternate ?: key.label
                input(value, key, last, now, alternate == null)
                if (space) layer = Layer.LETTERS
                if (shift != Shift.LOCKED) shift = Shift.OFF
                manualLower = false
                autoShift()
            }
        }
        render()
    }

    private fun input(value: String, key: Key, last: Tap?, now: Long, tap: Boolean) {
        edits.forget()
        val at = editor.read(160)
        session.align(at)
        val prior = session.segment
        var spaced = false
        if (at != null && at.collapsed) {
            if (tap && last != null && last.key == key && now - last.time in 0..290 &&
                last.window.matches(at)) {
                val choice = key.choices.first()
                if (session.revise(at, choice, prefs.correctAA)) return
                if (!session.composing && at.left.endsWith(value)) {
                    edits.apply(at, value.length, choice, remember = false)
                    return
                }
            }
            val literal = writing?.keepSpelling(at) == true
            if (writing?.before(value, my, at) == true) {
                if (prefs.doubleSpace && edits.onDelete) {
                    val expanded = editor.read(96)
                    if (expanded != null) spaces.tap(now, Window(expanded.epoch, expanded.position - 1,
                        expanded.left.dropLast(1), expanded.right))
                }
                return
            }
            if (value == " " && prefs.doubleSpace && spaces.tap(now, at)) {
                session.finish()
                edits.apply(at, 1, if (my) "။ " else ". ", backspace = true)
                return
            }
            if (!my && !literal && !lowerI && prefs.caps != Caps.OFF && rules.capitals != CapitalRequest.NONE &&
                value in listOf(" ", ".", ",", "!", "?", ";", ":") && Typing.pronoun(at.left)) {
                session.finish()
                edits.apply(at, 1, "I" + value, backspace = true)
                return
            }
            spaced = writing?.insertedGap == true
            if (!spaced && prefs.spacing && Typing.needsSpace(at, value)) {
                session.type(" ")
                spaced = true
            }
        }
        lowerI = manualLower && value == "i"
        session.type(value, prefs.correctAA && rules.prose, at?.left.orEmpty())
        if (tap && at?.collapsed == true && key.choices.isNotEmpty() &&
            (prefs.alternates == 2 || my && prefs.alternates == 1)) {
            // Verify the actual delta, including reordered Burmese and an inserted gap.
            // A filtered tap can leave a pre-existing identical suffix at the caret.
            val replaced = if (!spaced && session.composing && prior.length < 64 &&
                !Burmese.boundary(prior, value)) prior.length else 0
            val added = (if (spaced) " " else "") + session.segment.ifEmpty { value }
            val expected = Window(at.epoch, at.position - replaced + added.length,
                at.left.dropLast(replaced).takeLast(32) + added, at.right.take(48))
            if (expected.matches(editor.read(128))) previousTap = Tap(now, key, expected)
        }
    }

    private fun undo() {
        if (!active) return
        session.finish()
        previousTap = null
        spaces.clear()
        if (edits.undo() == VerifiedEdits.Result.VERIFIED) {
            writing?.afterUndo()
        } else {
            surface?.cancelTouch()
            writing?.clear()
        }
        autoShift()
        render()
    }

    override fun switchLanguage() {
        if (!active || rules.numeric) return
        session.finish()
        clearInteractions()
        my = !my
        if (rules.prose) prefs.myanmar = my
        shift = Shift.OFF
        layer = Layer.LETTERS
        autoShift()
        render()
    }

    override fun moveCursor(steps: Int) {
        if (!active || steps == 0) return
        session.finish()
        writing?.clear()
        spaces.clear()
        edits.forget()
        previousTap = null
        repeat(abs(steps)) {
            if (!editor.usable) return
            try {
                sendDownUpKeyEvents(if (steps < 0) KeyEvent.KEYCODE_DPAD_LEFT else KeyEvent.KEYCODE_DPAD_RIGHT)
            } catch (_: RuntimeException) {
                toolbar()
                return
            }
        }
        toolbar()
    }

    override fun feedback(alternate: Boolean) {
        prefs.hapticEffect(alternate)?.let { surface?.performHapticFeedback(it) }
        if (prefs.sound && !alternate) {
            getSystemService(AudioManager::class.java).playSoundEffect(AudioManager.FX_KEYPRESS_STANDARD)
        }
    }

    override fun preview(choices: List<String>, selected: Int) {
        surface?.preview(choices, selected)
    }
}
