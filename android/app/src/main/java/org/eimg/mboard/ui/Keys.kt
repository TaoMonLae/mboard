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
    val highlighted: Boolean = false, val tap: () -> Unit)

@SuppressLint("ViewConstructor")
internal class Keys(context: Context, private val prefs: Prefs, private val target: TouchTarget) :
    FrameLayout(context) {
    private val body = context.column()
    private val bar = context.row()
    private val alternatives = context.row()
    private val rows = context.column()
    private val header = FrameLayout(context)
    private val caps = mutableListOf<KeyCap>()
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

    fun render(layout: Layout, force: Boolean = false) {
        if (!force && layout == current) return
        cancelTouch()
        current = layout
        caps.clear()
        rows.removeAllViews()
        val lines = layout.rows()
        val cfg = resources.configuration
        val size = Dimensions.forWindow(cfg.screenWidthDp, cfg.screenHeightDp, lines.size, prefs.taller)
        val background = if (context.night) 0xff101d1b.toInt() else 0xffdde8e5.toInt()
        setBackgroundColor(background)
        header.layoutParams = LinearLayout.LayoutParams(-1, context.dp(size.toolbar))
        rows.setPadding(context.dp(2), 0, context.dp(2), context.dp(4))
        val font = size.font - if (layout.my && prefs.small) 3 else 0
        for (line in lines) {
            val strip = context.row()
            rows.addView(strip, -1, context.dp(size.row))
            for (key in line) {
                val cap = KeyCap(context, key, target, prefs, layout.field.sensitive, palette, font)
                caps += cap
                strip.weighted(cap, key.weight, height = -1)
            }
        }
        boardHeight = context.dp(size.toolbar) + context.dp(size.row) * lines.size + context.dp(4)
    }

    fun toolbar(tools: List<Tool>) {
        bar.removeAllViews()
        for (tool in tools) {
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
                setOnClickListener { tool.tap() }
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
            alternatives.weighted(context.label(label, 18f,
                if (selected) palette.onAccent else palette.ink).apply {
                gravity = Gravity.CENTER
                setAutoSizeTextTypeUniformWithConfiguration(9, 20, 1, TypedValue.COMPLEX_UNIT_DIP)
                maxLines = 1
                if (selected) background = context.tile(palette.accent, 10)
            }, height = -1)
        }
    }
}
