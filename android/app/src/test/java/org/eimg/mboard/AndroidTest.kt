package org.eimg.mboard

import android.app.Activity
import android.view.View
import android.widget.EditText
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.ExtractedTextRequest
import android.view.inputmethod.InputConnectionWrapper
import android.view.inputmethod.SurroundingText
import org.eimg.mboard.editor.AndroidEditor
import org.eimg.mboard.engine.*
import org.eimg.mboard.ui.Preferences
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class AndroidTest {
    @Test fun androidEditTextCompositionReplacementAndPrivateReadGuard() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        val field = EditText(activity)
        activity.setContentView(field)
        field.requestFocus()
        field.setText("A  Z")
        field.setSelection(2)
        val connection = field.onCreateInputConnection(EditorInfo())!!
        val editor = AndroidEditor({ connection }) { error("unexpected delete") }
        editor.restart(true)
        val session = Session(editor)
        session.begin(2, false)
        for (key in listOf("ေ", "က", "ျ", "ာ", "့")) {
            session.align(editor.read(96))
            session.type(key)
        }
        session.finish()
        assertEquals("A ကျော့ Z", field.text.toString())
        val edits = VerifiedEdits(editor)
        val at = editor.read(128)!!
        assertEquals(VerifiedEdits.Result.VERIFIED, edits.apply(at, "ကျော့".length, "text"))
        assertEquals("A text Z", field.text.toString())
        assertEquals(VerifiedEdits.Result.VERIFIED, edits.undo())
        assertEquals("A ကျော့ Z", field.text.toString())
        editor.restart(false, allowExplicitEdits = true)
        assertNull(editor.read(256))
        assertNull(editor.reviewDraft())
        assertNotNull(editor.readForExplicitEdit(256))
        editor.restart(false)
        assertNull(editor.readForExplicitEdit(256))
        assertNull(editor.read(256))
        assertNull(editor.draft())
    }

    @Test fun dictationDoesNotRetryAReadAfterTheHostSwitchesToAPrivateField() {
        lateinit var editor: AndroidEditor
        val connection = object : InputConnectionWrapper(null, true) {
            override fun getSurroundingText(beforeLength: Int, afterLength: Int, flags: Int): SurroundingText? {
                editor.restart(false)
                return null
            }
            override fun getExtractedText(request: ExtractedTextRequest, flags: Int): Nothing =
                throw AssertionError("Read from the new private field")
        }
        editor = AndroidEditor({ connection }) { error("unexpected delete") }
        editor.restart(false, allowExplicitEdits = true)
        assertNull(editor.readForExplicitEdit(256))
        assertNull(editor.readForExplicitEdit(256))
    }

    @Test fun practiceAndPreferencesCanLaunch() {
        Robolectric.buildActivity(Practice::class.java).setup().use {
            assertTrue(it.get().field.isShown)
            assertFalse(it.get().field.isSaveEnabled)
        }
        Robolectric.buildActivity(Preferences::class.java).setup().use {
            assertEquals(View.VISIBLE, it.get().window.decorView.visibility)
        }
    }
}
