package org.eimg.mboard

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.pm.PackageManager
import android.os.Looper
import android.media.AudioManager
import android.provider.Settings
import android.text.Spanned
import android.text.style.ForegroundColorSpan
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

    @Test fun clippedHostNeedsCompleteStableTextBeforeAppending() {
        val field = EditText(activity)
        activity.setContentView(field)
        field.requestFocus()
        val text = "abc ".repeat(900)
        fun fill(body: String) {
            field.setText(body)
            field.setSelection(body.length)
        }
        fill(text)
        var clipped = false
        var hiddenTail = false
        var reads = 0
        val host = object : InputConnectionWrapper(field.onCreateInputConnection(EditorInfo())!!, false) {
            override fun getExtractedText(request: ExtractedTextRequest?, flags: Int): ExtractedText? = null
            override fun getSurroundingText(beforeLength: Int, afterLength: Int, flags: Int): SurroundingText {
                reads++
                val offset = field.selectionStart - 128
                return SurroundingText(field.text.substring(offset), 128, field.selectionEnd - offset, offset)
            }
            override fun getTextBeforeCursor(n: Int, flags: Int) =
                super.getTextBeforeCursor(if (clipped) 256 else n, flags)
            override fun getTextAfterCursor(n: Int, flags: Int) =
                if (hiddenTail) "!" else super.getTextAfterCursor(n, flags)
        }
        val port = AndroidEditor({ host }) {}
        port.restart(false)
        assertNull(port.reviewDraft())
        assertEquals(0, reads)
        port.restart(true)
        val at = port.reviewDraft()!!
        assertFalse(at.whole)
        assertEquals(text, at.left)
        clipped = true
        assertNull(port.reviewDraft())
        clipped = false
        hiddenTail = true
        assertNull(port.reviewDraft())
        hiddenTail = false
        field.setSelection(text.length - 1, text.length)
        assertNull(port.reviewDraft())
        val edits = VerifiedEdits(port)
        fill("X" + text.drop(1))
        fun append() = edits.apply(at, 0, "added", recheck = port::reviewDraft)
        assertEquals(VerifiedEdits.Result.STALE, append())
        fill(text)
        assertEquals(VerifiedEdits.Result.VERIFIED, append())
        assertEquals(text + "added", field.text.toString())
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

    @Test fun practiceHasClearAndExplicitKeyboardPermissionWithoutVoiceNotes() {
        val app = RuntimeEnvironment.getApplication()
        shadowOf(app).denyPermissions(Manifest.permission.RECORD_AUDIO)
        val prefs = Prefs(app)
        prefs.set(SPEECH_TAB, true)
        val intent = android.content.Intent(app, Practice::class.java).setAction(Practice.MICROPHONE)
        Robolectric.buildActivity(Practice::class.java, intent).setup().use { controller ->
            val screen = controller.get()
            val root = screen.window.decorView
            assertNull(shadowOf(screen).nextStartedActivity)
            assertTrue(prefs.flag(SPEECH_TAB))
            screen.field.setText("မင်္ဂလာပါ")
            root.descendants().filterIsInstance<Button>().single { it.text.toString() == "Clear" }.performClick()
            assertEquals("", screen.field.text.toString())
            val mic = root.descendants().filterIsInstance<Switch>().single()
            val allow = root.descendants().filterIsInstance<Button>()
                .single { it.text.toString() == screen.getString(R.string.mic_allow) }
            assertTrue(mic.isChecked)
            assertTrue(prefs.keyboardDictation)
            assertFalse(prefs.data.contains("voice"))
            assertEquals(View.VISIBLE, allow.visibility)
            assertNull(shadowOf(screen).lastRequestedPermission)
            allow.performClick()
            assertEquals(31, shadowOf(screen).lastRequestedPermission.requestCode)
            screen.onRequestPermissionsResult(31, arrayOf(Manifest.permission.RECORD_AUDIO),
                intArrayOf(PackageManager.PERMISSION_DENIED))
            assertTrue(mic.isChecked)
            assertEquals(View.VISIBLE, allow.visibility)
            assertFalse(prefs.data.contains("voice"))
            ShadowAlertDialog.getLatestAlertDialog().dismiss()
            allow.performClick()
            shadowOf(app).grantPermissions(Manifest.permission.RECORD_AUDIO)
            screen.onRequestPermissionsResult(31, arrayOf(Manifest.permission.RECORD_AUDIO),
                intArrayOf(PackageManager.PERMISSION_GRANTED))
            assertTrue(mic.isChecked)
            assertEquals(View.GONE, allow.visibility)
            assertTrue(root.descendants().none { it.contentDescription == "Finish dictation" })
            mic.performClick()
            assertFalse(prefs.keyboardDictation)
            assertTrue(screen.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED)
            controller.recreate()
            val reopened = controller.get().window.decorView.descendants().filterIsInstance<Switch>().single()
            assertFalse(reopened.isChecked)
        }
        Robolectric.buildActivity(VoiceNotes::class.java).setup().use {
            assertFalse(it.get().window.decorView.descendants().any { v -> v is Switch })
        }
    }

    @Test fun sizeRowsKeepExistingFlagsAndUpdateTheirValues() {
        val prefs = Prefs(activity)
        prefs.set("taller", true)
        prefs.set("small", false)
        Robolectric.buildActivity(Preferences::class.java).setup().use { controller ->
            val rows = controller.get().window.decorView.descendants().filterIsInstance<Button>()
            fun choose(title: String, index: Int, expected: String) {
                val row = rows.single { it.text.startsWith(title) }
                row.performClick()
                val list = ShadowAlertDialog.getLatestAlertDialog().listView
                list.performItemClick(list.adapter.getView(index, null, list), index, list.getItemIdAtPosition(index))
                assertTrue(row.text.contains(expected))
                assertNotNull(row.compoundDrawablesRelative[2])
                val text = row.text as Spanned
                val color = text.getSpans(text.length - 1, text.length, ForegroundColorSpan::class.java).single()
                assertEquals(row.context.colors.accent, color.foregroundColor)
            }
            choose("ကီးဘုတ်အမြင့်", 0, "ပုံမှန်")
            choose("မြန်မာကီးစာလုံးအရွယ်အစား", 1, "သေးမည်")
            assertFalse(prefs.taller)
            assertTrue(prefs.small)
        }
        Robolectric.buildActivity(Preferences::class.java).setup().use { controller ->
            val rows = controller.get().window.decorView.descendants().filterIsInstance<Button>()
            fun checkChoice(title: String, value: String, index: Int) {
                val row = rows.single { it.text.startsWith(title) }
                assertTrue(row.text.contains(value))
                row.performClick()
                val dialog = ShadowAlertDialog.getLatestAlertDialog()
                assertEquals(index, dialog.listView.checkedItemPosition)
                dialog.dismiss()
            }
            checkChoice("ကီးဘုတ်အမြင့်", "ပုံမှန်", 0)
            checkChoice("မြန်မာကီးစာလုံးအရွယ်အစား", "သေးမည်", 1)
        }
    }

    @Test fun deniedMicrophoneDoesNotStartOrChangeKeyboardPreference() {
        val app = RuntimeEnvironment.getApplication()
        shadowOf(app).denyPermissions(Manifest.permission.RECORD_AUDIO)
        assertTrue(Prefs(app).keyboardDictation)
        val updates = mutableListOf<VoiceUpdate>()
        Listening(app) { updates += it }.start()
        assertTrue(updates.single() is VoiceUpdate.Problem)
        Robolectric.buildActivity(VoiceNotes::class.java).setup().use {
            val screen = it.get()
            val root = screen.window.decorView
            assertTrue(screen.window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE != 0)
            assertTrue(root.descendants().none { view -> view.contentDescription == "Finish dictation" })
            screen.onRequestPermissionsResult(30, arrayOf(Manifest.permission.RECORD_AUDIO),
                intArrayOf(PackageManager.PERMISSION_DENIED))
            assertTrue(root.descendants().filterIsInstance<TextView>().any { v ->
                v.text.contains("မိုက်ခရိုဖုန်း အသုံးပြုခွင့် ပေးပါ။") && v.visibility == View.VISIBLE
            })
            assertTrue(Prefs(app).keyboardDictation)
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
        }, problem = { fail(it) }) { results.add(it) }
        view.listen()
        view.dispose()
        view.listen()
        events[0](VoiceUpdate.Result("late"))
        events[1](VoiceUpdate.Result("current"))
        events[1](VoiceUpdate.Result("duplicate"))
        assertEquals(listOf("current"), results)
        assertEquals(2, cancels)
    }

    @Test fun initialChoicesMatchKeyboardAndLeaveSavedValuesAlone() {
        val prefs = Prefs(activity)
        assertEquals(Caps.MIXED, prefs.caps)
        assertEquals(210L, prefs.hold)
        assertFalse(prefs.sound)
        assertEquals(HapticFeedbackConstants.KEYBOARD_RELEASE, prefs.hapticEffect(false))
        assertEquals(HapticFeedbackConstants.KEYBOARD_RELEASE, prefs.hapticEffect(true))
        fun checkRows(vararg values: String) {
            Robolectric.buildActivity(Preferences::class.java).setup().use { controller ->
                val rows = controller.get().window.decorView.descendants().filterIsInstance<Button>()
                for (value in values) assertTrue(value, rows.any { it.text.endsWith("\n$value") })
            }
        }
        checkRows("မြန်မာစာလုံးနောက် အင်္ဂလိပ်စာလုံးတိုင်း", "နှိပ်လိုက်တိုင်း", "ညင်သာမည် (Gentle)", "တို")
        prefs.set("caps", Caps.SENTENCE.ordinal)
        prefs.set("haptic", 0)
        prefs.set("hapticStrength", 1)
        prefs.set("hold", 1)
        checkRows("စာကြောင်းအစတွင်သာ", "ပိတ်ထားမည်", "ပုံမှန် (Normal)", "ပုံမှန်")
        val reopened = Prefs(activity)
        assertEquals(Caps.SENTENCE, reopened.caps)
        assertNull(reopened.hapticEffect(false))
        assertNull(reopened.hapticEffect(true))
        assertEquals(335L, reopened.hold)
    }

    @Test fun soundShortcutOnlyAppearsWhenAndroidBlocksEnabledClicks() {
        Robolectric.buildActivity(Preferences::class.java).setup().use { controller ->
            val screen = controller.get()
            val root = screen.window.decorView
            val audio = screen.getSystemService(AudioManager::class.java)
            val setting = Settings.System.SOUND_EFFECTS_ENABLED
            audio.ringerMode = AudioManager.RINGER_MODE_SILENT
            Settings.System.putInt(screen.contentResolver, setting, 0)
            val toggle = root.descendants().filterIsInstance<Switch>().single { it.text == "ခလုတ်နှိပ်သံ" }
            val shortcut = root.descendants().filterIsInstance<Button>().single { it.text.startsWith("Android အသံဆက်တင်") }
            assertEquals(View.GONE, shortcut.visibility)
            toggle.performClick()
            assertTrue(Prefs(screen).sound)
            assertEquals(View.VISIBLE, shortcut.visibility)
            assertTrue(shortcut.text.contains("Silent mode"))
            assertTrue(shortcut.text.contains("Touch sounds"))
            shortcut.performClick()
            assertEquals(Settings.ACTION_SOUND_SETTINGS, shadowOf(screen).nextStartedActivity.action)
            assertEquals(AudioManager.RINGER_MODE_SILENT, audio.ringerMode)
            assertEquals(0, Settings.System.getInt(screen.contentResolver, setting))
            audio.ringerMode = AudioManager.RINGER_MODE_NORMAL
            screen.onWindowFocusChanged(true)
            assertFalse(shortcut.text.contains("Silent mode"))
            assertTrue(shortcut.text.contains("Touch sounds"))
            Settings.System.putInt(screen.contentResolver, setting, 1)
            audio.setStreamVolume(AudioManager.STREAM_SYSTEM, 0, 0)
            screen.onWindowFocusChanged(true)
            assertTrue(shortcut.text.contains("System အသံပိတ်ထားသည်"))
            audio.setStreamVolume(AudioManager.STREAM_SYSTEM, 3, 0)
            screen.onWindowFocusChanged(true)
            assertEquals(shortcut.text.toString(), View.GONE, shortcut.visibility)
            assertTrue(Prefs(screen).sound)
        }
    }

    @Test fun hapticStrengthPersistsIndependentlyOfFeedbackMode() {
        val prefs = Prefs(activity)
        prefs.set("haptic", 1)
        assertNull(prefs.hapticEffect(false))
        assertEquals(HapticFeedbackConstants.KEYBOARD_RELEASE, prefs.hapticEffect(true))
        Robolectric.buildActivity(Preferences::class.java).setup().use {
            val strength = it.get().window.decorView.descendants().filterIsInstance<Button>()
                .single { button -> button.text.contains("Haptic Strength") }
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
                .single { button -> button.text.contains("Haptic Strength") }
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
        Robolectric.buildActivity(Learning::class.java).setup().use {
            val views = it.get().window.decorView.descendants()
            views.filterIsInstance<Switch>().first { item -> item.text.contains("Emoji") }.performClick()
            assertFalse(prefs.flag("rememberEmoji", true))
            val erase = views.filterIsInstance<Button>().single { item -> item.text.toString() == "Emoji မှတ်တမ်း ဖျက်ရန်" }
            assertNotNull(erase.compoundDrawablesRelative[0])
            erase.performClick()
            assertTrue(prefs.data.contains("recents"))
            ShadowAlertDialog.getLatestAlertDialog().getButton(android.app.AlertDialog.BUTTON_POSITIVE).performClick()
            shadowOf(Looper.getMainLooper()).idle()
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
