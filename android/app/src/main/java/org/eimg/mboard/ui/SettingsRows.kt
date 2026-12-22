package org.eimg.mboard.ui

import android.content.Context
import android.graphics.drawable.StateListDrawable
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

internal fun Context.groupHeading(text: String, size: Float = 15f, color: Int = colors.accent) =
    label(text, size, color, true).apply {
        setPaddingRelative(dp(12), 0, dp(12), 0)
        if (android.os.Build.VERSION.SDK_INT >= 28) isAccessibilityHeading = true
    }

/** One surface per group. Keep the whole width of each row tappable. */
internal fun LinearLayout.group(heading: String? = null, headingSize: Float = 15f,
    content: LinearLayout.() -> Unit) {
    val ctx = context
    if (heading != null) item(ctx.groupHeading(heading, headingSize), 22)
    item(ctx.column().apply {
        background = ctx.tile(ctx.colors.card, 22)
        clipToOutline = true
        showDividers = LinearLayout.SHOW_DIVIDER_MIDDLE
        dividerPadding = 0
        dividerDrawable = GradientDrawable().apply {
            setColor(ctx.colors.base)
            setSize(1, ctx.dp(2))
        }
        content()
    }, if (heading == null) 14 else 6)
}

internal fun Context.settingSwitch(caption: CharSequence, checked: Boolean, save: (Boolean) -> Unit) =
    Switch(this).apply {
        text = caption
        setTextColor(colors.ink)
        textSize = 16f
        setLineSpacing(dp(3).toFloat(), 1f)
        setPaddingRelative(dp(16), dp(10), dp(16), dp(10))
        switchPadding = dp(12)
        val on = intArrayOf(android.R.attr.state_checked)
        val off = intArrayOf()
        trackTintList = null
        thumbTintList = null
        trackDrawable = StateListDrawable().apply {
            addState(on, tile(colors.accent, 16).apply { setSize(dp(52), dp(32)) })
            addState(off, tile(colors.base, 16).apply {
                setSize(dp(52), dp(32))
                setStroke(dp(2), context.colors.muted)
            })
        }
        // A framework Switch normally stretches its thumb to the full track height.
        // Draw the circle inside its travel area and leave a rim on both ends.
        thumbDrawable = object : GradientDrawable() {
            private val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
            init { setSize(dp(26), dp(32)) }
            override fun draw(canvas: android.graphics.Canvas) {
                paint.color = if (isChecked) context.colors.onAccent else context.colors.muted
                val cx = if (isChecked) bounds.right - dp(16) else bounds.left + dp(16)
                canvas.drawCircle(cx.toFloat(), bounds.exactCenterY(), dp(if (isChecked) 12 else 8).toFloat(), paint)
            }
        }
        switchMinWidth = dp(52)
        splitTrack = false
        minimumHeight = dp(60)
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
    letterSpacing = 0f
    text = settingText(caption, value, if (kind == RowKind.CHOICE) colors.accent else colors.muted)
    textSize = 16f
    setTextColor(if (kind == RowKind.ACTION) colors.accent else colors.ink)
    setLineSpacing(dp(2).toFloat(), 1f)
    gravity = Gravity.CENTER_VERTICAL or Gravity.START
    setPaddingRelative(dp(16), dp(10), dp(16), dp(10))
    minimumHeight = dp(60)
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
