package org.eimg.mboard

import org.eimg.mboard.engine.*
import android.inputmethodservice.InputMethodService
import android.text.InputType.*
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.EditorInfo.*

internal fun restricted(type: Int, options: Int): Boolean =
    type and TYPE_MASK_CLASS != TYPE_CLASS_TEXT ||
        options and IME_FLAG_NO_PERSONALIZED_LEARNING != 0 ||
        type and TYPE_MASK_VARIATION in setOf(
            TYPE_TEXT_VARIATION_PASSWORD, TYPE_TEXT_VARIATION_VISIBLE_PASSWORD,
            TYPE_TEXT_VARIATION_WEB_PASSWORD
        )

class Keyboard : InputMethodService() {
    private var surface: Keys? = null
    private var myanmar = true
    private var action = IME_ACTION_NONE
    private val session = Session(object : Editor {
        override fun mark(value: String) = currentInputConnection?.setComposingText(value, 1) == true
        override fun finish() { currentInputConnection?.finishComposingText() }
        override fun commit(value: String) { currentInputConnection?.commitText(value, 1) }
        override fun delete() = sendDownUpKeyEvents(KeyEvent.KEYCODE_DEL)
    })

    override fun onEvaluateFullscreenMode() = false

    override fun onCreateInputView(): View = Keys(this).also {
        surface = it
        configure(it)
    }

    override fun onStartInput(info: EditorInfo, restarting: Boolean) {
        super.onStartInput(info, restarting)
        // A restart can leave a composing span in the editor.
        if (restarting) currentInputConnection?.finishComposingText()
        session.begin(minOf(info.initialSelStart, info.initialSelEnd),
            restricted(info.inputType, info.imeOptions))
        action = if (info.imeOptions and IME_FLAG_NO_ENTER_ACTION != 0) IME_ACTION_NONE
            else info.imeOptions and IME_MASK_ACTION
        surface?.let(::configure)
    }

    private fun configure(keys: Keys) {
        val numeric = currentInputEditorInfo?.inputType?.and(TYPE_MASK_CLASS) in
            listOf(TYPE_CLASS_NUMBER, TYPE_CLASS_PHONE, TYPE_CLASS_DATETIME)
        val label = when (action) {
            IME_ACTION_GO -> "Go"
            IME_ACTION_NEXT -> "Next"
            IME_ACTION_PREVIOUS -> "Prev"
            IME_ACTION_DONE -> "Done"
            IME_ACTION_SEARCH -> "Search"
            IME_ACTION_SEND -> "Send"
            else -> "↵"
        }
        keys.reset(myanmar, numeric, label)
    }

    override fun onUpdateSelection(oldSelStart: Int, oldSelEnd: Int, newSelStart: Int,
        newSelEnd: Int, candidatesStart: Int, candidatesEnd: Int) {
        super.onUpdateSelection(oldSelStart, oldSelEnd, newSelStart, newSelEnd,
            candidatesStart, candidatesEnd)
        session.selection(newSelStart, newSelEnd, candidatesStart, candidatesEnd)
    }

    override fun onFinishInputView(finishingInput: Boolean) {
        surface?.cancelRepeat()
        session.finish()
        super.onFinishInputView(finishingInput)
    }

    override fun onFinishInput() {
        surface?.cancelRepeat()
        session.finish()
        super.onFinishInput()
    }

    internal fun changeLanguage() {
        session.finish()
        myanmar = !myanmar
        surface?.let(::configure)
    }

    internal fun enter() {
        session.finish()
        if (action in IME_ACTION_GO..IME_ACTION_PREVIOUS) {
            currentInputConnection?.performEditorAction(action)
        } else sendDownUpKeyEvents(KeyEvent.KEYCODE_ENTER)
    }

    internal fun type(key: String) = session.type(key)
    internal fun deleteKey() = session.backspace()
}
