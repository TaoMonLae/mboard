package org.eimg.mboard.speech

import org.eimg.mboard.engine.Phrase
import org.eimg.mboard.engine.VoiceDetector
import java.nio.ByteBuffer
import java.nio.ByteOrder

internal data class NoteBlock(val pcm: ByteArray, val seconds: Int, val paragraph: Boolean,
                              val leading: Int, val trailing: Int, val startMs: Int = 0) {
    fun format(text: String): String = when {
        text.isBlank() -> ""
        paragraph -> "\n\n$text"
        leading > 0 -> text
        else -> " $text"
    }
}

/** Keep recognition windows bounded while measuring time across windows, excluding pauses.
 * Input arrives in 25 ms or smaller reads. Only forced cuts need overlapping context. */
internal class NoteWindows(private val rate: Int, private val continuous: Boolean,
                           private val detector: VoiceDetector?, private val emit: (NoteBlock) -> Unit) : AutoCloseable {
    private var phrase = Phrase(rate, detector = detector)
    private var total = 0L
    private var lastSpeech = 0L
    private var leading = 0
    private var paragraph = false
    private var parts = 0
    private val stride = rate / Phrase.HZ
    val seconds get() = (total / rate).toInt()
    val level get() = phrase.level

    fun push(data: ShortArray, count: Int): Boolean {
        require(count <= rate / 40)
        phrase.push(data, count)
        total += count
        if (phrase.hasSpeech) lastSpeech = total - phrase.silence
        if (!continuous && (if (lastSpeech == 0L) total >= rate * 6
                else total - lastSpeech >= rate * 17 / 10)) return true
        when {
            continuous && (phrase.hasSpeech || leading > 0) && phrase.silence >= rate * 7 / 10 -> cut(false, true)
            continuous && !phrase.hasSpeech && leading == 0 && phrase.samples >= rate && phrase.silence >= rate / 2 ->
                phrase.trimSilence(rate * 3 / 10)
            phrase.samples >= rate * 10 && phrase.silence >= rate / 4 -> cut(false, false)
            phrase.samples >= rate * 16 -> cut(true, false)
        }
        return false
    }

    fun preview(): NoteBlock? = if (phrase.takePreview()) snapshot(0) else null

    fun flush() = cut(false, true)

    private fun cut(forced: Boolean, newParagraph: Boolean) {
        val overlap = if (forced && phrase.hasSpeech) rate * 2 / 5 else 0
        if (phrase.hasSpeech || leading > 0) {
            emit(snapshot(overlap))
            parts++
        }
        val carry = phrase.tail(2 * overlap)
        phrase.close()
        phrase = Phrase(rate, detector = detector)
        if (carry.isNotEmpty()) {
            phrase.seedContext(carry)
            carry.fill(0)
        }
        leading = overlap
        paragraph = newParagraph || (!forced && continuous && total - lastSpeech > rate)
    }

    private fun snapshot(trailing: Int): NoteBlock {
        val samples = phrase.tail(phrase.samples)
        val bytes = ByteArray(samples.size / stride * 2)
        val out = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
        if (stride == 1) out.put(samples)
        else for (i in 0 until samples.size - 2 step 3) {
            out.put(((samples[i].toInt() + samples[i + 1] + samples[i + 2]) / 3).toShort())
        }
        samples.fill(0)
        return NoteBlock(bytes, seconds, paragraph || parts % 4 == 3, leading / stride, trailing / stride,
            ((total - phrase.samples + leading) * 1000 / rate).coerceIn(0, Int.MAX_VALUE.toLong()).toInt())
    }

    override fun close() = phrase.close()
}
