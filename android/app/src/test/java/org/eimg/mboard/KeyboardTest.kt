package org.eimg.mboard

import android.app.Activity
import android.text.InputType
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputBinding
import android.view.inputmethod.InputConnection
import android.view.inputmethod.InputConnectionWrapper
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

    private fun start(type: Int = InputType.TYPE_CLASS_TEXT, text: String = "",
        wrap: (InputConnection) -> InputConnection = { it }): EditText {
        val field = EditText(activity)
        activity.setContentView(field)
        field.inputType = type
        field.setText(text)
        field.setSelection(text.length)
        field.requestFocus()
        val info = EditorInfo()
        val ic = wrap(field.onCreateInputConnection(info)!!)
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

    @Test fun overlappingFingerReleasesUseCurrentCase() {
        prefs.myanmar = false
        val field = start(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES)
        fun key(label: String) = view.descendants().single { it.contentDescription == label }
            .apply { layout(0, 0, 100, 60) }
        fun touch(key: View, action: Int) {
            val event = android.view.MotionEvent.obtain(0L, 1L, action, 50f, 30f, 0)
            try { assertTrue(key.onTouchEvent(event)) } finally { event.recycle() }
        }
        val h = key("H")
        val i = key("I")
        touch(h, android.view.MotionEvent.ACTION_DOWN)
        touch(i, android.view.MotionEvent.ACTION_DOWN)
        touch(h, android.view.MotionEvent.ACTION_UP)
        touch(i, android.view.MotionEvent.ACTION_UP)
        assertEquals("Hi", field.text.toString())
    }

    @Test fun rejectedTapCannotArmAnAlternateOnExistingText() {
        prefs.myanmar = false
        prefs.set("alternates", 2)
        val field = start(text = "a")
        field.filters = arrayOf(android.text.InputFilter.LengthFilter(1))
        tap("a", "a")
        assertEquals("a", field.text.toString())
    }

    @Test fun failedFinishCannotOverwriteTheLastSyllable() {
        val field = start { base -> object : InputConnectionWrapper(base, false) {
            override fun finishComposingText() = false
        } }
        tap("က", "ခ", "Space", "Delete")
        assertEquals("က", field.text.toString())
    }

    @Test fun oldKeyCannotSubmitAnotherField() {
        start()
        val old = view.descendants().first { it.contentDescription == "a" || it.contentDescription == "က" }
        service.onFinishInputView(true)
        val fresh = start()
        old.performClick()
        assertEquals("", fresh.text.toString())
    }

    @Test fun selectedSuggestionSeparatesTheNextAlternateExactlyOnce() {
        prefs.myanmar = false
        prefs.set("alternates", 2)
        val field = start()
        tap("h", "e", "l")
        val clock = org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper())
        clock.idleFor(100, java.util.concurrent.TimeUnit.MILLISECONDS)
        val deadline = System.nanoTime() + 30_000_000_000L
        while (view.descendants().none { it.contentDescription == "hello" } &&
            System.nanoTime() < deadline) {
            Thread.sleep(10)
            clock.idle()
        }
        tap("hello", "a", "a")
        assertEquals("hello à", field.text.toString())
    }

    @Test fun doubleTapStillWorksAfterConfirmedInsertion() {
        prefs.myanmar = false
        prefs.set("alternates", 2)
        val field = start(text = "Z".repeat(300) + " ")
        tap("a", "a")
        assertEquals("Z".repeat(300) + " à", field.text.toString())
    }

    @Test fun delayedAckCannotBreakTheNextSyllable() {
        val field = start()
        tap("က", "ေ")
        service.onUpdateSelection(0, 0, 1, 1, 0, 1)
        tap("ခ")
        assertEquals("ကခေ", field.text.toString())
    }

    @Test fun hostCursorChangeRefreshesCapitalization() {
        prefs.myanmar = false
        val field = start(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES, "hello")
        field.setSelection(0)
        service.onUpdateSelection(5, 5, 0, 0, -1, -1)
        tap("A")
        assertEquals("Ahello", field.text.toString())
    }

    @Test fun shortcutExpansionMustNeverEnterPersonalContext() {
        prefs.myanmar = false
        prefs.set("learn", true)
        prefs.set("autoReplace", true)
        WordStore.saveShortcuts(prefs, listOf(Shortcut("zz", "VioletCanary")))
        val field = start()
        tap("z", "z", "Space", "h", "e", "l", "l", "o", "Space")
        assertEquals("VioletCanary hello ", field.text.toString())
        WordStore.saveShortcuts(prefs, emptyList())
        var words: List<String>? = null
        WordStore.edit(activity) { items, ok -> assertTrue(ok); words = items }
        val until = System.nanoTime() + 15_000_000_000L
        while (words == null && System.nanoTime() < until) {
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
            Thread.sleep(10)
        }
        assertEquals(listOf("hello"), words)
        val file = activity.noBackupFilesDir.resolve("personal-words")
        val leaked = file.readText(Charsets.ISO_8859_1).contains("violetcanary", ignoreCase = true)
        words = null
        WordStore.edit(activity, clear = true) { items, ok -> assertTrue(ok); words = items }
        val deadline = System.nanoTime() + 15_000_000_000L
        while (words == null && System.nanoTime() < deadline) {
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
            Thread.sleep(10)
        }
        assertEquals(emptyList<String>(), words)
        assertFalse(leaked)
    }

    @Test fun overlappingSentenceCapitalKeepsTheSecondFinger() {
        prefs.myanmar = false
        val field = start(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES)
        val second = view.descendants().single { it.contentDescription == "I" }
        second.isPressed = true
        tap("H")
        assertTrue(second.isPressed)
        second.performClick()
        assertEquals("Hi", field.text.toString())
    }

    @Test fun staleTrayCannotReadClipboardOrReopenInANewField() {
        start()
        tap("Keyboard tools")
        val old = view.descendants().single { it.isClickable && it.contentDescription == "Translate clipboard" }
        service.onFinishInputView(true)
        start()
        old.performClick()
        assertTrue(view.descendants().none { it.contentDescription == "Close panel" })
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

    private class ClampingHost(base: InputConnection) : InputConnectionWrapper(base, false) {
        var clamp = false
        var deletes = 0
        override fun setSelection(start: Int, end: Int): Boolean =
            if (clamp) super.setSelection(0, 1) else super.setSelection(start, end)
        override fun sendKeyEvent(event: android.view.KeyEvent): Boolean {
            if (event.keyCode == android.view.KeyEvent.KEYCODE_DEL) deletes++
            return super.sendKeyEvent(event)
        }
    }

    @Test fun failedShortcutCannotReplaceHostSelectionWithSpace() {
        prefs.myanmar = false
        prefs.set("autoReplace", true)
        WordStore.saveShortcuts(prefs, listOf(Shortcut("brb", "Be right back")))
        val field = start(text = "other brb") { ClampingHost(it).apply { clamp = true } }
        tap("Space")
        assertEquals("other brb", field.text.toString())
        assertTrue(view.descendants().none { it.contentDescription == "Undo edit" })
    }

    @Test fun clampedUndoNeverFallsThroughToDelete() {
        prefs.myanmar = false
        prefs.set("autoReplace", true)
        WordStore.saveShortcuts(prefs, listOf(Shortcut("brb", "Be right back")))
        lateinit var host: ClampingHost
        val field = start(text = "other brb") { ClampingHost(it).also { host = it } }
        tap("Space")
        assertEquals("other Be right back ", field.text.toString())
        host.clamp = true
        tap("Delete")
        assertEquals(0, host.deletes)
        assertEquals("other Be right back ", field.text.toString())
        assertTrue(view.descendants().none { it.contentDescription == "Undo edit" })
    }

    @Test fun failedDoubleSpaceCannotReplaceHostSelection() {
        prefs.myanmar = false
        val field = start(text = "other text") { ClampingHost(it).apply { clamp = true } }
        tap("Space", "Space")
        assertEquals("other text ", field.text.toString())
    }

    @Test fun alternateAndPronounNeverReplaceAnotherRange() {
        prefs.myanmar = false
        prefs.set("alternates", 2)
        val alt = start(text = "other ") { ClampingHost(it).apply { clamp = true } }
        tap("a", "a")
        assertEquals("other a", alt.text.toString())
        service.onFinishInputView(true)
        val pronoun = start(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES,
            "other i") { ClampingHost(it).apply { clamp = true } }
        tap("Space")
        assertEquals("other i", pronoun.text.toString())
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
