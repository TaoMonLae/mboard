package org.eimg.mboard.ui

import android.annotation.SuppressLint
import android.app.AlertDialog
import android.content.Context
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.SeekBar
import org.eimg.mboard.R
import org.eimg.mboard.engine.Dimensions

/** One setting per preview. Reset and Done leave the other two settings alone. */
internal enum class Adjustment(val title: String, val caption: String, val my: Boolean?) {
    HEIGHT("Keyboard height", "Height", null),
    BURMESE("Burmese key label size", "မြန်မာ", true),
    ENGLISH("English key label size", "English", false);

    fun read(prefs: Prefs) = if (my == null) prefs.heightPercent else prefs.labelPercent(my)

    // Settings may be in a dialog or in landscape. Model a normal portrait
    // layout here. The IME supplies its measured key dimensions instead.
    fun portraitLimit(context: Context, prefs: Prefs): Int = with(context) {
        val language = my ?: return 150
        val cfg = resources.configuration
        val width = minOf(cfg.screenWidthDp, cfg.screenHeightDp)
        val height = maxOf(cfg.screenWidthDp, cfg.screenHeightDp)
        val rows = if (prefs.numbers) 6 else 5
        val size = Dimensions.forWindow(width, height, rows, prefs.heightPercent)
        val keyWidth = (dp(width.coerceAtMost(Dimensions.MAX_TABLET_WIDTH)) - 2 * dp(2)) / 10
        val content = if (Dimensions.tablet(width, height)) dp(size.row * rows) else dp(size.row) * rows
        val letters = LetterRows(this, language, prefs.numbers)
        val keyHeight = (content - letters.bottomHeight(content)) / letters.count
        labelLimit(language, size, keyWidth, keyHeight, prefs.hints, letters.spacing.vertical)
    }

    fun save(prefs: Prefs, value: Int) {
        if (my == null) prefs.heightPercent = value else prefs.setLabelPercent(my, value)
    }

    companion object {
        fun labels(my: Boolean) = if (my) BURMESE else ENGLISH
    }
}

@SuppressLint("ViewConstructor")
internal class Resize(context: Context, val setting: Adjustment, initial: Int, limit: Int,
    private val preview: (Int) -> Unit,
    finish: (Int?) -> Unit) : LinearLayout(context) {
    private var draft = initial
    private val slider = SeekBar(context)
    private val value = context.label("", 15f, context.colors.ink, true)

    private fun control(name: String, tap: () -> Unit) = context.action(name, false, tap).apply {
        setPadding(0, 0, 0, 0)
        minHeight = 0
        minimumHeight = 0
        // Single-line scrolling can center the caption outside a newly
        // measured button. Keep it within the actual track width instead.
        maxLines = 1
        ellipsize = android.text.TextUtils.TruncateAt.END
        textSize = 14f
    }

    init {
        orientation = VERTICAL
        setBackgroundColor(context.colors.base)
        setPadding(context.dp(8), 0, context.dp(8), context.dp(8))
        item(context.row().apply {
            gravity = Gravity.CENTER_VERTICAL
            addView(context.label(setting.caption, 15f, context.colors.ink, true).apply {
                setPaddingRelative(context.dp(8), 0, 0, 0)
            })
            weighted(slider, height = -1)
            addView(value, context.dp(56), -2)
        }, 0, height = context.dp(36))
        item(context.row().apply {
            weighted(control("Cancel") { finish(null) }, height = -1)
            weighted(control("Reset") { draft = 100; refresh() }, gap = 4, height = -1)
            weighted(control("Done") { finish(draft) }.apply {
                background = context.ripple(context.colors.accent, 24)
                setTextColor(context.colors.onAccent)
            }, gap = 4, height = -1)
        }, 0, height = context.dp(40))
        updateLimit(limit)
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

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        if (context.tabletWindow) {
            val inset = maxOf(context.dp(8), (MeasureSpec.getSize(widthMeasureSpec) - context.dp(720)) / 2)
            setPadding(inset, paddingTop, inset, paddingBottom)
        }
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)
    }

    fun updateLimit(limit: Int) {
        slider.max = (limit - 75) / 5
        slider.isEnabled = slider.max > 0
        display()
    }

    private fun display() {
        // Opening a short keyboard and tapping Done must preserve a larger preference.
        slider.progress = (draft - 75) / 5
        value.text = context.getString(R.string.size_percent, 75 + slider.progress * 5)
        slider.contentDescription = setting.title + " " + value.text
    }

    fun refresh() {
        display()
        preview(minOf(draft, 75 + slider.max * 5))
    }
}

internal fun Context.resizeDialog(prefs: Prefs, setting: Adjustment, saved: () -> Unit) {
    val panel = column().apply {
        setBackgroundColor(colors.base)
        setPadding(0, dp(6), 0, 0)
    }
    val samples = row()
    val dialog = AlertDialog.Builder(this).setView(panel).create()
    panel.item(Resize(this, setting, setting.read(prefs), setting.portraitLimit(this, prefs), { draft ->
        val height = if (setting == Adjustment.HEIGHT) draft else prefs.heightPercent
        samples.removeAllViews()
        val keys = when (setting) {
            Adjustment.HEIGHT -> listOf("က", "ဋ္ဌ", "A", "b")
            Adjustment.BURMESE -> listOf("က", "မ", "ဋ္ဌ", "၂")
            Adjustment.ENGLISH -> listOf("A", "b", "g", "2")
        }
        for (key in keys) {
            val my = key.first() in 'က'..'႟'
            val percent = if (setting.my == my) draft else prefs.labelPercent(my)
            samples.weighted(label(key).apply {
                setSingleLine()
                includeFontPadding = false
                setAutoSizeTextTypeUniformWithConfiguration(10, (21 * percent + 50) / 100, 1,
                    android.util.TypedValue.COMPLEX_UNIT_DIP)
                gravity = Gravity.CENTER
                background = tile(colors.card, 9)
            }, gap = 5, height = dp(56 * height / 100))
        }
    }) { draft ->
        if (draft != null) {
            setting.save(prefs, draft)
            saved()
        }
        dialog.dismiss()
    }.apply { refresh() }, 0)
    samples.setPadding(dp(10), dp(6), dp(14), dp(12))
    panel.item(samples, 0)
    dialog.show()
}
