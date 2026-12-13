package org.eimg.mboard

import android.content.res.ColorStateList
import android.graphics.drawable.RippleDrawable
import android.util.TypedValue
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout

// Letter positions and primary holds from MBoard's Burmese character-keys table.
private val base = listOf(
    "ဈ ဝ ဋ ုံ ော ဪ ရ ဂ ဟ ၏", "ဆ တ န မ အ ပ က င သ စ",
    "ေ ျ ိ ် ါ ့ ြ ု ူ း", "ဖ ထ ခ လ ဘ ည ာ ယ"
)
private val upper = listOf(
    "၁ ၂ ၃ ၄ ၅ ၆ ၇ ၈ ၉ ၀", "ဍ ဏ္ဍ ဣ ၎င်း ဤ ၌ ဥ ၍ ဿ ဏ",
    "ဗ ှ ီ ္ ွ ံ ဲ ဒ ဓ ဏ္ဌ", "ဇ ဌ ဃ ဠ ဎ ဉ ဦ ဧ"
)
private val holds = "ဍ္ဎ ကျပ် ဋ္ဌ င်္ ေါ ဩ ၒ ၔ ၐ".split(" ")
private val english = listOf("q w e r t y u i o p", "a s d f g h j k l", "z x c v b n m")
private val symbols = listOf(
    "1 2 3 4 5 6 7 8 9 0", "@ # $ % & - + ( ) /",
    "* \" ' : ; ! ? = _", "[ ] { } < > | ~"
)

// Created exclusively by InputMethodService. XML inflation cannot supply the IME.
@android.annotation.SuppressLint("ViewConstructor")
internal class Keys(private val ime: Keyboard) : LinearLayout(ime) {
    private var burmese = true
    private var shift = false
    private var numbers = false
    private var enter = "↵"
    private var repeating: Button? = null
    private val repeatDelete = object : Runnable {
        override fun run() {
            if (repeating?.isPressed == true && isShown) {
                ime.deleteKey()
                postDelayed(this, 65)
            } else cancelRepeat()
        }
    }

    fun cancelRepeat() {
        removeCallbacks(repeatDelete)
        repeating = null
    }

    override fun onDetachedFromWindow() {
        cancelRepeat()
        super.onDetachedFromWindow()
    }

    init {
        orientation = VERTICAL
        layoutDirection = LAYOUT_DIRECTION_LTR
        setBackgroundColor(0xffdfeae7.toInt())
        setPadding(ime.dp(2), ime.dp(4), ime.dp(2), ime.dp(4))
    }

    fun reset(my: Boolean, numeric: Boolean, action: String) {
        burmese = my
        numbers = numeric
        shift = false
        enter = action
        render()
    }

    private fun LinearLayout.key(label: String, weight: Float = 1f, command: Boolean = false,
        accent: Boolean = false, hold: String? = null, name: String = label, tap: () -> Unit): Button {
        val button = Button(context).apply {
            isAllCaps = false
            text = label
            contentDescription = name
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, 0)
            minWidth = 0
            minHeight = 0
            maxLines = 1
            setHorizontallyScrolling(false)
            setAutoSizeTextTypeUniformWithConfiguration(10, if (command) 17 else 21, 1,
                TypedValue.COMPLEX_UNIT_DIP)
            setTextColor(if (accent) -1 else INK)
            val fill = if (accent) JADE else if (command) 0xffbdd6d0.toInt() else -1
            background = RippleDrawable(ColorStateList.valueOf(0x44209177), ime.tile(fill, 7), null)
            stateListAnimator = null
            setOnClickListener { tap() }
            if (hold != null) setOnLongClickListener { ime.type(hold); true }
        }
        addView(button, LayoutParams(0, -1, weight).apply { setMargins(ime.dp(2), ime.dp(3), ime.dp(2), ime.dp(3)) })
        return button
    }

    private fun render() {
        cancelRepeat()
        removeAllViews()
        val rows = when {
            numbers -> symbols
            !burmese -> if (shift) english.map { it.uppercase() } else english
            shift -> upper
            else -> base
        }
        val height = ime.dp((resources.configuration.screenHeightDp / 9).coerceIn(36, 56))
        // Keep the same footprint when switching between scripts.
        fun row() = LinearLayout(context).also { addView(it, -1, height) }
        val all = if (rows.size == 3) listOf(symbols.first()) + rows else rows
        all.forEachIndexed { r, line ->
            val strip = row()
            if (r == 3 && !numbers) strip.key("⇧", 1.35f, true, shift, name = "Shift") {
                shift = !shift
                render()
            }
            line.split(' ').forEachIndexed { i, text ->
                val alternate = when {
                    numbers || shift || !burmese -> null
                    r == 0 -> holds.getOrNull(i)
                    else -> upper[r].split(' ')[i]
                }
                strip.key(text, hold = alternate) {
                    ime.type(text)
                    if (shift) { shift = false; render() }
                }
            }
            if (r == 3) strip.key("⌫", 1.4f, true, name = "Delete") { ime.deleteKey() }
                .setOnLongClickListener {
                    repeating = it as Button
                    repeatDelete.run()
                    true
                }
        }
        with(row()) {
            key(if (!numbers) "?123" else if (burmese) "ကခဂ" else "ABC", 1.5f, true, name = "Symbols or letters") {
                numbers = !numbers
                shift = false
                render()
            }
            key(if (burmese) "abc" else "ကခ", 1.4f, true) { ime.changeLanguage() }
            val comma = if (burmese && !numbers) "၊" else ","
            val stop = if (burmese && !numbers) "။" else "."
            key(comma) { ime.type(comma) }
            key(if (burmese) "မြန်မာ" else "English", 3.5f, name = "Space") { ime.type(" ") }
            key(stop) { ime.type(stop) }
            key(enter, 1.8f, true, true) { ime.enter() }
        }
    }
}
