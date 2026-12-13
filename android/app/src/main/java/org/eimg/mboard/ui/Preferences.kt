package org.eimg.mboard.ui

import android.app.AlertDialog
import android.content.ActivityNotFoundException
import android.content.Intent
import android.media.AudioManager
import android.provider.Settings
import android.os.Build
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.view.children
import org.eimg.mboard.R

private fun TextView.preferenceTypography(horizontal: Int = context.dp(16)) {
    textSize = 14.5f
    setLineSpacing(context.dp(6).toFloat(), 1f)
    val vertical = context.dp(14)
    setPaddingRelative(horizontal, vertical, horizontal, vertical)
}

// The home page and keyboard reuse these controls with their own typography.
private fun LinearLayout.preferenceGroup(heading: String, content: LinearLayout.() -> Unit) {
    group(heading, headingSize = 14f) {
        content()
        children.filterIsInstance<TextView>().forEach { it.preferenceTypography() }
    }
}

class Preferences : MBoardActivity() {
    private val prefs by lazy { Prefs(this) }
    private lateinit var soundSettings: Button

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        page("Keyboard Preferences", titleAppearance = android.R.style.TextAppearance_Material_Title) {
            preferenceGroup("စာရိုက်ရန်") {
                choose("caps", "အင်္ဂလိပ်စာလုံးကြီးနှင့်စခြင်း", prefs.caps.ordinal,
                    "ပိတ်ထားမည်", "စာကြောင်းအစတွင်သာ", "မြန်မာစာနောက် ပထမဆုံးအင်္ဂလိပ်စာလုံး",
                    "မြန်မာစာလုံးနောက် အင်္ဂလိပ်စာလုံးတိုင်း",
                    examples = listOf("hello. see you soon.", "The team meets today.",
                        "ဒီနေ့ Team meeting", "ဒီနေ့ Team Meeting"))
                toggle("correctAA", "◌ာ / ◌ါ ကို အလိုအလျောက်ပြင်ရန်")
                toggle("spacing", "နှစ်ဘာသာကြား Space ခြားရန်", true)
                toggle("doubleSpace", "Space နှစ်ချက်ဖြင့် ပုဒ်မထည့်ရန်", true)
            }
            preferenceGroup("ကီးဘုတ်ပုံစံ") {
                toggle("numbers", "၁၂၃ ဂဏန်းတန်း")
                toggle("hints", "အစားထိုးအက္ခရာများ ပြရန်")
                choose("alternates", "Double-tap နဲ့ အစားထိုးအက္ခရာရွေး", prefs.alternates,
                    "အသုံးမပြုပါ", "မြန်မာအတွက်သာ အသုံးပြုမည်", "နှစ်ဘာသာလုံး အသုံးပြုမည်")
                size("taller", "ကီးဘုတ်အမြင့်", "ပုံမှန်အတိုင်းထားမည်", "ပိုမြှင့်ထားမည်")
                size("small", "မြန်မာကီးစာလုံးအရွယ်အစား", "ကြီးမည်", "သေးမည်")
            }
            preferenceGroup("အသံနှင့် တုန်ခါမှု") {
                item(settingSwitch("ခလုတ်နှိပ်သံ", prefs.sound) {
                    prefs.set("sound", it)
                    updateSoundStatus()
                }, 0)
                soundSettings = settingRow("Android အသံဆက်တင်", kind = RowKind.PAGE) {
                    try {
                        startActivity(Intent(Settings.ACTION_SOUND_SETTINGS))
                    } catch (_: ActivityNotFoundException) {
                        startActivity(Intent(Settings.ACTION_SETTINGS))
                    }
                }
                item(soundSettings, 0)
                choose("haptic", "ခလုတ်နှိပ်ချိန်တုန်ခါမှု (Haptic Feedback)", prefs.hapticMode,
                    "ပိတ်ထားမည်", "ဖိ၍ရွေးချိန်တွင်သာ", "နှိပ်လိုက်တိုင်း")
                if (Build.VERSION.SDK_INT >= 27) {
                    choose("hapticStrength", "တုန်ခါမှုအား (Haptic Strength)", prefs.hapticStrength,
                        "ညင်သာမည် (Gentle)", "ပုံမှန် (Normal)") { view ->
                        prefs.hapticEffect(alternate = true)?.let { view.performHapticFeedback(it) }
                    }
                }
                choose("hold", "ဖိထားရန်လိုအပ်ချိန် (Long-press Delay)", prefs.holdIndex, "တို", "ပုံမှန်", "ရှည်")
            }
            preferenceGroup("စာရိုက်အကူအညီ") {
                toggle("suggest", "စာလုံးအကြံပြုရန်", true)
                toggle("autoReplace", "အတိုကောက် အစားထိုးရန် (Space)")
                item(settingRow("ကိုယ်ပိုင်အဘိဓာန်", kind = RowKind.PAGE) {
                    startActivity(Intent(this@Preferences, PersonalWords::class.java))
                }, 0)
                item(settingRow("စာလုံးမှတ်သားမှုနှင့် မှတ်တမ်း", kind = RowKind.PAGE) {
                    startActivity(Intent(this@Preferences, Learning::class.java))
                }, 0)
            }
        }
    }

    override fun onResume() {
        super.onResume()
        updateSoundStatus()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus && ::soundSettings.isInitialized) updateSoundStatus()
    }

    private fun updateSoundStatus() {
        if (!prefs.sound) {
            soundSettings.visibility = View.GONE
            return
        }
        val audio = getSystemService(AudioManager::class.java)
        val reasons = buildList {
            when (audio.ringerMode) {
                AudioManager.RINGER_MODE_SILENT -> add("Silent mode")
                AudioManager.RINGER_MODE_VIBRATE -> add("Vibrate mode")
                else -> if (audio.isStreamMute(AudioManager.STREAM_SYSTEM) ||
                    audio.getStreamVolume(AudioManager.STREAM_SYSTEM) == 0) add("System အသံပိတ်ထားသည်")
            }
            if (Settings.System.getInt(contentResolver, Settings.System.SOUND_EFFECTS_ENABLED, 1) == 0)
                add("Touch sounds ပိတ်ထားသည်")
        }
        soundSettings.visibility = if (reasons.isEmpty()) View.GONE else View.VISIBLE
        soundSettings.text = settingText("Android အသံဆက်တင်", reasons.joinToString(" · "))
    }

    private fun LinearLayout.toggle(key: String, caption: String, default: Boolean = false) {
        item(settingSwitch(caption, prefs.flag(key, default)) { prefs.set(key, it) }, 0)
    }

    // Height and type size retain the existing Boolean storage used by installed keyboards.
    private fun LinearLayout.size(key: String, caption: String, normal: String, alternative: String) {
        choice(caption, listOf(normal, alternative), if (prefs.flag(key)) 1 else 0) { index, _ ->
            prefs.set(key, index == 1)
        }
    }

    private fun LinearLayout.choose(key: String, caption: String, initial: Int, vararg choices: String,
        examples: List<String>? = null, preview: ((View) -> Unit)? = null) {
        choice(caption, choices.toList(), initial, examples) { index, view ->
            prefs.set(key, index)
            preview?.invoke(view)
        }
    }

    private fun LinearLayout.choice(caption: String, values: List<String>, initial: Int,
        examples: List<String>? = null, save: (Int, View) -> Unit) {
        var selected = initial
        item(settingRow(caption, values[selected], kind = RowKind.CHOICE) { view ->
            val rows = object : ArrayAdapter<String>(context, android.R.layout.simple_list_item_single_choice, values) {
                override fun getView(position: Int, recycled: View?, parent: ViewGroup): View {
                    val row = super.getView(position, recycled, parent) as TextView
                    row.setSingleLine(false)
                    row.setTextColor(colors.ink)
                    (row as? android.widget.CheckedTextView)?.checkMarkTintList =
                        android.content.res.ColorStateList.valueOf(colors.accent)
                    row.layoutParams.height = ViewGroup.LayoutParams.WRAP_CONTENT
                    row.minimumHeight = dp(52)
                    row.preferenceTypography(dp(18))
                    row.text = settingText(values[position], examples?.get(position))
                    return row
                }
            }
            AlertDialog.Builder(this@Preferences).setTitle(caption)
                .setSingleChoiceItems(rows, selected) { dialog, which ->
                    selected = which
                    save(which, view)
                    (view as Button).text = settingText(caption, values[which], colors.accent)
                    dialog.dismiss()
                }.setNegativeButton("ပိတ်ရန်", null).show()
        }, 0)
    }
}

class Learning : MBoardActivity() {
    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        val prefs = Prefs(this)
        page("စာလုံးမှတ်သားမှုနှင့် မှတ်တမ်း", titleAppearance = android.R.style.TextAppearance_Material_Title) {
            preferenceGroup("စာလုံးမှတ်သားမှု") {
                item(settingSwitch("ဤစက်တွင် စာလုံးများ မှတ်သားရန်", prefs.flag("learn")) {
                    prefs.set("learn", it)
                }, 0)
                item(settingRow("မှတ်သားထားသော စာလုံးများ", kind = RowKind.PAGE) {
                    startActivity(Intent(this@Learning, PersonalWords::class.java)
                        .putExtra(PersonalWords.LEARNED, true))
                }, 0)
            }
            item(label("စာလုံးအကြံပြုမှုကို ဖွင့်ထားမှသာ မှတ်သားပေးပါမည်။ ရွေးထားသော စာလုံးများနှင့် ရိုက်ထားသော အင်္ဂလိပ်စာလုံးများကို ရှေ့စာလုံးတစ်လုံးနှင့်အတူ ဤစက်တွင်သာ သိမ်းပါမည်။ ပိတ်လိုက်လျှင် မှတ်သားထားသော စာလုံးများကို မသုံးတော့ပါ။",
                14f, colors.muted).apply { setLineSpacing(dp(6).toFloat(), 1f) })
            preferenceGroup("Emoji") {
                item(settingSwitch("နောက်ဆုံးသုံးထားသော Emoji များကို မှတ်ထားရန်",
                    prefs.flag("rememberEmoji", true)) { prefs.set("rememberEmoji", it) }, 0)
                item(settingRow("Emoji မှတ်တမ်း ဖျက်ရန်", icon = R.drawable.ic_trash) {
                    AlertDialog.Builder(this@Learning).setTitle("Emoji မှတ်တမ်းကို ဖျက်မလား။")
                        .setNegativeButton("မဖျက်ပါ", null)
                        .setPositiveButton("ဖျက်မည်") { _, _ ->
                            prefs.data.edit().remove("recents").apply()
                            android.widget.Toast.makeText(context, "Emoji မှတ်တမ်းကို ဖျက်ပြီးပါပြီ။",
                                android.widget.Toast.LENGTH_SHORT).show()
                        }.show()
                }, 0)
            }
        }
    }
}
