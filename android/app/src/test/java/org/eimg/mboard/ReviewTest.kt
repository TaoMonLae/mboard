package org.eimg.mboard

import android.app.Activity
import android.content.*
import android.net.Uri
import android.view.inputmethod.EditorInfo
import android.widget.*
import org.eimg.mboard.editor.AndroidEditor
import org.eimg.mboard.engine.*
import org.eimg.mboard.engine.VerifiedEdits.Result.*
import org.eimg.mboard.speech.Note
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
    private val panel by lazy { TranslationPanel(activity, "Translate", {}) }
    private val answered = mutableListOf<(Status) -> Unit>()
    private val routes = mutableListOf<Direction?>()
    private val calls = mutableListOf<VerifiedEdits.Result>()
    private val translated = "ကျေးဇူးတင်ပါတယ်။"

    private fun begin(clipboard: Boolean = false, canReplace: Boolean = true): TranslationReview {
        val at = if (clipboard) null else editor.draft()!!
        return TranslationReview(panel, at?.left ?: "Test", {},
            at?.let { snapshot -> { before, value -> calls += edits.apply(snapshot, before, value) } },
            Translator { _, _, route, report ->
                routes += route
                answered += report
                TranslationJob()
            }, canReplace).also { it.begin() }
    }

    private fun respond(index: Int = answered.lastIndex) =
        answered[index](Status.Result(Translation(translated, false, false)))

    private fun button(text: String) = panel.descendants().filterIsInstance<Button>().first { it.text.toString() == text || it.contentDescription == text }

    @Test fun appendOnlyReviewNeverOffersReplacement() {
        begin(canReplace = false)
        respond()
        assertFalse(button("Replace").isEnabled)
        button("Replace").performClick()
        assertTrue(calls.isEmpty())
        button("Add below").performClick()
        assertEquals(listOf(VERIFIED), calls)
    }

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
        field.setSelection(2, 6)
        val reader = begin(clipboard = true)
        respond()
        assertEquals(0, panel.buttons.childCount)
        val copy = panel.descendants().single { it.contentDescription == "Copy translation" }
        copy.performClick()
        assertEquals("Translation copied", copy.contentDescription)
        assertEquals(translated, activity.explicitPaste())
        assertEquals(2, field.selectionStart)
        assertEquals(6, field.selectionEnd)
        assertFalse(edits.canUndo)
        reader.dispose()
        activity.copyPrivate("New")
        copy.performClick()
        assertEquals("Copy translation", copy.contentDescription)
        assertEquals("New", activity.explicitPaste())
        assertEquals("Thank you.", field.text.toString())
    }

    @Test fun copiedCheckResetsAfterTheLastTapAndWhenChoosingALanguage() {
        val review = begin()
        activity.setContentView(panel)
        respond()
        val copy = panel.descendants().single { it.contentDescription == "Copy translation" }
        assertTrue(copy.isAttachedToWindow)
        val main = org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper())
        fun advance(ms: Long) = main.idleFor(ms, java.util.concurrent.TimeUnit.MILLISECONDS)
        copy.performClick()
        advance(1000)
        copy.performClick()
        advance(900)
        assertEquals("Translation copied", copy.contentDescription)
        advance(700)
        assertEquals("Copy translation", copy.contentDescription)
        copy.performClick()
        panel.heading.performClick()
        assertEquals("Copy translation", copy.contentDescription)
        button("Back").performClick()
        assertEquals("Copy translation", copy.contentDescription)
        review.dispose()
    }

    @Test fun backingOutOfTheLanguagePickerRestoresTheReviewWithoutAnotherRequest() {
        val review = begin()
        respond()
        val old = button("Replace")
        panel.heading.performClick()
        button("Back").performClick()
        assertEquals(1, answered.size)
        old.performClick()
        assertTrue(calls.isEmpty())
        panel.descendants().single { it.contentDescription == "Copy translation" }.performClick()
        assertEquals(translated, activity.explicitPaste())
        assertEquals("Thank you.", field.text.toString())
        button("Add below").performClick()
        assertEquals(listOf(VERIFIED), calls)
        review.dispose()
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
        val input = activity.reviewField("Draft", 10000)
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
            assertTrue(it.get().isFinishing)
        }
    }

    @Test fun homeTranslationOpensModelSetupAndGuideWithoutAnEditor() {
        val intent = Robolectric.buildActivity(Practice::class.java).setup().use {
            it.get().window.decorView.descendants().filterIsInstance<Button>()
                .single { v -> v.text.toString() == "Translation" }.performClick()
            org.robolectric.Shadows.shadowOf(it.get()).nextStartedActivity
        }
        assertEquals(Models::class.java.name, intent.component?.className)
        Robolectric.buildActivity(Models::class.java, intent).setup().use {
            val views = it.get().window.decorView.descendants()
            assertTrue(views.none { v -> v is EditText })
            assertTrue(views.none { v -> v is Switch })
            val buttons = views.filterIsInstance<Button>()
            val deadline = System.nanoTime() + 5_000_000_000L
            while (buttons.none { v -> v.text == "Download Model (266 MB)" }) {
                check(System.nanoTime() < deadline)
                org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
                Thread.sleep(5)
            }
            assertTrue(buttons.none { v -> v.text == "Import model ZIP" })
            assertTrue(buttons.none { v -> v.text.contains("file", ignoreCase = true) })
            assertNull(org.robolectric.Shadows.shadowOf(it.get()).nextStartedActivity)
            buttons.single { v -> v.text.toString() == Help.TRANSLATION }.performClick()
            val guide = org.robolectric.Shadows.shadowOf(it.get()).nextStartedActivity
            assertEquals(Help.TRANSLATION, guide.getStringExtra(Help.GUIDE))
        }
    }

    @Test fun additionalLanguagesUseEnglishInBothDirections() {
        val outbound = Direction(false, "th")
        val result = outbound.translate("ကျေးဇူးတင်ပါတယ်။", { source, my ->
            assertFalse(my)
            assertEquals(translated, source)
            Translation("Thank you.", false, false)
        }, { text, from, to ->
            assertEquals(listOf("Thank you.", "en", "th"), listOf(text, from, to))
            Translation("ขอบคุณ", false, false)
        })
        val inbound = Direction(true, "th")
        val back = inbound.translate(result.text, { source, my ->
            assertTrue(my)
            assertEquals("Thank you.", source)
            Translation(translated, false, false)
        }, { text, from, to ->
            assertEquals(listOf("ขอบคุณ", "th", "en"), listOf(text, from, to))
            Translation("Thank you.", false, false)
        })
        assertEquals(translated, back.text)
        for (route in listOf(inbound, outbound, Direction(true), Direction(false))) {
            assertEquals(route, Direction.saved(route.savedCode))
        }
        Languages.remember(activity, outbound)
        Languages.remember(activity, Direction(true, "ja"))
        assertEquals(Direction(false), Languages.preferred(activity, note = true))
        Languages.remember(activity, Direction(false, "ja"), note = true)
        assertEquals(Direction(false, "ja"), Languages.preferred(activity, note = true))
        assertEquals(outbound, Languages.preferred(activity))
    }

    @Test fun showEnglishPreservesTheDraftAndPreferredTargetAcrossLateReplies() {
        val japanese = Direction(false, "ja")
        Languages.remember(activity, japanese)
        field.setText(translated)
        field.setSelection(field.length())
        val review = begin()
        assertEquals(japanese, routes.single())
        answered.last()(Status.Failure("Japanese unavailable", failedPack = japanese))
        val retry = button("Try again")
        button("Show English").performClick()
        assertEquals(Direction(false), routes.last())
        answered.last()(Status.Result(Translation("Thank you.", false, false), Direction(false)))
        retry.performClick()
        answered.first()(Status.Result(Translation("遅い", false, false), japanese))
        assertEquals(2, routes.size)
        assertEquals(japanese, Languages.preferred(activity))
        assertEquals("Translate to English", panel.heading.contentDescription)
        panel.descendants().single { it.contentDescription == "Copy translation" }.performClick()
        assertEquals("Thank you.", activity.explicitPaste())
        assertEquals(translated, field.text.toString())
        assertEquals(translated.length, field.selectionStart)
        assertTrue(calls.isEmpty())
        button("Replace").performClick()
        assertEquals("Thank you.", field.text.toString())
        assertEquals(VERIFIED, edits.undo())
        assertEquals(translated, field.text.toString())
        review.dispose()
    }

    @Test fun missingOutgoingPackOffersLocalEnglishButReaderAndBaseFailuresDoNot() {
        val thai = Direction(false, "th")
        Languages.remember(activity, thai)
        field.setText(translated)
        field.setSelection(field.length())
        val review = begin()
        answered.last()(Status.Failure("Missing", missing = thai))
        assertEquals(2, panel.buttons.childCount)
        val download = button("Download")
        button("Show English").performClick()
        download.performClick()
        assertEquals(Direction(false), routes.last())
        panel.heading.performClick()
        button("Back").performClick()
        assertEquals(Direction(false), routes.last())
        answered.last()(Status.Failure("Low memory"))
        assertEquals(1, panel.buttons.childCount)
        button("Try again").performClick()
        answered.last()(Status.Result(Translation("Thanks", false, false), Direction(false)))
        assertEquals(thai, Languages.preferred(activity))
        review.dispose()
        begin(clipboard = true)
        answered.last()(Status.Failure("Failed", failedPack = Direction(true, "th")))
        assertTrue(panel.descendants().filterIsInstance<Button>().none { it.text == "Show English" })
        assertTrue(panel.body.descendants().filterIsInstance<TextView>().any { it.text == "Test" })
    }

    @Test fun noteEnglishFallbackIsPreviewOnlyAndPrefersExistingSavedEnglish() {
        Robolectric.buildActivity(Practice::class.java).setup().use { controller ->
            val host = controller.get()
            val japanese = Direction(false, "ja")
            Languages.remember(host, japanese, note = true)
            for (saved in listOf(emptyMap(), mapOf("en" to "Already saved"))) {
                val container = host.column()
                val note = Note(1, 0, translated, null, saved)
                val review = NoteReview(host, note.id, container, Translator { _, _, route, report ->
                    routes += route
                    answered += report
                    TranslationJob()
                }, saved = NoteReview.Draft(note, japanese, null, false, false))
                review.start()
                fun tap(text: String) = container.descendants().filterIsInstance<Button>()
                    .single { it.text == text }.performClick()
                tap("Translate with Google")
                answered.last()(Status.Failure("Missing", missing = japanese))
                val count = routes.size
                tap("Show English")
                if (saved.isEmpty()) {
                    assertEquals(Direction(false), routes.last())
                    answered.last()(Status.Result(Translation("Thank you.", false, false), Direction(false)))
                } else assertEquals(count, routes.size)
                val preview = review.snapshot()!!
                assertEquals(saved["en"] ?: "Thank you.", preview.review?.text)
                assertEquals(saved.isNotEmpty(), preview.saved)
                assertEquals(japanese, Languages.preferred(host, note = true))
                assertEquals(note, preview.note)
                review.stop()
            }
        }
    }

    @Test fun missingPacksRequireConfirmationAndReopeningCannotApplyStaleResults() {
        val job = begin()
        answered.last()(Status.Failure("Missing", missing = Direction(true, "th")))
        val old = button("Download")
        button("Choose language").performClick()
        button("English").performClick()
        old.performClick()
        respond(0)
        assertTrue(calls.isEmpty())
        assertEquals(0, panel.buttons.childCount)
        respond()
        assertEquals(2, panel.buttons.childCount)
        job.dispose()
        button("Replace").performClick()
        assertTrue(calls.isEmpty())
    }

    @Test fun downloadCardSeparatesPauseResumeDiscardAndVerification() {
        val card = ModelCard(activity)
        fun controls(state: ModelStatus): List<String> {
            card.show(state)
            return card.view.descendants().filterIsInstance<Button>().map { it.text.toString() }.toList()
        }
        assertEquals(listOf("Download Model (266 MB)"), controls(ModelStatus()))
        assertEquals(listOf("Pause"), controls(ModelStatus(busy = "Downloading", percent = 40)))
        assertEquals(listOf("Resume Download", "Cancel Download"), controls(ModelStatus(saved = 1024)))
        assertEquals(listOf("Try Again"), controls(ModelStatus(failed = true)))
        assertEquals(listOf("Verify model"), controls(ModelStatus(ready = true)))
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
