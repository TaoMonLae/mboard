package org.eimg.mboard.ui

import android.app.Application
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.viewModelScope
import com.google.android.gms.tasks.Task
import com.google.mlkit.common.model.DownloadConditions
import com.google.mlkit.common.model.RemoteModelManager
import com.google.mlkit.vision.digitalink.common.RecognitionResult
import com.google.mlkit.vision.digitalink.recognition.*
import kotlinx.coroutines.*
import org.eimg.mboard.translation.Languages
import kotlin.coroutines.resume

/** Only the optional language packs outlive the playground. All callbacks run on the main thread. */
internal class InkSession(app: Application) : AndroidViewModel(app) {
    private val handler = Handler(Looper.getMainLooper())
    private val manager = runCatching {
        Languages.initialize(app)
        RemoteModelManager.getInstance()
    }.getOrNull()
    val changes = MutableLiveData(Unit)
    val strokes = mutableListOf<Ink.Stroke>()
    private val chunks = mutableListOf<String>()
    val draft get() = chunks.joinToString("")
    private var revision = 0L
    private var drawing = false
    private var closed = false
    private val words by lazy {
        viewModelScope.async(Dispatchers.IO) {
            InkWords.load { name -> app.assets.open("language/$name").bufferedReader().use { it.readLines() } }
        }
    }
    private var mixedWork: Job? = null
    var mixed = emptyList<InkChoice>()
        private set
    var boundaries = emptyList<Float>()
        private set
    var mixedElapsed: Long? = null
        private set
    var mixedStatus = "Ready"
        private set
    val packs = listOf(
        Pack("မြန်မာ", DigitalInkRecognitionModelIdentifier.MY),
        Pack("English", DigitalInkRecognitionModelIdentifier.EN)
    )

    init { packs.forEach { it.check() } }

    private val read = Runnable {
        if (!drawing && strokes.isNotEmpty()) {
            val ink = Ink.builder().apply { strokes.forEach(::addStroke) }.build()
            val line = packs.map { it.recognize(ink) }
            if (packs.all { it.state == State.READY }) readMixed(line)
        }
    }

    private fun readMixed(line: List<Task<RecognitionResult>?>) {
        val start = SystemClock.elapsedRealtime()
        val marks = strokes.map { stroke ->
            val points = stroke.pointsInGlobalCoordinates
            Mark(points.minOf { it.x }, points.maxOf { it.x }, points.maxOf { it.y } - points.minOf { it.y },
                points.first().timestamp ?: 0, points.last().timestamp ?: 0)
        }
        val groups = groupInk(marks)
        if (groups.size < 2) {
            mixedStatus = "Leave a gap between words"
            changes.value = Unit
            return
        }
        boundaries = groups.zipWithNext { a, b -> (a.right + b.left) / 2 }
        changes.value = Unit
        // Keep at most one pair of group requests in flight. New ink cancels the remaining work.
        mixedWork = viewModelScope.launch {
            val dictionary = words.await()
            val context = alignedWords(line.map { it.awaitChoices() }.flatten(), groups.size)
            val results = mutableListOf<InkChoice>()
            for ((index, group) in groups.withIndex()) {
                ensureActive()
                val ink = Ink.builder().apply { group.indices.forEach { addStroke(strokes[it]) } }.build()
                val (my, en) = packs.map { it.request(ink) }.map { it.awaitChoices() }
                val options = dictionary.rank(my, en, context[index], group.indices.map { marks[it] })
                if (options.isEmpty()) {
                    mixedStatus = "Couldn't read a group"
                    changes.value = Unit
                    return@launch
                }
                results.add(InkChoice(options))
            }
            mixed = results
            mixedElapsed = SystemClock.elapsedRealtime() - start
            changes.value = Unit
        }
    }

    fun select(group: InkChoice, word: String) {
        if (word !in group.options) return
        mixed = mixed.map { if (it === group) it.copy(selected = word) else it }
        changes.value = Unit
    }

    private fun Task<RecognitionResult>.choices() = if (isSuccessful) result.candidates.map { it.text }
        .filter { it.isNotBlank() }.distinct().take(8) else emptyList()

    private suspend fun Task<RecognitionResult>?.awaitChoices(): List<String> {
        val task = this ?: return emptyList()
        return suspendCancellableCoroutine { continuation ->
            task.addOnCompleteListener { continuation.resume(it.choices()) }
        }
    }

    fun beginStroke() {
        drawing = true
        refresh()
    }

    fun finishStroke(stroke: Ink.Stroke?) {
        drawing = false
        if (stroke != null) strokes.add(stroke)
        refresh()
    }

    fun undoStroke() {
        strokes.removeLastOrNull()
        refresh()
    }

    fun clearInk() {
        strokes.clear()
        refresh()
    }

    fun append(text: String) {
        chunks.add(text)
        if (text == " ") changes.value = Unit else clearInk()
    }

    fun undoText() {
        chunks.removeLastOrNull()
        changes.value = Unit
    }

    fun clearText() {
        chunks.clear()
        changes.value = Unit
    }

    private fun refresh() {
        revision++
        handler.removeCallbacks(read)
        mixedWork?.cancel()
        mixed = emptyList()
        boundaries = emptyList()
        mixedElapsed = null
        mixedStatus = when {
            drawing -> "Writing…"
            strokes.isEmpty() -> "Ready"
            else -> "Reading…"
        }
        packs.forEach { it.resetResults() }
        changes.value = Unit
        if (!drawing && strokes.isNotEmpty()) handler.postDelayed(read, 350)
    }

    enum class State { CHECKING, MISSING, DOWNLOADING, READY, REMOVING, FAILED }

    inner class Pack(val name: String, id: DigitalInkRecognitionModelIdentifier) {
        private val model = DigitalInkRecognitionModel.builder(id).build()
        private var client: DigitalInkRecognizer? = null
        var state = State.CHECKING
            private set
        var status = ""
            private set
        var candidates = emptyList<String>()
            private set
        var elapsed: Long? = null
            private set

        fun check() = manage(State.CHECKING, { isModelDownloaded(model) }) { it }
        fun download() = manage(State.DOWNLOADING, {
            download(model, DownloadConditions.Builder().build())
        }) { true }
        fun remove() {
            close()
            manage(State.REMOVING, { deleteDownloadedModel(model) }) { false }
            refresh()
        }

        private fun <T> manage(busy: State, request: RemoteModelManager.() -> Task<T>, installed: (T) -> Boolean) {
            state = busy
            changes.value = Unit
            val task = runCatching { manager?.request() }.getOrNull()
            if (task == null) {
                state = State.FAILED
                changes.value = Unit
                return
            }
            task.addOnCompleteListener {
                if (closed) return@addOnCompleteListener
                state = when {
                    !it.isSuccessful -> State.FAILED
                    installed(it.result) -> State.READY
                    else -> State.MISSING
                }
                if (state == State.READY) refresh() else changes.value = Unit
            }
        }

        fun resetResults() {
            candidates = emptyList()
            elapsed = null
            status = when {
                drawing -> "Writing…"
                strokes.isEmpty() -> "Ready"
                else -> "Reading…"
            }
        }

        fun request(ink: Ink): Task<RecognitionResult>? = runCatching {
            val reader = client ?: DigitalInkRecognition.getClient(
                DigitalInkRecognizerOptions.builder(model).build()
            ).also { client = it }
            // Each sample is independent, including when the previous word used another script.
            val context = RecognitionContext.builder().setPreContext("")
                .setWritingArea(WritingArea(WritingPad.WIDTH, WritingPad.HEIGHT)).build()
            reader.recognize(ink, context)
        }.getOrNull()

        fun recognize(ink: Ink): Task<RecognitionResult>? {
            if (state != State.READY) return null
            val version = revision
            val start = SystemClock.elapsedRealtime()
            val task = request(ink)
            if (task == null) {
                status = "Unable to read"
                changes.value = Unit
                return null
            }
            task.addOnCompleteListener {
                if (closed || version != revision || state != State.READY) return@addOnCompleteListener
                elapsed = SystemClock.elapsedRealtime() - start
                candidates = it.choices().take(3)
                status = if (it.isSuccessful) "No match" else "Unable to read"
                changes.value = Unit
            }
            return task
        }

        fun close() {
            client?.close()
            client = null
        }
    }

    override fun onCleared() {
        closed = true
        handler.removeCallbacks(read)
        packs.forEach { it.close() }
    }
}
