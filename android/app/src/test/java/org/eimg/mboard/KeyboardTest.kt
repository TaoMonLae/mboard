package org.eimg.mboard

import android.app.Activity
import android.text.InputType
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputBinding
import android.widget.EditText
import org.eimg.mboard.editor.WordStore
import org.eimg.mboard.engine.Shortcut
import org.eimg.mboard.ui.Prefs
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner

internal fun View.descendants(): Sequence<View> = sequence {
    yield(this@descendants)
    if (this@descendants is ViewGroup) {
        for (i in 0 until childCount) yieldAll(getChildAt(i).descendants())
    }
}

@RunWith(RobolectricTestRunner::class)
class KeyboardTest {
    private val activity by lazy { Robolectric.buildActivity(Activity::class.java).setup().get() }
    private val service by lazy { Robolectric.buildService(Keyboard::class.java).create().get() }
    private val view by lazy { service.onCreateInputView() }
    private val input by lazy { service.onCreateInputMethodInterface() }
    private val prefs by lazy { Prefs(activity) }

    private fun start(type: Int = InputType.TYPE_CLASS_TEXT, text: String = ""): EditText {
        val field = EditText(activity)
        activity.setContentView(field)
        field.inputType = type
        field.setText(text)
        field.setSelection(text.length)
        field.requestFocus()
        val info = EditorInfo()
        val ic = field.onCreateInputConnection(info)!!
        input.bindInput(InputBinding(ic, null, 0, 0))
        input.startInput(ic, info)
        view.visibility = View.VISIBLE
        service.onStartInputView(info, false)
        return field
    }

    private fun tap(vararg keys: String) {
        for (key in keys) {
            val button = view.descendants().firstOrNull { it.contentDescription?.toString() == key }
                ?: error("Missing key $key")
            assertTrue(button.performClick())
        }
    }

    @Test fun mixedTypingSelectionAndLanguage() {
        val field = start()
        tap("ေ", "က", "Delete", "abc", "a")
        assertEquals("က a", field.text.toString())
        field.setSelection(0, 1)
        tap("b")
        assertEquals("b a", field.text.toString())
        tap("ကခ", "ခ")
        assertEquals("b ခ a", field.text.toString())
    }

    @Test fun replacementsAndSensitiveRestart() {
        prefs.set("autoReplace", true)
        prefs.set("suggest", false)
        WordStore.saveShortcuts(prefs, listOf(Shortcut("brb", "Be right back")))
        val normal = start()
        tap("abc", "b", "r", "b", "Space")
        assertEquals("Be right back ", normal.text.toString())
        tap("Delete", "Space")
        assertEquals("brb ", normal.text.toString())
        service.onFinishInputView(true)
        val password = start(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD)
        tap("b", "r", "b", "Space", "ကခ", "ေ", "က")
        assertEquals("brb ေက", password.text.toString())
        assertTrue(view.descendants().none { it.contentDescription == "Undo edit" })
    }

    @Test fun doubleSpaceCapsAndUndo() {
        prefs.myanmar = false
        val field = start(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES)
        tap("H", "i", "Space", "Space")
        assertEquals("Hi. ", field.text.toString())
        tap("Undo edit")
        assertEquals("Hi ", field.text.toString())
    }
}
