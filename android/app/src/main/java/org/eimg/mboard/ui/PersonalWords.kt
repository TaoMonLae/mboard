package org.eimg.mboard.ui

import android.app.Activity
import android.app.AlertDialog
import android.os.Bundle
import android.widget.EditText
import android.widget.LinearLayout
import org.eimg.mboard.editor.WordStore
import org.eimg.mboard.engine.Shortcut

class PersonalWords : Activity() {
    private val prefs by lazy { Prefs(this) }
    private val saved by lazy { WordStore.shortcuts(prefs).toMutableList() }
    private lateinit var entries: LinearLayout
    private lateinit var history: LinearLayout

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        window.addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE)
        page("Personal dictionary") {
            title("Text replacements")
            note("Use a shortcut without spaces. A single matching expansion can also be applied on Space in preferences.")
            item(action("Add shortcut", true) { edit(null) })
            entries = column()
            item(entries)
            title("Learned words")
            note("Only on this device. Tap a word to forget it. Disabling learning stops its use and leaves the list here.")
            item(action("Clear learned words") {
                AlertDialog.Builder(this@PersonalWords).setTitle("Clear all learned words?")
                    .setMessage("This leaves your shortcuts in place.")
                    .setPositiveButton("Clear") { _, _ -> load(clear = true) }
                    .setNegativeButton("Cancel", null).show()
            })
            history = column()
            item(history)
        }
        display()
        load()
    }

    private fun display() {
        entries.removeAllViews()
        saved.forEach { pair ->
            entries.item(action(pair.key + "   →   " + pair.value.take(90)) { edit(pair) })
        }
    }

    private fun edit(pair: Shortcut?) {
        val fields = column().apply { setPadding(dp(22), dp(8), dp(22), 0) }
        fun input(hintText: String, value: String?, single: Boolean) = EditText(this).apply {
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
        val key = input("Shortcut", pair?.key, true)
        val value = input("Expansion", pair?.value, false)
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
                !item.valid() -> value.error = "Use 1–64 shortcut characters without spaces and a different expansion of up to 4,096 units."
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
            if (words.isEmpty()) history.note("No words saved")
            words.forEach { word -> history.item(action(word) {
                AlertDialog.Builder(this).setTitle("Forget this word?")
                    .setPositiveButton("Forget") { _, _ -> load(word) }
                    .setNegativeButton("Cancel", null).show()
            }) }
        }
    }
}
