package org.eimg.mboard.ui

import android.annotation.SuppressLint
import android.app.AlertDialog
import android.content.Context
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.SeekBar
import org.eimg.mboard.R

/** Own the height draft until Done. Keep the current layout and text sizing. */
@SuppressLint("ViewConstructor")
internal class Resize(context: Context, initial: Int, private val preview: (Int) -> Unit,
    finish: (Int?) -> Unit) : LinearLayout(context) {
    private var draft = initial
    private val slider = SeekBar(context)
    private val value = context.label("", 15f, context.colors.ink, true)

    private fun control(name: String, tap: () -> Unit) = context.action(name, false, tap).apply {
        setPadding(0, 0, 0, 0)
        minHeight = 0
        minimumHeight = 0
        setSingleLine()
        textSize = 14f
    }

    init {
        orientation = VERTICAL
        setBackgroundColor(context.colors.base)
        setPadding(context.dp(8), context.dp(4), context.dp(8), context.dp(4))
        item(context.row().apply {
            gravity = Gravity.CENTER_VERTICAL
            addView(context.label("Height", 15f, context.colors.ink, true).apply {
                setPaddingRelative(context.dp(8), 0, 0, 0)
            })
            weighted(slider, height = -1)
            addView(value, context.dp(56), -2)
        }, 0, height = context.dp(44))
        item(context.row().apply {
            weighted(control("Cancel") { finish(null) }, height = -1)
            weighted(control("Reset") { draft = 100; refresh() }, gap = 4, height = -1)
            weighted(control("Done") { finish(draft) }.apply {
                background = context.ripple(context.colors.accent, 24)
                setTextColor(context.colors.onAccent)
            }, gap = 4, height = -1)
        }, 0, height = context.dp(40))
        slider.max = 15
        slider.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onStartTrackingTouch(bar: SeekBar) = Unit
            override fun onStopTrackingTouch(bar: SeekBar) = Unit
            override fun onProgressChanged(bar: SeekBar, progress: Int, fromUser: Boolean) {
                if (!fromUser) return
                draft = 75 + progress * 5
                refresh()
            }
        })
    }

    fun refresh() {
        slider.progress = (draft - 75) / 5
        value.text = context.getString(R.string.size_percent, draft)
        slider.contentDescription = "Keyboard height " + value.text
        preview(draft)
    }
}

internal fun Context.resizeDialog(prefs: Prefs, saved: () -> Unit) {
    val panel = column()
    val samples = row()
    val dialog = AlertDialog.Builder(this).setView(panel).create()
    panel.item(Resize(this, prefs.heightPercent, { height ->
        samples.removeAllViews()
        listOf("က", "ဋ္ဌ", "A", "b").forEachIndexed { i, key ->
            samples.weighted(label(key, if (i < 2 && prefs.small) 18f else 21f).apply {
                gravity = Gravity.CENTER
                background = tile(colors.card, 9)
            }, gap = 4, height = dp(56 * height / 100))
        }
    }) { draft ->
        if (draft != null) {
            prefs.heightPercent = draft
            saved()
        }
        dialog.dismiss()
    }.apply { refresh() }, 0)
    samples.setPadding(dp(10), dp(6), dp(14), dp(12))
    panel.item(samples, 0)
    dialog.show()
}
