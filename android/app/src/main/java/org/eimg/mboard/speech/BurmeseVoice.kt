package org.eimg.mboard.speech

import android.content.Context
import android.content.res.AssetManager
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Handler
import android.os.Looper
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/** One current phrase and at most one lookahead. No audio files or retained model. */
internal class BurmeseVoice(context: Context, private val report: (String, Boolean) -> Unit) {
    private val assets = context.applicationContext.assets
    private val main = Handler(Looper.getMainLooper())
    private var request: AtomicBoolean? = null
    private var player: AudioTrack? = null
    var paused = false
        private set
    var speed = 1f
        set(value) {
            field = value
            player?.playbackRate = (44100 * value).toInt()
        }

    private external fun render(assets: AssetManager, text: String, cursor: IntArray,
                                cancelled: AtomicBoolean): ShortArray?

    fun play(text: String) {
        if (request != null) return
        val cancelled = AtomicBoolean()
        request = cancelled
        report("Preparing voice…", true)
        prepare(text, 0, cancelled)
    }

    private fun prepare(text: String, offset: Int, cancelled: AtomicBoolean) {
        worker.execute {
            if (cancelled.get()) return@execute
            val cursor = intArrayOf(offset)
            val samples = try {
                System.loadLibrary("mbvoice")
                render(assets, text, cursor, cancelled)
            } catch (_: LinkageError) { null }
            if (!cancelled.get()) main.post {
                if (!cancelled.get()) deliver(samples, text, cursor[0], cancelled)
            }
        }
    }

    private fun deliver(samples: ShortArray?, text: String, offset: Int, cancelled: AtomicBoolean) {
        if (cancelled.get()) return
        val current = player
        if (paused || current != null && current.playbackHeadPosition < current.bufferSizeInFrames) {
            main.postAtTime({ deliver(samples, text, offset, cancelled) }, cancelled, android.os.SystemClock.uptimeMillis() + 40)
            return
        }
        current?.release()
        player = null
        if (samples == null) return stop("Couldn’t generate speech. Try again.")
        if (samples.isEmpty()) return stop()
        try {
            val track = AudioTrack.Builder()
                .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
                .setAudioFormat(AudioFormat.Builder().setSampleRate(44100)
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
                .setTransferMode(AudioTrack.MODE_STATIC)
                .setBufferSizeInBytes(samples.size * 2).build()
            player = track
            check(track.write(samples, 0, samples.size) == samples.size)
            track.playbackRate = (44100 * speed).toInt()
            track.play()
            report("Reading aloud", true)
            if (offset < text.length) prepare(text, offset, cancelled)
            else deliver(shortArrayOf(), text, offset, cancelled)
        } catch (_: RuntimeException) {
            stop("Couldn’t play speech. Try again.")
        }
    }

    fun toggle() {
        if (request == null) return
        paused = !paused
        if (paused) player?.pause() else player?.play()
        report(if (paused) "Paused" else "Reading aloud", true)
    }

    fun stop(message: String = "") {
        cancel()
        report(message, false)
    }

    fun cancel() {
        request?.let {
            it.set(true)
            main.removeCallbacksAndMessages(it)
        }
        request = null
        paused = false
        player?.release()
        player = null
    }

    companion object {
        private val worker = Executors.newSingleThreadExecutor()
    }
}
