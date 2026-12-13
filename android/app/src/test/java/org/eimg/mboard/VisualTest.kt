package org.eimg.mboard

import android.app.Activity
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.TextView
import org.eimg.mboard.engine.*
import org.eimg.mboard.ui.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w360dp-h780dp-xhdpi")
class VisualTest {
    private fun capture(name: String, view: View, width: Int, height: Int) {
        view.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY))
        view.layout(0, 0, width, height)
        if (name == "Feedback") {
            val scroll = view.descendants().filterIsInstance<android.widget.ScrollView>().first()
            scroll.scrollTo(0, scroll.getChildAt(0).height)
            assertTrue(scroll.scrollY > 0)
        }
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(bitmap))
        val out = File("build/reports/previews")
        out.mkdirs()
        File(out, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        assertTrue(width > 0 && height > 0 && bitmap.getPixel(4, 4) != Color.TRANSPARENT)
        bitmap.recycle()
    }

    @Test fun setupAndPalettes() {
        for (type in listOf(Practice::class.java, Themes::class.java, Preferences::class.java, VoiceNotes::class.java,
            Translate::class.java, Models::class.java)) {
            Robolectric.buildActivity(type).setup().use {
                val main = it.get().findViewById<View>(android.R.id.content)
                capture(type.simpleName, main, 720, 1560)
                if (type == Preferences::class.java) capture("Feedback", main, 720, 1560)
            }
        }
    }

    @Test
    @Config(qualifiers = "w800dp-h1100dp-night-xhdpi")
    fun tabletNightSetupAndAdaptiveKeyboard() {
        Robolectric.buildActivity(Practice::class.java).setup().use {
            val activity = it.get()
            assertTrue(activity.night)
            capture("TabletNight", activity.findViewById(android.R.id.content), 1600, 2200)
            assertTrue(activity.field.width in activity.dp(530)..activity.dp(640))
        }
        val robot = Robolectric.buildService(Keyboard::class.java).create()
        val keyboard = robot.get()
        val view = keyboard.onCreateInputView() as Keys
        val info = EditorInfo().apply { inputType = android.text.InputType.TYPE_CLASS_TEXT }
        keyboard.onStartInput(info, false)
        keyboard.onStartInputView(info, false)
        assertEquals(dark, view.palette)
        capture("TabletKeys", view, 1600, view.boardHeight)
        assertTrue(view.descendants().filterIsInstance<KeyCap>().all {
            it.width >= keyboard.dp(48) && it.height >= keyboard.dp(48)
        })
        robot.destroy()
    }

    @Test fun nativeKeyboardLabelsAndGeometry() {
        val robot = Robolectric.buildService(Keyboard::class.java).create()
        val service = robot.get()
        val prefs = Prefs(service)
        val keys = service.onCreateInputView() as Keys
        val info = EditorInfo().apply { inputType = android.text.InputType.TYPE_CLASS_TEXT }
        service.onStartInput(info, false)
        service.onStartInputView(info, false)
        capture("Myanmar", keys, 720, keys.boardHeight)
        val keyViews = keys.descendants().filterIsInstance<KeyCap>().toList()
        assertTrue(keyViews.size >= 44)
        assertTrue(keyViews.all { it.width >= 56 && it.height >= 80 && it.contentDescription.isNotBlank() })
        val oldHeight = keys.boardHeight
        keys.render(Layout(false, Layer.LETTERS, Shift.OFF, FieldRules(), false, "Done"))
        assertEquals(oldHeight, keys.boardHeight)
        keys.render(Layout(false, Layer.MORE, Shift.OFF, FieldRules(), false, "Done"))
        assertEquals(oldHeight, keys.boardHeight)
        prefs.set("theme", 2)
        prefs.set("numbers", true)
        prefs.set("hints", true)
        keys.render(Layout(false, Layer.LETTERS, Shift.AUTO, FieldRules(), true, "Next"), true)
        capture("English", keys, 720, keys.boardHeight)
        keys.render(Layout(true, Layer.LETTERS, Shift.ONCE, FieldRules(), true, "Search"), true)
        capture("Shift", keys, 640, keys.boardHeight)
        assertTrue(keys.descendants().filterIsInstance<KeyCap>().all { it.width > 0 && it.height > 0 })
        keys.descendants().first { it.contentDescription == "Keyboard tools" }.performClick()
        capture("Tools", keys, 720, keys.boardHeight)
        keys.render(Layout(true, Layer.LETTERS, Shift.OFF, FieldRules(), true, "Done"),
            heightLimit = 295)
        assertEquals(295, keys.boardHeight)
        val pad = EditorInfo().apply {
            inputType = android.text.InputType.TYPE_CLASS_NUMBER or android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL
            imeOptions = EditorInfo.IME_ACTION_DONE
        }
        service.onStartInput(pad, false)
        service.onStartInputView(pad, false)
        capture("Digits", keys, 720, keys.boardHeight)
        assertFalse(keys.descendants().any { it.contentDescription == "Translate draft" })
        val secret = EditorInfo().apply {
            inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD
            imeOptions = EditorInfo.IME_ACTION_GO
        }
        service.onStartInput(secret, false)
        service.onStartInputView(secret, false)
        capture("Password", keys, 720, keys.boardHeight)
        assertTrue(keys.descendants().none { it.contentDescription == "Emoji" })
        robot.destroy()
    }

    @Test
    @Config(qualifiers = "w640dp-h320dp-land-xhdpi")
    fun actualCompactSearchBudget() {
        val robot = Robolectric.buildService(Keyboard::class.java).create()
        val service = robot.get()
        val keys = service.onCreateInputView() as Keys
        val prefs = Prefs(service)
        prefs.set("theme", 2)
        prefs.set("numbers", true)
        val base = Layout(true, Layer.LETTERS, Shift.OFF, FieldRules(), true, "Done")
        keys.render(base, true)
        val available = keys.boardHeight - service.dp(48)
        val layout = base.copy(numberRow = searchNumbers(service, prefs, keys.boardHeight))
        assertFalse(layout.numberRow)
        keys.render(layout, heightLimit = available)
        assertEquals(available, keys.boardHeight)
        capture("LandscapeSearch", keys, 1280, available)
        assertTrue(keys.descendants().filterIsInstance<KeyCap>().all { it.height >= service.dp(22) })
        robot.destroy()
    }

    @Test
    @Config(qualifiers = "w320dp-h680dp-xhdpi")
    fun narrowLargeTextSetup() {
        org.robolectric.RuntimeEnvironment.setFontScale(1.45f)
        try {
            Robolectric.buildActivity(Practice::class.java).setup().use {
                val root = it.get().findViewById<View>(android.R.id.content)
                capture("LargeText", root, 640, 1360)
                assertTrue(it.get().field.width > 0)
                val buttons = root.descendants().filterIsInstance<android.widget.Button>().toList()
                assertTrue(buttons.isNotEmpty())
                assertTrue(buttons.all { b -> b.height >= b.context.dp(48) })
            }
        } finally {
            org.robolectric.RuntimeEnvironment.setFontScale(1f)
        }
    }

    @Test fun palettesHaveReadableLabelsAndCropStaysInside() {
        fun ratio(a: Int, b: Int): Float {
            val x = Color.luminance(a or Color.BLACK)
            val y = Color.luminance(b or Color.BLACK)
            return (maxOf(x, y) + .05f) / (minOf(x, y) + .05f)
        }
        for (p in BoardStyle.palettes + dark) {
            assertTrue(ratio(p.ink, p.card) >= 4.5f)
            assertTrue(ratio(p.onAccent, p.accent) >= 4.5f)
            assertTrue(ratio(p.ink, p.soft) >= 4.5f)
        }
        val photo = Bitmap.createBitmap(340, 750, Bitmap.Config.ARGB_8888)
        val a = BoardStyle.crop(photo, 700, 240, 0)
        val b = BoardStyle.crop(photo, 700, 240, 100)
        assertEquals(0, a.top)
        assertEquals(750, b.bottom)
        assertEquals(340, b.width())
        photo.recycle()
    }
}
