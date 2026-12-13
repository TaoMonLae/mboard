package org.eimg.mboard

import android.app.Activity
import android.content.*
import android.net.Uri
import android.view.inputmethod.EditorInfo
import android.widget.*
import org.eimg.mboard.editor.AndroidEditor
import org.eimg.mboard.engine.*
import org.eimg.mboard.engine.VerifiedEdits.Result.*
import org.eimg.mboard.translation.*
import org.eimg.mboard.ui.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class ReviewTest {
    private val activity by lazy { Robolectric.buildActivity(Activity::class.java).setup().get() }
    private val field by lazy {
        EditText(activity).apply {
            activity.setContentView(this)
            requestFocus()
            setText("Thank you.")
            setSelection(length())
        }
    }
    private val editor by lazy {
        val ic = field.onCreateInputConnection(EditorInfo())!!
        AndroidEditor({ ic }) { error("delete is not a review action") }.apply { restart(true) }
    }
    private val edits by lazy { VerifiedEdits(editor) }
    private val panel by lazy { Tray(activity, "Translate", {}) }
    private val answered = mutableListOf<(Status) -> Unit>()
    private val calls = mutableListOf<VerifiedEdits.Result>()
    private val translated = "ကျေးဇူးတင်ပါတယ်။"

    private fun begin(clipboard: Boolean = false): TranslationReview {
        val at = if (clipboard) editor.read(256)!! else editor.draft()!!
        return TranslationReview(panel, at, if (clipboard) "Test" else at.left, clipboard, {},
            { snapshot, before, value -> calls += edits.apply(snapshot, before, value) },
            Translator { _, _, _, report ->
                answered += report
                TranslationJob()
            }).also { it.begin() }
    }

    private fun respond(index: Int = answered.lastIndex) =
        answered[index](Status.Result(Translation(translated, false, false)))

    private fun button(text: String) = panel.descendants().filterIsInstance<Button>().first { it.text == text }

    @Test fun confirmedReplaceBelowAndOneShotUndo() {
        begin()
        respond()
        val replace = button("Replace")
        replace.performClick()
        replace.performClick()
        assertEquals(listOf(VERIFIED), calls)
        assertEquals(translated, field.text.toString())
        assertEquals(VERIFIED, edits.undo())
        assertEquals("Thank you.", field.text.toString())
        assertEquals(STALE, edits.undo())
        begin()
        respond()
        button("Add below").performClick()
        assertEquals("Thank you.\n\n" + translated, field.text.toString())
        assertEquals(VERIFIED, edits.undo())
        assertEquals("Thank you.", field.text.toString())
    }

    @Test fun changesWhileReviewingNeverOverwriteOrRetry() {
        begin()
        respond()
        field.setSelection(0, 2)
        button("Replace").performClick()
        assertNull(editor.draft())
        assertEquals("Thank you.", field.text.toString())
        field.setSelection(field.length())
        begin()
        respond()
        field.setText("Other day.")
        field.setSelection(field.length())
        button("Replace").performClick()
        begin()
        editor.restart(true)
        respond()
        button("Add below").performClick()
        assertEquals(listOf(STALE, STALE, STALE), calls)
        assertEquals("Other day.", field.text.toString())
        assertFalse(edits.canUndo)
    }

    @Test fun cancellationAndClipboardAreIsolatedFromEditor() {
        val job = begin()
        job.dispose()
        respond()
        assertEquals(0, panel.buttons.childCount)
        field.setSelection(6)
        begin(clipboard = true)
        respond()
        assertEquals(1, panel.buttons.childCount)
        button("Insert translation").performClick()
        assertEquals("Thank " + translated + "you.", field.text.toString())
        assertEquals(VERIFIED, edits.undo())
        assertEquals("Thank you.", field.text.toString())
    }

    @Test fun longNoteCanBePastedWithoutRelaxingTranslatorLimits() {
        val note = "a".repeat(2001)
        activity.copyPrivate(note)
        assertNull(activity.explicitPaste())
        val field = activity.reviewField("Note", 10000)
        field.setSelection(0)
        assertTrue(field.onTextContextMenuItem(android.R.id.paste))
        assertEquals(note, field.text.toString())
    }

    @Test fun contextMenuPasteAndCopyFollowTheSamePrivacyRules() {
        val board = activity.getSystemService(ClipboardManager::class.java)
        Robolectric.buildActivity(Translate::class.java).setup().use {
            val input = it.get().window.decorView.descendants().filterIsInstance<EditText>().single()
            input.setText("undo")
            input.selectAll()
            board.setPrimaryClip(ClipData.newPlainText("", "One").apply { addItem(ClipData.Item("Two")) })
            assertTrue(input.onTextContextMenuItem(android.R.id.paste))
            assertEquals("undo", input.text.toString())
            input.selectAll()
            assertTrue(input.onTextContextMenuItem(android.R.id.copy))
            assertTrue(board.primaryClipDescription!!.extras.getBoolean("android.content.extra.IS_SENSITIVE"))
            assertEquals("undo", activity.explicitPaste())
        }
    }

    @Test fun pasteOnlyAcceptsSinglePlainTextAndReviewNeverAutoPastes() {
        val clipboard = activity.getSystemService(ClipboardManager::class.java)
        clipboard.setPrimaryClip(ClipData.newRawUri("file", Uri.parse("content://example.unused/item")))
        assertNull(activity.explicitPaste())
        clipboard.setPrimaryClip(ClipData.newPlainText("", "One").apply { addItem(ClipData.Item("Two")) })
        assertNull(activity.explicitPaste())
        activity.copyPrivate("One")
        assertTrue(clipboard.primaryClipDescription!!.extras.getBoolean("android.content.extra.IS_SENSITIVE"))
        assertEquals("One", activity.explicitPaste())
        Robolectric.buildActivity(Translate::class.java).setup().use {
            val body = it.get().window.decorView
            val input = body.descendants().filterIsInstance<EditText>().single()
            assertTrue(input.text.isEmpty())
            body.descendants().filterIsInstance<Button>().first { b -> b.text == "Paste clipboard" }.performClick()
            assertEquals("One", input.text.toString())
            assertFalse(input.isSaveEnabled)
        }
    }

    @Test fun voicePhraseUsesExactCursorAndRejectsPrivateFields() {
        field.setSelection(6)
        val at = editor.read(256)!!
        val speech = Transcript.insertion(at, "က", true)
        assertEquals(VERIFIED, edits.apply(at, 0, speech))
        assertEquals("Thank က you.", field.text.toString())
        assertEquals(VERIFIED, edits.undo())
        field.setSelection(7)
        assertEquals(STALE, edits.apply(at, 0, speech))
        editor.restart(false)
        assertEquals(STALE, edits.apply(at, 0, speech))
        assertEquals("Thank you.", field.text.toString())
    }
}
