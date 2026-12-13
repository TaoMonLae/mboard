package org.eimg.mboard.ui

import android.app.Activity
import android.content.Intent
import android.os.Build
import android.view.Gravity
import android.view.View
import android.view.WindowInsets
import android.widget.*
import org.eimg.mboard.R

internal const val SPEECH_TAB = "speechTab"

internal fun Activity.openSpeechTab() {
    startActivity(Intent(this, VoiceNotes::class.java).putExtra(SPEECH_TAB, true)
        .addFlags(Intent.FLAG_ACTIVITY_NO_ANIMATION or Intent.FLAG_ACTIVITY_SINGLE_TOP))
}

/** Each destination owns its window. Only MSpeech needs a secure window and draft lifecycle. */
internal fun Activity.tabPage(speech: Boolean, switch: () -> Unit, footer: View? = null,
    content: LinearLayout.() -> Unit) {
    val outer = column().apply { setBackgroundColor(colors.base) }
    val scroll = ScrollView(this).apply {
        isFillViewport = true
        addView(column().apply {
            isFocusableInTouchMode = true
            setPadding(dp(20), dp(16), dp(20), dp(28))
            content()
        }, FrameLayout.LayoutParams(minOf(dp(640), resources.displayMetrics.widthPixels),
            -2, Gravity.CENTER_HORIZONTAL))
    }
    outer.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
    if (footer != null) outer.item(footer, 0)
    val nav = row().apply {
        setBackgroundColor(colors.card)
        setPadding(dp(14), dp(6), dp(14), dp(6))
        fun tab(title: String, icon: Int, selected: Boolean) {
            val color = if (selected) colors.accent else colors.muted
            weighted(column().apply {
                gravity = Gravity.CENTER
                contentDescription = title
                isSelected = selected
                isFocusable = true
                background = ripple(0, 16)
                minimumHeight = dp(56)
                addView(ImageView(context).apply {
                    setImageResource(icon)
                    setColorFilter(color)
                    if (selected) background = tile(colors.soft, 16)
                }, dp(64), dp(32))
                addView(label(title, 13f, color, selected).apply {
                    gravity = Gravity.CENTER
                    importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                })
                setOnClickListener { if (selected) scroll.smoothScrollTo(0, 0) else switch() }
            })
        }
        tab("MBoard", R.drawable.ic_keyboard, !speech)
        tab("MSpeech", R.drawable.ic_wave, speech)
    }
    outer.item(nav, 0)
    if (Build.VERSION.SDK_INT >= 30) {
        outer.setOnApplyWindowInsetsListener { v, insets ->
            nav.visibility = if (insets.isVisible(WindowInsets.Type.ime())) View.GONE else View.VISIBLE
            if (Build.VERSION.SDK_INT >= 35) v.padSystemBars(insets)
            insets
        }
    }
    setContentView(outer)
}

internal fun LinearLayout.brandHeader(speech: Boolean, actions: LinearLayout.() -> Unit) {
    val ctx = context
    with(ctx) {
        item(row().apply {
            addView(ImageView(context).apply {
                setImageResource(if (speech) R.drawable.speech_mark else R.drawable.mboard_mark)
                background = tile(colors.base, 11)
                clipToOutline = true
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            }, dp(48), dp(48))
            weighted(column().apply {
                addView(label(if (speech) "MSpeech Lite" else "MBoard", if (speech) 21f else 25f, colors.ink, true))
                if (!speech) addView(label(getString(R.string.languages), 14f, colors.muted))
            }, gap = 12)
            actions()
        }, 0)
    }
}
