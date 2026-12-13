package org.eimg.mboard.ui

import android.Manifest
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
import androidx.activity.addCallback
import org.eimg.mboard.R
import org.eimg.mboard.speech.Listening
import org.eimg.mboard.speech.Recording
import org.eimg.mboard.speech.VoiceUpdate
import org.eimg.mboard.speech.Note
import org.eimg.mboard.speech.Notebook
import org.eimg.mboard.speech.canRecord
import java.text.DateFormat
import java.util.Calendar

/** MSpeech Lite owns no audio files. Only finalized text goes into local history. */
class VoiceNotes : MBoardActivity() {
    private val tab by lazy { intent.getBooleanExtra(SPEECH_TAB, false) }
    private lateinit var calendar: View
    private val prefs by lazy { Prefs(this) }
    private lateinit var controls: LinearLayout
    private lateinit var history: LinearLayout
    private val dock by lazy { column().apply { gravity = Gravity.CENTER } }
    private var hasHistory = false
    private lateinit var notice: TextView
    private val clearNotice = Runnable { message("") }
    private lateinit var options: LinearLayout
    internal var createRecording: (android.content.Context, (VoiceUpdate) -> Unit) -> Recording = ::Listening
    private var recorder: Recording? = null
    private var processing = false
    private var startOnResume = false
    private val waveform by lazy { Levels(this, colors.onAccent) }
    private val live by lazy { privateLabel("", 21f) }
    private var review: EditText? = null
    private var current: Note? = null
    private var before = Long.MAX_VALUE
    private var from = 0L
    private var to = Long.MAX_VALUE
    private var generation = 0
    private var pending: Save? = null
    private val saving get() = pending != null
    // The worker owns only the data. All observer changes and delivery happen on main.
    private class Save(val automatic: String? = null) {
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
        onBackPressedDispatcher.addCallback(this) { leave() }
        calendar = iconButton(R.drawable.ic_calendar, "Choose date") { chooseDay() }.apply {
            visibility = View.GONE
        }
        if (tab) {
            prefs.set(SPEECH_TAB, true)
            tabPage(true, ::home, dock) {
                brandHeader(true) {
                    addView(calendar, dp(48), dp(48))
                    val menu = iconButton(R.drawable.ic_overflow, "MSpeech options") {}
                    menu.setOnClickListener { overflow(it) }
                    addView(menu, dp(48), dp(48))
                }
                notebook()
            }
        } else page("MSpeech Lite", ::leave) { notebook() }
        @Suppress("DEPRECATION")
        val draft = lastCustomNonConfigurationInstance as? Draft
        if (draft == null) idle() else {
            if (draft.save?.automatic == null) review(draft.note, draft.text)
            draft.save?.let { observeSave(it) }
        }
    }

    private fun overflow(anchor: View) {
        PopupMenu(this, anchor).apply {
            menu.add("Help & Info").setOnMenuItemClickListener {
                startActivity(Intent(this@VoiceNotes, Help::class.java))
                true
            }
            menu.add(0, android.view.Menu.FIRST, 0, "Clear History…").apply {
                isEnabled = hasHistory && review == null && recorder == null && !saving
            }.setOnMenuItemClickListener {
                confirm(null)
                true
            }
            show()
        }
    }

    private fun LinearLayout.notebook() {
        options = column()
        item(options, 0)
        notice = label("", 15f, colors.accent, true).apply {
            accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
            visibility = View.GONE
        }
        item(notice)
        controls = column()
        controls.gravity = Gravity.CENTER
        addView(controls, LinearLayout.LayoutParams(-1, -2, 1f).apply { topMargin = dp(14) })
        history = column()
        item(history)
        history.visibility = View.GONE
    }

    @Deprecated("Keep a draft in RAM only")
    override fun onRetainCustomNonConfigurationInstance(): Any? =
        (pending?.automatic ?: review?.text?.toString())?.let {
            pending?.observer = null
            Draft(current, it, pending)
        }

    override fun onDestroy() {
        pending?.observer = null
        notice.removeCallbacks(clearNotice)
        recorder?.cancel()
        super.onDestroy()
    }

    private fun observeSave(save: Save) {
        pending = save
        if (save.automatic != null) {
            live.text = save.automatic
            renderRecorder()
        }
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
                    history.post { (history.parent?.parent as? ScrollView)?.scrollTo(0, 0) }
                    message("Note saved", temporary = true)
                } else {
                    save.automatic?.let { review(null, it) }
                    message("စာကို မသိမ်းနိုင်သေးပါ။ ကူးယူထားပါ သို့မဟုတ် ပြန်သိမ်းပါ။")
                }
            }
        }
        save.observer?.invoke()
    }

    override fun onResume() {
        super.onResume()
        updateOptions()
        listNotes()
        if (startOnResume) {
            startOnResume = false
            if (canRecord()) record()
        }
    }

    override fun onPause() {
        if (recorder != null) {
            idle()
            message("Recording cancelled", temporary = true)
        }
        super.onPause()
    }

    private fun message(text: String, temporary: Boolean = false) {
        notice.removeCallbacks(clearNotice)
        if (temporary) notice.postDelayed(clearNotice, 4000)
        notice.text = text
        notice.visibility = if (text.isEmpty()) View.GONE else View.VISIBLE
    }

    private fun updateOptions() {
        options.removeAllViews()
        val allowed = canRecord()
        if (allowed || !prefs.flag("askedMic")) return
        with(options) {
            if (!shouldShowRequestPermissionRationale(Manifest.permission.RECORD_AUDIO)) {
                item(action("Settings") {
                    startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        Uri.parse("package:$packageName")))
                })
            }
        }
    }

    private fun permission() {
        prefs.set("askedMic", true)
        requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 30)
    }

    override fun onRequestPermissionsResult(code: Int, permissions: Array<String>, results: IntArray) {
        super.onRequestPermissionsResult(code, permissions, results)
        if (code != 30) return
        startOnResume = canRecord() && results.singleOrNull() == android.content.pm.PackageManager.PERMISSION_GRANTED
        message(if (canRecord()) "" else "မိုက်ခရိုဖုန်း အသုံးပြုခွင့် ပေးပါ။")
        updateOptions()
    }

    private fun idle() {
        val previous = recorder
        recorder = null
        previous?.cancel()
        processing = false
        live.text = ""
        review = null
        current = null
        renderRecorder()
    }

    private fun renderRecorder() {
        val active = recorder != null || saving
        val compact = tab && (hasHistory || active)
        calendar.visibility = if (!active && review == null && hasHistory) View.VISIBLE else View.GONE
        history.visibility = if (review == null && hasHistory) View.VISIBLE else View.GONE
        dock.visibility = if (review == null && compact) View.VISIBLE else View.GONE
        controls.visibility = if (review == null && compact && !active) View.GONE else View.VISIBLE
        if (review != null) return
        controls.removeAllViews()
        dock.removeAllViews()
        (waveform.parent as? android.view.ViewGroup)?.removeView(waveform)
        if (active) {
            controls.item(live, 10)
            revealDraft()
        }
        val parent = if (compact) dock else controls
        val short = resources.configuration.screenHeightDp < 440
        val diameter = when {
            compact && short -> 48
            compact -> 64
            short -> 72
            else -> 112
        }
        val ring = if (short) 4 else if (compact) 6 else 14
        val outer = diameter + 4 * ring
        val rings = FrameLayout(this).apply {
            background = tile(colors.soft, if (compact) outer / 2 else outer / 3)
            val inner = diameter + 2 * ring
            addView(View(context).apply {
                background = tile((colors.accent and 0xffffff) or 0x20000000, if (compact) inner / 2 else inner / 3)
            }, FrameLayout.LayoutParams(dp(inner), dp(inner), Gravity.CENTER))
            val size = FrameLayout.LayoutParams(dp(diameter), dp(diameter), Gravity.CENTER)
            val inset = dp((diameter * 2) / 7)
            when {
                processing || saving -> addView(ProgressBar(context).apply {
                    background = tile(colors.accent, diameter / 2)
                    indeterminateTintList = android.content.res.ColorStateList.valueOf(colors.onAccent)
                    setPadding(inset, inset, inset, inset)
                    contentDescription = if (saving) "Saving note" else getString(R.string.mic_reading)
                }, size)
                recorder != null -> addView(waveform.apply {
                    background = ripple(colors.accent, diameter / 2)
                    setPadding(inset / 2, inset / 2, inset / 2, inset / 2)
                    contentDescription = getString(R.string.mic_stop)
                    isFocusable = true
                    setOnClickListener { stopRecording() }
                }, size)
                else -> addView(iconButton(R.drawable.ic_mic, "Record Burmese", colors.onAccent) {
                    if (canRecord()) record() else permission()
                }.apply {
                    background = ripple(colors.accent, diameter / 2)
                    scaleType = ImageView.ScaleType.FIT_CENTER
                    setPadding(inset, inset, inset, inset)
                }, size)
            }
        }
        if (active && android.animation.ValueAnimator.areAnimatorsEnabled()) {
            rings.scaleX = .85f
            rings.scaleY = .85f
            rings.animate().scaleX(1f).scaleY(1f).setDuration(260)
                .setInterpolator(android.view.animation.OvershootInterpolator(1.15f)).start()
        }
        val padding = dp(if (short) 2 else 8)
        parent.setPadding(0, padding, 0, padding)
        parent.item(rings, 0, dp(outer), dp(outer))
        if (!active && !compact) {
            parent.item(label("တို့ပြီး ပြောပါ", 21f, colors.ink, true), 18, -2)
            parent.item(label("ပြောပြီး ခဏနားလျှင် စာကို ဤစက်တွင် အလိုအလျောက် သိမ်းပါမည်။",
                13f, colors.muted).apply { gravity = Gravity.CENTER }, 4)
        }
    }

    private fun leave() {
        when {
            saving -> message("Saving note…")
            review != null -> discard()
            recorder != null -> idle()
            else -> home()
        }
    }

    private fun home() {
        if (saving) return message("Saving note…")
        if (review != null) return discard(::home)
        recorder?.cancel()
        recorder = null
        if (tab) prefs.set(SPEECH_TAB, false)
        finish()
    }

    private fun discard(after: () -> Unit = {}) {
        if (saving) return
        val field = review ?: return
        fun confirmed() {
            if (field !== review || saving) return
            idle()
            after()
        }
        if (field.text.toString() == current?.body.orEmpty()) return confirmed()
        AlertDialog.Builder(this).setTitle("Discard unsaved changes?")
            .setMessage("နောက်ဆုံးသိမ်းထားသော စာသာ ကျန်ပါမည်။")
            .setNegativeButton("Keep editing", null)
            .setPositiveButton("Discard") { _, _ ->
                confirmed()
            }.show()
    }

    private fun revealDraft() {
        live.post {
            if (live.isShown) live.requestRectangleOnScreen(
                android.graphics.Rect(0, maxOf(0, live.height - dp(64)), live.width, live.height))
        }
    }

    private fun record() {
        if (recorder != null || review != null || saving || isFinishing) return
        message("")
        waveform.reset()
        live.setText(R.string.mic_recording)
        lateinit var session: Recording
        session = createRecording(this) { event ->
            if (recorder === session && !isDestroyed && !isFinishing) {
                when (event) {
                    is VoiceUpdate.Meter -> waveform.push(event.level)
                    is VoiceUpdate.Draft -> if (!processing) {
                        live.text = event.text
                        revealDraft()
                    }
                    VoiceUpdate.Reading -> showProcessing()
                    is VoiceUpdate.Problem -> {
                        idle()
                        message(event.description, temporary = true)
                    }
                    is VoiceUpdate.Result -> {
                        recorder = null
                        processing = false
                        if (event.text.isBlank() || !canRecord()) {
                            idle()
                            message("စကားသံ မကြားရပါ။ ပြန်ပြောကြည့်ပါ။", temporary = true)
                        } else {
                            val operation = Save(event.text)
                            observeSave(operation)
                            Notebook.run(applicationContext, { save(null, event.text) }) {
                                operation.finish(it.isSuccess)
                            }
                        }
                    }
                }
            }
        }
        recorder = session
        renderRecorder()
        session.start()
    }

    private fun showProcessing() {
        if (processing) return
        processing = true
        renderRecorder()
    }

    private fun stopRecording() {
        val session = recorder ?: return
        if (processing) return
        showProcessing()
        session.stop()
    }

    private fun review(note: Note?, text: String) {
        recorder?.cancel()
        recorder = null
        current = note
        message("")
        controls.removeAllViews()
        controls.setPadding(0, 0, 0, 0)
        controls.background = null
        val field = reviewField("ဒီနေရာမှာ စာကို စစ်ဆေးပြင်ဆင်ပါ။", Notebook.LIMIT).apply {
            setText(text)
            setSelection(text.length)
        }
        review = field
        renderRecorder()
        with(controls) {
            item(label(if (note == null) "မသိမ်းရသေးသော စာ" else "သိမ်းထားသောစာကို ပြင်ရန်", 18f,
                colors.ink, true), 0)
            item(field)
            item(row().apply {
                weighted(action("Cancel") { discard() })
                weighted(action("Copy") { copyPrivate(field.text.toString()) }, gap = 8)
                weighted(action("Save", true) {
                    val body = field.text.toString()
                    if (body.isBlank()) return@action message("စာအရင်ရေးပါ။")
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
            val notes = result.getOrNull()
            if (notes == null) {
                hasHistory = false
                renderRecorder()
                return@run message("Cannot open notes on this device.")
            }
            with(history) {
                val filtered = start != 0L || page != Long.MAX_VALUE
                if (!filtered) hasHistory = notes.isNotEmpty()
                renderRecorder()
                if (!hasHistory) return@run
                if (start != 0L && notes.isEmpty()) note(day.format(start))
                if (!tab || filtered) item(row().apply {
                    if (!tab) weighted(action("Choose date") { chooseDay() })
                    if (filtered) weighted(action("Show all") { resetFilter() }, gap = if (tab) 0 else 8)
                    else weighted(action("Clear History…") { confirm(null) }, gap = 8)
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
        background = tile(colors.card, 24)
        setPadding(dp(14), dp(2), dp(6), dp(8))
        item(row().apply {
            weighted(label(clock.format(record.created), 14f, colors.accent, true))
            val translation = if (record.translation == null) "Translate" else "View saved translation"
            addView(iconButton(R.drawable.ic_translate, translation) {
                startActivity(Intent(this@VoiceNotes, Translate::class.java).putExtra("note", record.id))
            }, dp(48), dp(48))
            addView(iconButton(R.drawable.ic_copy, "Copy note") { copyPrivate(record.body) }, dp(48), dp(48))
            addView(iconButton(R.drawable.ic_overflow, "Note options", colors.muted) { menu(record) },
                dp(48), dp(48))
        }, 0)
        item(privateLabel(record.body, 18f).apply {
            maxLines = 5
            minHeight = dp(48)
            setPadding(0, 0, dp(8), dp(4))
            ellipsize = android.text.TextUtils.TruncateAt.END
            background = ripple(0, 8)
            isFocusable = true
            setOnClickListener { reader(record) }
        }, 0)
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
                0 -> if (recorder != null || review != null) message("လက်ရှိစာကို အရင်သိမ်းပါ သို့မဟုတ် Cancel ကို နှိပ်ပါ။")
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
        if (review != null || saving || recorder != null) return message("လက်ရှိစာကို အရင်သိမ်းပါ သို့မဟုတ် Cancel ကို နှိပ်ပါ။")
        AlertDialog.Builder(this).setTitle(if (record == null) "Delete all saved notes?" else "Delete this note?")
            .setMessage("ဖျက်ပြီးပါက ပြန်ယူ၍ မရပါ။ သိမ်းထားသော ဘာသာပြန်ချက်များကိုလည်း ဖျက်ပါမည်။")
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
