package org.eimg.mboard.ui

import android.app.Activity
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.View
import android.view.WindowManager
import android.widget.*
import org.eimg.mboard.speech.Note
import org.eimg.mboard.speech.Notebook
import org.eimg.mboard.translation.*

/** Only call in response to a dedicated Paste action. Never resolve URIs or rich content. */
internal fun Context.explicitPaste(privateLimit: Int? = null): String? = runCatching {
    val clip = getSystemService(ClipboardManager::class.java).primaryClip ?: return@runCatching null
    if (clip.itemCount != 1) return@runCatching null
    val item = clip.getItemAt(0)
    if (item.uri != null || item.intent != null) return@runCatching null
    val text = item.text ?: return@runCatching null
    if (text.length > (privateLimit ?: Passage.MAX_BYTES)) return@runCatching null
    text.toString().also {
        if (privateLimit == null) Passage.validate(it)
        else require('\u0000' !in it)
    }
}.getOrNull()

internal fun direction(my: Boolean) = if (my) "English → မြန်မာ" else "မြန်မာ → English"
internal fun Translation.explanation() = when {
    uncertain -> "Some text may be unchanged or in the original language. Check the result."
    retried -> "Retried with adjusted punctuation. Check the meaning."
    else -> "Machine translation. Review before using."
}

class Translate : Activity() {
    private lateinit var field: EditText
    private lateinit var switch: Button
    private lateinit var output: LinearLayout
    private lateinit var submit: Button
    private lateinit var inputs: LinearLayout
    private var sourceNote: Note? = null
    private var my = false
    private var request: TranslationJob? = null
    private var last: Translation? = null
    private var generation = 0
    private data class Draft(val text: String, val my: Boolean, val review: Translation?, val note: Note?)

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        val id = intent.getLongExtra("note", -1)
        page(if (id == -1L) "Translation" else "Translate note") {
            switch = action(direction(false)) {
                resetOutput()
                select(!my)
            }
            item(switch)
            note("Tap the language pair to switch direction.")
            field = reviewField("Text to translate", Passage.MAX_BYTES, translation = true)
            item(field)
            inputs = row().apply {
                weighted(action("Paste clipboard") {
                    val paste = explicitPaste()
                    if (paste == null) message("Choose one plain text item up to 2,000 units and 32 KiB.")
                    else {
                        field.setText(paste)
                        field.setSelection(paste.length)
                        select(Passage.toBurmese(paste))
                    }
                })
                weighted(action("Clear") { field.setText("") }, gap = 8)
            }
            item(inputs)
            submit = action("Translate offline", true) {
                if (request != null) resetOutput() else translate()
            }
            item(submit, 12)
            output = column()
            item(output)
            item(link(org.eimg.mboard.R.drawable.ic_globe, "Translation model",
                "Import, verify or remove  ·  424 MB") { openModels() }, 18)
            note("Offline English ↔ Burmese. Paste reads a single text item only when tapped. MBoard does not keep a translation history.")
        }
        field.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable?) {
                resetOutput()
                if (s != null && s.length <= 2 && s.isNotEmpty()) select(Passage.toBurmese(s.toString()))
            }
        })
        @Suppress("DEPRECATION")
        val saved = lastNonConfigurationInstance as? Draft
        if (id >= 0L) {
            inputs.visibility = View.GONE
            field.keyListener = null
            field.setTextIsSelectable(true)
        }
        when {
            saved != null && (id < 0 || saved.note != null) -> {
                sourceNote = saved.note
                field.setText(saved.text)
                select(saved.my)
                saved.review?.let { show(it) }
            }
            id >= 0L -> {
                submit.isEnabled = false
                Notebook.run(this, { find(id) }) { result ->
                    if (isDestroyed || isFinishing) return@run
                    val note = result.getOrNull()
                    if (note == null) message("Note is no longer available.")
                    else {
                        sourceNote = note
                        field.setText(note.body)
                        select(note.language?.let { it == "my" } ?: Passage.toBurmese(note.body))
                        submit.isEnabled = true
                        note.translation?.let { show(Translation(it, false, false), true) }
                    }
                }
            }
            else -> select(false)
        }
    }

    @Deprecated("Retain the review in RAM across configuration changes")
    override fun onRetainNonConfigurationInstance(): Any = Draft(field.text.toString(), my, last, sourceNote)

    override fun onStop() {
        if (request != null) resetOutput()
        super.onStop()
    }

    private fun select(toMy: Boolean) {
        my = toMy
        switch.text = direction(my)
        switch.contentDescription = direction(my) + ". Switch translation direction"
    }

    private fun openModels() = startActivity(Intent(this, Models::class.java))

    private fun resetOutput() {
        generation++
        request?.cancel()
        request = null
        last = null
        submit.text = getString(org.eimg.mboard.R.string.translate)
        output.removeAllViews()
    }

    private fun message(value: String) {
        output.removeAllViews()
        output.item(label(value, 16f, colors.muted).apply {
            accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
        })
    }

    private fun translate() {
        resetOutput()
        val input = field.text.toString()
        if (input.isBlank()) return message("Type or paste text first.")
        val version = generation
        getSystemService(android.view.inputmethod.InputMethodManager::class.java)
            .hideSoftInputFromWindow(field.windowToken, 0)
        submit.text = getString(org.eimg.mboard.R.string.cancel)
        request = Offline.translate(this, input, my) receive@{ status ->
            if (version != generation || isDestroyed || isFinishing) return@receive
            if (status !is Status.Reading) {
                request = null
                submit.text = getString(org.eimg.mboard.R.string.translate)
            }
            when (status) {
                is Status.Reading -> message(status.message)
                is Status.Failure -> {
                    message(status.message)
                    if (status.setup) output.item(action("Manage files", true, ::openModels))
                }
                is Status.Result -> show(status.review)
            }
        }
    }

    private fun show(review: Translation, saved: Boolean = false) {
        last = review
        val note = sourceNote
        val version = generation
        val language = if (my) "my" else "en"
        with(output) {
            removeAllViews()
            title(if (saved) "Saved translation" else "Review translation")
            item(privateLabel(review.text, 19f).apply {
                background = tile(colors.card)
                setPadding(dp(16), dp(12), dp(16), dp(12))
                setTextIsSelectable(true)
            })
            note(review.explanation())
            item(action("Copy translation") { copyPrivate(review.text) })
            if (note != null && !saved) {
                item(action("Save translation with note", true) {
                    Notebook.run(context, { attach(note, language, review.text) }) { result ->
                        if (isFinishing || isDestroyed || generation != version) return@run
                        if (result.getOrNull() == true) show(review, true)
                        else output.note("Could not save. Check that the original note has not changed.")
                    }
                })
            }
        }
        if (!saved) output.post {
            output.requestRectangleOnScreen(android.graphics.Rect(0, 0, output.width, minOf(output.height, dp(240))))
        }
    }
}
