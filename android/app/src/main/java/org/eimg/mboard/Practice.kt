package org.eimg.mboard

import android.app.Activity
import android.content.Intent
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.inputmethod.InputMethodManager
import android.widget.*

internal const val JADE = 0xff006856.toInt()
internal const val INK = 0xff162e29.toInt()

internal fun android.content.Context.dp(n: Int) = (resources.displayMetrics.density * n).toInt()
internal fun android.content.Context.tile(color: Int, radius: Int) = GradientDrawable().apply {
    setColor(color)
    cornerRadius = dp(radius).toFloat()
}

class Practice : Activity() {
    lateinit var field: EditText
        private set

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        val scroll = ScrollView(this)
        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(24), dp(32), dp(24), dp(32))
            isFocusableInTouchMode = true
        }
        scroll.addView(column, FrameLayout.LayoutParams(
            minOf(dp(600), resources.displayMetrics.widthPixels), -2, Gravity.CENTER_HORIZONTAL
        ))
        if (android.os.Build.VERSION.SDK_INT >= 35) scroll.setOnApplyWindowInsetsListener { view, insets ->
            val bars = insets.getInsets(android.view.WindowInsets.Type.systemBars() or
                android.view.WindowInsets.Type.ime() or android.view.WindowInsets.Type.displayCutout())
            view.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            insets
        }
        fun label(id: Int, size: Float, heading: Boolean = false) {
            column.addView(TextView(this).apply {
                setText(id)
                textSize = size
                setTextColor(if (heading) JADE else INK)
                if (heading) setTypeface(typeface, Typeface.BOLD)
                setPadding(0, dp(10), 0, dp(10))
                setLineSpacing(dp(4).toFloat(), 1f)
            })
        }
        fun step(id: Int, action: () -> Unit) {
            column.addView(Button(this).apply {
                setText(id)
                isAllCaps = false
                gravity = Gravity.CENTER_VERTICAL or Gravity.START
                setPadding(dp(16), dp(12), dp(16), dp(12))
                backgroundTintList = android.content.res.ColorStateList.valueOf(JADE)
                setTextColor(-1)
                setOnClickListener { action() }
            }, -1, -2)
        }
        label(R.string.app_name, 32f, true)
        label(R.string.languages, 18f)
        step(R.string.enable) { startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS)) }
        step(R.string.choose) { getSystemService(InputMethodManager::class.java).showInputMethodPicker() }
        step(R.string.preferences) { startActivity(Intent(this, org.eimg.mboard.ui.Preferences::class.java)) }
        label(R.string.practice, 19f, true)
        field = EditText(this).apply {
            setHint(R.string.hint)
            isSaveEnabled = false
            importantForAutofill = android.view.View.IMPORTANT_FOR_AUTOFILL_NO
            gravity = Gravity.TOP or Gravity.START
            setSingleLine(false)
            minLines = 4
            setTextColor(INK)
            textSize = 21f
            setLineSpacing(dp(8).toFloat(), 1f)
            setPadding(dp(16), dp(12), dp(16), dp(12))
            background = tile(-1, 14).apply { setStroke(dp(1), JADE) }
        }
        column.addView(field, -1, -2)
        label(R.string.guide, 16f)
        label(R.string.privacy, 14f)
        setContentView(scroll)
    }
}
