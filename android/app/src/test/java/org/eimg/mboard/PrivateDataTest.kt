package org.eimg.mboard

import android.app.AlertDialog
import android.os.Looper
import android.widget.EditText
import android.widget.TextView
import org.eimg.mboard.editor.WordStore
import org.eimg.mboard.speech.Notebook
import org.eimg.mboard.ui.Prefs
import org.eimg.mboard.ui.VoiceNotes
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.LooperMode
import org.robolectric.shadows.ShadowAlertDialog
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@LooperMode(LooperMode.Mode.PAUSED)
class PrivateDataTest {
    private val app by lazy { RuntimeEnvironment.getApplication() }
    private fun await(description: String, check: () -> Boolean) {
        val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(15)
        do {
            shadowOf(Looper.getMainLooper()).idle()
            if (check()) return
            Thread.sleep(10)
        } while (System.nanoTime() < deadline)
        error(description)
    }

    @Test fun noteEditCanBeKeptDiscardedOrExplicitlySaved() {
        Notebook(app).use { it.save(null, "Original") }
        Robolectric.buildActivity(VoiceNotes::class.java).setup().use { controller ->
            val activity = controller.get()
            val root = activity.window.decorView
            fun action(text: String) = root.descendants().filterIsInstance<TextView>().firstOrNull {
                it.isClickable && it.text.toString() == text
            }
            fun edit(): EditText {
                await("Saved card") { action("More") != null }
                action("More")!!.performClick()
                val dialog = ShadowAlertDialog.getLatestAlertDialog()
                val list = dialog.listView
                list.performItemClick(list.adapter.getView(0, null, list), 0, 0)
                return root.descendants().filterIsInstance<EditText>().single()
            }
            val draft = edit()
            assertFalse(draft.isSaveEnabled)
            draft.setText("Unsaved")
            root.descendants().first { it.contentDescription == "Back" }.performClick()
            val confirm = ShadowAlertDialog.getLatestAlertDialog()
            assertTrue(confirm.isShowing)
            confirm.getButton(AlertDialog.BUTTON_NEGATIVE).performClick()
            shadowOf(Looper.getMainLooper()).idle()
            assertEquals("Unsaved", draft.text.toString())
            assertFalse(activity.isFinishing)
            action("Cancel")!!.performClick()
            ShadowAlertDialog.getLatestAlertDialog().getButton(AlertDialog.BUTTON_POSITIVE).performClick()
            shadowOf(Looper.getMainLooper()).idle()
            assertTrue(root.descendants().none { it is EditText })
            val second = edit()
            assertEquals("Original", second.text.toString())
            second.setText("Saved version")
            action("Save")!!.performClick()
            await("Saved edit") {
                root.descendants().filterIsInstance<TextView>().any { it !is EditText && it.text.toString() == "Saved version" }
            }
            Notebook(app).use { assertEquals("Saved version", it.list().single().body) }
        }
    }

    @Test fun largeNoticesKeepEveryLineWithoutOneHugeLayout() {
        Robolectric.buildActivity(org.eimg.mboard.ui.Help::class.java).setup().use { controller ->
            val root = controller.get().window.decorView
            val button = root.descendants().filterIsInstance<TextView>().single {
                it.isClickable && it.text.toString() == "Runtime Notices"
            }
            button.performClick()
            val dialog = ShadowAlertDialog.getLatestAlertDialog()
            val list = dialog.window!!.decorView.descendants().filterIsInstance<android.widget.ListView>().first()
            await("Notice loaded") { list.adapter != null }
            assertTrue(list.count > 10)
            val actual = (0 until list.count).joinToString("\n") { list.adapter.getItem(it).toString() }
            val original = app.assets.open("licenses/Runtime-Notices.txt").bufferedReader().use { it.readLines() }
            assertEquals(original.joinToString("\n"), actual)
            dialog.dismiss()
        }
    }

    @Test fun learningRequiresOptInAndBothEraseActionsPersist() {
        val prefs = Prefs(app)
        fun entries(forget: String? = null, clear: Boolean = false): List<String> {
            var words: List<String>? = null
            WordStore.edit(app, forget, clear) { items, ok -> assertTrue(ok); words = items }
            await("Personal dictionary") { words != null }
            return words!!
        }
        val file = app.noBackupFilesDir.resolve("personal-words")
        assertFalse(prefs.learn)
        WordStore.record(app, "Example", null, true, false)
        assertTrue(entries().isEmpty())
        assertFalse(file.exists())
        prefs.set("learn", true)
        WordStore.record(app, "Example", null, true, false)
        WordStore.record(app, "Sample", "Example", false, true)
        assertEquals(listOf("Example", "Sample"), entries())
        assertTrue(file.length() > 0)
        prefs.set("suggest", false)
        WordStore.record(app, "Another", null, true, false)
        assertEquals(listOf("Example", "Sample"), entries())
        assertEquals(listOf("Sample"), entries(forget = "Example"))
        assertFalse(file.readBytes().decodeToString().contains("example", true))
        assertTrue(entries(clear = true).isEmpty())
        assertFalse(file.exists())
    }
}
