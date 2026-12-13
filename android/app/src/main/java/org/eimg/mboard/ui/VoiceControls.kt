package org.eimg.mboard.ui

import android.annotation.SuppressLint
import android.content.*
import android.os.PersistableBundle
import android.text.InputFilter
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.*
import org.eimg.mboard.R
import org.eimg.mboard.speech.Listening
import org.eimg.mboard.speech.Recording
import org.eimg.mboard.speech.VoiceUpdate

internal fun Context.copyPrivate(text: String): Boolean {
    val clip = ClipData.newPlainText("MBoard", text)
    clip.description.extras = PersistableBundle().apply {
        putBoolean("android.content.extra.IS_SENSITIVE", true)
    }
    val success = runCatching { getSystemService(ClipboardManager::class.java).setPrimaryClip(clip) }.isSuccess
    if (!success || android.os.Build.VERSION.SDK_INT < 33) {
        Toast.makeText(this, if (success) "Copied" else "Clipboard unavailable", Toast.LENGTH_SHORT).show()
    }
    return success
}

internal fun Context.privateLabel(value: String, size: Float) = object : TextView(this) {
    override fun onTextContextMenuItem(id: Int): Boolean {
        if (id != android.R.id.copy) return super.onTextContextMenuItem(id)
        val a = minOf(selectionStart, selectionEnd)
        val b = maxOf(selectionStart, selectionEnd)
        if (a >= 0 && b > a) context.copyPrivate(text.subSequence(a, b).toString())
        return true
    }
}.apply {
    text = value
    textSize = size
    setTextColor(colors.ink)
    setLineSpacing(dp(3).toFloat(), 1f)
}

internal fun Context.privateInput(limit: Int, translation: Boolean = false): EditText = object : EditText(this) {
    override fun onTextContextMenuItem(id: Int): Boolean {
        val start = minOf(selectionStart, selectionEnd)
        val end = maxOf(selectionStart, selectionEnd)
        when (id) {
            android.R.id.copy, android.R.id.cut -> {
                if (start < 0 || end <= start) return false
                if (context.copyPrivate(text.subSequence(start, end).toString()) &&
                    id == android.R.id.cut && keyListener != null) text.delete(start, end)
                return true
            }
            android.R.id.paste, android.R.id.pasteAsPlainText -> {
                if (keyListener == null || start < 0) return false
                val plain = context.explicitPaste(if (translation) null else limit)
                if (plain == null || text.length - (end - start) + plain.length > limit) {
                    Toast.makeText(context, "Choose one shorter plain text item.", Toast.LENGTH_SHORT).show()
                } else text.replace(start, end, plain)
                return true
            }
        }
        return super.onTextContextMenuItem(id)
    }
}

internal fun Context.reviewField(prompt: String, limit: Int, translation: Boolean = false) =
    privateInput(limit, translation).apply {
    hint = prompt
    contentDescription = prompt
    setTextColor(colors.ink)
    setHintTextColor(colors.muted)
    textSize = 18f
    minLines = 3
    maxLines = 8
    setPadding(dp(16), dp(14), dp(16), dp(14))
    gravity = Gravity.TOP or Gravity.START
    background = tile(colors.card, 14)
    inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or
        InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
    imeOptions = EditorInfo.IME_FLAG_NO_EXTRACT_UI
    filters = arrayOf(InputFilter.LengthFilter(limit))
    isSaveEnabled = false
    importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO
}

@SuppressLint("ViewConstructor")
internal class VoiceControls(
    context: Context, private val cancel: () -> Unit,
    private val create: (Context, (VoiceUpdate) -> Unit) -> Recording = ::Listening,
    private val ready: (String) -> Unit
) : LinearLayout(context) {
    private val label = context.label(context.getString(R.string.mic_start), 17f, context.colors.ink, true)
    private val meter = ProgressBar(context, null, android.R.attr.progressBarStyleHorizontal)
    private val control = context.action(context.getString(R.string.mic_stop), true) {
        session?.stop()
        reading()
    }
    private var session: Recording? = null
    private var generation = 0L

    init {
        orientation = VERTICAL
        gravity = Gravity.CENTER
        background = context.tile(context.colors.card)
        setPadding(context.dp(12), context.dp(10), context.dp(12), context.dp(12))
        label.gravity = Gravity.CENTER
        item(label, 0)
        item(meter, 4, height = context.dp(16))
        item(context.row().apply {
            weighted(context.action("Cancel") { dispose(); cancel() })
            weighted(control, gap = 10)
        })
    }
    fun listen() {
        dispose()
        label.setText(R.string.mic_start)
        meter.isIndeterminate = false
        meter.progress = 0
        control.isEnabled = true
        control.setText(R.string.mic_stop)
        control.setOnClickListener { session?.stop(); reading() }
        val token = generation
        val recording = create(context) { event ->
            if (token == generation) status(event)
        }
        session = recording
        recording.start()
    }
    private fun reading() {
        label.setText(R.string.mic_reading)
        meter.isIndeterminate = true
        control.isEnabled = false
        control.setText(R.string.mic_working)
    }
    private fun status(event: VoiceUpdate) {
        when (event) {
            is VoiceUpdate.Meter -> if (control.isEnabled) {
                label.text = context.getString(R.string.mic_recording, event.seconds)
                meter.progress = event.level
            }
            VoiceUpdate.Reading -> reading()
            is VoiceUpdate.Problem -> {
                label.text = event.description
                label.announceForAccessibility(event.description)
                control.setText(R.string.retry)
                control.isEnabled = true
                meter.isIndeterminate = false
                meter.progress = 0
                control.setOnClickListener { listen() }
            }
            is VoiceUpdate.Result -> {
                dispose()
                ready(event.text)
            }
        }
    }
    fun dispose() {
        generation++
        control.setOnClickListener(null)
        session?.cancel()
        session = null
    }
    override fun onDetachedFromWindow() {
        dispose()
        super.onDetachedFromWindow()
    }
}
