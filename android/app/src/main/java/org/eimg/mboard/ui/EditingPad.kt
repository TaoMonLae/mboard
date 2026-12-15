package org.eimg.mboard.ui

import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import org.eimg.mboard.R
import org.eimg.mboard.editor.EditCommand
import org.eimg.mboard.editor.EditCommand.*

/** Selection belongs to the host. Only the explicit extend mode lives in this panel. */
internal class EditingPad(
    private val tray: Tray, height: Int, private val editingAllowed: Boolean, selected: Boolean,
    private val send: (EditCommand, Boolean) -> Boolean
) {
    private val context = tray.context
    private var selecting = selected && editingAllowed
    private var hasSelection = selected
    private lateinit var select: Button
    private lateinit var cut: Button
    private lateinit var copy: Button

    init {
        with(context) {
            val wide = !Prefs(context).floating && resources.configuration.screenWidthDp >= 540 && height < dp(248)
            val rows = if (editingAllowed && !wide) 4 else 3
            val keyHeight = ((height - dp(58 + (rows - 1) * 4)) / rows).coerceIn(dp(38), dp(64))
            val nav = if (wide && editingAllowed) column() else tray.body
            fun LinearLayout.line(build: LinearLayout.() -> Unit) {
                item(row().apply(build), if (childCount == 0) 0 else 4, height = keyHeight)
            }
            fun LinearLayout.key(view: View, weight: Float) {
                weighted(view, weight, gap = if (childCount == 0) 0 else 4, height = -1)
            }
            fun LinearLayout.arrow(name: String, cmd: EditCommand, degrees: Float, word: Boolean = false) {
                val icon = if (word) R.drawable.ic_word else R.drawable.ic_back
                key(iconButton(icon, name) { perform(cmd) }.apply {
                    background = ripple(colors.card, 9)
                    // Rotate only the arrow, keeping the rectangular target aligned with the row.
                    val arrow = drawable.mutate()
                    setImageDrawable(android.graphics.drawable.RotateDrawable().apply {
                        drawable = arrow
                        fromDegrees = 0f
                        toDegrees = degrees
                        level = 10000
                    })
                    tooltipText = name
                }, 1f)
            }
            fun LinearLayout.labelKey(name: String, weight: Float = 1f, tap: () -> Unit): Button {
                val key = action(name, tap = tap).apply {
                    contentDescription = name
                    minimumHeight = 0
                    setPadding(dp(2), 0, dp(2), 0)
                    background = ripple(colors.card, 9)
                    maxLines = 1
                    setAutoSizeTextTypeUniformWithConfiguration(10, 15, 1, android.util.TypedValue.COMPLEX_UNIT_DIP)
                }
                key(key, weight)
                return key
            }
            val center = 1.5f
            nav.line {
                labelKey("Line start", 2f) { perform(LINE_START) }
                arrow("Cursor up", UP, 90f)
                labelKey("Line end", 2f) { perform(LINE_END) }
            }
            nav.line {
                arrow("Previous word", PREVIOUS_WORD, 0f, true)
                arrow("Cursor left", LEFT, 0f)
                if (editingAllowed) select = labelKey("Select", center) {
                    if (hasSelection) perform(DESELECT)
                    else {
                        selecting = !selecting
                        selectionChanged(false)
                    }
                }
                arrow("Cursor right", RIGHT, 180f)
                arrow("Next word", NEXT_WORD, 180f, true)
            }
            nav.line {
                labelKey("Text start", 2f) { perform(TEXT_START) }
                arrow("Cursor down", DOWN, 270f)
                labelKey("Text end", 2f) { perform(TEXT_END) }
            }
            if (editingAllowed) {
                fun history(name: String, cmd: EditCommand) {
                    val key = iconButton(R.drawable.ic_undo, name, colors.muted) { perform(cmd) }.apply {
                        if (cmd == REDO) scaleX = -1f
                        tooltipText = name
                    }
                    tray.header.addView(key, tray.header.childCount - 1, LinearLayout.LayoutParams(dp(44), -1))
                }
                history("Undo", UNDO)
                history("Redo", REDO)
                val actions = if (wide) column() else tray.body
                if (wide) {
                    tray.body.item(row().apply {
                        weighted(nav, 2f)
                        weighted(actions, 1f, gap = 10)
                    }, 0)
                    actions.line { labelKey("Select all") { perform(SELECT_ALL) } }
                    actions.line {
                        cut = labelKey("Cut") { perform(CUT) }
                        copy = labelKey("Copy") { perform(COPY) }
                    }
                    actions.line { labelKey("Paste") { perform(PASTE) } }
                } else actions.line {
                    labelKey("Select all", 1.3f) { perform(SELECT_ALL) }
                    cut = labelKey("Cut") { perform(CUT) }
                    copy = labelKey("Copy") { perform(COPY) }
                    labelKey("Paste") { perform(PASTE) }
                }
                selectionChanged(selected)
            }
        }
    }

    fun selectionChanged(selected: Boolean) {
        if (!editingAllowed) return
        hasSelection = selected
        for (button in listOf(cut, copy)) {
            button.isEnabled = selected
            button.alpha = if (selected) 1f else 0.45f
        }
        select.text = if (selected) "Deselect" else "Select"
        select.contentDescription = select.text
        select.isSelected = selecting
        val colors = context.colors
        select.background = context.ripple(if (selecting) colors.accent else colors.soft, 9)
        select.setTextColor(if (selecting) colors.onAccent else colors.accent)
    }

    private fun perform(cmd: EditCommand) {
        if (!send(cmd, selecting && cmd.key != 0)) return
        if (cmd.key == 0) {
            selecting = cmd == SELECT_ALL
            selectionChanged(hasSelection)
        }
    }
}
