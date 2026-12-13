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
    private val ticks = mutableListOf<Boolean>()
    private val inserted = mutableListOf<String>()
    private val prefs by lazy { Prefs(app) }

    private fun open(): EmojiPanel {
        val panel = EmojiPanel(app, prefs, false, 620, { inserted.add(it) }, { closed++ }, { ticks.add(it) })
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

    @Test fun alternateFeedbackAndAccessibleQueryAreIsolated() {
        val panel = open()
        panel.awaitButton("Search emoji").performClick()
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
