package org.eimg.mboard.translation

import java.io.InputStream
import java.util.concurrent.*

/**
 * Isolate provider calls from the serial model queue. A provider may ignore
 * interruption. Reserve one spare reader, reject further attempts while both
 * are occupied and never let an abandoned reader publish or access local files.
 */
internal class ProviderStream(private val work: ModelPack.Work,
    open: () -> InputStream) : InputStream() {
    private class Block {
        val data = ByteArray(128 * 1024)
        var size = 0
    }
    private val free = ArrayBlockingQueue<Block>(3).apply { repeat(3) { add(Block()) } }
    private val ready = ArrayBlockingQueue<Block>(3)
    @Volatile private var closed = false
    private val reader = pool.submit {
        open().use { input ->
            while (!closed && !Thread.currentThread().isInterrupted) {
                work.check()
                val block = free.take()
                val n = input.read(block.data)
                if (n < 0 || closed) break
                require(n in 1..block.data.size)
                block.size = n
                ready.put(block)
            }
        }
    }
    private var current: Block? = null
    private var offset = 0
    private val byte = ByteArray(1)

    override fun read(): Int =
        if (read(byte, 0, 1) < 0) -1 else byte[0].toInt() and 255

    override fun read(buffer: ByteArray, start: Int, len: Int): Int {
        if (len == 0) return 0
        work.check()
        while (current == null) {
            if (reader.isDone && ready.isEmpty()) {
                reader.get()
                return -1
            }
            work.check()
            current = ready.poll(100, TimeUnit.MILLISECONDS)
            offset = 0
        }
        val block = checkNotNull(current)
        val n = minOf(len, block.size - offset)
        block.data.copyInto(buffer, start, offset, offset + n)
        offset += n
        if (offset == block.size) {
            current = null
            free.add(block)
        }
        return n
    }

    override fun close() {
        closed = true
        reader.cancel(true)
    }

    companion object {
        private val pool = ThreadPoolExecutor(0, 2, 20, TimeUnit.SECONDS,
            SynchronousQueue(), ThreadPoolExecutor.AbortPolicy())
    }
}
