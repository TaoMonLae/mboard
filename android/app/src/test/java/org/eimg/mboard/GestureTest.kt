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
    private var visible: List<String> = emptyList()
    private var index = -1
    private var ticks = 0
    private val listener = object : TouchTarget {
        override fun accept(key: Key, alternate: String?) { text.add(alternate ?: key.label) }
        override fun switchLanguage() { language++ }
        override fun moveCursor(steps: Int) { cursor += steps }
        override fun preview(choices: List<String>, selected: Int) {
            visible = choices
            index = selected
        }
        override fun feedback(alternate: Boolean) { ticks++ }
    }

    private val choice = Key("က", listOf("၌", "က္က", "က္ခ"))
    private val space = Key("မြန်မာ", command = Command.SPACE)
    private fun key(value: Key, secret: Boolean = false): KeyCap {
        val cap = KeyCap(activity, value, listener, Prefs(activity), secret, light, 20)
        activity.setContentView(cap, FrameLayout.LayoutParams(110, 55))
        cap.layout(0, 0, 110, 55)
        return cap
    }
    private fun waitFor(ms: Long) = shadowOf(Looper.getMainLooper()).idleFor(ms, TimeUnit.MILLISECONDS)
    private fun KeyCap.touch(action: Int, x: Int = 28, y: Int = 24) {
        val now = SystemClock.uptimeMillis()
        val event = MotionEvent.obtain(now, now, action, x.toFloat(), y.toFloat(), 0)
        try { assertTrue(dispatchTouchEvent(event)) } finally { event.recycle() }
    }

    @Test fun quickTapHoldSlideAndCancellation() {
        val cap = key(choice)
        cap.touch(ACTION_DOWN)
        cap.touch(ACTION_UP)
        assertEquals(listOf("က"), text)
        cap.touch(ACTION_DOWN)
        waitFor(345)
        assertEquals(listOf("၌"), visible)
        cap.touch(ACTION_UP)
        assertEquals("၌", text.last())
        cap.touch(ACTION_DOWN)
        waitFor(690)
        assertEquals(choice.choices, visible)
        cap.touch(ACTION_MOVE, 92)
        assertEquals(2, index)
        cap.touch(ACTION_UP, 92)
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

    @Test fun quickSwipeHeldMovementAndVerticalDriftAreDistinct() {
        val cap = key(space)
        cap.touch(ACTION_DOWN)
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
