package org.eimg.mboard.ui

import android.content.ClipboardManager
import android.content.Context
import android.os.Bundle
import android.view.View
import android.view.WindowManager
import android.widget.*
import org.eimg.mboard.R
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

internal fun Translation.explanation() = when {
    uncertain -> "စာအချို့ကို ဘာသာမပြန်ဘဲ မူရင်းအတိုင်း ထားနိုင်ပါသည်။ စစ်ဆေးပြီးမှ အသုံးပြုပါ။"
    retried -> "ပုဒ်ဖြတ်ပုံပြောင်း၍ ထပ်မံဘာသာပြန်ထားပါသည်။ အဓိပ္ပာယ်ကို စစ်ဆေးပါ။"
    else -> "ဘာသာပြန်ရာတွင် လွဲချော်မှုများ ရှိနိုင်ပါသည်။ စစ်ဆေးပြီးမှ အသုံးပြုပါ။"
}

class Translate : MBoardActivity() {
    private lateinit var field: TextView
    private lateinit var switch: Button
    private lateinit var language: Button
    private var card: ModelCard? = null
    private val modelListener: (ModelStatus) -> Unit = { state ->
        card?.show(state)
        if (state.ready && state.busy == null && card != null) translate()
    }
    private lateinit var output: LinearLayout
    private lateinit var submit: Button
    private var sourceNote: Note? = null
    private var direction = Direction(false)
    private var request: TranslationJob? = null
    private var last: Translation? = null
    private var lastSaved = false
    private var generation = 0
    private var waitingForPack = false
    private data class Draft(val note: Note, val direction: Direction, val review: Translation?, val saved: Boolean, val setup: Boolean)

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        val id = intent.getLongExtra("note", -1)
        if (id <= 0) return finish()
        page("Translate note") {
            language = settingRow("Choose language", kind = RowKind.CHOICE) {
                chooseLanguage(direction) {
                    select(it)
                    translate()
                }
            }.apply { isEnabled = false }
            item(language)
            switch = action("Switch direction") {
                resetOutput()
                select(Direction(!direction.incoming))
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
        val saved = lastCustomNonConfigurationInstance as? Draft
        if (saved != null && saved.note.id == id) {
            bind(saved.note, saved.direction)
            if (saved.setup) setupModel()
            saved.review?.let { show(it, saved.saved) }
        } else Notebook.run(this, { find(id) }) { result ->
            if (isDestroyed || isFinishing) return@run
            val note = result.getOrNull()
            if (note == null) message("Note is no longer available.")
            else {
                bind(note, note.language?.let { Direction.saved(it) } ?:
                    if (Passage.toBurmese(note.body)) Direction(true) else Languages.preferred(this))
                note.translation?.let { show(Translation(it, false, false), true) } ?: translate()
            }
        }
    }

    private fun bind(note: Note, route: Direction) {
        sourceNote = note
        field.text = note.body
        select(route)
        language.isEnabled = true
        switch.isEnabled = true
        submit.isEnabled = true
    }

    @Deprecated("Retain the review in RAM across configuration changes")
    override fun onRetainCustomNonConfigurationInstance(): Any? = sourceNote?.let { Draft(it, direction, last, lastSaved, card != null) }

    override fun onStart() {
        super.onStart()
        if (card != null) Offline.observe(this, modelListener)
        if (waitingForPack) translate()
    }

    override fun onStop() {
        Offline.forget(modelListener)
        if (request != null) resetOutput()
        super.onStop()
    }

    private fun select(route: Direction) {
        direction = route
        language.text = route.label
        language.contentDescription = route.label + ". Choose language"
        submit.text = if (route.extra) "Translate with Google" else getString(org.eimg.mboard.R.string.translate)
    }

    private fun setupModel() {
        output.removeAllViews()
        submit.visibility = View.GONE
        card = ModelCard(this).also { output.item(it.view) }
        Offline.observe(this, modelListener)
        output.post { output.requestRectangleOnScreen(android.graphics.Rect(0, 0, output.width, output.height)) }
    }

    private fun installPack(route: Direction) {
        val token = generation
        message(packPrompt(route))
        output.item(action("Download ${route.name}", true) {
            if (token != generation) return@action
            waitingForPack = true
            message("Downloading ${route.name}…")
            Languages.change(this, route.language, false) { success ->
                if (token != generation || isFinishing || isDestroyed) return@change
                if (!lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED)) return@change
                waitingForPack = false
                if (success) translate() else {
                    message("Could not download ${route.name}. Check your connection and storage.")
                    output.item(action("Try again", true) { if (token == generation) installPack(route) })
                }
            }
        })
    }

    private fun resetOutput() {
        Offline.forget(modelListener)
        card = null
        waitingForPack = false
        submit.visibility = View.VISIBLE
        generation++
        request?.cancel()
        request = null
        last = null
        lastSaved = false
        select(direction)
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
        request = Offline.translate(this, input, direction) receive@{ status ->
            if (version != generation || isDestroyed || isFinishing) return@receive
            if (status !is Status.Reading) {
                request = null
                select(direction)
            }
            when (status) {
                is Status.Reading -> message(status.message)
                is Status.Failure -> {
                    message(status.message)
                    if (status.setup) setupModel()
                    status.missing?.let(::installPack)
                }
                is Status.Result -> {
                    Languages.remember(this, direction)
                    show(status.review)
                }
            }
        }
    }

    private fun show(review: Translation, saved: Boolean = false) {
        last = review
        lastSaved = saved
        val note = sourceNote
        val version = generation
        val language = direction.savedCode
        with(output) {
            removeAllViews()
            title(if (saved) "Saved translation" else "Review translation")
            item(privateLabel(review.text, 19f).apply {
                isSaveEnabled = false
                background = tile(colors.card)
                setPadding(dp(16), dp(12), dp(16), dp(12))
                setTextIsSelectable(true)
            })
            if (direction.extra) item(ImageView(context).apply {
                setImageDrawable(context.translationBadge())
                contentDescription = "Translated by Google"
                scaleType = ImageView.ScaleType.FIT_CENTER
            }, 6, dp(122), dp(16))
            note(review.explanation())
            item(action(getString(R.string.copy_translation)) {}.apply {
                accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
                val restore = Runnable { setText(R.string.copy_translation) }
                setOnClickListener {
                    removeCallbacks(restore)
                    if (copyPrivate(review.text)) {
                        setText(R.string.copied_check)
                        postDelayed(restore, COPY_CONFIRMATION_MS)
                    } else restore.run()
                }
            })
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
