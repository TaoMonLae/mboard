package org.eimg.mboard.ui

import android.app.AlertDialog
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.view.Gravity
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.*
import androidx.core.widget.doAfterTextChanged
import org.eimg.mboard.R
import org.eimg.mboard.speech.BurmeseVoice
import org.eimg.mboard.speech.ReadingVoices
import org.eimg.mboard.translation.Passage

/** The label announces state changes. The native spinner only runs during preparation. */
internal class SpeechStatus(context: Context) : LinearLayout(context) {
    private val spinner = context.speechProgress()
    private val label = context.label("", 14f, context.colors.muted).apply {
        accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
    }

    init {
        gravity = Gravity.CENTER_VERTICAL
        minimumHeight = context.dp(40)
        addView(spinner, LayoutParams(context.dp(20), context.dp(20)).apply { marginEnd = context.dp(8) })
        addView(label)
    }

    fun show(status: String) {
        val preparing = status == BurmeseVoice.PREPARING
        visibility = if (status.isEmpty()) GONE else VISIBLE
        spinner.visibility = if (preparing) VISIBLE else GONE
        label.text = status
        label.setTextColor(if (preparing) context.colors.accent else context.colors.muted)
        background = if (preparing) context.tile(context.colors.soft, 22) else null
        val inset = if (preparing) context.dp(12) else 0
        setPadding(inset, context.dp(6), inset, context.dp(6))
    }
}

/** Only the visible source owns a player. No speech engine per history row. */
internal class NotePlayback(private val host: MBoardActivity) {
    private var engine: BurmeseVoice? = null
    private var focus: AudioFocusRequest? = null
    private var listener: ((String, Boolean, Boolean) -> Unit)? = null
    private var owner: View? = null
    private var speed = 1f
    private val audio by lazy { host.getSystemService(AudioManager::class.java) }

    fun stop(target: View? = null) {
        if (target != null && target !== owner) return
        release()
        listener?.invoke("", false, false)
        listener = null
        owner = null
    }

    private fun release() {
        engine?.cancel()
        engine = null
        focus?.let { audio.abandonAudioFocusRequest(it) }
        focus = null
    }

    fun play(target: View, text: String, report: (String, Boolean, Boolean) -> Unit, savedNote: Boolean = false) {
        if (target === owner && engine != null) {
            engine?.toggle()
            return
        }
        stop()
        owner = target
        listener = report
        val sections = try {
            if (savedNote) Passage.sections(text).filter { it.isNotBlank() }
            else listOf(text.also { Passage.validate(it) })
        } catch (e: Passage.Problem) {
            report(if (e.oversized) BurmeseVoice.LIMIT_MESSAGE else e.explanation, false, false)
            return
        }
        if (sections.isEmpty()) return report("No readable text", false, false)
        var index = 0
        lateinit var request: AudioFocusRequest
        request = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
            .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
            .setOnAudioFocusChangeListener { change ->
                if (change < 0 && focus === request) stop()
            }.build()
        if (audio.requestAudioFocus(request) != AudioManager.AUDIOFOCUS_REQUEST_GRANTED) {
            report("Couldn’t start playback. Try again.", false, false)
            return
        }
        focus = request
        lateinit var voice: BurmeseVoice
        voice = BurmeseVoice(host) { status, active ->
            if (engine === voice) {
                if (!active && status.isEmpty() && index < sections.lastIndex) {
                    voice.play(sections[++index])
                } else {
                    report(status, active, voice.paused)
                    if (!active) release()
                }
            }
        }
        engine = voice
        voice.speed = speed
        voice.play(sections.first())
    }

    fun speeds() = host.row().apply {
        background = context.tile(context.colors.soft, 22)
        val rates = listOf(0.8f, 1f, 1.2f)
        fun paint() {
            rates.forEachIndexed { i, rate ->
                val selected = rate == speed
                (getChildAt(i) as Button).apply {
                    isSelected = selected
                    background = context.ripple(if (selected) context.colors.accent else 0, 22)
                    setTextColor(if (selected) context.colors.onAccent else context.colors.ink)
                }
            }
        }
        rates.forEach { rate ->
            weighted(context.action(if (rate == 1f) "1×" else "$rate×") {
                speed = rate
                engine?.speed = rate
                paint()
            }.apply {
                setPadding(0, 0, 0, 0)
                minimumHeight = context.dp(44)
                textSize = 14f
            })
        }
        paint()
    }

    fun speaker(slot: LinearLayout, text: String, name: String, enabled: () -> Boolean = { true }) =
        host.iconButton(R.drawable.ic_read_aloud, name) {
            if (enabled()) playNote(slot, text)
        }

    private fun playNote(slot: LinearLayout, text: String) {
        if (slot === owner && engine != null) {
            engine?.toggle()
            return
        }
        val notice = SpeechStatus(host)
        val toggle = host.iconButton(R.drawable.ic_speech_pause, "Pause") { engine?.toggle() }
        val controls = host.row().apply {
            weighted(speeds())
            addView(toggle, host.dp(48), host.dp(48))
            addView(host.iconButton(R.drawable.ic_speech_stop, "Stop") { stop() }, host.dp(48), host.dp(48))
        }
        play(slot, text, { status, active, paused ->
            if (!active && status.isEmpty()) {
                slot.removeAllViews()
            } else {
                if (notice.parent == null) {
                    slot.removeAllViews()
                    slot.item(notice, 4, width = -2)
                    slot.item(controls, 10)
                }
                notice.show(status)
                controls.visibility = if (active) View.VISIBLE else View.GONE
                toggle.contentDescription = if (paused) "Resume" else "Pause"
                toggle.setImageResource(if (paused) R.drawable.ic_speech_play else R.drawable.ic_speech_pause)
            }
        }, savedNote = true)
    }
}

/** No saved instance state, database, clipboard observer or transcription dependency. */
internal class TextReader(private val host: VoiceNotes, private val playback: NotePlayback, draft: Draft) {
    data class Draft(val text: String = "", val undo: String? = null)
    private var undo = draft.undo
    private fun allowPaste(candidate: String): Boolean {
        playback.stop()
        return try {
            Passage.validate(candidate)
            true
        } catch (e: Passage.Problem) {
            show(if (e.oversized) BurmeseVoice.LIMIT_MESSAGE else "No readable text to paste", false, false)
            false
        }
    }
    private val field = host.reviewField("ဖတ်ပြစေလိုသော စာကို ရိုက်ထည့်ပါ သို့မဟုတ် ကူးထည့်ပါ။",
        Passage.MAX_BYTES, ::allowPaste).apply {
        // Reject oversized playback as a whole. Never silently shorten typed input.
        filters = emptyArray()
        imeOptions = imeOptions or EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING
        // The weighted editor grows to fill larger screens. Leave room for
        // the progress label and playback controls on compact phones.
        minLines = 3
        maxLines = 12
        setLineSpacing(host.dp(7).toFloat(), 1f)
        setText(draft.text)
        setSelection(text.length)
        background = null
    }
    private val voices = ReadingVoices(host)
    private val voice = host.action("") { chooseVoice() }.apply {
        background = host.ripple(0, 22)
        setPadding(0, 0, 0, 0)
    }

    fun refreshVoice() {
        val name = voices.selected.title
        voice.text = host.getString(R.string.speech_voice_menu, name)
        voice.contentDescription = "Voice, $name"
    }

    private fun chooseVoice() {
        val installed = voices.installed()
        val names = installed.map { it.title }.toTypedArray()
        AlertDialog.Builder(host).setTitle("Reading voice")
            .setSingleChoiceItems(names, installed.indexOf(voices.selected)) { dialog, index ->
                playback.stop()
                voices.select(installed[index])
                refreshVoice()
                dialog.dismiss()
            }
            .setNeutralButton("Manage Voices") { _, _ -> host.manageVoices() }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private val count = host.label("", 14f, host.colors.muted)
    private val notice = SpeechStatus(host)
    private val clear = host.action("Clear") {
        val old = field.text.toString()
        val restore = undo
        field.setText(restore.orEmpty())
        if (restore == null) undo = old
        refresh()
    }
    private val stop = host.iconButton(R.drawable.ic_speech_stop, "Stop") { playback.stop() }.apply {
        background = host.ripple(host.colors.soft, 26)
        visibility = View.GONE
    }
    // Keep the drawable next to the title while the full capsule remains one tap target.
    private val playTitle = host.label("", 15f, host.colors.onAccent, bold = true).apply {
        gravity = Gravity.CENTER
        compoundDrawablePadding = host.dp(6)
        compoundDrawableTintList = android.content.res.ColorStateList.valueOf(host.colors.onAccent)
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
    }
    private val play = object : FrameLayout(host) {
        override fun getAccessibilityClassName() = Button::class.java.name
    }.apply {
        minimumHeight = host.dp(50)
        setPadding(host.dp(12), host.dp(10), host.dp(12), host.dp(10))
        background = host.ripple(host.colors.accent, 28)
        addView(playTitle, FrameLayout.LayoutParams(-2, -2, Gravity.CENTER))
        isFocusable = true
        setOnClickListener {
            hideKeyboard()
            playback.play(field, field.text.toString(), ::show)
        }
    }

    val panel = host.column().apply {
        item(context.column().apply {
            background = context.tile(context.colors.card, 20)
            item(field, 0)
            item(context.row().apply {
                setPadding(context.dp(16), 0, context.dp(4), context.dp(4))
                weighted(count)
                addView(clear.apply { background = context.ripple(0, 22) })
            }, 0)
        }, 0)
        (getChildAt(0).layoutParams as LinearLayout.LayoutParams).weight = 1f
        (field.layoutParams as LinearLayout.LayoutParams).weight = 1f
        item(notice, 12, width = -2)
        item(context.row().apply {
            weighted(voice)
            addView(playback.speeds(), context.dp(164), -2)
        }, 12)
        item(context.row().apply {
            weighted(play)
            addView(stop, LinearLayout.LayoutParams(context.dp(52), context.dp(52)).apply { marginStart = context.dp(8) })
        }, 12)
        refreshVoice()
        field.doAfterTextChanged {
            playback.stop(field)
            undo = null
            refresh()
        }
        refresh()
    }

    fun snapshot() = Draft(field.text.toString(), undo)

    fun hideKeyboard() {
        field.clearFocus()
        host.getSystemService(InputMethodManager::class.java).hideSoftInputFromWindow(field.windowToken, 0)
    }

    private fun show(status: String, active: Boolean, paused: Boolean) {
        notice.show(status)
        stop.visibility = if (active) View.VISIBLE else View.GONE
        playTitle.text = if (!active) "အသံထွက်ဖတ်ပါ" else if (paused) "Resume" else "Pause"
        play.contentDescription = if (active) playTitle.text else "Read text aloud"
        val icon = if (active && !paused) R.drawable.ic_speech_pause else R.drawable.ic_speech_play
        playTitle.setCompoundDrawablesRelativeWithIntrinsicBounds(icon, 0, 0, 0)
    }

    private fun refresh() {
        val text = field.text.toString()
        val units = try {
            if (text.isEmpty()) 0 else Passage.validate(text)
        } catch (e: Passage.Problem) {
            show(if (e.oversized) BurmeseVoice.LIMIT_MESSAGE else e.explanation, false, false)
            null
        }
        if (units != null) show("", false, false)
        count.text = if (units == null) "" else String.format(java.util.Locale.US, "%,d / 2,000", units)
        play.isEnabled = units != null && units > 0
        play.alpha = if (play.isEnabled) 1f else 0.45f
        clear.text = if (undo != null) "Undo" else "Clear"
        clear.isEnabled = undo != null || text.isNotEmpty()
    }

    fun paste() {
        playback.stop()
        var oversized = false
        val pasted = host.explicitPaste { oversized = true }
            ?: return show(if (oversized) BurmeseVoice.LIMIT_MESSAGE else "No readable text to paste", false, false)
        field.setText(pasted)
    }
}
