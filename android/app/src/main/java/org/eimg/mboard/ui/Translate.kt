package org.eimg.mboard.ui

import android.app.Activity
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Bundle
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
    uncertain -> "စာအချို့ကို ဘာသာမပြန်ဘဲ မူရင်းအတိုင်း ထားနိုင်ပါသည်။ စစ်ဆေးပြီးမှ အသုံးပြုပါ။"
    retried -> "ပုဒ်ဖြတ်ပုံပြောင်း၍ ထပ်မံဘာသာပြန်ထားပါသည်။ အဓိပ္ပာယ်ကို စစ်ဆေးပါ။"
    else -> "ဘာသာပြန်ရာတွင် လွဲချော်မှုများ ရှိနိုင်ပါသည်။ စစ်ဆေးပြီးမှ အသုံးပြုပါ။"
}

class Translate : Activity() {
    private lateinit var field: TextView
    private lateinit var switch: Button
    private lateinit var output: LinearLayout
    private lateinit var submit: Button
    private var sourceNote: Note? = null
    private var my = false
    private var request: TranslationJob? = null
    private var last: Translation? = null
    private var lastSaved = false
    private var generation = 0
    private data class Draft(val note: Note, val my: Boolean, val review: Translation?, val saved: Boolean)

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        val id = intent.getLongExtra("note", -1)
        if (id <= 0) return finish()
        page("Translate note") {
            switch = action(direction(false)) {
                resetOutput()
                select(!my)
            }.apply { isEnabled = false }
            item(switch)
            field = privateLabel("", 18f).apply {
                background = tile(colors.card)
                setPadding(dp(16), dp(12), dp(16), dp(12))
                setTextIsSelectable(true)
                isSaveEnabled = false
            }
            item(field)
            submit = action(getString(org.eimg.mboard.R.string.translate), true) {
                if (request != null) resetOutput() else translate()
            }.apply { isEnabled = false }
            item(submit, 12)
            output = column()
            item(output)
        }
        @Suppress("DEPRECATION")
        val saved = lastNonConfigurationInstance as? Draft
        if (saved != null && saved.note.id == id) {
            bind(saved.note, saved.my)
            saved.review?.let { show(it, saved.saved) }
        } else Notebook.run(this, { find(id) }) { result ->
            if (isDestroyed || isFinishing) return@run
            val note = result.getOrNull()
            if (note == null) message("Note is no longer available.")
            else {
                bind(note, note.language?.let { it == "my" } ?: Passage.toBurmese(note.body))
                note.translation?.let { show(Translation(it, false, false), true) }
            }
        }
    }

    private fun bind(note: Note, toMy: Boolean) {
        sourceNote = note
        field.text = note.body
        select(toMy)
        switch.isEnabled = true
        submit.isEnabled = true
    }

    @Deprecated("Retain the review in RAM across configuration changes")
    override fun onRetainNonConfigurationInstance(): Any? = sourceNote?.let { Draft(it, my, last, lastSaved) }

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
        lastSaved = false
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
        val input = sourceNote?.body ?: return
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
        lastSaved = saved
        val note = sourceNote
        val version = generation
        val language = if (my) "my" else "en"
        with(output) {
            removeAllViews()
            title(if (saved) "Saved translation" else "Review translation")
            item(privateLabel(review.text, 19f).apply {
                isSaveEnabled = false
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
                        if (result.getOrNull() == true) {
                            sourceNote = note.copy(translation = review.text, language = language)
                            show(review, true)
                        } else output.note("Could not save. Check that the original note has not changed.")
                    }
                })
            }
        }
        if (!saved) output.post {
            output.requestRectangleOnScreen(android.graphics.Rect(0, 0, output.width, minOf(output.height, dp(240))))
        }
    }
}
