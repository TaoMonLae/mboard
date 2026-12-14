package org.eimg.mboard.ui

import android.annotation.SuppressLint
import android.app.AlertDialog
import android.content.Context
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.SeekBar
import org.eimg.mboard.R
import kotlin.math.roundToInt

internal data class KeyboardSize(val height: Int = 100, val burmese: Int = 100, val english: Int = 100) {
    fun font(base: Int, my: Boolean) = (base * (if (my) burmese else english) / 100f).roundToInt()
}

/** Own the draft until Done. The IME draws its real keyboard underneath this strip. */
@SuppressLint("ViewConstructor")
internal class Resize(context: Context, initial: KeyboardSize, private val preview: (KeyboardSize, Int) -> Unit,
    finish: (KeyboardSize?) -> Unit) : LinearLayout(context) {
    private var draft = initial
    private var selected = 0
    private val labels = listOf("Height", "မြန်မာ", "English")
    private val minimum get() = if (selected == 0) 75 else 80
    private val slider = SeekBar(context)
    private val value = context.label("", 15f, context.colors.ink, true)
    private val tabs = labels.mapIndexed { index, name ->
        control(name) {
            selected = index
            refresh()
        }
    }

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
            tabs.forEach { weighted(it, gap = 2, height = -1) }
        }, 0, height = context.dp(38))
        item(context.row().apply {
            gravity = Gravity.CENTER_VERTICAL
            weighted(slider, height = -1)
            addView(value, context.dp(56), -2)
        }, 0, height = context.dp(40))
        item(context.row().apply {
            weighted(control("Cancel") { finish(null) }, height = -1)
            weighted(control("Reset") { draft = KeyboardSize(); refresh() }, gap = 4, height = -1)
            weighted(control("Done") { finish(draft) }.apply {
                background = context.ripple(context.colors.accent, 24)
                setTextColor(context.colors.onAccent)
            }, gap = 4, height = -1)
        }, 0, height = context.dp(38))
        slider.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onStartTrackingTouch(bar: SeekBar) = Unit
            override fun onStopTrackingTouch(bar: SeekBar) = Unit
            override fun onProgressChanged(bar: SeekBar, progress: Int, fromUser: Boolean) {
                if (!fromUser) return
                val percent = minimum + progress * 5
                draft = when (selected) {
                    0 -> draft.copy(height = percent)
                    1 -> draft.copy(burmese = percent)
                    else -> draft.copy(english = percent)
                }
                update(percent)
            }
        })
    }

    fun refresh() {
        tabs.forEachIndexed { i, tab ->
            tab.isSelected = i == selected
            tab.background = context.ripple(if (tab.isSelected) context.colors.accent else context.colors.soft, 24)
            tab.setTextColor(if (tab.isSelected) context.colors.onAccent else context.colors.accent)
        }
        val percent = listOf(draft.height, draft.burmese, draft.english)[selected]
        slider.max = (150 - minimum) / 5
        slider.progress = (percent - minimum) / 5
        update(percent)
    }

    private fun update(percent: Int) {
        value.text = context.getString(R.string.size_percent, percent)
        slider.contentDescription = labels[selected] + " " + value.text
        preview(draft, selected)
    }
}

internal fun Context.resizeDialog(prefs: Prefs, saved: () -> Unit) {
    val panel = column()
    val samples = row()
    val dialog = AlertDialog.Builder(this).setView(panel).create()
    panel.item(Resize(this, prefs.size, { draft, _ ->
        samples.removeAllViews()
        listOf("က", "ဋ္ဌ", "A", "b").forEachIndexed { i, key ->
            samples.weighted(label(key, draft.font(21, i < 2).toFloat()).apply {
                gravity = Gravity.CENTER
                background = tile(colors.card, 9)
            }, gap = 4, height = dp(56 * draft.height / 100))
        }
    }) { draft ->
        if (draft != null) {
            prefs.size = draft
            saved()
        }
        dialog.dismiss()
    }.apply { refresh() }, 0)
    samples.setPadding(dp(10), dp(6), dp(14), dp(12))
    panel.item(samples, 0)
    dialog.show()
}
