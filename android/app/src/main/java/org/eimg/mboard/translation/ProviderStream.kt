package org.eimg.mboard.translation

import java.io.InputStream
import java.util.concurrent.*

/**
 * A document provider may block even while opening a local URI. Keep the model
 * queue cancellable and bound the number of abandoned provider calls to one.
 * The reader never sees model destinations. Only the serial worker publishes.
 */
internal class ProviderStream(private val work: ModelPack.Work,
    open: () -> InputStream) : InputStream() {
    private val chunks = ArrayBlockingQueue<ByteArray>(2)
    private val reader = pool.submit {
        open().use { input ->
            while (!Thread.currentThread().isInterrupted) {
                work.check()
                val buffer = ByteArray(128 * 1024)
                val n = input.read(buffer)
                if (n < 0) break
                require(n > 0)
                chunks.put(if (n == buffer.size) buffer else buffer.copyOf(n))
            }
        }
    }
    private var current = ByteArray(0)
    private var offset = 0

    override fun read(): Int {
        val byte = ByteArray(1)
        return if (read(byte, 0, 1) < 0) -1 else byte[0].toInt() and 255
    }

    override fun read(buffer: ByteArray, start: Int, len: Int): Int {
        if (len == 0) return 0
        work.check()
        while (offset == current.size) {
            if (reader.isDone && chunks.isEmpty()) {
                reader.get()
                return -1
            }
            work.check()
            current = chunks.poll(100, TimeUnit.MILLISECONDS) ?: continue
            offset = 0
        }
        val n = minOf(len, current.size - offset)
        current.copyInto(buffer, start, offset, offset + n)
        offset += n
        return n
    }

    override fun close() {
        reader.cancel(true)
    }

    companion object {
        // One queued task covers the gap between Future completion and worker availability.
        private val pool = ThreadPoolExecutor(1, 1, 20, TimeUnit.SECONDS,
            ArrayBlockingQueue(1), ThreadPoolExecutor.AbortPolicy()).apply { allowCoreThreadTimeOut(true) }
    }
}
