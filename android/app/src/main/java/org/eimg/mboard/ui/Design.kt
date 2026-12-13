package org.eimg.mboard.ui

import android.app.Activity
import android.content.Context
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.view.Gravity
import android.view.View
import android.view.WindowInsets
import android.widget.*

internal fun Context.dp(n: Int) = (resources.displayMetrics.density * n + 0.5f).toInt()
internal fun Context.tile(color: Int, radius: Int = 14) = GradientDrawable().apply {
    setColor(color)
    cornerRadius = dp(radius).toFloat()
}

internal fun Context.ripple(fill: Int, radius: Int = 14) =
    RippleDrawable(ColorStateList.valueOf(0x4428aa94), tile(fill, radius), null)

internal data class Palette(
    val base: Int, val card: Int, val ink: Int, val muted: Int, val accent: Int,
    val onAccent: Int, val soft: Int, val line: Int
)

internal val light = Palette(0xfff4f7f5.toInt(), -1, 0xff112d28.toInt(), 0xff49665e.toInt(),
    0xff006653.toInt(), -1, 0xffd5f0e7.toInt(), 0xffd2e1dc.toInt())
internal val dark = Palette(0xff0f1a19.toInt(), 0xff1e2c2b.toInt(), 0xffedf7f4.toInt(),
    0xffadc6bd.toInt(), 0xff7ce4c2.toInt(), 0xff00382b.toInt(), 0xff22483f.toInt(), 0xff39504c.toInt())
internal val Context.night get() = resources.configuration.uiMode and
    Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
internal val Context.colors get() = if (night) dark else light

internal fun Activity.edgeInsets(target: View) {
    if (android.os.Build.VERSION.SDK_INT >= 35) target.setOnApplyWindowInsetsListener { v, insets ->
        val bars = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.ime() or
            WindowInsets.Type.displayCutout())
        v.setPadding(bars.left, bars.top, bars.right, bars.bottom)
        insets
    }
}

internal fun Context.column() = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
internal fun Context.row() = LinearLayout(this).apply {
    orientation = LinearLayout.HORIZONTAL
    gravity = Gravity.CENTER_VERTICAL
}

internal fun Context.label(value: CharSequence, size: Float = 16f, color: Int = colors.ink,
    bold: Boolean = false) = TextView(this).apply {
    text = value
    textSize = size
    setTextColor(color)
    if (bold) setTypeface(typeface, Typeface.BOLD)
    setLineSpacing(dp(3).toFloat(), 1f)
}

internal fun Context.action(value: String, primary: Boolean = false, tap: () -> Unit) =
    Button(this).apply {
        isAllCaps = false
        text = value
        textSize = 15f
        minimumHeight = dp(50)
        minWidth = 0
        setPadding(dp(12), dp(10), dp(12), dp(10))
        setTextColor(if (primary) colors.onAccent else colors.accent)
        background = ripple(if (primary) colors.accent else colors.soft)
        stateListAnimator = null
        setOnClickListener { tap() }
    }

internal fun LinearLayout.item(view: View, top: Int = 8, width: Int = -1, height: Int = -2) {
    addView(view, LinearLayout.LayoutParams(width, height).apply { topMargin = context.dp(top) })
}

internal fun LinearLayout.title(value: String, size: Float = 20f) {
    item(context.label(value, size, context.colors.ink, true).apply { isAccessibilityHeadingCompat() }, 18)
}

private fun View.isAccessibilityHeadingCompat() {
    if (android.os.Build.VERSION.SDK_INT >= 28) isAccessibilityHeading = true
}

internal fun LinearLayout.note(value: String) {
    item(context.label(value, 15f, context.colors.muted))
}

internal fun LinearLayout.weighted(view: View, width: Float = 1f, gap: Int = 0, height: Int = -2) {
    addView(view, LinearLayout.LayoutParams(0, height, width).apply { marginStart = context.dp(gap) })
}

/** A centered, scrollable, keyboard-resizing native screen. */
internal fun Activity.page(heading: String, back: () -> Unit = { finish() },
    content: LinearLayout.() -> Unit): LinearLayout {
    val outer = column()
    outer.setBackgroundColor(colors.base)
    edgeInsets(outer)
    val top = row().apply {
        setPadding(dp(12), dp(6), dp(16), dp(6))
        addView(action("‹", tap = back).apply {
            textSize = 24f
            contentDescription = "Back"
        }, dp(48), dp(48))
        weighted(label(heading, 21f, colors.ink, true), gap = 14)
    }
    outer.item(top, 0)
    val body = column().apply {
        setPadding(dp(20), dp(4), dp(20), dp(36))
        isFocusableInTouchMode = true
    }
    val scroll = ScrollView(this).apply {
        addView(body, FrameLayout.LayoutParams(minOf(dp(640), resources.displayMetrics.widthPixels),
            -2, Gravity.CENTER_HORIZONTAL))
    }
    outer.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
    setContentView(outer)
    body.content()
    return body
}

internal fun Context.iconButton(icon: Int, name: String, color: Int = colors.accent, tap: () -> Unit) =
    ImageButton(this).apply {
        setImageResource(icon)
        setColorFilter(color)
        contentDescription = name
        background = ripple(0, 18)
        setPadding(dp(9), dp(9), dp(9), dp(9))
        scaleType = ImageView.ScaleType.CENTER_INSIDE
        isSoundEffectsEnabled = false
        setOnClickListener { tap() }
    }

internal fun Context.link(icon: Int, heading: String, subtitle: String, tap: () -> Unit) = row().apply {
    background = ripple(colors.card, 16)
    setPadding(dp(14), dp(14), dp(12), dp(14))
    addView(ImageView(context).apply {
        setImageResource(icon)
        setColorFilter(colors.accent)
        setPadding(dp(9), dp(9), dp(9), dp(9))
        background = tile(colors.soft, 12)
    }, dp(42), dp(42))
    weighted(column().apply {
        addView(label(heading, 16f, colors.ink, true))
        addView(label(subtitle, 14f, colors.muted))
    }, gap = 12)
    addView(ImageView(context).apply {
        setImageResource(org.eimg.mboard.R.drawable.ic_chevron)
        setColorFilter(colors.muted)
    }, dp(20), dp(20))
    setOnClickListener { tap() }
}
