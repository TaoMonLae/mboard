package org.eimg.mboard

import android.app.Activity
import android.os.Looper
import android.os.SystemClock
import android.view.MotionEvent
import android.view.MotionEvent.*
import android.view.View
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.FrameLayout
import org.eimg.mboard.engine.*
import org.eimg.mboard.ui.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.LooperMode
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@LooperMode(LooperMode.Mode.PAUSED)
@Config(qualifiers = "w360dp-h760dp-mdpi")
class GestureTest {
    private val activity by lazy { Robolectric.buildActivity(Activity::class.java).setup().get() }
    private val text = mutableListOf<String>()
    private var language = 0
    private var cursor = 0
    private lateinit var popup: KeyPopup
    private val visible get() = popup.choices
    private val index get() = popup.selected
    private var emoji = 0
    private var ticks = 0
    private val listener = object : TouchTarget {
        override fun accept(key: Key, alternate: String?) { text.add(alternate ?: key.label) }
        override fun switchLanguage() { language++ }
        override fun moveCursor(steps: Int) { cursor += steps }
        override fun openEmoji() { emoji++ }
        override fun feedback(alternate: Boolean) { ticks++ }
    }

    private val choice = Key("က", listOf("၌", "က္က", "က္ခ"))
    private val space = Key("မြန်မာ", command = Command.SPACE)
    private fun key(value: Key, secret: Boolean = false): KeyCap {
        popup = KeyPopup(activity)
        val cap = KeyCap(activity, value, listener, Prefs(activity), secret, light, 20, popup,
            BurmeseMetrics(activity, 20))
        val root = FrameLayout(activity)
        root.addView(cap, FrameLayout.LayoutParams(36, 44).apply { topMargin = 150 })
        root.addView(popup, -1, -1)
        activity.setContentView(root, FrameLayout.LayoutParams(360, 264))
        root.measure(View.MeasureSpec.makeMeasureSpec(360, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(264, View.MeasureSpec.EXACTLY))
        root.layout(0, 0, 360, 264)
        return cap
    }
    private fun waitFor(ms: Long) = shadowOf(Looper.getMainLooper()).idleFor(ms, TimeUnit.MILLISECONDS)
    private fun KeyCap.touch(action: Int, x: Int = 28, y: Int = 24) {
        val now = SystemClock.uptimeMillis()
        val event = MotionEvent.obtain(now, now, action, x.toFloat(), y.toFloat(), 0)
        try { assertTrue(dispatchTouchEvent(event)) } finally { event.recycle() }
    }

    @Test fun globeHoldAndCancellationNeverTriggerALanguageTap() {
        val globe = key(Key("Switch to English", command = Command.LANGUAGE))
        val timeout = android.view.ViewConfiguration.getLongPressTimeout().toLong() + 10
        val node = globe.createAccessibilityNodeInfo()
        assertTrue(node.actionList.any { it.id == AccessibilityNodeInfo.ACTION_LONG_CLICK &&
            it.label == "Select keyboard" })
        var opens = 0
        globe.setOnLongClickListener { opens++; true }
        globe.touch(ACTION_DOWN)
        globe.touch(ACTION_CANCEL)
        waitFor(timeout)
        assertEquals(0, opens)
        globe.touch(ACTION_DOWN)
        waitFor(timeout)
        globe.touch(ACTION_UP)
        assertEquals(1, opens)
        assertTrue(text.isEmpty())
        globe.touch(ACTION_DOWN)
        globe.touch(ACTION_UP)
        waitFor(timeout)
        assertEquals(listOf("Switch to English"), text)
        assertEquals(1, opens)
    }

    @Test fun expandedBurmeseMenusSelectStacksAndHiddenDigits() {
        val layout = Layout(true, Layer.LETTERS, Shift.OFF, FieldRules(), false, "Next", paliSanskrit = true)
        for ((label, expected) in listOf("မ" to "မ္ဖ", "ဝ" to "၂")) {
            val letter = layout.rows().flatten().single { it.label == label }
            val cap = key(letter)
            cap.touch(ACTION_DOWN)
            waitFor(210)
            assertEquals(listOf(letter.choices.first()), visible)
            waitFor(210)
            assertEquals(letter.choices, visible)
            cap.touch(ACTION_MOVE, 125)
            cap.touch(ACTION_UP, 125)
            assertEquals(expected, text.last())
        }
    }

    @Test fun quickTapHoldSlideAndCancellation() {
        val cap = key(choice)
        cap.touch(ACTION_DOWN)
        assertEquals(listOf("က"), visible)
        cap.touch(ACTION_UP)
        assertEquals(listOf("က"), text)
        cap.touch(ACTION_DOWN)
        waitFor(209)
        assertEquals(listOf("က"), visible)
        waitFor(1)
        assertEquals(listOf("၌"), visible)
        cap.touch(ACTION_UP)
        assertEquals("၌", text.last())
        cap.touch(ACTION_DOWN)
        waitFor(690)
        assertEquals(choice.choices, visible)
        cap.touch(ACTION_MOVE, 125)
        assertEquals(2, index)
        cap.touch(ACTION_UP, 125)
        assertEquals("က္ခ", text.last())
        assertTrue(visible.isEmpty())
        cap.touch(ACTION_DOWN)
        waitFor(700)
        cap.touch(ACTION_CANCEL)
        assertTrue(visible.isEmpty())
        cap.touch(ACTION_UP)
        cap.touch(ACTION_DOWN)
        cap.touch(ACTION_MOVE, 10, 180)
        cap.touch(ACTION_UP)
        assertEquals(3, text.size)
        assertEquals(3, ticks)
    }

    @Test fun overlappingTapsShareOnePreviewWithoutDroppingEitherLetter() {
        val first = key(Key("A"))
        val second = KeyCap(activity, Key("B"), listener, Prefs(activity), false, light, 20,
            popup, BurmeseMetrics(activity, 20))
        (first.parent as FrameLayout).addView(second, 36, 44)
        second.layout(36, 150, 72, 194)
        first.touch(ACTION_DOWN)
        second.touch(ACTION_DOWN)
        first.touch(ACTION_UP)
        assertEquals(listOf("B"), visible)
        second.updateLetter(Key("b"))
        assertEquals(listOf("b"), visible)
        second.touch(ACTION_UP)
        assertEquals(listOf("A", "b"), text)
        first.touch(ACTION_DOWN)
        waitFor(150)
        assertEquals(listOf("A"), visible)
        first.touch(ACTION_CANCEL)
        assertTrue(visible.isEmpty())
    }

    @Test fun topRowSlidesKeepDigitsOnTheRight() {
        val rows = Layout(true, Layer.LETTERS, Shift.OFF, FieldRules(), false, "Next", paliSanskrit = true).rows()
        for (col in listOf(6, 7)) {
            val value = rows[0][col]
            val cap = key(value)
            cap.offsetLeftAndRight(col * 36)
            cap.offsetTopAndBottom(40 - cap.top)
            cap.touch(ACTION_DOWN)
            waitFor(690)
            assertEquals(0, index)
            if (value.label == "ရ") assertEquals("ရ်္", keyFace(visible[4]))
            cap.touch(ACTION_MOVE, 356 - cap.left, -18)
            assertEquals(value.choices.lastIndex, index)
            cap.touch(ACTION_UP, 356 - cap.left, -18)
        }
        assertEquals(listOf("၇", "၈"), text)
    }

    @Test fun paOEmojiHoldOffersCommaOnlyAfterExpansion() {
        val layout = Layout(true, Layer.LETTERS, Shift.OFF, FieldRules(), false, "Next", paO = true)
        val cap = key(layout.rows().last().single { it.label == "ꩻ" })
        cap.touch(ACTION_DOWN)
        waitFor(240)
        cap.touch(ACTION_UP)
        assertEquals(1, emoji)
        cap.touch(ACTION_DOWN)
        waitFor(250)
        cap.touch(ACTION_MOVE, 76)
        waitFor(220)
        assertEquals("၊", visible[index])
        cap.touch(ACTION_UP, 76)
        assertEquals(listOf("၊"), text)
        cap.touch(ACTION_DOWN)
        waitFor(460)
        cap.touch(ACTION_MOVE, 76)
        cap.touch(ACTION_UP)
        assertEquals(2, emoji)
        cap.touch(ACTION_DOWN)
        waitFor(460)
        cap.touch(ACTION_CANCEL)
        assertEquals(2, emoji)
        assertEquals(listOf("၊"), text)
        val comma = cap.createAccessibilityNodeInfo().actionList.single { it.label == "၊" }
        assertTrue(cap.performAccessibilityAction(comma.id, null))
        assertEquals(listOf("၊", "၊"), text)
        assertTrue(cap.performLongClick())
        assertEquals(3, emoji)
    }

    @Test fun paOPunctuationStartsOnTheLowerRightAndSlidesAcrossBothRows() {
        val end = Layout(true, Layer.LETTERS, Shift.OFF, FieldRules(), false, "Next", paO = true)
            .rows().last().single { it.label == "ႏ" }
        val cap = key(end)
        cap.offsetLeftAndRight(252)
        cap.touch(ACTION_DOWN)
        waitFor(690)
        assertEquals("။", visible[index])
        for ((i, value) in listOf(";", ":", "!", "?", ",", ".", "၊", "။").withIndex()) {
            cap.touch(ACTION_MOVE, 18 - (3 - i % 4) * 50, if (i < 4) -74 else -26)
            assertEquals(value, visible[index])
        }
        cap.touch(ACTION_UP, -32, -26)
        assertEquals(listOf("၊"), text)
    }

    @Test fun slideUpToSecondRowAndCancelOnResize() {
        val values = listOf("ဣ", "န္တ", "န္ထ", "န္ဒ", "န္ဓ", "န္န")
        val cap = key(Key("န", values))
        cap.touch(ACTION_DOWN)
        waitFor(350)
        cap.touch(ACTION_MOVE, 75, -74)
        waitFor(340)
        assertEquals(4, index)
        cap.touch(ACTION_UP, 75, -74)
        assertEquals(listOf("န္ဓ"), text)
        cap.touch(ACTION_DOWN)
        waitFor(690)
        popup.layout(0, 0, 320, 248)
        assertTrue(visible.isEmpty())
        cap.touch(ACTION_UP)
        assertEquals(1, text.size)
    }

    @Test fun quickSwipeHeldMovementAndVerticalDriftAreDistinct() {
        val cap = key(space)
        cap.touch(ACTION_DOWN)
        assertTrue(visible.isEmpty())
        cap.touch(ACTION_MOVE, 70)
        cap.touch(ACTION_UP, 70)
        assertEquals(1, language)
        cap.touch(ACTION_DOWN)
        waitFor(350)
        cap.touch(ACTION_MOVE, 68)
        cap.touch(ACTION_MOVE, 55)
        cap.touch(ACTION_UP)
        assertEquals(3, cursor)
        assertTrue(text.isEmpty())
        cap.touch(ACTION_DOWN)
        cap.touch(ACTION_MOVE, 32, -30)
        cap.touch(ACTION_UP)
        assertEquals(1, language)
        assertTrue(text.isEmpty())
    }

    @Test fun repeatStopsWhenDetachedAndCancelLeavesNoRunnable() {
        val cap = key(Key("⌫", command = Command.DELETE))
        cap.touch(ACTION_DOWN)
        assertEquals(1, text.size)
        waitFor(600)
        assertTrue(text.size >= 3)
        activity.setContentView(View(activity))
        val n = text.size
        waitFor(500)
        assertEquals(n, text.size)
        val key = key(choice)
        key.touch(ACTION_DOWN)
        key.cancelTouch()
        waitFor(900)
        assertTrue(visible.isEmpty())
        assertEquals(n, text.size)
    }

    @Test fun accessibleChoicesRemainAvailableWithoutVisualPasswordPreview() {
        val cap = key(choice, secret = true)
        cap.touch(ACTION_DOWN)
        assertTrue(visible.isEmpty())
        waitFor(800)
        assertTrue(visible.isEmpty())
        cap.touch(ACTION_CANCEL)
        val node = cap.createAccessibilityNodeInfo()
        val action = node.actionList.first { it.label == "က္ခ" }
        assertTrue(cap.performAccessibilityAction(action.id, null))
        assertEquals(listOf("က္ခ"), text)
        assertTrue(cap.performAccessibilityAction(AccessibilityNodeInfo.ACTION_CLICK, null))
        assertEquals("က", text.last())
    }
}
