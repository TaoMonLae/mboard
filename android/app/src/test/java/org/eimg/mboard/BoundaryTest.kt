package org.eimg.mboard

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.pm.PackageManager
import android.os.Looper
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.WindowManager
import android.view.inputmethod.*
import android.widget.*
import org.eimg.mboard.editor.AndroidEditor
import org.eimg.mboard.engine.*
import org.eimg.mboard.speech.Listening
import org.eimg.mboard.speech.VoiceUpdate
import org.eimg.mboard.ui.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowAlertDialog

@RunWith(RobolectricTestRunner::class)
class BoundaryTest {
    private val activity by lazy { Robolectric.buildActivity(Activity::class.java).setup().get() }

    @Test fun restrictedAndDisconnectedEditors() {
        val field = EditText(activity)
        activity.setContentView(field)
        field.setText("original")
        field.setSelection(8)
        field.requestFocus()
        val base = field.onCreateInputConnection(EditorInfo())!!
        var reads = 0
        var commits = 0
        val host = object : InputConnectionWrapper(base, false) {
            override fun getSurroundingText(beforeLength: Int, afterLength: Int, flags: Int): SurroundingText? {
                reads++
                throw IllegalStateException()
            }
            override fun getExtractedText(request: ExtractedTextRequest?, flags: Int): ExtractedText? {
                reads++
                throw IllegalStateException()
            }
            override fun commitText(text: CharSequence?, newCursorPosition: Int): Boolean {
                commits++
                super.commitText(text, newCursorPosition)
                throw IllegalStateException()
            }
            override fun setComposingText(text: CharSequence?, newCursorPosition: Int): Boolean =
                throw AbstractMethodError()
            override fun finishComposingText(): Boolean = throw IllegalStateException()
        }
        val port = AndroidEditor({ host }) { throw IllegalStateException() }
        port.restart(false)
        assertNull(port.read(64))
        assertNull(port.draft())
        assertEquals(0, reads)
        port.restart(true)
        assertNull(port.read(256))
        assertNull(port.draft())
        assertEquals(2, reads)
        val session = Session(port)
        session.begin(8, false)
        session.type("က")
        assertFalse(session.composing)
        session.type("a")
        assertEquals("originala", field.text.toString())
        assertEquals(1, commits)
        session.backspace()
    }

    @Test fun refuseTruncatedDraftAndInconsistentOffsets() {
        val field = EditText(activity)
        val base = field.onCreateInputConnection(EditorInfo())!!
        val extract = ExtractedText().apply {
            startOffset = 0
            text = "abc"
            selectionStart = 3
            selectionEnd = 3
            partialStartOffset = -1
            partialEndOffset = -1
        }
        val host = object : InputConnectionWrapper(base, false) {
            override fun getExtractedText(request: ExtractedTextRequest?, flags: Int) = extract
        }
        val port = AndroidEditor({ host }) {}
        port.restart(true)
        assertEquals("abc", port.draft()!!.left)
        extract.startOffset = 8
        assertNull(port.draft())
        extract.startOffset = 0
        extract.partialStartOffset = 1
        assertNull(port.draft())
        extract.partialStartOffset = -1
        extract.selectionStart = 1
        assertNull(port.draft())
        extract.selectionStart = 10
        extract.selectionEnd = 10
        assertNull(port.draft())
        extract.text = "a".repeat(32769)
        extract.selectionStart = 32769
        extract.selectionEnd = 32769
        assertNull(port.draft())
    }

    @Test fun deniedMicrophoneDoesNotStartAndVoiceIsOffByDefault() {
        val app = RuntimeEnvironment.getApplication()
        shadowOf(app).denyPermissions(Manifest.permission.RECORD_AUDIO)
        assertFalse(Prefs(app).flag("voice"))
        val updates = mutableListOf<VoiceUpdate>()
        Listening(app) { updates += it }.start()
        assertTrue(updates.single() is VoiceUpdate.Problem)
        Robolectric.buildActivity(VoiceNotes::class.java).setup().use {
            val screen = it.get()
            val root = screen.window.decorView
            assertTrue(screen.window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE != 0)
            assertTrue(root.descendants().none { view -> view is VoiceControls })
            screen.onRequestPermissionsResult(30, arrayOf(Manifest.permission.RECORD_AUDIO),
                intArrayOf(PackageManager.PERMISSION_DENIED))
            assertTrue(root.descendants().filterIsInstance<TextView>().any { v ->
                v.text.contains("Microphone is off") && v.visibility == View.VISIBLE
            })
            assertFalse(Prefs(app).flag("voice"))
        }
    }

    @Test fun androidEightFallbackUsesOnlyTheTapAndRespectsOff() {
        val prefs = Prefs(activity)
        for (strength in 0..1) {
            prefs.set("hapticStrength", strength)
            for (mode in 0..2) {
                prefs.set("haptic", mode)
                for (alternate in listOf(false, true)) {
                    assertEquals(if (mode == 2 || mode == 1 && alternate)
                        HapticFeedbackConstants.KEYBOARD_TAP else null, prefs.hapticEffect(alternate, 26))
                }
            }
        }
    }

    @Test fun lateOrDuplicateSpeechCannotCrossAPanelOrRetry() {
        val events = mutableListOf<(VoiceUpdate) -> Unit>()
        val results = mutableListOf<String>()
        var cancels = 0
        val view = VoiceControls(activity, {}, { _, callback ->
            events += callback
            object : org.eimg.mboard.speech.Recording {
                override fun start() = Unit
                override fun stop() = Unit
                override fun cancel() { cancels++ }
            }
        }) { results.add(it) }
        view.listen()
        view.dispose()
        view.listen()
        events[0](VoiceUpdate.Result("late"))
        events[1](VoiceUpdate.Result("current"))
        events[1](VoiceUpdate.Result("duplicate"))
        assertEquals(listOf("current"), results)
        assertEquals(2, cancels)
    }

    @Test fun hapticStrengthPersistsIndependentlyOfFeedbackMode() {
        val prefs = Prefs(activity)
        assertNull(prefs.hapticEffect(false))
        assertNull(prefs.hapticEffect(true))
        prefs.set("haptic", 1)
        assertNull(prefs.hapticEffect(false))
        assertEquals(HapticFeedbackConstants.KEYBOARD_RELEASE, prefs.hapticEffect(true))
        Robolectric.buildActivity(Preferences::class.java).setup().use {
            val strength = it.get().window.decorView.descendants().filterIsInstance<Button>()
                .single { button -> button.text.startsWith("Haptic strength") }
            assertTrue(strength.text.contains("Gentle"))
            strength.performClick()
            val list = ShadowAlertDialog.getLatestAlertDialog().listView
            list.performItemClick(null, 1, list.getItemIdAtPosition(1))
            assertTrue(strength.text.contains("Normal"))
            assertEquals(HapticFeedbackConstants.KEYBOARD_TAP, shadowOf(strength).lastHapticFeedbackPerformed())
        }
        val reopened = Prefs(activity)
        assertNull(reopened.hapticEffect(false))
        assertEquals(HapticFeedbackConstants.KEYBOARD_TAP, reopened.hapticEffect(true))
        reopened.set("haptic", 2)
        assertEquals(HapticFeedbackConstants.KEYBOARD_TAP, reopened.hapticEffect(false))
        reopened.set("haptic", 0)
        assertNull(reopened.hapticEffect(true))
        Robolectric.buildActivity(Preferences::class.java).setup().use {
            val strength = it.get().window.decorView.descendants().filterIsInstance<Button>()
                .single { button -> button.text.startsWith("Haptic strength") }
            assertTrue(strength.text.contains("Normal"))
            val before = shadowOf(strength).lastHapticFeedbackPerformed()
            strength.performClick()
            val list = ShadowAlertDialog.getLatestAlertDialog().listView
            list.performItemClick(null, 0, list.getItemIdAtPosition(0))
            assertTrue(strength.text.contains("Gentle"))
            assertEquals(before, shadowOf(strength).lastHapticFeedbackPerformed())
            assertNull(reopened.hapticEffect(true))
        }
    }

    @Test fun recentsEraseControlAndPrivateScreens() {
        val prefs = Prefs(activity)
        prefs.data.edit().putString("recents", "👌🏽 💃").apply()
        Robolectric.buildActivity(Preferences::class.java).setup().use {
            val views = it.get().window.decorView.descendants()
            views.filterIsInstance<Switch>().first { item -> item.text == "Remember recent emoji" }.performClick()
            assertFalse(prefs.flag("rememberEmoji", true))
            views.filterIsInstance<Button>().first { item -> item.text == "Clear recent emoji" }.performClick()
            assertFalse(prefs.data.contains("recents"))
        }
        Robolectric.buildActivity(PersonalWords::class.java).setup().use {
            assertTrue(it.get().window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE != 0)
        }
    }

    @Test fun toolbarReusesControlsWithoutHoldingStaleActions() {
        val service = Robolectric.buildService(Keyboard::class.java).create()
        val keys = service.get().onCreateInputView() as Keys
        var active = 0
        keys.toolbar(listOf(Tool("Test") { active = 1 }))
        val first = keys.descendants().single { it.contentDescription == "Test" }
        keys.toolbar(listOf(Tool("Test") { active = 2 }))
        assertSame(first, keys.descendants().single { it.contentDescription == "Test" })
        first.performClick()
        assertEquals(2, active)
        keys.toolbar(emptyList())
        first.performClick()
        assertEquals(2, active)
        keys.toolbar(listOf(Tool("Test") { active = 3 }))
        first.performClick()
        assertEquals(2, active)
        keys.descendants().single { it.contentDescription == "Test" }.performClick()
        assertEquals(3, active)
        service.destroy()
    }
}
