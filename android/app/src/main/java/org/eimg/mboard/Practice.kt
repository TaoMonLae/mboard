package org.eimg.mboard

import android.app.Activity
import android.content.ComponentName
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.inputmethod.InputMethodManager
import android.widget.*
import org.eimg.mboard.ui.*

class Practice : Activity() {
    lateinit var field: EditText
        private set
    private lateinit var setup: LinearLayout
    private val imm by lazy { getSystemService(InputMethodManager::class.java) }
    private var expanded = false
    private var status = -1

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        val scroll = ScrollView(this).apply {
            setBackgroundColor(colors.base)
            isFillViewport = true
        }
        edgeInsets(scroll)
        val body = column().apply {
            setPadding(dp(20), dp(14), dp(20), dp(28))
            isFocusableInTouchMode = true
        }
        scroll.addView(body, FrameLayout.LayoutParams(
            minOf(dp(640), resources.displayMetrics.widthPixels), -2, Gravity.CENTER_HORIZONTAL
        ))
        with(body) {
            item(row().apply {
                addView(ImageView(context).apply {
                    setImageResource(R.drawable.icon)
                    background = tile(colors.accent, 14)
                    clipToOutline = true
                    importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                }, dp(48), dp(48))
                weighted(column().apply {
                    addView(label("MBoard", 25f, colors.ink, true))
                    addView(label(getString(R.string.languages), 14f, colors.muted))
                }, gap = 12)
                addView(iconButton(R.drawable.ic_gear, "Keyboard preferences") {
                    open(Preferences::class.java)
                }, dp(48), dp(48))
            }, 4)
            setup = column()
            item(setup, 16)
            field = EditText(context).apply {
                setHint(R.string.hint)
                inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
                isSaveEnabled = false
                importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO
                gravity = Gravity.TOP or Gravity.START
                minLines = if (resources.configuration.screenHeightDp >= 740) 4 else 3
                setTextColor(colors.ink)
                setHintTextColor(colors.muted)
                textSize = 21f
                setLineSpacing(dp(6).toFloat(), 1f)
                setPadding(dp(16), dp(12), dp(16), dp(12))
                fun border(focus: Boolean) = tile(colors.card, 18).apply {
                    setStroke(dp(if (focus) 2 else 1), if (focus) this@Practice.colors.accent else this@Practice.colors.line)
                }
                background = border(false)
                setOnFocusChangeListener { _, focus -> background = border(focus) }
            }
            item(row().apply {
                weighted(label("Try typing", 19f, colors.ink, true))
                addView(iconButton(R.drawable.ic_close, "Clear practice text") { field.text.clear() },
                    dp(48), dp(48))
            }, 12)
            item(field, 0)
            note("Tap abc or ကခ to switch. Try ေ then က for ကေ.")
            title("Explore")
            item(link(R.drawable.ic_mic, "MSpeech Lite", "Burmese voice notes and dictation") {
                open(VoiceNotes::class.java)
            })
            item(link(R.drawable.ic_globe, "Translation", "English ↔ မြန်မာ and offline model") {
                open(Translate::class.java)
            })
            item(link(R.drawable.ic_brush, "Keyboard themes", "Colors and photo backgrounds") {
                open(Themes::class.java)
            })
            item(link(R.drawable.ic_keyboard, "Typing preferences", "Layout, feedback and shortcuts") {
                open(Preferences::class.java)
            })
            item(link(R.drawable.ic_help, "Tips and privacy", "Gestures, offline data and licenses") {
                open(Help::class.java)
            })
            note(getString(R.string.privacy))
        }
        setContentView(scroll)
    }

    override fun onResume() {
        super.onResume()
        status = -1
        refresh()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus && ::setup.isInitialized) refresh()
    }

    private fun refresh() {
        val component = ComponentName(this, Keyboard::class.java)
        val selected = if (Build.VERSION.SDK_INT >= 34) imm.currentInputMethodInfo?.component == component
            else Settings.Secure.getString(contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD) ==
                component.flattenToShortString()
        val enabled = imm.enabledInputMethodList.any { it.component == component }
        val step = if (selected) 2 else if (enabled) 1 else 0
        if (step == status) return
        status = step
        setup.removeAllViews()
        setup.background = tile(colors.card, 20)
        setup.setPadding(dp(16), dp(14), dp(16), dp(16))
        with(setup) {
            if (selected && !expanded) {
                item(action("✓   MBoard selected  ·  Manage") {
                    expanded = true
                    status = -1
                    refresh()
                }, 0)
                return
            }
            item(label(if (selected) "Keyboard ready" else "Set up your keyboard",
                19f, colors.ink, true), 0)
            note(if (!enabled) "Enable MBoard in Android settings, then come back here."
                else "Select MBoard from Android’s keyboard picker.")
            item(action(if (enabled) "✓   Enabled in Settings" else "1    Enable MBoard", !enabled) {
                runCatching { startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS)) }.onFailure {
                    android.widget.Toast.makeText(this@Practice,
                        "Open Android Settings and search for On-screen keyboard.",
                        android.widget.Toast.LENGTH_LONG).show()
                }
            }, 14)
            item(action(if (selected) "✓   MBoard selected" else "2    Choose keyboard", enabled) {
                imm.showInputMethodPicker()
            })
        }
    }

    private fun open(type: Class<out Activity>) = startActivity(Intent(this, type))
}
