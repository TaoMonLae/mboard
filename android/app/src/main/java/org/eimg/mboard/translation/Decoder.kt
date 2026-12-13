package org.eimg.mboard.translation

import java.io.File
import java.util.concurrent.atomic.AtomicBoolean

/** One worker thread and one verified pack per request. No persistent native pointer in the UI. */
internal class Decoder(folder: File, private val cancelled: AtomicBoolean) : AutoCloseable, SentenceModel {
    private external fun create(folder: ByteArray): Long
    private external fun tokens(handle: Long, input: ByteArray): Int
    private external fun generate(handle: Long, input: ByteArray, my: Boolean, stop: AtomicBoolean): ByteArray?
    private external fun release(handle: Long)

    private var handle: Long
    init {
        System.loadLibrary("mbtranslate")
        handle = create(folder.absolutePath.toByteArray())
        check(handle != 0L)
    }

    override fun tokens(input: String): Int {
        check(handle != 0L)
        return tokens(handle, input.toByteArray()).also { check(it >= 0) }
    }
    override fun infer(input: String, toBurmese: Boolean): String {
        check(handle != 0L)
        val bytes = generate(handle, input.toByteArray(), toBurmese, cancelled)
        if (cancelled.get()) throw java.util.concurrent.CancellationException()
        check(bytes != null)
        return bytes.decodeToString(throwOnInvalidSequence = true)
    }
    override fun close() {
        if (handle != 0L) release(handle)
        handle = 0L
    }
}
