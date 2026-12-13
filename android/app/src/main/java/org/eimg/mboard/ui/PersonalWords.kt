package org.eimg.mboard.ui

import android.app.Activity
import android.app.AlertDialog
import android.os.Bundle
import android.widget.LinearLayout
import org.eimg.mboard.editor.WordStore
import org.eimg.mboard.engine.Shortcut

class PersonalWords : Activity() {
    companion object { internal const val LEARNED = "learned" }
    private val prefs by lazy { Prefs(this) }
    private val saved by lazy { WordStore.shortcuts(prefs).toMutableList() }
    private lateinit var entries: LinearLayout
    private lateinit var history: LinearLayout

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        window.addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE)
        if (!intent.getBooleanExtra(LEARNED, false)) {
            shortcuts()
            return
        }
        page("မှတ်သားထားသော စာလုံးများ") {
            note("မမှတ်ထားလိုသော စာလုံးကို နှိပ်ပြီး ဖျက်နိုင်ပါသည်။")
            item(action("စာလုံးအားလုံး ဖျက်ရန်") {
                AlertDialog.Builder(this@PersonalWords).setTitle("မှတ်သားထားသော စာလုံးအားလုံးကို ဖျက်မလား။")
                    .setMessage("ကိုယ်ပိုင်အဘိဓာန်မှ အတိုကောက်များကို မဖျက်ပါ။")
                    .setPositiveButton("ဖျက်မည်") { _, _ -> load(clear = true) }
                    .setNegativeButton("မဖျက်ပါ", null).show()
            })
            history = column()
            item(history)
        }
        load()
    }

    private fun shortcuts() {
        page("ကိုယ်ပိုင်အဘိဓာန်") {
            title("အတိုကောက်များ")
            note("အတိုကောက်ကို Space မခြားဘဲ ရေးပါ။ အစားထိုးစာတစ်ခုတည်း ရှိလျှင် Space နှိပ်ရုံဖြင့် အစားထိုးနိုင်ရန် Keyboard Preferences တွင် ဖွင့်ထားပါ။")
            item(action("Add shortcut", true) { edit(null) })
            entries = column()
            item(entries)
        }
        display()
    }

    private fun display() {
        entries.removeAllViews()
        saved.forEach { pair ->
            entries.item(action(pair.key + "   →   " + pair.value.take(90)) { edit(pair) })
        }
    }

    private fun edit(pair: Shortcut?) {
        val fields = column().apply { setPadding(dp(22), dp(8), dp(22), 0) }
        fun input(hintText: String, value: String?, single: Boolean) = privateInput(if (single) 256 else 4096).apply {
            hint = hintText
            isSingleLine = single
            inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS or
                (if (single) 0 else android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE)
            imeOptions = android.view.inputmethod.EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING or
                android.view.inputmethod.EditorInfo.IME_FLAG_NO_EXTRACT_UI
            maxLines = if (single) 1 else 6
            setText(value)
            isSaveEnabled = false
            importantForAutofill = android.view.View.IMPORTANT_FOR_AUTOFILL_NO
            fields.item(this)
        }
        val key = input("အတိုကောက်", pair?.key, true)
        val value = input("အစားထိုးမည့်စာ", pair?.value, false)
        val builder = AlertDialog.Builder(this).setTitle("Text replacement").setView(fields)
            .setNegativeButton("Cancel", null).setPositiveButton("Save", null)
        if (pair != null) builder.setNeutralButton("Delete") { _, _ ->
            saved.remove(pair)
            WordStore.saveShortcuts(prefs, saved)
            display()
        }
        val dialog = builder.create().apply {
            window?.addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE)
            show()
        }
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            val item = Shortcut(key.text.toString(), value.text.toString())
            when {
                !item.valid() -> value.error = "Space မပါသော အတိုကောက် ၁ လုံးမှ ၆၄ လုံးအထိ ရေးပါ။ အစားထိုးစာသည် မူရင်းနှင့် မတူရပါ။ စာလုံးရေ ၄၀၉၆ အထိ ရေးနိုင်ပါသည်။"
                pair == null && saved.size >= 128 -> key.error = "Remove a shortcut first (128 limit)."
                saved.any { it !== pair && it.key == item.key && it.value == item.value } ->
                    key.error = "Already saved"
                else -> {
                    saved.remove(pair)
                    saved.add(item)
                    WordStore.saveShortcuts(prefs, saved)
                    display()
                    dialog.dismiss()
                }
            }
        }
    }

    private fun load(name: String? = null, clear: Boolean = false) {
        WordStore.edit(this, name, clear) { words, ok ->
            if (isFinishing || isDestroyed) return@edit
            history.removeAllViews()
            if (!ok) history.note("Storage unavailable. Please retry.")
            if (words.isEmpty()) history.note("မှတ်သားထားသော စာလုံး မရှိသေးပါ။")
            words.forEach { word -> history.item(action(word) {
                AlertDialog.Builder(this).setTitle("Forget this word?")
                    .setPositiveButton("Forget") { _, _ -> load(word) }
                    .setNegativeButton("Cancel", null).show()
            }) }
        }
    }
}
