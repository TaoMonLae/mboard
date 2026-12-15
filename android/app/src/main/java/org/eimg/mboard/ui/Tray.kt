package org.eimg.mboard.ui

import android.annotation.SuppressLint
import android.content.Context
import android.view.View
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.ImageView
import org.eimg.mboard.R

/** Keep the exit and actions reachable while long previews scroll independently. */
@SuppressLint("ViewConstructor")
internal open class Tray(context: Context, title: String, private val close: () -> Unit) : LinearLayout(context) {
    protected var live = true
        private set
    fun dispose() { live = false }
    val header = context.row()
    val body = context.column()
    val scroll = ScrollView(context).apply { addView(body) }
    val buttons = context.row()
    open fun tapFeedback() = Unit
    protected val closeButton = context.iconButton(R.drawable.ic_close, "Close panel") {
        if (live) {
            tapFeedback()
            close()
        }
    }
    val heading = context.label(title, 17f, context.colors.ink, true)
    init {
        orientation = VERTICAL
        setBackgroundColor(context.colors.base)
        setPadding(context.dp(12), 0, context.dp(12), context.dp(6))
        item(header.apply {
            if (title == "MBoard") {
                addView(ImageView(context).apply {
                    setImageResource(R.drawable.mboard_mask)
                    setColorFilter(context.colors.ink)
                    importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
                }, context.dp(36), context.dp(36))
            }
            weighted(heading, gap = if (title == "MBoard") 4 else 0)
            addView(closeButton, context.dp(48), -1)
        }, 0, height = context.dp(48))
        addView(scroll, LayoutParams(-1, 0, 1f))
        item(buttons, 4)
    }

    fun message(text: String) {
        body.removeAllViews()
        body.item(context.label(text, 18f).apply {
            accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
        }, 2)
    }

    fun option(icon: Int, title: String, subtitle: String? = null, action: () -> Unit) {
        val button = context.row().apply {
            background = context.ripple(context.colors.card, 16)
            minimumHeight = context.dp(48)
            contentDescription = title
            addView(context.iconButton(icon, title, context.colors.accent) {}.apply {
                isClickable = false
                isFocusable = false
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            }, context.dp(44), context.dp(44))
            if (subtitle == null) weighted(context.label(title, 16f))
            else weighted(context.column().apply {
                setPadding(0, context.dp(6), context.dp(12), context.dp(6))
                item(context.label(title, 16f), 0)
                item(context.label(subtitle, 13f, context.colors.muted), 0)
            })
            setOnClickListener { if (live) action() }
        }
        body.item(button, 3)
    }

    fun paletteOption(id: Int, selected: Boolean, choose: () -> Unit) {
        val palette = BoardStyle.palette(id, context)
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
        body.item(context.settingSwitch(title, checked) { if (live) update(it) }.apply {
            minimumHeight = context.dp(48)
        }, 0)
    }

    fun button(value: String, primary: Boolean = false, tap: () -> Unit) {
        buttons.weighted(context.action(value, primary) {
            if (live) {
                tapFeedback()
                tap()
            }
        }, gap = if (buttons.childCount == 0) 0 else 8)
    }
}
