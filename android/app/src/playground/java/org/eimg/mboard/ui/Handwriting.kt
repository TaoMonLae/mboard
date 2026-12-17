package org.eimg.mboard.ui

import android.app.AlertDialog
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.HorizontalScrollView
import android.widget.PopupMenu
import androidx.lifecycle.ViewModelProvider
import org.eimg.mboard.ui.InkSession.State

class Handwriting : MBoardActivity() {
    private val session by lazy { ViewModelProvider(this)[InkSession::class.java] }

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        page("Handwriting playground") {
            val draft = label("", 20f).apply {
                hint = "Tap a suggestion to add text"
                setHintTextColor(colors.muted)
                minLines = 2
                setTextIsSelectable(true)
                isSaveEnabled = false
                setPadding(dp(14), dp(10), dp(14), dp(10))
                background = tile(colors.card, 18)
            }
            item(draft)
            val undo = action("Undo text") { session.undoText() }
            val clear = action("Clear text") { session.clearText() }
            item(row().apply {
                weighted(action("Space") { session.append(" ") })
                weighted(undo, gap = 6)
                weighted(clear, gap = 6)
            })
            val strips = session.packs.map { pack -> Strip(pack).also { item(it.view, 10) } }
            val mixed = MixedStrip()
            item(mixed.view, 10)
            val pad = WritingPad(context, session)
            item(pad, 12)
            val back = action("Undo stroke") { session.undoStroke() }
            val reset = action("Clear ink") { session.clearInk() }
            item(row().apply {
                weighted(back)
                weighted(reset, gap = 8)
            })
            note("Write a line with a gap between words. The dotted lines show where Mixed splits it. Tap a word to change it, then Add the whole line. The other rows read the original ink.")
            note("Download each model once from Google (about 20 MB each). Handwriting stays on this device. Google receives SDK usage and diagnostic data. Leaving clears your ink and text.")
            val removals = session.packs.map { pack ->
                action("Remove ${pack.name} model") {
                    AlertDialog.Builder(this@Handwriting).setTitle("Remove ${pack.name} model?")
                        .setMessage("You’ll need to download it again for handwriting.")
                        .setNegativeButton("Cancel", null)
                        .setPositiveButton("Remove") { _, _ -> pack.remove() }.show()
                }.also { item(it) }
            }
            session.changes.observe(this@Handwriting) {
                val text = session.draft
                if (draft.text.toString() != text) draft.text = text
                for (button in listOf(undo, clear, back, reset)) {
                    button.isEnabled = if (button == undo || button == clear) text.isNotEmpty() else session.strokes.isNotEmpty()
                    button.alpha = if (button.isEnabled) 1f else 0.5f
                }
                strips.forEach { it.render() }
                mixed.render()
                removals.forEachIndexed { i, button ->
                    button.visibility = if (session.packs[i].state == State.READY) View.VISIBLE else View.GONE
                }
                pad.invalidate()
            }
        }
    }

    private inner class MixedStrip {
        private val title = label("Mixed", 14f, colors.accent, true).apply { gravity = Gravity.CENTER }
        private val options = row()
        private val scroll = HorizontalScrollView(this@Handwriting).apply { addView(options) }
        private val add = action("Add", true) {
            if (session.mixed.isNotEmpty()) session.append(session.mixed.joinToString(" ") { it.selected })
        }.apply {
            contentDescription = "Add mixed line"
            minimumWidth = dp(52)
        }
        val view = row().apply {
            background = tile(colors.card, 18).apply { setStroke(dp(1), this@Handwriting.colors.accent) }
            setPadding(dp(4), dp(4), dp(4), dp(4))
            addView(title, dp(60), -2)
            weighted(scroll)
            addView(add)
            minimumHeight = maxOf(dp(72), title.lineHeight * 2 + dp(20))
        }
        private var last: List<Any?>? = null
        fun render() {
            val status = if (session.packs.all { it.state == State.READY }) session.mixedStatus
                else "Needs both models"
            val key = listOf(status, session.mixed, session.mixedElapsed)
            if (key == last) return
            last = key
            title.text = settingText("Mixed", session.mixedElapsed?.let { "$it ms" })
            options.removeAllViews()
            add.visibility = if (session.mixed.isEmpty()) View.GONE else View.VISIBLE
            if (session.mixed.isEmpty()) {
                scroll.scrollTo(0, 0)
                options.addView(label(status, 14f, colors.muted))
            }
            for (choice in session.mixed) {
                val button = action(choice.selected) {}.apply {
                    textSize = 18f
                    minimumWidth = dp(48)
                    setSingleLine()
                    contentDescription = "Change ${choice.selected}"
                }
                button.setOnClickListener {
                    PopupMenu(this@Handwriting, button).apply {
                        choice.options.forEach { word -> menu.add(word).setOnMenuItemClickListener {
                            session.select(choice, word)
                            true
                        } }
                        show()
                    }
                }
                options.addView(button)
                options.addView(View(this@Handwriting), dp(5), 1)
            }
        }
    }

    private inner class Strip(val pack: InkSession.Pack) {
        private val language = label(pack.name, 14f, colors.muted, true).apply { gravity = Gravity.CENTER }
        private val options = row()
        private val scroll = HorizontalScrollView(this@Handwriting).apply {
            addView(options)
        }
        val view = row().apply {
            background = tile(colors.card, 18)
            setPadding(dp(4), dp(4), dp(4), dp(4))
            addView(language, dp(76), -2)
            weighted(scroll)
            // Leave room for the latency line so the pad doesn't move under the next stroke.
            minimumHeight = maxOf(dp(72), language.lineHeight * 2 + dp(20))
        }
        private var last: List<Any?>? = null
        fun render() {
            val key = listOf(pack.state, pack.status, pack.candidates, pack.elapsed)
            if (key == last) return
            last = key
            options.removeAllViews()
            scroll.scrollTo(0, 0)
            language.text = settingText(pack.name, pack.elapsed?.let { "$it ms" })
            fun message(text: String) = options.addView(label(text, 15f, colors.muted))
            when (pack.state) {
                State.CHECKING -> message("Checking…")
                State.DOWNLOADING -> message("Downloading…")
                State.REMOVING -> message("Removing…")
                State.FAILED -> options.addView(action("Failed · Check again") { pack.check() })
                State.MISSING -> options.addView(action("Download · ~20 MB", true) {
                    pack.download()
                }.apply { contentDescription = "Download ${pack.name} model, about 20 MB" })
                State.READY -> {
                    if (pack.candidates.isEmpty()) message(pack.status)
                    pack.candidates.forEachIndexed { i, word ->
                        if (i > 0) options.addView(View(this@Handwriting), dp(5), 1)
                        options.addView(action(word, i == 0) { session.append(word) }.apply {
                            textSize = 18f
                            setSingleLine()
                            minimumWidth = dp(48)
                        })
                    }
                }
            }
        }
    }
}
