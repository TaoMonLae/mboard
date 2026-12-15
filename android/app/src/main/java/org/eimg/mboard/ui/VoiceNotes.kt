package org.eimg.mboard.ui

import android.Manifest
import android.app.AlertDialog
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.*
import androidx.activity.addCallback
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.eimg.mboard.R
import org.eimg.mboard.speech.Listening
import org.eimg.mboard.speech.Recording
import org.eimg.mboard.speech.VoiceUpdate
import org.eimg.mboard.speech.Note
import org.eimg.mboard.speech.Notebook
import org.eimg.mboard.speech.canRecord
import java.text.DateFormat
import java.time.Instant
import java.time.ZoneId

/** MSpeech Lite owns no audio files. Only finalized text goes into local history. */
class VoiceNotes : MBoardActivity() {
    private val tab by lazy { intent.getBooleanExtra(SPEECH_TAB, false) }
    private val playback by lazy { NotePlayback(this) }
    private var reader: TextReader? = null
    private var readerDraft = TextReader.Draft()
    private lateinit var paste: View
    private lateinit var modes: LinearLayout
    private lateinit var page: LinearLayout
    private lateinit var calendar: View
    private val calendarHost by lazy { FrameLayout(this) }
    private lateinit var bottomSpace: View
    private val prefs by lazy { Prefs(this) }
    private lateinit var controls: LinearLayout
    private lateinit var history: LinearLayout
    private val dock by lazy { column().apply { gravity = Gravity.CENTER } }
    private var hasHistory by mutableStateOf(false)
    private lateinit var notice: TextView
    private val clearNotice = Runnable { message("") }
    private lateinit var options: LinearLayout
    internal var createRecording: (android.content.Context, (VoiceUpdate) -> Unit) -> Recording = ::Listening
    private var recorder by mutableStateOf<Recording?>(null)
    private var processing = false
    private var startOnResume = false
    private val waveform by lazy { Levels(this, colors.onAccent) }
    private val live by lazy { privateLabel("", 21f).apply { gravity = Gravity.CENTER } }
    private var review by mutableStateOf<EditText?>(null)
    private var current: Note? = null
    private var before = Long.MAX_VALUE
    private var from = 0L
    private var to = Long.MAX_VALUE
    private var generation = 0
    internal var createTranslator: () -> Translator = ::reviewTranslator
    private var inlineReview: NoteReview? = null
    private var expanded: LinearLayout? = null
    private var restoreIcon: (() -> Unit)? = null

    private fun collapse() {
        inlineReview?.stop()
        inlineReview = null
        if (expanded != null) reserveRecorderSpace(false)
        expanded?.removeAllViews()
        expanded = null
        restoreIcon?.invoke()
        restoreIcon = null
    }

    // Keep the same scroll range, but put the gap outside the viewport during review.
    private fun reserveRecorderSpace(reserve: Boolean) {
        if (!tab) return
        val scroll = page.parent as ScrollView
        val layout = scroll.layoutParams as FrameLayout.LayoutParams
        layout.bottomMargin = if (reserve) bottomSpace.layoutParams.height else 0
        scroll.layoutParams = layout
        bottomSpace.visibility = if (reserve) View.GONE else View.VISIBLE
    }
    private var pending by mutableStateOf<Save?>(null)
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
        @Suppress("DEPRECATION")
        val retained = lastCustomNonConfigurationInstance as? Retained
        readerDraft = retained?.reader ?: TextReader.Draft()
        if (tab) {
            prefs.set(SPEECH_TAB, true)
            tabPage(true, ::home, dock) {
                brandHeader(true) {
                    addView(row().apply {
                        background = tile(colors.card, 24)
                        paste = iconButton(R.drawable.ic_clipboard, "Paste") { reader?.paste() }
                        addView(paste, dp(48), dp(48))
                        addView(calendar, dp(48), dp(48))
                        addView(speechMenu("MSpeech options", colors.accent) {
                            buildList {
                                add(SpeechAction("Manage Voices", R.drawable.ic_read_aloud,
                                    enabled = canModify) { manageVoices() })
                                add(SpeechAction("Help & Info", R.drawable.ic_help) {
                                    startActivity(Intent(this@VoiceNotes, Help::class.java))
                                })
                                if (reader == null) add(SpeechAction("Clear History…", R.drawable.ic_trash,
                                    enabled = hasHistory && canModify, destructive = true) { confirm(null) })
                            }
                        }, dp(48), dp(48))
                    })
                }
                notebook()
            }
        } else page("MSpeech Lite", ::leave) { notebook() }
        val draft = retained?.note
        if (draft == null) idle() else {
            if (draft.save?.automatic == null) review(draft.note, draft.text)
            draft.save?.let { observeSave(it) }
        }
        if (retained?.reading == true) switchReader(true)
    }

    private val canModify get() = review == null && recorder == null && !saving

    internal fun manageVoices() {
        if (!canModify) return
        playback.stop()
        reader?.hideKeyboard()
        startActivity(Intent(this, ReadingVoicesActivity::class.java))
    }

    private fun switchReader(open: Boolean) {
        if (!canModify || !tab || open == (reader != null)) return
        playback.stop()
        collapse()
        if (open) {
            reader = TextReader(this, playback, readerDraft).also {
                readerDraft = TextReader.Draft()
                page.item(it.panel, 16)
                (it.panel.layoutParams as LinearLayout.LayoutParams).weight = 1f
            }
        } else {
            reader?.let {
                readerDraft = it.snapshot()
                it.hideKeyboard()
                page.removeView(it.panel)
            }
            reader = null
        }
        renderRecorder()
        (page.parent as? ScrollView)?.scrollTo(0, 0)
    }

    private fun LinearLayout.notebook() {
        page = this
        if (tab) {
            modes = row().apply {
                background = tile(colors.soft, 26)
                weighted(action("Voice Notes") { switchReader(false) })
                weighted(action("Read Aloud") { switchReader(true) })
            }
            item(modes, 14)
        }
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
        bottomSpace = View(context)
        addView(bottomSpace, -1, 0)
        addView(calendarHost, 0, 0)
    }

    private data class Retained(val note: Draft?, val reader: TextReader.Draft, val reading: Boolean)

    @Deprecated("Keep a draft in RAM only")
    override fun onRetainCustomNonConfigurationInstance(): Any {
        val draft = (pending?.automatic ?: review?.text?.toString())?.let {
            pending?.observer = null
            Draft(current, it, pending)
        }
        return Retained(draft, reader?.snapshot() ?: readerDraft, reader != null)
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
        reader?.refreshVoice()
        updateOptions()
        listNotes()
        if (startOnResume) {
            startOnResume = false
            if (canRecord()) record()
        }
    }

    override fun onPause() {
        playback.stop()
        collapse()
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
        if (tab) {
            val reading = reader != null
            for (i in 0..1) {
                val selected = (i == 1) == reading
                (modes.getChildAt(i) as Button).apply {
                    isEnabled = canModify
                    isSelected = selected
                    alpha = if (canModify) 1f else .55f
                    background = ripple(if (selected) colors.accent else 0, 26)
                    setTextColor(if (selected) colors.onAccent else colors.ink)
                }
            }
            paste.visibility = if (reading) View.VISIBLE else View.GONE
            options.visibility = if (reading) View.GONE else View.VISIBLE
            if (reading) {
                calendar.visibility = View.GONE
                if (notice.visibility == View.VISIBLE) message("")
                controls.visibility = View.GONE
                dock.visibility = View.GONE
                history.visibility = View.GONE
                bottomSpace.visibility = View.GONE
                return
            }
        }
        val active = recorder != null || saving
        val compact = tab && (hasHistory || active)
        calendar.visibility = if (!active && review == null && hasHistory) View.VISIBLE else View.GONE
        history.visibility = if (canModify && hasHistory) View.VISIBLE else View.GONE
        dock.visibility = when {
            review != null || !compact -> View.GONE
            calendarHost.childCount > 0 -> View.INVISIBLE
            else -> View.VISIBLE
        }
        bottomSpace.visibility = if (review == null && compact) View.VISIBLE else View.GONE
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
        val ring = if (short) 4 else if (compact) 8 else 13
        val outer = diameter + 4 * ring
        val rings = FrameLayout(this).apply {
            background = tile((colors.accent and 0xffffff) or 0x0f000000, outer / 2)
            val inner = diameter + 2 * ring
            addView(View(context).apply {
                background = tile((colors.accent and 0xffffff) or 0x1a000000, inner / 2)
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
                    playback.stop()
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
        val bottom = if (short || resources.configuration.screenWidthDp >= 600) 12 else 24
        if (compact) {
            // Keep the last line clear of the floating control without painting a footer.
            dock.setPadding(0, 0, 0, dp(bottom))
            bottomSpace.layoutParams = LinearLayout.LayoutParams(-1, dp(outer + bottom + 12))
        } else {
            controls.setPadding(0, dp(8), 0, dp(8))
        }
        parent.item(rings, 0, dp(outer), dp(outer))
        if (!active && !compact) {
            parent.item(label("တို့ပြီး ပြောပါ", 21f, colors.ink, true), 18, -2)
        }
    }

    private fun leave() {
        when {
            reader != null -> switchReader(false)
            inlineReview != null -> collapse()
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
            if (live.isShown) {
                val scroll = controls.parent.parent as? ScrollView ?: return@post
                scroll.scrollTo(0, scroll.getChildAt(0).height)
            }
        }
    }

    private fun record() {
        playback.stop()
        if (recorder != null || review != null || saving || isFinishing) return
        collapse()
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
        playback.stop()
        collapse()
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

    private fun dismissCalendar() {
        calendarHost.removeAllViews()
        if (tab && hasHistory && review == null) dock.visibility = View.VISIBLE
    }

    private fun chooseDay() {
        playback.stop()
        val version = generation
        val zone = ZoneId.systemDefault()
        Notebook.run(this, { savedDays(zone) }) { result ->
            if (version != generation || isFinishing || isDestroyed || !canModify || calendarHost.childCount > 0) return@run
            val dates = result.getOrNull()
            if (dates.isNullOrEmpty()) return@run message("No saved dates available.", temporary = true)
            val selected = if (from == 0L) null else Instant.ofEpochMilli(from).atZone(zone).toLocalDate()
            dock.visibility = View.INVISIBLE
            calendarHost.addView(material {
                HistoryCalendar(dates, selected, ::dismissCalendar) { date ->
                    dismissCalendar()
                    from = date.atStartOfDay(zone).toInstant().toEpochMilli()
                    to = date.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
                    before = Long.MAX_VALUE
                    listNotes()
                }
            })
        }
    }

    private fun listNotes() {
        playback.stop()
        collapse()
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
        setPaddingRelative(dp(16), dp(4), dp(6), dp(12))
        val details = column()
        val audio = column()
        val version = generation
        var translated = record.translation != null
        fun caption() = if (translated) "View saved translation" else "Translate"
        item(row().apply {
            weighted(label(clock.format(record.created), 14f, colors.muted))
            addView(playback.speaker(audio, record.body, "Read note aloud") {
                canModify && version == generation && reader == null
            }, dp(48), dp(48))
            val button = iconButton(R.drawable.ic_translate, caption()) {}
            button.setOnClickListener {
                if (!canModify || version != generation || isFinishing) return@setOnClickListener
                val closing = expanded === details
                collapse()
                if (closing) return@setOnClickListener
                expanded = details
                reserveRecorderSpace(true)
                button.contentDescription = "Hide translation"
                button.isSelected = true
                button.background = ripple(colors.soft, 24)
                restoreIcon = {
                    button.contentDescription = caption()
                    button.isSelected = false
                    button.background = ripple(0, 24)
                }
                inlineReview = NoteReview(this@VoiceNotes, record.id, details, createTranslator(),
                    inlineSource = record.body, playback = playback) {
                    translated = true
                    if (expanded !== details) button.contentDescription = caption()
                }.also { it.start() }
            }
            addView(button, dp(48), dp(48))
            addView(noteCopyButton("Copy note", record.body), dp(48), dp(48))
            addView(speechMenu("Note options", colors.muted) { noteActions(record) }, dp(48), dp(48))
        }, 0)
        item(privateLabel(record.body, 18f).apply {
            maxLines = 5
            minHeight = dp(48)
            setPaddingRelative(0, dp(4), dp(10), dp(4))
            setLineSpacing(dp(7).toFloat(), 1f)
            ellipsize = android.text.TextUtils.TruncateAt.END
            background = ripple(0, 8)
            isFocusable = true
            setOnClickListener { reader(record, audio) }
        }, 0)
        item(audio, 0)
        item(details, 0)
    }

    private fun reader(record: Note, audio: LinearLayout) {
        collapse()
        val parent = audio.parent as LinearLayout
        val index = parent.indexOfChild(audio)
        parent.removeView(audio)
        val dialog = AlertDialog.Builder(this).create()
        val scroll = ScrollView(this)
        scroll.addView(column().apply {
            setPadding(dp(20), 0, dp(20), dp(16))
            item(label(day.format(record.created) + " · " + clock.format(record.created), 14f, colors.muted))
            item(privateLabel(record.body, 18f).apply {
                setTextIsSelectable(true)
                setLineSpacing(dp(7).toFloat(), 1f)
            })
        })
        val content = column().apply {
            item(row().apply {
                setPadding(dp(8), dp(8), dp(8), 0)
                addView(iconButton(R.drawable.ic_close, "Close", colors.muted) { dialog.dismiss() }, dp(48), dp(48))
                weighted(Space(context))
                addView(playback.speaker(audio, record.body, "Read note aloud"), dp(48), dp(48))
                addView(iconButton(R.drawable.ic_translate, "Translate") {
                    dialog.dismiss()
                    startActivity(Intent(this@VoiceNotes, Translate::class.java).putExtra("note", record.id))
                }, dp(48), dp(48))
                addView(noteCopyButton("Copy note", record.body), dp(48), dp(48))
            }, 0)
            addView(scroll, LinearLayout.LayoutParams(-1, -2, 1f))
            item(audio, 0)
        }
        dialog.setView(content)
        dialog.setOnDismissListener {
            content.removeView(audio)
            parent.addView(audio, index)
        }
        dialog.window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        dialog.show()
    }

    private fun noteActions(record: Note) = listOf(
        SpeechAction("Edit", R.drawable.ic_edit, enabled = canModify) {
            if (canModify) review(record, record.body)
        },
        SpeechAction("Share text", R.drawable.ic_share) {
            startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT, record.body)
            }, "Share note"))
        },
        SpeechAction("Delete", R.drawable.ic_trash, enabled = canModify, destructive = true) {
            confirm(record)
        }
    )

    private fun confirm(record: Note?) {
        playback.stop()
        if (!canModify) return message("လက်ရှိစာကို အရင်သိမ်းပါ သို့မဟုတ် Cancel ကို နှိပ်ပါ။")
        AlertDialog.Builder(this).setTitle(if (record == null) "Delete all saved notes?" else "Delete this note?")
            .setMessage("ဖျက်ပြီးပါက ပြန်ယူ၍ မရပါ။ သိမ်းထားသော ဘာသာပြန်ချက်များကိုလည်း ဖျက်ပါမည်။")
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Delete") { _, _ ->
                collapse()
                Notebook.run(this, { if (record == null) clear() else check(delete(record)) }) {
                    if (!isDestroyed && !isFinishing) {
                        if (it.isSuccess) resetFilter() else message("Could not delete. Please retry.")
                    }
                }
            }.show()
    }
}
