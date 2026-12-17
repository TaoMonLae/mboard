package org.eimg.mboard.handwriting

import android.content.Context
import android.net.ConnectivityManager
import com.google.mlkit.common.model.DownloadConditions
import com.google.mlkit.common.model.RemoteModelManager
import com.google.mlkit.vision.digitalink.recognition.DigitalInkRecognition
import com.google.mlkit.vision.digitalink.recognition.DigitalInkRecognitionModel
import com.google.mlkit.vision.digitalink.recognition.DigitalInkRecognitionModelIdentifier
import com.google.mlkit.vision.digitalink.recognition.DigitalInkRecognizer
import com.google.mlkit.vision.digitalink.recognition.DigitalInkRecognizerOptions
import com.google.mlkit.vision.digitalink.recognition.Ink
import com.google.mlkit.vision.digitalink.recognition.RecognitionContext
import com.google.mlkit.vision.digitalink.recognition.WritingArea
import org.eimg.mboard.translation.Languages

internal enum class InkState { CHECKING, MISSING, DOWNLOADING, READY, REMOVING, OFFLINE, FAILED }

internal interface InkModel {
    fun observe(context: Context, listener: (InkState) -> Unit)
    fun forget(listener: (InkState) -> Unit)
    fun download(context: Context)
    fun check(context: Context)
    fun remove()
    fun reader(): InkReader
}

internal interface InkReader : AutoCloseable {
    fun read(strokes: List<Ink.Stroke>, width: Float, height: Float, result: (List<String>?) -> Unit)
}

// One app process owns the model. Only an open keyboard pad owns a recognizer.
// State transitions and Google Task callbacks run on the main thread.
internal object BurmeseInk : InkModel {
    private val model by lazy { DigitalInkRecognitionModel.builder(DigitalInkRecognitionModelIdentifier.MY).build() }
    private val listeners = mutableSetOf<(InkState) -> Unit>()
    private var state = InkState.CHECKING
    private var busy = false

    override fun observe(context: Context, listener: (InkState) -> Unit) {
        val first = listeners.isEmpty()
        listeners.add(listener)
        if (first && !busy) check(context) else listener(state)
    }

    override fun forget(listener: (InkState) -> Unit) { listeners.remove(listener) }

    private fun publish(value: InkState) {
        state = value
        listeners.toList().forEach { it(value) }
    }

    override fun check(context: Context) {
        if (busy) return
        try {
            Languages.initialize(context.applicationContext)
        } catch (_: RuntimeException) {
            publish(InkState.FAILED)
            return
        }
        change(InkState.CHECKING)
    }

    override fun download(context: Context) {
        if (state != InkState.MISSING && state != InkState.OFFLINE) return
        val network = context.getSystemService(ConnectivityManager::class.java)
        if (network?.activeNetwork == null) publish(InkState.OFFLINE)
        else change(InkState.DOWNLOADING)
    }
    override fun remove() {
        if (state == InkState.READY) change(InkState.REMOVING)
    }

    private fun change(operation: InkState) {
        if (busy) return
        busy = true
        publish(operation)
        val task = try {
            val manager = RemoteModelManager.getInstance()
            when (operation) {
                InkState.DOWNLOADING -> manager.download(model, DownloadConditions.Builder().build())
                InkState.REMOVING -> manager.deleteDownloadedModel(model)
                else -> manager.isModelDownloaded(model)
            }
        } catch (_: RuntimeException) { null }
        if (task == null) {
            busy = false
            publish(InkState.FAILED)
            return
        }
        task.addOnCompleteListener {
            busy = false
            when {
                !it.isSuccessful -> publish(InkState.FAILED)
                operation != InkState.CHECKING -> change(InkState.CHECKING)
                it.result == true -> publish(InkState.READY)
                else -> publish(InkState.MISSING)
            }
        }
    }

    override fun reader() = object : InkReader {
        private var client: DigitalInkRecognizer? = null
        // Release the keyboard immediately on close even if a native read is still pending.
        private var pending: ((List<String>?) -> Unit)? = null

        override fun read(strokes: List<Ink.Stroke>, width: Float, height: Float, result: (List<String>?) -> Unit) {
            val task = try {
                val reader = client ?: DigitalInkRecognition.getClient(
                    DigitalInkRecognizerOptions.builder(model).build()
                ).also { client = it }
                val ink = Ink.builder().apply { strokes.forEach(::addStroke) }.build()
                val context = RecognitionContext.builder().setPreContext("")
                    .setWritingArea(WritingArea(width, height)).build()
                reader.recognize(ink, context)
            } catch (_: RuntimeException) { null }
            if (task == null) return result(null)
            pending = result
            task.addOnCompleteListener {
                val deliver = pending ?: return@addOnCompleteListener
                pending = null
                deliver(if (it.isSuccessful) it.result.candidates.map { candidate -> candidate.text }
                    .filter(String::isNotBlank).distinct().take(3) else null)
            }
        }

        override fun close() {
            pending = null
            client?.close()
            client = null
        }
    }
}
