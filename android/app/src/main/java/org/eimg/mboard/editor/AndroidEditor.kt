package org.eimg.mboard.editor

import android.os.Build
import android.text.InputType.*
import android.view.inputmethod.EditorInfo.*
import android.view.inputmethod.ExtractedTextRequest
import android.view.inputmethod.InputConnection
import org.eimg.mboard.engine.*

internal fun fieldRules(type: Int, options: Int): FieldRules {
    val variation = type and TYPE_MASK_VARIATION
    val kind = when (type and TYPE_MASK_CLASS) {
        TYPE_CLASS_NUMBER -> Field.NUMBER
        TYPE_CLASS_PHONE -> Field.PHONE
        TYPE_CLASS_DATETIME -> Field.DATE
        TYPE_CLASS_TEXT -> when (variation) {
            TYPE_TEXT_VARIATION_PASSWORD, TYPE_TEXT_VARIATION_VISIBLE_PASSWORD,
            TYPE_TEXT_VARIATION_WEB_PASSWORD -> Field.PASSWORD
            TYPE_TEXT_VARIATION_URI -> Field.URL
            TYPE_TEXT_VARIATION_EMAIL_ADDRESS, TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS -> Field.EMAIL
            else -> Field.PROSE
        }
        else -> Field.LITERAL
    }
    // Names, postal addresses and host-managed completion fields stay out
    // of personalization, replacement, voice and translation.
    val hostControlled = type and (TYPE_TEXT_FLAG_NO_SUGGESTIONS or TYPE_TEXT_FLAG_AUTO_COMPLETE) != 0 ||
        variation == TYPE_TEXT_VARIATION_PERSON_NAME || variation == TYPE_TEXT_VARIATION_POSTAL_ADDRESS
    val restricted = type and TYPE_MASK_CLASS != TYPE_CLASS_TEXT || kind == Field.PASSWORD ||
        options and IME_FLAG_NO_PERSONALIZED_LEARNING != 0
    val caps = when {
        restricted || kind != Field.PROSE -> CapitalRequest.NONE
        type and TYPE_TEXT_FLAG_CAP_CHARACTERS != 0 -> CapitalRequest.ALL
        type and TYPE_TEXT_FLAG_CAP_WORDS != 0 -> CapitalRequest.WORDS
        type and TYPE_TEXT_FLAG_CAP_SENTENCES != 0 -> CapitalRequest.SENTENCE
        else -> CapitalRequest.NONE
    }
    return FieldRules(kind, restricted, caps, type and TYPE_NUMBER_FLAG_DECIMAL != 0,
        type and TYPE_NUMBER_FLAG_SIGNED != 0, hostControlled)
}

/** Binds a read or transaction to one specific Android input generation. */
internal class AndroidEditor(private val connection: () -> InputConnection?, private val erase: () -> Unit) :
    EditPort, Editor {
    var epoch = 0L
        private set
    private var readable = false
    private var batch: InputConnection? = null
    private var bound: InputConnection? = null
    private var blocked = java.lang.ref.WeakReference<InputConnection>(null)
    private var failedRelease: InputConnection?
        get() = blocked.get()
        set(value) { blocked = java.lang.ref.WeakReference(value) }
    private var marked: InputConnection? = null
    private val current get() = connection()?.takeIf { it === bound && (batch == null || it === batch) }
    val usable get() = current?.let { it !== failedRelease } == true
    private val writable get() = current?.takeUnless { it === failedRelease }

    // A disconnected or custom editor can throw as well as return false.
    // Never replay a write whose outcome is unknown.
    private inline fun <T> host(fallback: T, call: () -> T): T = try {
        call()
    } catch (_: RuntimeException) {
        fallback
    } catch (_: AbstractMethodError) {
        fallback
    }

    fun restart(allowed: Boolean) {
        epoch++
        readable = allowed
        bound = connection()
        if (failedRelease !== bound) failedRelease = null
        if (marked !== bound) marked = null
    }

    override fun beginBatch() {
        batch = writable
        host(false) { batch?.beginBatchEdit() == true }
    }
    override fun endBatch() {
        val ic = batch
        batch = null
        host(false) { ic?.endBatchEdit() == true }
    }

    override fun mark(value: String): Boolean {
        val ic = writable ?: return false
        // A remote exception can occur after a write. An absent method cannot dispatch it.
        val old = marked
        marked = ic
        return try {
            ic.setComposingText(value, 1)
        } catch (_: AbstractMethodError) {
            marked = old
            false
        } catch (_: RuntimeException) { false }
    }

    override fun finish() {
        val ic = current ?: return
        if (host(false) { ic.finishComposingText() }) {
            if (marked === ic) marked = null
            if (failedRelease === ic) failedRelease = null
        } else if (marked === ic) {
            // commitText can replace an old span even after setSelection succeeds.
            failedRelease = ic
        }
    }

    fun disconnect() {
        epoch++
        readable = false
        bound = null
        marked = null
    }
    override fun commit(value: String) { write(value) }
    override fun delete() { if (usable) host(Unit) { erase() } }
    override fun write(value: String) = host(false) { writable?.commitText(value, 1) == true }
    override fun select(start: Int, end: Int) = host(false) { writable?.setSelection(start, end) == true }

    override fun read(radius: Int): Window? {
        if (!readable) return null
        val ic = current ?: return null
        return host<Window?>(null) {
            if (Build.VERSION.SDK_INT >= 31) {
                val data = ic.getSurroundingText(radius, radius, 0)
                if (data != null && data.offset >= 0) {
                    return@host frame(data.text, data.selectionStart, data.selectionEnd, data.offset, radius, false)
                }
            }
            extract(ic, radius, false)
        }
    }

    fun draft(): Window? {
        if (!readable) return null
        val ic = current ?: return null
        return host<Window?>(null) {
            extract(ic, VerifiedEdits.MAX, true)?.takeIf {
                it.whole && it.atEnd && it.position <= VerifiedEdits.MAX
            }
        }
    }

    private fun extract(ic: InputConnection, radius: Int, requireWhole: Boolean): Window? {
        val data = ic.getExtractedText(ExtractedTextRequest().apply {
            hintMaxChars = if (requireWhole) radius + 1 else 2 * radius + 1
        }, 0) ?: return null
        val text = data.text ?: return null
        if (data.startOffset < 0 || data.partialStartOffset >= 0) return null
        val complete = data.startOffset == 0 && text.length <= radius
        if (requireWhole && !complete) return null
        return frame(text, data.selectionStart, data.selectionEnd, data.startOffset, radius, complete)
    }

    private fun frame(value: CharSequence, a: Int, b: Int, offset: Int, n: Int, whole: Boolean): Window? {
        val start = minOf(a, b)
        val end = maxOf(a, b)
        if (start < 0 || end > value.length || end - start > VerifiedEdits.MAX ||
            offset > Int.MAX_VALUE - end) return null
        return Window(epoch, offset + start, value.substring(maxOf(0, start - n), start),
            value.substring(end, minOf(value.length, end + n)), value.substring(start, end), whole)
    }
}
