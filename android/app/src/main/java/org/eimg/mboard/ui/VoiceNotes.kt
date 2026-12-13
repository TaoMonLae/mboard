package org.eimg.mboard.ui

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.app.DatePickerDialog
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.*
import org.eimg.mboard.R
import org.eimg.mboard.speech.Note
import org.eimg.mboard.speech.Notebook
import org.eimg.mboard.speech.canRecord
import java.text.DateFormat
import java.util.Calendar

/** MSpeech Lite owns no audio files. Save is the only path into local history. */
class VoiceNotes : Activity() {
    private val prefs by lazy { Prefs(this) }
    private lateinit var controls: LinearLayout
    private lateinit var history: LinearLayout
    private lateinit var notice: TextView
    private lateinit var options: LinearLayout
    private var recorder: VoiceControls? = null
    private var review: EditText? = null
    private var current: Note? = null
    private var before = Long.MAX_VALUE
    private var from = 0L
    private var to = Long.MAX_VALUE
    private var generation = 0
    private var pending: Save? = null
    private val saving get() = pending != null
    // The worker owns only the data. All observer changes and delivery happen on main.
    private class Save {
        var complete: Boolean? = null
        var observer: (() -> Unit)? = null
        fun finish(success: Boolean) {
            complete = success
            observer?.invoke()
        }
    }
    private val day = DateFormat.getDateInstance(DateFormat.LONG)
    private val clock = DateFormat.getTimeInstance(DateFormat.SHORT)
    private class Draft(val note: Note?, val text: String, val save: Save?)

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        if (android.os.Build.VERSION.SDK_INT >= 33) {
            onBackInvokedDispatcher.registerOnBackInvokedCallback(
                android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT, ::leave)
        }
        page("MSpeech Lite", ::leave) {
            note("မြန်မာ • Offline voice notes")
            notice = label("", 15f, colors.accent, true).apply {
                accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
                visibility = View.GONE
            }
            item(notice)
            controls = column()
            item(controls, 14)
            note("Speak for up to 20 seconds. A pause ends the recording. Audio stays in memory. Only notes you save appear below.")
            options = column()
            item(options)
            history = column()
            item(history)
        }
        @Suppress("DEPRECATION")
        val draft = lastNonConfigurationInstance as? Draft
        if (draft == null) idle() else {
            review(draft.note, draft.text)
            draft.save?.let { observeSave(it) }
        }
    }

    @Deprecated("Keep a draft in RAM only")
    override fun onRetainNonConfigurationInstance(): Any? =
        review?.let {
            pending?.observer = null
            Draft(current, it.text.toString(), pending)
        }

    override fun onDestroy() {
        pending?.observer = null
        recorder?.dispose()
        super.onDestroy()
    }

    private fun observeSave(save: Save) {
        pending = save
        review?.isEnabled = false
        save.observer = {
            val ok = save.complete
            if (ok != null && !isDestroyed && !isFinishing && pending === save) {
                save.observer = null
                pending = null
                review?.isEnabled = true
                if (ok) {
                    idle()
                    resetFilter()
                    message("Note saved")
                } else message("Could not save. Copy your text or retry.")
            }
        }
        save.observer?.invoke()
    }

    override fun onResume() {
        super.onResume()
        updateOptions()
        listNotes()
    }

    override fun onPause() {
        if (recorder != null) {
            idle()
            message("Recording cancelled")
        }
        super.onPause()
    }

    private fun message(text: String) {
        notice.text = text
        notice.visibility = if (text.isEmpty()) View.GONE else View.VISIBLE
    }

    private fun updateOptions() {
        options.removeAllViews()
        val allowed = canRecord()
        with(options) {
            item(Switch(context).apply {
                setText(R.string.mic_toggle)
                setTextColor(colors.ink)
                textSize = 16f
                minimumHeight = dp(52)
                isChecked = prefs.flag("voice")
                setOnCheckedChangeListener { _, active ->
                    prefs.set("voice", active)
                    if (active && !canRecord()) permission()
                }
            }, 0)
            note("Off until enabled. Tap the mic in an ordinary text field to dictate. Keyboard dictation never enters voice note history.")
            if (!allowed) {
                item(action("Allow microphone access") { permission() })
                if (prefs.flag("askedMic") && !shouldShowRequestPermissionRationale(Manifest.permission.RECORD_AUDIO)) {
                    item(action("App permission settings") {
                        startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                            Uri.parse("package:$packageName")))
                    })
                }
            }
        }
    }

    private fun permission() {
        prefs.set("askedMic", true)
        requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 30)
    }

    override fun onRequestPermissionsResult(code: Int, permissions: Array<out String>, results: IntArray) {
        super.onRequestPermissionsResult(code, permissions, results)
        if (code != 30) return
        message(if (canRecord()) "Microphone ready. Tap Record to begin."
            else "Microphone is off. Saved notes are still available.")
        updateOptions()
    }

    private fun idle() {
        recorder?.dispose()
        recorder = null
        review = null
        current = null
        controls.removeAllViews()
        controls.background = tile(colors.card, 20)
        controls.setPadding(dp(16), dp(18), dp(16), dp(18))
        controls.gravity = Gravity.CENTER_HORIZONTAL
        controls.item(iconButton(R.drawable.ic_mic, "Record Burmese", colors.onAccent) {
            if (canRecord()) record() else permission()
        }.apply {
            background = ripple(colors.accent, 42)
            scaleType = ImageView.ScaleType.FIT_CENTER
            setPadding(dp(20), dp(20), dp(20), dp(20))
        }, 0, dp(80), dp(80))
        controls.item(label("Record  ·  အသံသွင်းရန်", 17f, colors.ink, true), 10, -2)
    }

    @Deprecated("System back on Android 8 through 12")
    override fun onBackPressed() = leave()

    private fun leave() {
        when {
            saving -> message("Saving note…")
            review != null -> discard()
            recorder != null -> idle()
            else -> finish()
        }
    }

    private fun discard() {
        if (saving) return
        val field = review ?: return
        if (field.text.toString() == current?.body.orEmpty()) return idle()
        AlertDialog.Builder(this).setTitle("Discard unsaved changes?")
            .setMessage("Only the text you last saved will remain in your notes.")
            .setNegativeButton("Keep editing", null)
            .setPositiveButton("Discard") { _, _ ->
                if (field === review && !saving) idle()
            }.show()
    }

    private fun record() {
        message("")
        controls.removeAllViews()
        recorder = VoiceControls(this, { idle() }) { review(null, it) }.also {
            controls.item(it, 0)
            it.listen()
        }
    }

    private fun review(note: Note?, text: String) {
        recorder?.dispose()
        recorder = null
        current = note
        message("")
        controls.removeAllViews()
        controls.setPadding(0, 0, 0, 0)
        controls.background = null
        val field = reviewField("Review transcript", Notebook.LIMIT).apply {
            setText(text)
            setSelection(text.length)
        }
        review = field
        with(controls) {
            item(label(if (note == null) "Review before saving" else "Edit saved note", 18f,
                colors.ink, true), 0)
            item(field)
            item(row().apply {
                weighted(action("Cancel", tap = ::discard))
                weighted(action("Copy") { copyPrivate(field.text.toString()) }, gap = 8)
                weighted(action("Save", true) {
                    val body = field.text.toString()
                    if (body.isBlank()) return@action message("Enter some text first.")
                    if (saving) return@action
                    val operation = Save()
                    observeSave(operation)
                    Notebook.run(context, { save(note, body) }) { operation.finish(it.isSuccess) }
                }, gap = 8)
            })
        }
        controls.post { controls.requestRectangleOnScreen(android.graphics.Rect(0, 0, controls.width, controls.height)) }
    }

    private fun resetFilter() {
        from = 0L
        to = Long.MAX_VALUE
        before = Long.MAX_VALUE
        listNotes()
    }

    private fun chooseDay() {
        val c = Calendar.getInstance()
        if (from != 0L) c.timeInMillis = from
        DatePickerDialog(this, { _, y, m, d ->
            c.clear()
            c.set(y, m, d)
            from = c.timeInMillis
            c.add(Calendar.DATE, 1)
            to = c.timeInMillis
            before = Long.MAX_VALUE
            listNotes()
        }, c.get(Calendar.YEAR), c.get(Calendar.MONTH), c.get(Calendar.DATE)).show()
    }

    private fun listNotes() {
        val version = ++generation
        val page = before
        val start = from
        val end = to
        Notebook.run(this, { list(page, start, end) }) { result ->
            if (version != generation || isFinishing || isDestroyed) return@run
            history.removeAllViews()
            val notes = result.getOrNull() ?: return@run message("Cannot open notes on this device.")
            with(history) {
                title("Saved notes")
                if (notes.isEmpty() && page == Long.MAX_VALUE && start == 0L) {
                    note("Save your first recording to see it here.")
                    return@run
                }
                item(row().apply {
                    weighted(action("Choose date") { chooseDay() })
                    if (start != 0L || page != Long.MAX_VALUE) {
                        weighted(action("Show all") { resetFilter() }, gap = 8)
                    } else weighted(action("Clear history") { confirm(null) }, gap = 8)
                })
                if (notes.isEmpty()) note("No notes here.")
                var last = ""
                for (record in notes) {
                    val date = day.format(record.created)
                    if (date != last) title(date, 16f)
                    last = date
                    item(card(record))
                }
                if (notes.size == 30) item(action("Older notes") {
                    before = notes.last().id
                    listNotes()
                })
            }
        }
    }

    private fun card(record: Note): View = column().apply {
        background = tile(colors.card)
        setPadding(dp(14), dp(12), dp(14), dp(14))
        item(row().apply {
            weighted(label(clock.format(record.created), 14f, colors.muted))
            addView(action("More") { menu(record) }, dp(84), -2)
        }, 0)
        val text = privateLabel(record.body, 18f).apply {
            maxLines = 5
            ellipsize = android.text.TextUtils.TruncateAt.END
            setTextIsSelectable(true)
        }
        item(text)
        item(row().apply {
            weighted(action("Copy") { copyPrivate(record.body) })
            weighted(action("Open") { reader(record) }, gap = 8)
        })
        item(action(if (record.translation == null) "Translate" else "View saved translation") {
            startActivity(Intent(this@VoiceNotes, Translate::class.java).putExtra("note", record.id))
        })
    }

    private fun reader(record: Note) {
        val scroll = ScrollView(this)
        scroll.addView(privateLabel(record.body, 18f).apply {
            setTextIsSelectable(true)
            setPadding(dp(20), dp(16), dp(20), dp(16))
        })
        AlertDialog.Builder(this).setTitle(day.format(record.created)).setView(scroll)
            .setPositiveButton("Copy") { _, _ -> copyPrivate(record.body) }
            .setNegativeButton("Close", null).create().apply {
                window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
                show()
            }
    }

    private fun menu(record: Note) {
        AlertDialog.Builder(this).setItems(arrayOf("Edit", "Share text", "Delete")) { _, i ->
            when (i) {
                0 -> if (recorder != null || review != null) message("Finish or cancel the current draft first.")
                    else review(record, record.body)
                1 -> startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_TEXT, record.body)
                }, "Share note"))
                2 -> confirm(record)
            }
        }.create().apply {
            window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
            show()
        }
    }

    private fun confirm(record: Note?) {
        if (review != null || saving) return message("Finish or cancel the current draft first.")
        AlertDialog.Builder(this).setTitle(if (record == null) "Delete all saved notes?" else "Delete this note?")
            .setMessage("This cannot be undone. Any saved translations will also be deleted.")
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Delete") { _, _ ->
                Notebook.run(this, { if (record == null) clear() else check(delete(record)) }) {
                    if (!isDestroyed && !isFinishing) {
                        if (it.isSuccess) resetFilter() else message("Could not delete. Please retry.")
                    }
                }
            }.show()
    }
}
