package org.eimg.mboard.ui

import android.annotation.SuppressLint
import android.content.Context
import android.view.View
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.ImageView
import android.widget.ProgressBar
import android.widget.TextView
import android.view.Gravity
import android.text.TextUtils
import org.eimg.mboard.R

/** Keep the exit and actions reachable while long previews scroll independently. */
@SuppressLint("ViewConstructor")
internal class Tray(context: Context, title: String, private val close: () -> Unit) : LinearLayout(context) {
    private var live = true
    fun dispose() { live = false }
    val header = context.row()
    val body = context.column()
    val buttons = context.row()
    val heading = context.label(title, 17f, context.colors.ink, true)
    init {
        orientation = VERTICAL
        setBackgroundColor(context.colors.base)
        setPadding(context.dp(12), 0, context.dp(12), context.dp(6))
        item(header.apply {
            if (title == "MBoard") {
                addView(ImageView(context).apply {
                    setImageResource(R.drawable.mboard_mark)
                    background = context.tile(context.colors.base, 7)
                    clipToOutline = true
                }, context.dp(28), context.dp(28))
            }
            weighted(heading, gap = if (title == "MBoard") 10 else 0)
            addView(context.iconButton(R.drawable.ic_close, "Close panel") { if (live) close() }, context.dp(48), -1)
        }, 0, height = context.dp(48))
        addView(ScrollView(context).apply { addView(body) }, LayoutParams(-1, 0, 1f))
        item(buttons, 4)
    }
    // Keep the same cancel target under the user's finger as progress reports arrive.
    private var progress: TextView? = null
    fun updateProgress(text: String): View {
        val current = progress
        if (current != null) {
            current.text = text
            return current.parent as View
        }
        return strip(text, close)
    }

    /** Share review actions between the compact strip and its expanded, scrollable view. */
    fun strip(text: String, cancel: () -> Unit, expand: (() -> Unit)? = null,
        insert: (() -> Unit)? = null) = context.row().apply {
        background = context.tile(context.colors.card, 12)
        addView(context.iconButton(R.drawable.ic_close, "Cancel") {
            if (live) cancel()
        }, context.dp(46), -1)
        if (insert == null) addView(ProgressBar(context), context.dp(24), context.dp(24))
        weighted(context.label(text, 16f).apply {
            gravity = Gravity.CENTER
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
            if (insert == null) progress = this
            if (expand != null) {
                contentDescription = "Review dictation, $text"
                background = context.ripple(0)
                setOnClickListener { if (live) expand() }
            }
        }, gap = 6, height = -1)
        if (insert != null) addView(context.action("Insert", true) { if (live) insert() }.apply {
            minHeight = 0
            setPadding(0, 0, 0, 0)
        }, context.dp(76), -1)
    }

    fun message(text: String) {
        body.removeAllViews()
        body.item(context.label(text, 18f).apply {
            accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
        }, 2)
    }

    fun option(icon: Int, title: String, action: () -> Unit) {
        val button = context.row().apply {
            background = context.ripple(0)
            minimumHeight = context.dp(48)
            contentDescription = title
            addView(context.iconButton(icon, title, context.colors.accent) {}.apply {
                isClickable = false
                isFocusable = false
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            }, context.dp(44), context.dp(44))
            weighted(context.label(title, 16f))
            setOnClickListener { if (live) action() }
        }
        body.item(button, 0)
    }

    fun paletteOption(id: Int, selected: Boolean, choose: () -> Unit) {
        val palette = BoardStyle.palette(id, context.night)
        body.item(context.row().apply {
            background = context.ripple(if (selected) context.colors.soft else 0)
            minimumHeight = context.dp(48)
            setPadding(context.dp(12), 0, context.dp(12), 0)
            isSelected = selected
            contentDescription = BoardStyle.names[id]
            addView(View(context).apply {
                background = context.tile(palette.base, 16).apply { setStroke(context.dp(5), palette.accent) }
            }, context.dp(28), context.dp(28))
            weighted(context.label(BoardStyle.names[id], 16f, context.colors.ink, selected), gap = 12)
            if (selected) addView(context.label("✓", 18f, context.colors.accent))
            setOnClickListener { if (live) choose() }
        }, 0)
    }

    fun toggle(title: String, checked: Boolean, update: (Boolean) -> Unit) {
        body.item(Switch(context).apply {
            text = title
            setTextColor(context.colors.ink)
            textSize = 16f
            minimumHeight = context.dp(48)
            setPadding(context.dp(12), 0, context.dp(12), 0)
            switchPadding = context.dp(8)
            isChecked = checked
            setOnCheckedChangeListener { _, enabled -> if (live) update(enabled) }
        }, 0)
    }

    fun button(value: String, primary: Boolean = false, tap: () -> Unit) {
        buttons.weighted(context.action(value, primary) { if (live) tap() }, gap = if (buttons.childCount == 0) 0 else 8)
    }
}
