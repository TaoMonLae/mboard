package org.eimg.mboard.ui

import android.annotation.SuppressLint
import android.content.*
import android.os.PersistableBundle
import android.graphics.Canvas
import android.graphics.Paint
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

internal fun Context.privateInput(limit: Int): EditText = object : EditText(this) {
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
                val plain = context.explicitPaste(limit)
                if (plain == null || text.length - (end - start) + plain.length > limit) {
                    Toast.makeText(context, "စာသားတစ်ခုတည်းကို အတိုချုံ့၍ ကူးပြီး ပြန်စမ်းပါ။", Toast.LENGTH_SHORT).show()
                } else text.replace(start, end, plain)
                return true
            }
        }
        return super.onTextContextMenuItem(id)
    }
}

internal fun Context.reviewField(prompt: String, limit: Int) =
    privateInput(limit).apply {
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

/** A short history of input levels only. No microphone samples leave the recorder. */
internal class Levels(context: Context, tint: Int) : View(context) {
    constructor(context: Context) : this(context, context.colors.accent)
    override fun getAccessibilityClassName(): CharSequence = Button::class.java.name
    private val levels = IntArray(11)
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = tint
        strokeCap = Paint.Cap.ROUND
    }
    fun push(level: Int) {
        levels.copyInto(levels, endIndex = levels.size, startIndex = 1)
        levels[levels.lastIndex] = level
        invalidate()
    }
    fun reset() {
        levels.fill(0)
        invalidate()
    }
    override fun onDraw(canvas: Canvas) {
        val space = (width - paddingLeft - paddingRight).toFloat() / levels.size
        paint.strokeWidth = minOf(space * 0.55f, height / 3f)
        val mid = height / 2f
        for (i in levels.indices) {
            val x = paddingLeft + (i + 0.5f) * space
            val h = 0.5f + levels[i] * (mid - paddingTop - paint.strokeWidth).coerceAtLeast(0f) / 100f
            canvas.drawLine(x, mid - h, x, mid + h, paint)
        }
    }
}

@SuppressLint("ViewConstructor")
internal class VoiceControls(
    context: Context, private val cancel: () -> Unit,
    private val create: (Context, (VoiceUpdate) -> Unit) -> Recording = ::Listening,
    private val retryCapture: (() -> Unit)? = null,
    private val ready: (String) -> Unit
) : LinearLayout(context) {
    private val label = context.label("", 16f).apply {
        gravity = Gravity.CENTER
        maxLines = 1
        ellipsize = android.text.TextUtils.TruncateAt.START
    }
    private val meter = Levels(context).apply {
        contentDescription = context.getString(R.string.mic_stop)
        isFocusable = true
        background = context.ripple(0)
        setPadding(context.dp(10), context.dp(5), context.dp(10), context.dp(5))
        setOnClickListener {
            val active = session ?: return@setOnClickListener
            reading()
            active.stop()
        }
    }
    private val spinner = ProgressBar(context).apply { visibility = GONE }
    private val retry = context.action(context.getString(R.string.retry)) {
        if (retryCapture == null) listen() else retryCapture.invoke()
    }.apply {
        visibility = GONE
        minHeight = 0
        setPadding(0, 0, 0, 0)
    }
    private var session: Recording? = null
    private var generation = 0L
    private var draft = false

    init {
        gravity = Gravity.CENTER
        background = context.tile(context.colors.card)
        addView(context.iconButton(R.drawable.ic_close, "Cancel dictation") {
            dispose()
            cancel()
        }, context.dp(46), -1)
        weighted(label, height = -1)
        addView(meter, context.dp(60), -1)
        addView(spinner, context.dp(32), context.dp(28))
        addView(retry, context.dp(76), -1)
    }

    fun listen() {
        dispose()
        draft = false
        label.setText(R.string.mic_start)
        label.ellipsize = android.text.TextUtils.TruncateAt.START
        spinner.visibility = GONE
        retry.visibility = GONE
        meter.visibility = VISIBLE
        meter.reset()
        val token = generation
        val recording = create(context) { event ->
            if (token == generation) status(event)
        }
        session = recording
        recording.start()
    }
    private fun reading() {
        if (!draft) label.setText(R.string.mic_reading)
        meter.visibility = GONE
        spinner.visibility = VISIBLE
    }
    private fun status(event: VoiceUpdate) {
        when (event) {
            is VoiceUpdate.Meter -> if (meter.visibility == VISIBLE) {
                if (!draft) label.setText(R.string.mic_recording)
                meter.push(event.level)
            }
            is VoiceUpdate.Draft -> if (meter.visibility == VISIBLE) {
                draft = true
                label.text = event.text
            }
            VoiceUpdate.Reading -> reading()
            is VoiceUpdate.Problem -> {
                dispose()
                label.ellipsize = android.text.TextUtils.TruncateAt.END
                label.text = event.description
                label.announceForAccessibility(event.description)
                meter.visibility = GONE
                spinner.visibility = GONE
                retry.visibility = VISIBLE
            }
            is VoiceUpdate.Result -> {
                dispose()
                ready(event.text)
            }
        }
    }
    fun dispose() {
        generation++
        session?.cancel()
        session = null
    }
    override fun onDetachedFromWindow() {
        dispose()
        super.onDetachedFromWindow()
    }
}
