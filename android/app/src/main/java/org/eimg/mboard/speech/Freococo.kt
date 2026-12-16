package org.eimg.mboard.speech

import ai.onnxruntime.*
import android.content.Context
import org.eimg.mboard.engine.Phrase
import org.eimg.mboard.engine.Transcript
import org.json.JSONObject
import java.nio.FloatBuffer
import java.nio.channels.FileChannel

/** One file-mapped model per recording, shared by serial previews and the final pass. */
internal class Freococo(context: Context) : AutoCloseable {
    private val vocabulary = context.assets.open("speech/vocab.json").bufferedReader().use {
        val tokens = JSONObject(it.readText())
        val map = MutableList(tokens.length()) { "" }
        for (token in tokens.keys()) map[tokens.getInt(token)] = token
        check(map.none { syllable -> syllable.isEmpty() })
        map
    }
    private val quiet = OrtLoggingLevel.ORT_LOGGING_LEVEL_FATAL
    private val environment = OrtEnvironment.getEnvironment(quiet, "MBoard")
    private val session = OrtSession.SessionOptions().use { settings ->
        val graph = context.assets.openFd("speech/speech.ort").use { asset ->
            asset.createInputStream().use { stream ->
                stream.channel.map(FileChannel.MapMode.READ_ONLY, asset.startOffset, asset.length)
            }
        }
        settings.setOptimizationLevel(OrtSession.SessionOptions.OptLevel.NO_OPT)
        settings.setSessionLogLevel(quiet)
        settings.setIntraOpNumThreads(2)
        settings.setInterOpNumThreads(1)
        settings.setCPUArenaAllocator(false)
        settings.setMemoryPatternOptimization(false)
        settings.addConfigEntry("session.load_model_format", "ORT")
        settings.addConfigEntry("session.intra_op.allow_spinning", "0")
        environment.createSession(graph, settings)
    }

    fun decode(audio: FloatBuffer, stop: SpeechStop, leading: Int = 0, trailing: Int = 0): String {
        require(audio.isDirect && audio.remaining() in 7200..(Phrase.HZ * Phrase.SECONDS))
        stop.checkActive()
        val shape = longArrayOf(1, audio.remaining().toLong())
        OnnxTensor.createTensor(environment, audio, shape).use { input ->
            OrtSession.RunOptions().use { request ->
                stop.attach(request)
                try {
                    session.run(mapOf("audio" to input), setOf("ids"), request).use { results ->
                        stop.checkActive()
                        val frames = (results[0] as OnnxTensor).longBuffer
                        val count = frames.remaining().toLong()
                        return Transcript.decode(frames, vocabulary, (count * leading / shape[1]).toInt(),
                            (count * trailing / shape[1]).toInt())
                    }
                } finally {
                    stop.detach()
                }
            }
        }
    }

    override fun close() = session.close()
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
