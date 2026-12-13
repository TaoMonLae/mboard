package org.eimg.mboard.ui

import android.annotation.SuppressLint
import android.content.Context
import android.view.View
import android.widget.LinearLayout
import android.widget.ScrollView
import org.eimg.mboard.R

/** Keep the exit and actions reachable while long previews scroll independently. */
@SuppressLint("ViewConstructor")
internal class Tray(context: Context, title: String, close: () -> Unit) : LinearLayout(context) {
    private var live = true
    fun dispose() { live = false }
    val body = context.column()
    val buttons = context.row()
    val heading = context.label(title, 17f, context.colors.ink, true)
    init {
        orientation = VERTICAL
        setBackgroundColor(context.colors.base)
        setPadding(context.dp(12), 0, context.dp(12), context.dp(6))
        item(context.row().apply {
            weighted(heading)
            addView(context.iconButton(R.drawable.ic_close, "Close panel") { if (live) close() }, context.dp(48), -1)
        }, 0, height = context.dp(46))
        addView(ScrollView(context).apply { addView(body) }, LayoutParams(-1, 0, 1f))
        item(buttons, 4)
    }
    fun message(text: String) {
        body.removeAllViews()
        body.item(context.label(text, 18f).apply {
            accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
        }, 2)
    }

    fun option(icon: Int, title: String, action: () -> Unit) {
        val button = context.row().apply {
            background = context.ripple(context.colors.card)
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
        body.item(button, 4)
    }

    fun button(value: String, primary: Boolean = false, tap: () -> Unit) {
        buttons.weighted(context.action(value, primary) { if (live) tap() }, gap = if (buttons.childCount == 0) 0 else 8)
    }
}
