package org.eimg.mboard.speech

import android.content.Context
import android.content.Intent
import android.media.AudioRecord
import android.os.Handler
import android.os.Looper
import org.eimg.mboard.engine.Phrase
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/** One launcher session survives configuration changes. Only the activity observer owns a view. */
internal class NoteRecording(context: Context, val continuous: Boolean, val recovering: Boolean = false) : Recording {
    private val app = context.applicationContext as android.app.Application
    private val main = Handler(Looper.getMainLooper())
    private val stamp = System.currentTimeMillis()
    private val service get() = Intent(app, RecordingService::class.java).putExtra("stamp", stamp)
    private var started = false
    @Volatile private var finishing = false
    @Volatile var paused = false
        private set
    var observer: ((VoiceUpdate) -> Unit)? = null
    var draft = ""
        private set
    var seconds = 0
        private set
    var processing = recovering
        private set

    override fun start() {
        if (current != null || !occupied.compareAndSet(false, true)) {
            observer?.invoke(VoiceUpdate.Problem("မိုက်ခရိုဖုန်း အသုံးပြုနေပါသည်။ ခဏနေ ပြန်စမ်းပါ။"))
            return
        }
        lastResult = null
        current = this
        if (continuous && !recovering) {
            try { app.startForegroundService(service) } catch (_: Exception) { serviceFailed() }
        } else begin()
    }

    fun matches(intent: Intent?) = intent?.getLongExtra("stamp", -1) == stamp && continuous && !recovering

    fun serviceFailed() {
        if (started) stop() else finish(VoiceUpdate.Problem("Could not start background recording."))
    }

    fun begin() {
        if (started || current !== this) return
        started = true
        capture.execute {
            val result = try {
                Notebook(app).use { db -> process(db) }
            } catch (_: Throwable) {
                val pending = runCatching { Notebook(app).use { it.pendingBlocks().isNotEmpty() } }.getOrDefault(false)
                if (pending) VoiceUpdate.Problem("Unfinished recording. Retry to recover the saved parts.", true)
                else VoiceUpdate.Problem("Could not record or save. Check microphone access and device storage.")
            }
            main.post { finish(result) }
        }
    }

    private fun finish(event: VoiceUpdate) {
        if (current !== this) return
        if (continuous && !recovering) app.stopService(service)
        current = null
        occupied.set(false)
        if (observer == null) lastResult = event
        observer?.invoke(event)
        observer = null
    }

    fun togglePause() {
        if (continuous && !finishing && !processing) paused = !paused
    }

    override fun stop() { finishing = true }
    override fun cancel() = stop()

    private fun update(event: VoiceUpdate) {
        main.post {
            if (current !== this) return@post
            when (event) {
                is VoiceUpdate.Meter -> seconds = event.seconds
                is VoiceUpdate.Draft -> draft = event.text
                VoiceUpdate.Reading -> processing = true
                else -> Unit
            }
            observer?.invoke(event)
        }
    }

    private fun process(db: Notebook): VoiceUpdate {
        val pending = db.pendingBlocks()
        if (!recovering && pending.isNotEmpty()) return VoiceUpdate.Problem("Recover the unfinished note first.", true)
        var seconds = 0
        var interrupted = recovering
        var single: NoteBlock? = null
        NoteDecoder(app, db) { update(VoiceUpdate.Draft(it)) }.use { decoder ->
            pending.forEach(decoder::submit)
            if (!recovering && !finishing) {
                var journal = continuous
                var ending = false
                Silero.open(app).use { vad ->
                    val mic = app.microphone()
                    try {
                        NoteWindows(mic.sampleRate, continuous, vad) { block ->
                            if (!journal && ending) single = block
                            else {
                                journal = true
                                try { decoder.submit(db.enqueue(block, stamp, continuous)) }
                                finally { block.pcm.fill(0) }
                            }
                        }.use { windows ->
                            try {
                                listen(mic, windows, decoder)
                            } catch (_: InputInterrupted) {
                                interrupted = true
                            } finally {
                                runCatching { mic.stop() }
                            }
                            seconds = windows.seconds
                            ending = true
                            windows.flush()
                        }
                    } finally { mic.release() }
                }
            }
            update(VoiceUpdate.Reading)
            decoder.drain()
            val short = single
            val note = if (short == null) db.commitRecording(seconds) else {
                val text = try { decoder.decode(short) } finally { short.pcm.fill(0) }
                if (text.isBlank()) null else {
                    val id = try { db.save(null, text, stamp, seconds = seconds) }
                    catch (_: Exception) { return VoiceUpdate.Result(text) }
                    Note(id, stamp, text, null, seconds = seconds)
                }
            }
            return if (note != null) VoiceUpdate.Result(note.body, note, interrupted)
                else if (interrupted) VoiceUpdate.Problem("Recording interrupted. No speech recovered.")
                else VoiceUpdate.Problem("စကားသံ မကြားရပါ။ ပြန်ပြောကြည့်ပါ။")
        }
    }

    private class InputInterrupted : Exception()

    private fun listen(mic: AudioRecord, windows: NoteWindows, decoder: NoteDecoder) {
        val data = ShortArray(mic.sampleRate / 40)
        var running = false
        var last = 0L
        var checkAt = 0L
        var route: Int? = null
        try {
            while (!finishing && !decoder.failed) {
                if (paused) {
                    if (running) {
                        mic.stop()
                        running = false
                        windows.flush()
                    }
                    Thread.sleep(40)
                    continue
                }
                if (!running) {
                    mic.startRecording()
                    running = true
                }
                if (mic.recordingState != AudioRecord.RECORDSTATE_RECORDING) throw InputInterrupted()
                val n = mic.read(data, 0, data.size)
                if (n <= 0) throw InputInterrupted()
                if (paused) continue
                if (windows.push(data, n)) break
                decoder.preview(windows)
                val now = android.os.SystemClock.elapsedRealtime()
                if (now >= checkAt) {
                    checkAt = now + 500
                    val input = mic.routedDevice?.id
                    if (route != null && input != null && route != input) throw InputInterrupted()
                    if (input != null) route = input
                    if (android.os.Build.VERSION.SDK_INT >= 29 && mic.activeRecordingConfiguration?.isClientSilenced == true)
                        throw InputInterrupted()
                }
                if (now - last >= 80) {
                    last = now
                    update(VoiceUpdate.Meter(windows.seconds, windows.level))
                }
            }
        } catch (_: IllegalStateException) {
            throw InputInterrupted()
        } catch (_: SecurityException) {
            throw InputInterrupted()
        } finally { data.fill(0) }
    }

    companion object {
        private val capture = Executors.newSingleThreadExecutor()
        var current: NoteRecording? = null
            private set
        private var lastResult: VoiceUpdate? = null
        fun takeResult() = lastResult.also { lastResult = null }
    }
}

/** Queue only SQLite row IDs behind a slow model. Permit at most one speculative preview. */
private class NoteDecoder(app: Context, private val db: Notebook, val show: (String) -> Unit) : AutoCloseable {
    private val worker = Executors.newSingleThreadExecutor()
    private val model = lazy { Freococo(app) }
    private val buffer = ByteBuffer.allocateDirect(Phrase.HZ * Phrase.SECONDS * 4)
        .order(ByteOrder.nativeOrder()).asFloatBuffer()
    private val stop = SpeechStop()
    private val text = StringBuilder()
    private val previewing = AtomicBoolean()
    @Volatile var failed = false
        private set
    private val queued = java.util.concurrent.atomic.AtomicInteger()

    fun submit(seq: Long) {
        queued.incrementAndGet()
        worker.execute {
            try {
                if (!failed) {
                    text.append(db.decodeBlock(seq, ::decode))
                    if (text.isNotBlank()) show(text.toString().trim())
                }
            } catch (_: Throwable) { failed = true }
            finally { queued.decrementAndGet() }
        }
    }

    fun preview(windows: NoteWindows) {
        if (previewing.get() || queued.get() != 0 || failed) return
        val block = windows.preview() ?: return
        previewing.set(true)
        worker.execute {
            try {
                val draft = decode(block)
                if (draft.isNotBlank()) show((text.toString() + block.format(draft)).trim())
            } catch (_: Exception) {
                // A final recognition pass will retry with the complete block.
            } finally {
                block.pcm.fill(0)
                previewing.set(false)
            }
        }
    }

    fun decode(block: NoteBlock): String {
        val pcm = ByteBuffer.wrap(block.pcm).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
        require(block.pcm.size % 2 == 0 && pcm.remaining() in 1..buffer.capacity())
        require(block.leading in 0 until pcm.remaining() && block.trailing in 0 until pcm.remaining() - block.leading)
        buffer.clear()
        while (pcm.hasRemaining()) buffer.put(pcm.get() / 32768f)
        while (buffer.position() < 7200) buffer.put(0f)
        buffer.flip()
        return model.value.decode(buffer, stop, block.leading, block.trailing)
    }

    fun drain() {
        worker.submit {}.get()
        check(!failed)
    }

    override fun close() {
        worker.shutdown()
        worker.awaitTermination(Long.MAX_VALUE, java.util.concurrent.TimeUnit.SECONDS)
        if (model.isInitialized()) model.value.close()
        buffer.clear()
        while (buffer.hasRemaining()) buffer.put(0f)
    }
}
