package org.eimg.mboard

import android.content.Context
import org.eimg.mboard.engine.Phrase
import org.eimg.mboard.engine.VoiceDetector
import org.eimg.mboard.speech.Silero
import java.nio.ShortBuffer
import kotlin.math.PI
import kotlin.math.sin

/** Exercise the packaged model without a microphone, network, or private audio. */
internal fun checkSpeechPauses(context: Context, clip: ShortBuffer) {
    fun checkPause(rate: Int, gain: Double, resume: Boolean = false) {
        val stride = rate / Phrase.HZ
        val second = if (resume) Phrase.HZ * 9 / 2 else 0
        val random = java.util.Random(42)
        val noise = ShortArray(Phrase.HZ) { i ->
            val t = 2 * PI * i / Phrase.HZ
            val click = if (i < 400) 1000 * random.nextGaussian() else 0.0
            (320 * sin(100 * t) + 140 * sin(200 * t) + 125 * random.nextGaussian() + click).toInt().toShort()
        }
        checkNotNull(Silero.open(context)) { "Cannot open speech detector" }.use { vad ->
            val started = android.os.SystemClock.elapsedRealtime()
            var frames = 0
            val detector = VoiceDetector { samples, offset, step ->
                vad.probability(samples, offset, step).also { frames++ }
            }
            val limit = if (rate == Phrase.HZ) Phrase.KEYBOARD_SECONDS else Phrase.SECONDS
            Phrase(rate, limit, detector).use { phrase ->
                val chunk = ShortArray(317 * stride + 1)
                var count = 0
                while (!phrase.finished) {
                    for (i in chunk.indices) {
                        val n = (count + i) / stride
                        val pos = if (n >= second) n - second else n
                        val speech = if (pos < clip.limit()) clip[pos] * gain else 0.0
                        chunk[i] = (noise[n % noise.size] + speech).toInt().coerceIn(-32768, 32767).toShort()
                    }
                    phrase.push(chunk, chunk.size)
                    count += chunk.size
                }
                check(frames == count / (Phrase.VAD_SAMPLES * stride)) { "Speech detector fell back" }
                val duration = android.os.SystemClock.elapsedRealtime() - started
                android.util.Log.i("SpeechPauses", "Synthetic test: $rate Hz, $frames frames in $duration ms, stopped at ${1000L * count / rate} ms")
                if (gain == 0.0) {
                    check(!phrase.ready && phrase.elapsed == 6) { "Mistook background for speech" }
                } else {
                    val pause = count.toDouble() / rate - (second + clip.limit()).toDouble() / Phrase.HZ
                    check(phrase.ready && pause in 1.35..2.3) { "Unexpected stop after $pause s at $rate Hz" }
                }
            }
        }
    }
    checkPause(16000, 0.0)
    checkPause(16000, 1.0)
    checkPause(48000, 0.1)
    checkPause(48000, 1.0, resume = true)
}
