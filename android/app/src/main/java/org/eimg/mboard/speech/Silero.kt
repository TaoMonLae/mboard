package org.eimg.mboard.speech

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtLoggingLevel
import ai.onnxruntime.OrtSession
import android.content.Context
import org.eimg.mboard.engine.Phrase
import org.eimg.mboard.engine.VoiceDetector
import org.eimg.mboard.engine.mono16k
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.LongBuffer

/** One recurrent state per recording. Never modify the audio passed to Freococo. */
internal class Silero private constructor(
    private val environment: OrtEnvironment, private val session: OrtSession
) : VoiceDetector, AutoCloseable {
    private fun floats(size: Int) = ByteBuffer.allocateDirect(size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()
    private val input = floats(CONTEXT + Phrase.VAD_SAMPLES)
    private val state = floats(2 * 128)
    private val rate = LongBuffer.wrap(longArrayOf(Phrase.HZ.toLong()))

    override fun probability(samples: ShortArray, offset: Int, stride: Int): Float {
        input.position(CONTEXT)
        for (i in 0 until Phrase.VAD_SAMPLES) input.put(samples.mono16k(offset + i * stride, stride))
        input.rewind()
        OnnxTensor.createTensor(environment, input, longArrayOf(1, input.capacity().toLong())).use { audio ->
            OnnxTensor.createTensor(environment, state, longArrayOf(2, 1, 128)).use { history ->
                OnnxTensor.createTensor(environment, rate, longArrayOf()).use { hz ->
                    session.run(mapOf("input" to audio, "state" to history, "sr" to hz)).use { output ->
                        val probability = (output[0] as OnnxTensor).floatBuffer.get(0)
                        state.clear()
                        state.put((output[1] as OnnxTensor).floatBuffer)
                        state.rewind()
                        // Prepend the final 4 ms to the next 32 ms frame, as in Silero's streaming wrapper.
                        for (i in 0 until CONTEXT) input.put(i, input.get(Phrase.VAD_SAMPLES + i))
                        return probability
                    }
                }
            }
        }
    }

    override fun close() {
        for (buffer in listOf(input, state)) {
            buffer.clear()
            while (buffer.hasRemaining()) buffer.put(0f)
        }
        session.close()
    }

    companion object {
        private const val CONTEXT = 64

        fun open(context: Context): Silero? = try {
            val quiet = OrtLoggingLevel.ORT_LOGGING_LEVEL_FATAL
            val env = OrtEnvironment.getEnvironment(quiet, "MBoard")
            val model = context.assets.open("speech/silero_vad_16k_op15.onnx").use { it.readBytes() }
            OrtSession.SessionOptions().use { options ->
                options.setSessionLogLevel(quiet)
                options.setInterOpNumThreads(1)
                options.setIntraOpNumThreads(1)
                options.setCPUArenaAllocator(false)
                options.addConfigEntry("session.intra_op.allow_spinning", "0")
                Silero(env, env.createSession(model, options))
            }
        } catch (_: Exception) {
            null // Phrase still supports energy-based endpoint detection.
        }
    }
}
