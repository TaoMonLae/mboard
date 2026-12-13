package org.eimg.mboard.ui

import android.annotation.SuppressLint
import android.content.Context
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import org.eimg.mboard.engine.Dimensions
import org.eimg.mboard.engine.Layout

internal class Tool(val caption: String, val name: String = caption, val weight: Float = 1f,
    val highlighted: Boolean = false, val icon: Int = 0, val tap: () -> Unit)

@SuppressLint("ViewConstructor")
internal class Keys(context: Context, private val prefs: Prefs, private val target: TouchTarget) :
    FrameLayout(context) {
    private val body = context.column()
    private val bar = context.row()
    private val alternatives = context.row()
    private val rows = context.column()
    private val header = FrameLayout(context)
    private val caps = mutableListOf<KeyCap>()
    private var tools: List<Tool> = emptyList()
    private var toolbarVersion = 0L
    private var toolColors: Palette? = null
    private var budget = 0
    private var style = -1
    private var current: Layout? = null
    var palette = context.colors
        private set
    var boardHeight = 0
        private set

    init {
        layoutDirection = LAYOUT_DIRECTION_LTR
        header.addView(bar, -1, -1)
        header.addView(alternatives, -1, -1)
        alternatives.visibility = GONE
        body.addView(header)
        body.addView(rows)
        addView(body)
    }

    fun cancelTouch() = caps.forEach { it.cancelTouch() }

    fun retire() {
        caps.forEach { it.retire() }
        toolbar(emptyList())
    }

    fun panel(view: View?, height: Int = boardHeight) {
        cancelTouch()
        if (childCount > 1) removeViewAt(1)
        body.visibility = if (view == null) VISIBLE else GONE
        if (view != null) addView(view, -1, height)
    }

    fun render(layout: Layout, force: Boolean = false, heightLimit: Int = 0) {
        if (!force && layout == current && budget == heightLimit) return
        val previous = current
        // Preserve the second pointer when a sentence capital is consumed.
        // Only normal Latin letter keys may be carried across a case change.
        if (!force && previous != null && !layout.my && !layout.numeric &&
            layout.layer == org.eimg.mboard.engine.Layer.LETTERS &&
            layout == previous.copy(shift = layout.shift) && budget == heightLimit &&
            caps.any { it.isPressed }) {
            val next = layout.rows().flatten()
            if (next.size == caps.size && caps.indices.all { i -> !caps[i].isPressed ||
                    next[i].label.singleOrNull()?.lowercaseChar()?.let { it in 'a'..'z' } == true }) {
                caps.indices.forEach { i -> caps[i].updateLetter(next[i]) }
                current = layout
                return
            }
        }
        budget = heightLimit
        cancelTouch()
        current = layout
        caps.forEach { it.retire() }
        caps.clear()
        rows.removeAllViews()
        val lines = layout.rows()
        val cfg = resources.configuration
        // Reserve the same total space across languages and punctuation pages.
        // Distribute rounding pixels instead of clipping the last row of emoji search.
        val targetRows = if (layout.numeric) lines.size else if (layout.numberRow) 6 else 5
        val size = Dimensions.forWindow(cfg.screenWidthDp, cfg.screenHeightDp, targetRows, prefs.taller)
        val fixed = context.dp(size.toolbar) + context.dp(4)
        val content = if (heightLimit > 0) (heightLimit - fixed).coerceAtLeast(lines.size)
            else context.dp(size.row) * targetRows
        val id = prefs.theme
        if (force || style != id) {
            style = id
            palette = BoardStyle.palette(style, context.night)
            setBackgroundColor(palette.base)
            if (tools.isNotEmpty()) toolbar(tools)
            if (style == BoardStyle.PHOTO) Photos.load(context) {
                if (it != null && style == BoardStyle.PHOTO) background = PhotoBackground(it, prefs.focus)
            }
        }
        header.layoutParams = LinearLayout.LayoutParams(-1, context.dp(size.toolbar))
        rows.setPadding(context.dp(2), 0, context.dp(2), context.dp(4))
        val font = size.font - if (layout.my && prefs.small) 3 else 0
        for ((index, line) in lines.withIndex()) {
            val strip = context.row()
            val height = content * (index + 1) / lines.size - content * index / lines.size
            rows.addView(strip, -1, height)
            for (key in line) {
                val cap = KeyCap(context, key, target, prefs, layout.field.sensitive, palette, font)
                caps += cap
                strip.weighted(cap, key.weight, height = -1)
            }
        }
        boardHeight = fixed + content
    }

    fun toolbar(tools: List<Tool>) {
        // Keep accessibility focus and avoid reinflating the idle strip for each keystroke.
        // Both recycled and fresh buttons look up the latest action by index.
        val same = toolColors == palette && this.tools.size == tools.size && tools.indices.all { i ->
            val a = this.tools[i]
            val b = tools[i]
            a.caption == b.caption && a.name == b.name && a.icon == b.icon &&
                a.weight == b.weight && a.highlighted == b.highlighted
        }
        this.tools = tools
        if (same) return
        toolColors = palette
        val token = ++toolbarVersion
        bar.removeAllViews()
        for ((index, tool) in tools.withIndex()) {
            val invoke = {
                val live = this.tools.getOrNull(index)
                if (token == toolbarVersion && live != null && live.name == tool.name && live.icon == tool.icon) live.tap()
            }
            if (tool.icon != 0) {
                bar.weighted(context.iconButton(tool.icon, tool.name, palette.ink, invoke), tool.weight, height = -1)
                continue
            }
            val button = Button(context).apply {
                isAllCaps = false
                contentDescription = tool.name
                text = tool.caption
                setTextColor(if (tool.highlighted) palette.accent else palette.ink)
                setAutoSizeTextTypeUniformWithConfiguration(10, 18, 1, TypedValue.COMPLEX_UNIT_DIP)
                minWidth = 0
                minHeight = 0
                maxLines = 1
                setPadding(context.dp(3), 0, context.dp(3), 0)
                gravity = Gravity.CENTER
                background = context.ripple(0, 12)
                stateListAnimator = null
                isSoundEffectsEnabled = false
                setOnClickListener { invoke() }
            }
            bar.weighted(button, tool.weight, height = -1)
        }
    }

    fun preview(choices: List<String>, index: Int) {
        alternatives.removeAllViews()
        alternatives.visibility = if (choices.isEmpty()) GONE else VISIBLE
        bar.visibility = if (choices.isEmpty()) VISIBLE else INVISIBLE
        choices.forEachIndexed { i, label ->
            val selected = i == index
            alternatives.weighted(context.label(keyFace(label), 18f,
                if (selected) palette.onAccent else palette.ink).apply {
                gravity = Gravity.CENTER
                setAutoSizeTextTypeUniformWithConfiguration(9, 20, 1, TypedValue.COMPLEX_UNIT_DIP)
                maxLines = 1
                if (selected) background = context.tile(palette.accent, 10)
            }, height = -1)
        }
    }
}
