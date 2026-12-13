package org.eimg.mboard.ui

import android.app.Activity
import android.app.AlertDialog
import android.os.Build
import android.os.Bundle
import android.view.View
import android.widget.LinearLayout
import android.widget.Switch

class Preferences : Activity() {
    private val prefs by lazy { Prefs(this) }

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        page("Keyboard preferences") {
            title("Typing • စာရိုက်ရန်")
            toggle("correctAA", "ရွေးချယ်ထားသော ာ / ါ ကို ပြင်ပေးရန်\nCorrect aa after consonants")
            toggle("spacing", "Space between languages", true)
            toggle("doubleSpace", "Double Space for . or ။", true)
            choose("caps", "English capitals", 1, "Off", "Sentence starts",
                "First word after Burmese", "Every English word in mixed text")
            note("Capitalization follows the editor’s request. Passwords are always literal.")
            title("Writing assistance")
            toggle("suggest", "Offline word suggestions", true)
            toggle("learn", "Learn words on this device")
            note("Off by default. With suggestions enabled, save confirmed words and typed English words with one preceding word. Skips private fields.")
            toggle("autoReplace", "Expand shortcuts on Space")
            item(action("Shortcuts and learned words") {
                startActivity(android.content.Intent(this@Preferences, PersonalWords::class.java))
            })
            title("Emoji")
            toggle("rememberEmoji", "Remember recent emoji", true)
            item(action("Clear recent emoji") {
                prefs.data.edit().remove("recents").apply()
                android.widget.Toast.makeText(context, "Recent emoji cleared", android.widget.Toast.LENGTH_SHORT).show()
            })
            title("Keys • ခလုတ်များ")
            toggle("numbers", "Number row • ဂဏန်းတန်း")
            toggle("hints", "Show alternate hints")
            toggle("taller", "Taller keyboard")
            toggle("small", "Smaller Burmese letters")
            choose("alternates", "Double tap for alternate", 0, "Off", "Burmese", "Both languages")
            choose("hold", "Hold delay", 1, "Short", "Normal", "Long")
            title("Dictation")
            item(action("MSpeech Lite and microphone") {
                startActivity(android.content.Intent(this@Preferences, VoiceNotes::class.java))
            })
            note("Optional offline Burmese recognition. Turn on Keyboard microphone in MSpeech Lite.")
            title("Feedback")
            choose("haptic", "Haptic feedback", 0, "Off", "Alternates", "Every tap")
            if (Build.VERSION.SDK_INT >= 27) {
                choose("hapticStrength", "Haptic strength • တုန်ခါမှုအား", 0,
                    "Gentle • ညင်သာမည်", "Normal • ပုံမှန်") { button ->
                    prefs.hapticEffect(alternate = true)?.let { button.performHapticFeedback(it) }
                }
                note("Strength varies by device. Some phones use the same vibration for both settings.")
            }
            toggle("sound", "Key sounds")
            note("System sound and vibration settings still apply.")
        }
    }

    private fun LinearLayout.toggle(key: String, caption: String, default: Boolean = false) {
        item(Switch(context).apply {
            text = caption
            setTextColor(colors.ink)
            textSize = 16f
            isChecked = prefs.flag(key, default)
            setPadding(dp(16), dp(14), dp(16), dp(14))
            switchPadding = dp(12)
            minimumHeight = dp(56)
            background = ripple(colors.card)
            setOnCheckedChangeListener { _, checked -> prefs.set(key, checked) }
        })
    }

    private fun LinearLayout.choose(key: String, caption: String, initial: Int,
                                    vararg choices: String, onSelected: ((View) -> Unit)? = null) {
        fun index() = prefs.choice(key, initial, choices.size)
        fun description() = caption + "\n" + choices[index()]
        val button = action(description()) {}
        button.gravity = android.view.Gravity.START or android.view.Gravity.CENTER_VERTICAL
        button.background = ripple(colors.card)
        button.setOnClickListener {
            AlertDialog.Builder(this@Preferences).setTitle(caption)
                .setSingleChoiceItems(choices, index()) { dialog, which ->
                    prefs.set(key, which)
                    button.text = description()
                    dialog.dismiss()
                    onSelected?.invoke(button)
                }.setNegativeButton("Cancel", null).show()
        }
        item(button)
    }
}
