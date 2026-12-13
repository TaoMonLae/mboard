package org.eimg.mboard.engine

import java.nio.FloatBuffer
import java.nio.LongBuffer
import kotlin.math.sqrt

/** No platform dependencies. Bound live audio and cap silence after speech. */
internal class Phrase(private val rate: Int, val limit: Int = SECONDS) : AutoCloseable {
    init {
        require(rate == HZ || rate == HZ * 3)
        require(limit == KEYBOARD_SECONDS || limit == SECONDS)
    }
    private val pcm = ShortArray(rate * limit)
    private var count = 0
    private var voiced = 0
    private var silence = 0
    var level = 0
        private set
    val elapsed get() = count / rate
    private var previewVoice = 0
    private var previewAt = 0
    private val hasSpeech get() = voiced >= rate * 12 / 100
    val finished get() = count == pcm.size ||
        (if (hasSpeech) silence >= rate * 17 / 10 else count >= rate * 6)
    val ready get() = count >= rate * 45 / 100 && hasSpeech

    // Only snapshot new speech. A slow decoder skips frames instead of queuing them.
    fun takePreview(): Boolean {
        if (finished || !ready || voiced == previewVoice || count - previewAt < rate * 7 / 10) return false
        previewAt = count
        previewVoice = voiced
        return true
    }

    fun push(chunk: ShortArray, size: Int) {
        require(size in 0..chunk.size)
        val n = minOf(size, pcm.size - count)
        if (n == 0) return
        chunk.copyInto(pcm, count, 0, n)
        count += n
        var power = 0.0
        for (i in 0 until n) power += (chunk[i].toInt() * chunk[i].toInt()).toDouble()
        val rms = sqrt(power / n)
        level = (sqrt(rms / 5000) * 100).toInt().coerceIn(0, 100)
        if (rms > 0.006 * 32768) {
            voiced += n
            silence = 0
        } else silence += n
    }

    /** Android normally converts to 16 kHz. Average triples on 48 kHz-only routes. */
    fun export(out: FloatBuffer) {
        check(ready)
        out.clear()
        val stride = rate / HZ
        for (i in 0 until count - stride + 1 step stride) {
            val sample = if (stride == 1) pcm[i].toFloat() else
                (pcm[i].toInt() + pcm[i + 1] + pcm[i + 2]) / 3f
            out.put(sample / 32768f)
        }
        out.flip()
    }

    override fun close() {
        pcm.fill(0)
        count = 0
        voiced = 0
        previewVoice = 0
        previewAt = 0
        level = 0
        silence = 0
    }
    companion object {
        const val HZ = 16000
        const val KEYBOARD_SECONDS = 15
        const val SECONDS = 20
    }
}

/** CTC greedy collapse. Blank resets the repeat gate. */
internal object Transcript {
    fun decode(frames: LongBuffer, vocabulary: List<String>): String {
        var previous = -1
        return buildString {
            while (frames.hasRemaining()) {
                val id = frames.get()
                require(id in 0L until vocabulary.size.toLong())
                val token = id.toInt()
                if (token != previous && token != 0) {
                    append(if (token == 1) "\uFFFD" else vocabulary[token])
                }
                previous = token
            }
        }.trim()
    }

    fun insertion(at: Window, text: String, spacing: Boolean): String {
        require(at.collapsed && text.isNotBlank())
        val prefix = if (spacing && at.left.lastOrNull()?.isLatinLetter() == true) " " else ""
        val suffix = if (spacing && at.right.firstOrNull()?.isLatinLetter() == true) " " else ""
        return prefix + text + suffix
    }
}
