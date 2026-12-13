package org.eimg.mboard.speech

import ai.onnxruntime.*
import android.content.Context
import org.eimg.mboard.engine.Phrase
import org.eimg.mboard.engine.Transcript
import org.json.JSONObject
import java.nio.FloatBuffer
import java.nio.channels.FileChannel

/** One bounded, file-mapped CPU request. Only called from a worker thread. */
internal object Freococo {
    fun recognize(context: Context, audio: FloatBuffer, stop: SpeechStop): String {
        require(audio.isDirect && audio.remaining() in 7200..(Phrase.HZ * Phrase.SECONDS))
        val vocabulary = context.assets.open("speech/vocab.json").bufferedReader().use {
            val tokens = JSONObject(it.readText())
            val map = MutableList(tokens.length()) { "" }
            for (token in tokens.keys()) map[tokens.getInt(token)] = token
            check(map.none { syllable -> syllable.isEmpty() })
            map
        }
        val graph = context.assets.openFd("speech/speech.ort").use { asset ->
            asset.createInputStream().use { stream ->
                stream.channel.map(FileChannel.MapMode.READ_ONLY, asset.startOffset, asset.length)
            }
        }
        stop.checkActive()
        val quiet = OrtLoggingLevel.ORT_LOGGING_LEVEL_FATAL
        val environment = OrtEnvironment.getEnvironment(quiet, "MBoard")
        OrtSession.SessionOptions().use { settings ->
            settings.setOptimizationLevel(OrtSession.SessionOptions.OptLevel.NO_OPT)
            settings.setSessionLogLevel(quiet)
            settings.setIntraOpNumThreads(2)
            settings.setInterOpNumThreads(1)
            settings.setCPUArenaAllocator(false)
            settings.setMemoryPatternOptimization(false)
            settings.addConfigEntry("session.load_model_format", "ORT")
            settings.addConfigEntry("session.intra_op.allow_spinning", "0")
            environment.createSession(graph, settings).use { session ->
                val shape = longArrayOf(1, audio.remaining().toLong())
                OnnxTensor.createTensor(environment, audio, shape).use { input ->
                    OrtSession.RunOptions().use { request ->
                        stop.attach(request)
                        try {
                            session.run(mapOf("audio" to input), setOf("ids"), request).use { results ->
                                stop.checkActive()
                                val ids = (results[0] as OnnxTensor).longBuffer
                                return Transcript.decode(ids, vocabulary)
                            }
                        } finally {
                            stop.detach()
                        }
                    }
                }
            }
        }
    }
}

internal class SpeechStop {
    @Volatile var cancelled = false
        private set
    private var request: OrtSession.RunOptions? = null

    fun checkActive() = check(!cancelled)
    @Synchronized fun attach(options: OrtSession.RunOptions) {
        checkActive()
        request = options
    }
    @Synchronized fun detach() { request = null }
    @Synchronized fun cancel() {
        cancelled = true
        runCatching { request?.setTerminate(true) }
    }
}
