package org.eimg.mboard.translation

import java.io.*
import java.security.MessageDigest
import java.util.concurrent.CancellationException
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream

/** Fixed destinations only. The picker never controls a local filename or tensor layout. */
internal class ModelPack(private val root: File, val parts: List<Part> = RELEASE) {
    data class Part(val name: String, val bytes: Long, val hash: String)
    val folder = File(root, REVISION)
    private val incoming = File(root, "incoming")
    private val previous = File(root, "previous")
    val size = parts.sumOf { it.bytes }

    companion object {
        const val REVISION = "a54829110fb5e663fadd427c13270fde8636060c"
        const val URL = "https://huggingface.co/freococo/MyanmarTranslator-210M-Pro/resolve/$REVISION/"
        val RELEASE = listOf(
            Part("tokenizer.model", 2_210_735, "abb0486c9edaaf32ee5b10074db0077263407d1fe4006c74ad2c6261285b6403"),
            Part("model.safetensors", 421_812_880, "b5792cccff854efe02b92ee77817de84786ddcadb022a26bdfe9ee6c594a2349")
        )
        private val notices = setOf("LICENSE.txt", "SOURCE.txt")
    }

    fun present(): Boolean = parts.all { File(folder, it.name).length() == it.bytes }
    fun hasFiles() = root.list()?.isNotEmpty() == true
    fun staged(): List<String> = parts.filter { File(incoming, it.name).length() == it.bytes }.map { it.name }
    fun recover() {
        check(root.isDirectory || root.mkdirs())
        if (previous.isDirectory) {
            if (!folder.exists()) check(previous.renameTo(folder)) else check(previous.deleteRecursively())
        }
        File(root, "unpacking").deleteRecursively()
        File(root, "partial").delete()
    }

    private fun copy(input: InputStream, part: Part, dest: File?, work: Work) {
        val hash = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(128 * 1024)
        var read = 0L
        val output = dest?.outputStream()
        output.use { stream ->
            while (true) {
                work.check()
                val count = input.read(buffer)
                if (count == -1) break
                require(count > 0 && count <= part.bytes - read)
                stream?.write(buffer, 0, count)
                hash.update(buffer, 0, count)
                work.advance(count)
                read += count
            }
            require(read == part.bytes)
            val hex = hash.digest().joinToString("") { "%02x".format(it) }
            require(hex == part.hash)
            stream?.fd?.sync()
        }
    }

    fun verify(work: Work = Work(size)) {
        require(present())
        parts.forEach { part -> File(folder, part.name).inputStream().use { copy(it, part, null, work) } }
    }

    fun unpack(input: InputStream, work: Work) {
        recover()
        val tmp = File(root, "unpacking")
        check(tmp.mkdir())
        try {
            val seen = mutableSetOf<String>()
            ZipInputStream(input.buffered(128 * 1024)).use { zip ->
                while (true) {
                    work.check()
                    val entry = zip.nextEntry ?: break
                    require(entry.method == ZipEntry.STORED && seen.add(entry.name))
                    if (entry.name in notices) {
                        require(entry.size in 1..65536)
                    } else {
                        val part = parts.single { entry.name == it.name }
                        require(entry.size == part.bytes && entry.compressedSize == part.bytes)
                        copy(zip, part, File(tmp, part.name), work)
                    }
                    zip.closeEntry()
                }
            }
            require(parts.all { it.name in seen })
            work.check()
            publish(tmp)
            incoming.deleteRecursively()
        } finally {
            tmp.deleteRecursively()
        }
    }

    /** Also support two individual originals from the publisher, in either order. */
    fun stage(part: Part, input: InputStream, work: Work): Boolean {
        recover()
        require(part in parts)
        check(incoming.isDirectory || incoming.mkdir())
        val partial = File(root, "partial")
        try {
            copy(input, part, partial, work)
            work.check()
            check(partial.renameTo(File(incoming, part.name)))
            if (staged().size != parts.size) return false
            verifyStaged(work, part)
            return true
        } finally {
            partial.delete()
        }
    }

    fun resume(work: Work) {
        recover()
        verifyStaged(work, null)
    }

    private fun verifyStaged(work: Work, fresh: Part?) {
        require(staged().size == parts.size)
        for (stored in parts.filter { it != fresh }) {
            File(incoming, stored.name).inputStream().use { copy(it, stored, null, work) }
        }
        work.check()
        publish(incoming)
    }

    private fun publish(complete: File) {
        if (folder.exists()) check(folder.renameTo(previous))
        if (!complete.renameTo(folder)) {
            if (previous.isDirectory) check(previous.renameTo(folder))
            error("Unable to install model")
        }
        previous.deleteRecursively()
    }

    fun remove() {
        check(root.deleteRecursively())
    }

    class Work(private val total: Long, private val progress: (Int, Long) -> Unit = { _, _ -> }) {
        @Volatile var cancelled = false
        private var bytes = 0L
        private var last = -1
        fun check() {
            if (cancelled) throw CancellationException()
        }
        fun advance(delta: Int) {
            bytes += delta
            val percent = ((100 * bytes) / total).coerceAtMost(100).toInt()
            if (percent != last) {
                last = percent
                progress(percent, bytes)
            }
        }
    }
}
