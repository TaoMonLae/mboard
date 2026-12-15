package org.eimg.mboard.ui

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.ProgressBar
import android.widget.TextView
import org.eimg.mboard.R
import org.eimg.mboard.engine.Dimensions
import org.eimg.mboard.translation.Translation

/** The header and draft actions stay in place while the passage scrolls. */
@SuppressLint("ViewConstructor")
internal class TranslationPanel(context: Context, title: String, close: () -> Unit) : Tray(context, title, close) {
    private val prefs = Prefs(context)
    private val copy = context.iconButton(R.drawable.ic_copy, context.getString(R.string.copy_translation)) {}
    private val restoreCopy = Runnable {
        copy.setImageResource(R.drawable.ic_copy)
        copy.contentDescription = context.getString(R.string.copy_translation)
    }
    private var progress: TextView? = null
    private var expanded = false
    private var newPassage: TextView? = null

    init {
        // TextView centers its bottom drawable. Wrap the language label so
        // the translation credit stays under it even on a tablet.
        val slot = context.row()
        header.removeView(heading)
        header.addView(slot, 0, LayoutParams(0, -1, 1f))
        slot.addView(heading, -2, -1)
        header.addView(copy, header.indexOfChild(closeButton), LayoutParams(context.dp(48), -1))
        copy.accessibilityLiveRegion = ACCESSIBILITY_LIVE_REGION_POLITE
        copy.visibility = INVISIBLE
        heading.apply {
            gravity = Gravity.START or Gravity.CENTER_VERTICAL
            includeFontPadding = false
            compoundDrawablePadding = context.dp(1)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            setAutoSizeTextTypeUniformWithConfiguration(13, 17, 1, TypedValue.COMPLEX_UNIT_SP)
            minimumWidth = context.dp(48)
        }
        scroll.isFillViewport = true
        body.gravity = Gravity.CENTER
        body.setPadding(context.dp(6), context.dp(8), context.dp(6), context.dp(8))
        setPadding(context.dp(12), 0, context.dp(12), context.dp(8))
    }

    override fun tapFeedback() {
        prefs.hapticEffect(false)?.let { performHapticFeedback(it) }
    }

    private fun clearConfirmation() {
        copy.removeCallbacks(restoreCopy)
        restoreCopy.run()
    }

    override fun onDetachedFromWindow() {
        clearConfirmation()
        super.onDetachedFromWindow()
    }

    fun reset() {
        newPassage = null
        copy.visibility = INVISIBLE
        clearConfirmation()
        copy.setOnClickListener(null)
        heading.setOnClickListener(null)
        heading.setCompoundDrawables(null, null, null, null)
        heading.background = null
        heading.isClickable = false
        heading.contentDescription = null
        buttons.removeAllViews()
        body.removeAllViews()
        scroll.scrollTo(0, 0)
        progress = null
    }

    private fun original(source: String) {
        body.item(View(context).apply { setBackgroundColor(context.colors.line) }, 14, height = 1)
        body.item(context.label(source, 15f, context.colors.muted).apply {
            textAlignment = TEXT_ALIGNMENT_TEXT_START
        }, 10)
    }

    fun pending(message: String, source: String?) {
        progress?.let { it.text = message; return }
        body.removeAllViews()
        val spinner = ProgressBar(context, null, android.R.attr.progressBarStyleSmall)
        val label = context.label(message, 16f).apply {
            gravity = Gravity.CENTER
            accessibilityLiveRegion = ACCESSIBILITY_LIVE_REGION_POLITE
        }
        progress = label
        if (source == null) {
            body.item(spinner, 0, context.dp(24), context.dp(24))
            body.item(label)
        } else {
            body.item(context.row().apply {
                gravity = Gravity.CENTER
                addView(spinner, context.dp(22), context.dp(22))
                addView(label, LayoutParams(-2, -2).apply { marginStart = context.dp(8) })
            }, 0)
            original(source)
        }
    }

    fun notice(text: String, source: String? = null) {
        progress = null
        body.removeAllViews()
        body.item(context.label(text, 16f).apply {
            gravity = Gravity.CENTER
            accessibilityLiveRegion = ACCESSIBILITY_LIVE_REGION_POLITE
        }, 0)
        if (source != null) original(source)
    }

    fun result(review: Translation, reader: Boolean, source: String?, attribution: Boolean, onCopy: () -> Boolean) {
        progress = null
        body.removeAllViews()
        scroll.scrollTo(0, 0)
        val passage = context.label(review.text, 17f).apply {
            accessibilityLiveRegion = ACCESSIBILITY_LIVE_REGION_POLITE
            textAlignment = if (reader || '\n' in review.text) TEXT_ALIGNMENT_TEXT_START else TEXT_ALIGNMENT_CENTER
            setLineSpacing(context.dp(5).toFloat(), 1f)
        }
        body.item(passage, 0)
        // Keep the credit adjacent to the result without splitting the two passages.
        heading.setCompoundDrawables(null, null, null, if (attribution) context.translationBadge() else null)
        if (attribution) heading.contentDescription = "${heading.contentDescription}, translated by Google"
        if (review.uncertain || review.retried) body.note(review.explanation())
        if (source != null) original(source)
        clearConfirmation()
        copy.visibility = VISIBLE
        copy.setOnClickListener {
            copy.removeCallbacks(restoreCopy)
            if (onCopy()) {
                tapFeedback()
                copy.setImageResource(R.drawable.ic_check)
                copy.contentDescription = context.getString(R.string.translation_copied)
                copy.postDelayed(restoreCopy, COPY_CONFIRMATION_MS)
            } else restoreCopy.run()
        }
        newPassage = passage
    }

    // Measure the compact text in the same pass. The scroll viewport may keep the
    // same bounds when its content shrinks, so a second layout callback can be missed.
    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)
        val passage = newPassage ?: return
        if (scroll.measuredWidth == 0 || scroll.measuredHeight == 0) return
        newPassage = null
        val overflow = body.measuredHeight > scroll.measuredHeight
        val alignStart = passage.lineCount > 2 && passage.textAlignment == TEXT_ALIGNMENT_CENTER
        if (alignStart) passage.textAlignment = TEXT_ALIGNMENT_TEXT_START
        if (overflow) passage.textSize = 15f
        if (alignStart || overflow) super.onMeasure(widthMeasureSpec, heightMeasureSpec)
        if (expanded || body.measuredHeight - scroll.measuredHeight <= passage.lineHeight) return
        val cfg = resources.configuration
        if (prefs.heightPercent > 100 || prefs.numbers || cfg.screenWidthDp >= cfg.screenHeightDp ||
            Dimensions.tablet(cfg.screenWidthDp, cfg.screenHeightDp)) return
        val targetHeight = minOf(measuredHeight + context.dp(60), context.dp(cfg.screenHeightDp / 2))
        if (targetHeight < measuredHeight + context.dp(30)) return
        post {
            if (parent is Keys && passage.parent === body && !expanded) {
                expanded = true
                layoutParams = layoutParams.apply { height = targetHeight }
            }
        }
    }

    fun draftActions(canReplace: Boolean, replace: () -> Unit, append: () -> Unit) {
        fun action(label: String, name: String, color: Int, enabled: Boolean, tap: () -> Unit) =
            context.action(label, tap = tap).apply {
                contentDescription = name
                isEnabled = enabled
                if (!enabled) alpha = .45f
                setTextColor(color)
                background = context.ripple(context.colors.card, 28)
                setPadding(context.dp(4), context.dp(4), context.dp(4), context.dp(4))
                maxLines = 1
                setAutoSizeTextTypeUniformWithConfiguration(11, 15, 1, TypedValue.COMPLEX_UNIT_SP)
            }
        val red = if (Color.luminance(context.colors.card) > .4) 0xffba1a1a.toInt() else 0xffffb4ab.toInt()
        buttons.weighted(action("အစားထိုးပါ", "Replace", red, canReplace, replace))
        buttons.weighted(action("အောက်မှာထည့်ပါ", "Add below", context.colors.accent, true, append), gap = 12)
    }
}
