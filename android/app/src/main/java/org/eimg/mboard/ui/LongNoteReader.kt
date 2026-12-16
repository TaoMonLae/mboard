package org.eimg.mboard.ui

import android.app.AlertDialog
import android.app.Dialog
import android.content.Intent
import android.text.SpannableString
import android.text.style.BackgroundColorSpan
import android.view.View
import android.view.WindowManager
import android.widget.*
import androidx.core.widget.doAfterTextChanged
import org.eimg.mboard.R
import org.eimg.mboard.speech.Note
import org.eimg.mboard.speech.Notebook
import java.util.Locale

internal fun durationLabel(seconds: Int): String = if (seconds >= 3600)
    String.format(Locale.US, "%d:%02d:%02d", seconds / 3600, seconds / 60 % 60, seconds % 60)
else String.format(Locale.US, "%02d:%02d", seconds / 60, seconds % 60)

/** One displayed text drives search, speech, sharing and copy. Only the original can be edited. */
internal class LongNoteReader(
    private val host: VoiceNotes, private var note: Note, private val playback: NotePlayback,
    private val translator: Translator, private val edit: (Note, String) -> Unit, private val changed: () -> Unit
) {
    private val dialog = Dialog(host)
    private val paragraphs = host.column()
    private val scroll = ScrollView(host).apply { addView(paragraphs) }
    private val languages = host.column()
    private val audio = host.column()
    private val actions = host.row()
    private val search = host.reviewField("Search note", 200).apply {
        minLines = 1
        maxLines = 1
        visibility = View.GONE
        doAfterTextChanged { render() }
    }
    private var displayed = note.body
    private var review: NoteReview? = null
    fun dismiss() = dialog.dismiss()

    fun show(): Unit = with(host) {
        val content = column().apply {
            setPadding(dp(12), dp(8), dp(12), dp(12))
            setBackgroundColor(colors.card)
            item(row().apply {
                addView(iconButton(R.drawable.ic_close, "Close") { dialog.dismiss() }, dp(48), dp(48))
                weighted(label(durationLabel(note.seconds), 15f, colors.muted))
                addView(iconButton(R.drawable.ic_search, "Search") {
                    if (search.visibility == View.VISIBLE) {
                        search.setText("")
                        search.visibility = View.GONE
                    } else {
                        search.visibility = View.VISIBLE
                        search.requestFocus()
                    }
                }, dp(48), dp(48))
                addView(iconButton(R.drawable.ic_share, "Share text") {
                    startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_TEXT, displayed)
                    }, "Share note"))
                }, dp(48), dp(48))
            }, 0)
            item(search, 0)
            addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
            item(languages, 0)
            item(audio, 0)
            item(actions, 4)
        }
        dialog.window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        dialog.window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        dialog.setContentView(content)
        dialog.setOnDismissListener {
            playback.stop()
            review?.stop()
            changed()
        }
        display(note.body, true)
        dialog.show()
        dialog.window?.setLayout(-1, -1)
    }

    private fun display(text: String, speak: Boolean): Unit = with(host) {
        if (text != displayed) playback.stop()
        displayed = text
        actions.removeAllViews()
        with(actions) {
            if (review != null) weighted(action("Original") { original() })
            else {
                addView(iconButton(R.drawable.ic_edit, "Edit note") {
                    dialog.dismiss()
                    edit(note, note.body)
                }, dp(48), dp(48))
                addView(iconButton(R.drawable.ic_translate, "Translate") { translate() }, dp(48), dp(48))
                weighted(Space(host))
            }
            if (speak) addView(playback.speaker(audio, displayed, "Read note aloud"), dp(48), dp(48))
            addView(noteCopyButton("Copy note", displayed), dp(48), dp(48))
        }
        render()
    }

    private fun original() {
        review?.stop()
        review = null
        languages.removeAllViews()
        display(note.body, true)
    }

    private fun translate() {
        playback.stop()
        review = NoteReview(host, note.id, languages, translator, inlineSource = note.body, playback = playback,
            onDisplay = { result, direction ->
                display(result?.text ?: note.body, result == null || direction.incoming || direction.language == "en")
            })
        display(note.body, true)
        review?.start()
    }

    private fun render(): Unit = with(host) {
        paragraphs.removeAllViews()
        val query = search.text.toString().trim()
        val lines = Regex("[^\r\n]+").findAll(displayed)
        for (line in lines) {
            if (line.value.isBlank() || !line.value.contains(query, ignoreCase = true)) continue
            val text = SpannableString(line.value)
            if (query.isNotEmpty()) {
                var at = line.value.indexOf(query, ignoreCase = true)
                while (at >= 0) {
                    text.setSpan(BackgroundColorSpan(colors.soft), at, at + query.length, 0)
                    at = line.value.indexOf(query, at + query.length, ignoreCase = true)
                }
            }
            paragraphs.item(privateLabel("", 18f).apply {
                setText(text)
                setLineSpacing(dp(6).toFloat(), 1f)
                setPadding(dp(6), dp(4), dp(6), dp(4))
                setOnLongClickListener {
                    val options = if (review == null) arrayOf("Copy paragraph", "Edit paragraph")
                        else arrayOf("Copy paragraph")
                    AlertDialog.Builder(host).setItems(options) { _, which ->
                        if (which == 0) copyPrivate(line.value) else editParagraph(line)
                    }.show()
                    true
                }
            })
        }
        if (paragraphs.childCount == 0) paragraphs.note("No matches")
        scroll.scrollTo(0, 0)
    }

    private fun editParagraph(line: MatchResult): Unit = with(host) {
        playback.stop()
        val field = reviewField("Edit paragraph", Notebook.LIMIT - note.body.length + line.value.length)
        field.setText(line.value)
        val editor = AlertDialog.Builder(host).setView(field)
            .setNegativeButton("Cancel", null).setPositiveButton("Save", null).create()
        editor.window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        editor.show()
        val save = editor.getButton(AlertDialog.BUTTON_POSITIVE)
        save.setOnClickListener {
            val text = note.body.replaceRange(line.range, field.text.toString())
            if (text.isBlank()) return@setOnClickListener
            save.isEnabled = false
            val previous = note
            Notebook.run(host, { save(previous, text) }) {
                if (!dialog.isShowing) return@run
                if (it.isSuccess) {
                    note = previous.copy(body = text, translations = emptyMap(), language = null)
                    editor.dismiss()
                    display(text, true)
                } else {
                    save.isEnabled = true
                    field.error = "Could not save. Copy your changes and reopen the note."
                }
            }
        }
    }
}
