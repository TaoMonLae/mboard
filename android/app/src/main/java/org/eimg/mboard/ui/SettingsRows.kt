package org.eimg.mboard.ui

import android.content.Context
import android.graphics.drawable.GradientDrawable
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.text.style.RelativeSizeSpan
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.Switch
import org.eimg.mboard.R

/** One surface per group. Keep the whole width of each row tappable. */
internal fun LinearLayout.group(heading: String? = null, content: LinearLayout.() -> Unit) {
    val ctx = context
    if (heading != null) title(heading, 15f)
    item(ctx.column().apply {
        background = ctx.tile(ctx.colors.card, 16)
        clipToOutline = true
        showDividers = LinearLayout.SHOW_DIVIDER_MIDDLE
        dividerPadding = ctx.dp(16)
        dividerDrawable = GradientDrawable().apply {
            setColor(ctx.colors.line)
            setSize(1, 1)
        }
        content()
    }, if (heading == null) 14 else 6)
}

internal fun Context.settingSwitch(caption: String, checked: Boolean, save: (Boolean) -> Unit) =
    Switch(this).apply {
        text = caption
        setTextColor(colors.ink)
        textSize = 16f
        setLineSpacing(dp(3).toFloat(), 1f)
        setPaddingRelative(dp(16), dp(10), dp(16), dp(10))
        switchPadding = dp(12)
        minimumHeight = dp(54)
        background = ripple(0, 0)
        isChecked = checked
        isSaveEnabled = false
        setOnCheckedChangeListener { _, enabled -> save(enabled) }
    }

internal fun Context.settingText(caption: String, value: String?, valueColor: Int = colors.muted) = SpannableStringBuilder(caption).apply {
    if (!value.isNullOrBlank()) {
        append("\n")
        val start = length
        append(value)
        setSpan(ForegroundColorSpan(valueColor), start, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        setSpan(RelativeSizeSpan(0.88f), start, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
    }
}

internal enum class RowKind { PAGE, CHOICE, ACTION }

internal fun Context.settingRow(caption: String, value: String? = null, icon: Int = 0,
    kind: RowKind = RowKind.ACTION, tap: (View) -> Unit) = Button(this).apply {
    isAllCaps = false
    typeface = android.graphics.Typeface.DEFAULT
    text = settingText(caption, value, if (kind == RowKind.CHOICE) colors.accent else colors.muted)
    textSize = 16f
    setTextColor(if (kind == RowKind.ACTION) colors.accent else colors.ink)
    setLineSpacing(dp(2).toFloat(), 1f)
    gravity = Gravity.CENTER_VERTICAL or Gravity.START
    setPaddingRelative(dp(16), dp(10), dp(16), dp(10))
    minimumHeight = dp(54)
    background = ripple(0, 0)
    stateListAnimator = null
    val leading = if (icon == 0) null else getDrawable(icon)?.mutate()?.apply { setTint(colors.accent) }
    val trailing = when (kind) {
        RowKind.PAGE -> getDrawable(R.drawable.ic_chevron)?.mutate()?.apply { setTint(colors.muted) }
        RowKind.CHOICE -> getDrawable(R.drawable.ic_down)?.mutate()?.apply { setTint(colors.accent) }
        RowKind.ACTION -> null
    }
    setCompoundDrawablesRelativeWithIntrinsicBounds(leading, null, trailing, null)
    compoundDrawablePadding = dp(12)
    setOnClickListener(tap)
}
