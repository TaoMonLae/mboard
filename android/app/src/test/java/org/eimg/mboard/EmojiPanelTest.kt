package org.eimg.mboard

import android.app.Activity
import android.os.Looper
import android.view.View
import android.widget.TextView
import org.eimg.mboard.ui.EmojiPanel
import org.eimg.mboard.ui.Prefs
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.LooperMode
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class EmojiPanelTest {
    private val app by lazy { Robolectric.buildActivity(Activity::class.java).setup().get() }
    private var closed = 0
    private var deletes = 0
    private val ticks = mutableListOf<Boolean>()
    private val inserted = mutableListOf<String>()
    private val prefs by lazy { Prefs(app) }

    private fun open(): EmojiPanel {
        val panel = EmojiPanel(app, prefs, false, 620, { inserted.add(it) }, { closed++ }, { ticks.add(it) }, { deletes++ })
        app.setContentView(panel)
        return panel
    }

    private fun EmojiPanel.awaitButton(key: String): View {
        val timeout = System.nanoTime() + TimeUnit.SECONDS.toNanos(30)
        do {
            shadowOf(Looper.getMainLooper()).idle()
            descendants().firstOrNull { it.contentDescription == key && it.isShown && it.isClickable }?.let { return it }
            Thread.sleep(10)
        } while (System.nanoTime() < timeout)
        error("Button $key unavailable")
    }

    @Test fun gridDeletesFromEditorButSearchAndRetiredKeysNeverDo() {
        val panel = open()
        val gridDelete = panel.awaitButton("Delete")
        gridDelete.performClick()
        assertEquals(1, deletes)
        panel.awaitButton("Search emoji").performClick()
        gridDelete.performClick()
        panel.awaitButton("a").performClick()
        val queryDelete = panel.awaitButton("Delete")
        queryDelete.performClick()
        panel.awaitButton("Clear emoji search")
        panel.awaitButton("Back to emoji").performClick()
        queryDelete.performClick()
        val newDelete = panel.awaitButton("Delete")
        panel.dispose()
        newDelete.performClick()
        assertEquals(1, deletes)
    }

    @Test fun numpadSearchKeepsInputAndDeleteInsideTheQuery() {
        val panel = open()
        panel.awaitButton("Search emoji").performClick()
        for (key in listOf("Symbols", "More symbols", "First symbols", "Show numpad",
                "1", "00", "Delete", "Use Myanmar digits", "၂", "ကျပ်", "Symbols", "Letters")) {
            panel.awaitButton(key).performClick()
        }
        panel.awaitButton("Clear emoji search, 10၂ကျပ်")
        assertTrue(prefs.myanmarDigits)
        assertTrue(inserted.isEmpty())
        assertEquals(0, deletes)
        panel.dispose()
    }

    @Test fun firstRecentDoesNotMoveTheGridBetweenTaps() {
        val panel = open()
        panel.awaitButton("Flags")
        val clock = shadowOf(Looper.getMainLooper())
        clock.idleFor(50, TimeUnit.MILLISECONDS)
        val grid = panel.descendants().filterIsInstance<android.widget.GridView>().single()
        val top = grid.top
        val first = (grid.getChildAt(0) as TextView).text.toString()
        repeat(2) {
            grid.performItemClick(grid.getChildAt(0), 0, 0L)
            clock.idleFor(50, TimeUnit.MILLISECONDS)
            assertEquals(top, grid.top)
        }
        assertEquals(listOf(first, first), inserted)
        assertEquals(first, prefs.data.getString("recents", null))
        panel.dispose()
    }

    @Test fun categoryJumpsAndAllSearchMatchesStayInThePicker() {
        val panel = open()
        val clock = shadowOf(Looper.getMainLooper())
        fun layout() {
            clock.idleFor(50, TimeUnit.MILLISECONDS)
        }
        fun grid() = panel.descendants().filterIsInstance<android.widget.GridView>().single()
        val flags = panel.awaitButton("Flags")
        layout()
        assertTrue(grid().count > 1000)
        assertTrue(flags.right <= panel.width && flags.width > 0)
        flags.performClick()
        layout()
        assertTrue("Flags jump at ${grid().firstVisiblePosition}", flags.isSelected)
        val position = grid().firstVisiblePosition
        assertTrue(position > 1000)
        panel.awaitButton("Search emoji").performClick()
        for (c in "flag") panel.awaitButton(c.toString()).performClick()
        val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(15)
        while (panel.descendants().none { it.contentDescription?.startsWith("Show all ") == true }) {
            check(System.nanoTime() < deadline) { "Full results button unavailable" }
            Thread.sleep(10)
            clock.idle()
        }
        panel.descendants().single { it.contentDescription?.startsWith("Show all ") == true }.performClick()
        layout()
        assertTrue(grid().count > 64)
        grid().setSelection(80)
        layout()
        assertTrue(grid().firstVisiblePosition >= 64)
        panel.awaitButton("Back").performClick()
        panel.awaitButton("Clear emoji search, flag")
        panel.awaitButton("Back to emoji").performClick()
        layout()
        assertEquals(position, grid().firstVisiblePosition)
        assertTrue(panel.awaitButton("Flags").isSelected)
        assertTrue(inserted.isEmpty())
        panel.dispose()
    }

    @Test fun alternateFeedbackAndAccessibleQueryAreIsolated() {
        prefs.englishEnabled = false
        val panel = open()
        panel.awaitButton("Search emoji").performClick()
        panel.awaitButton("Switch to Burmese").performClick()
        panel.awaitButton("Switch to English").performClick()
        ticks.clear()
        panel.awaitButton("a").performLongClick()
        assertEquals(listOf(true), ticks)
        panel.awaitButton("Clear emoji search, à")
        assertTrue(inserted.isEmpty())
        panel.dispose()
    }

    @Test fun nativeSearchDoesNotLeakIntoTheEditorAndHonorsRecents() {
        val panel = open()
        panel.awaitButton("Search emoji").performClick()
        for (c in "heart") panel.awaitButton(c.toString()).performClick()
        val heart = panel.awaitButton("red heart") as TextView
        assertTrue(inserted.isEmpty())
        assertEquals("❤️", heart.text.toString())
        heart.performClick()
        assertEquals(1, closed)
        assertEquals(listOf("❤️"), inserted)
        assertEquals("❤️", prefs.data.getString("recents", null))
        panel.dispose()
        prefs.set("rememberEmoji", false)
        val second = open()
        second.awaitButton("Search emoji").performClick()
        for (c in "grinning") second.awaitButton(c.toString()).performClick()
        second.awaitButton("grinning face").performClick()
        assertEquals("❤️", prefs.data.getString("recents", null))
        assertEquals("😀", inserted.last())
        second.dispose()
    }
}
