package org.eimg.mboard.speech

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import org.eimg.mboard.engine.Phrase
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

internal fun Context.canRecord() =
    checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

internal sealed interface VoiceUpdate {
    class Meter(val seconds: Int, val level: Int) : VoiceUpdate
    data object Reading : VoiceUpdate
    class Result(val text: String) : VoiceUpdate
    class Problem(val description: String) : VoiceUpdate
}

/** One foreground owner across the launcher and IME. Never queue a future recording. */
internal interface Recording {
    fun start()
    fun cancel()
    fun stop()
}

internal class Listening(context: Context, private val report: (VoiceUpdate) -> Unit) : Recording {
    private val app = context.applicationContext
    private val stop = SpeechStop()
    @Volatile private var finish = false

    override fun start() {
        if (!app.canRecord()) return report(VoiceUpdate.Problem("မိုက်ခရိုဖုန်း အသုံးပြုခွင့် ပေးပါ။"))
        if (!occupied.compareAndSet(false, true)) {
            return report(VoiceUpdate.Problem("မိုက်ခရိုဖုန်း အသုံးပြုနေပါသည်။ ခဏနေ ပြန်စမ်းပါ။"))
        }
        worker.execute {
            val result = try {
                capture()
            } catch (_: SecurityException) {
                VoiceUpdate.Problem("မိုက်ခရိုဖုန်း အသုံးပြုခွင့် ပေးပါ။")
            } catch (_: Throwable) {
                VoiceUpdate.Problem("အသံကို စာအဖြစ် ပြောင်း၍ မရပါ။ မိုက်ခရိုဖုန်းကို စစ်ပြီး ပြန်စမ်းပါ။")
            } finally {
                occupied.set(false)
            }
            update(result)
        }
    }
    override fun stop() { finish = true }
    override fun cancel() { stop.cancel() }

    private fun update(value: VoiceUpdate) {
        if (!stop.cancelled) main.post { if (!stop.cancelled) report(value) }
    }

    @SuppressLint("MissingPermission")
    private fun microphone(): AudioRecord {
        check(app.canRecord())
        val channel = AudioFormat.CHANNEL_IN_MONO
        val encoding = AudioFormat.ENCODING_PCM_16BIT
        for (rate in listOf(Phrase.HZ, 3 * Phrase.HZ)) {
            val minimum = AudioRecord.getMinBufferSize(rate, channel, encoding)
            if (minimum <= 0) continue
            val recorder = try {
                AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION, rate, channel,
                    encoding, maxOf(minimum * 2, rate / 4))
            } catch (_: IllegalArgumentException) { continue }
            if (recorder.state == AudioRecord.STATE_INITIALIZED) return recorder
            recorder.release()
        }
        error("No supported input")
    }

    private fun capture(): VoiceUpdate {
        stop.checkActive()
        var owned: Phrase? = null
        try {
            val mic = microphone()
            var scratch: ShortArray? = null
            val phrase: Phrase
            try {
                val rate = mic.sampleRate
                val data = ShortArray(rate / 40).also { scratch = it }
                phrase = Phrase(rate).also { owned = it }
                stop.checkActive()
                mic.startRecording()
                check(mic.recordingState == AudioRecord.RECORDSTATE_RECORDING)
                val start = SystemClock.elapsedRealtime()
                var last = start - 100L
                while (!finish && !stop.cancelled && !phrase.finished) {
                    val now = SystemClock.elapsedRealtime()
                    if (now - start > Phrase.SECONDS * 1000L) break
                    val read = mic.read(data, 0, data.size, AudioRecord.READ_NON_BLOCKING)
                    check(read >= 0)
                    if (read == 0) {
                        SystemClock.sleep(10)
                        continue
                    }
                    phrase.push(data, read)
                    if (now - last >= 80) {
                        last = now
                        update(VoiceUpdate.Meter(phrase.elapsed, phrase.level))
                    }
                }
            } finally {
                runCatching { mic.stop() }
                try { mic.release() } finally { scratch?.fill(0) }
            }
            stop.checkActive()
            if (!phrase.ready) return VoiceUpdate.Problem("စကားသံ မကြားရပါ။ နည်းနည်းကြာကြာ ပြောကြည့်ပါ။")
            val memory = android.app.ActivityManager.MemoryInfo()
            app.getSystemService(android.app.ActivityManager::class.java).getMemoryInfo(memory)
            if (memory.lowMemory) return VoiceUpdate.Problem("မှတ်ဉာဏ် မလုံလောက်ပါ။ အခြား app များ ပိတ်ပြီး ပြန်စမ်းပါ။")
            update(VoiceUpdate.Reading)
            val buffer = ByteBuffer.allocateDirect(Phrase.HZ * Phrase.SECONDS * 4)
                .order(ByteOrder.nativeOrder()).asFloatBuffer()
            try {
                phrase.export(buffer)
                phrase.close()
                val text = Freococo.recognize(app, buffer, stop)
                return if (text.isBlank()) VoiceUpdate.Problem("စကားသံ မကြားရပါ။ ပြန်ပြောကြည့်ပါ။")
                    else VoiceUpdate.Result(text)
            } finally {
                buffer.clear()
                while (buffer.hasRemaining()) buffer.put(0f)
            }
        } finally {
            owned?.close()
        }
    }

    companion object {
        private val main = Handler(Looper.getMainLooper())
        private val worker = Executors.newSingleThreadExecutor()
        private val occupied = AtomicBoolean()
    }
}
