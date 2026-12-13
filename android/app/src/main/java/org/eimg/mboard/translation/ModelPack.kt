package org.eimg.mboard.translation

import java.io.File
import java.security.MessageDigest
import java.util.concurrent.CancellationException

/** The keyboard only sees a complete, authenticated model directory. */
internal class ModelPack(private val root: File, val parts: List<Part> = RELEASE) {
    data class Part(val name: String, val bytes: Long, val hash: String)
    val folder = File(root, REVISION)
    private val downloads = File(root, "download-$REVISION")
    private val previous = File(root, "previous")
    val size = parts.sumOf { it.bytes }

    companion object {
        const val REVISION = "a54829110fb5e663fadd427c13270fde8636060c"
        const val URL = "https://huggingface.co/freococo/MyanmarTranslator-210M-Pro/resolve/$REVISION/"
        val RELEASE = listOf(
            Part("tokenizer.model", 2_210_735, "abb0486c9edaaf32ee5b10074db0077263407d1fe4006c74ad2c6261285b6403"),
            Part("model.safetensors", 421_812_880, "b5792cccff854efe02b92ee77817de84786ddcadb022a26bdfe9ee6c594a2349")
        )
    }

    fun savedBytes() = parts.sumOf { File(downloads, it.name).length().coerceAtMost(it.bytes) }
    fun discardDownload() { check(downloads.deleteRecursively()) }

    fun download(work: Work, transfer: ModelTransfer = ModelTransfer()) {
        recover()
        check(downloads.isDirectory || downloads.mkdir())
        for (part in parts) {
            val file = File(downloads, part.name)
            if (file.length() > part.bytes) check(file.delete())
            transfer.fetch(part, file, work)
            work.check()
            try {
                verifyFile(file, part, work, report = false)
            } catch (_: IllegalArgumentException) {
                file.delete()
                throw ModelTransfer.InvalidModel()
            }
        }
        work.check()
        publish(downloads)
    }

    fun present(): Boolean = parts.all { File(folder, it.name).length() == it.bytes }
    fun hasFiles() = folder.exists() || previous.exists() || savedBytes() > 0
    fun recover() {
        check(root.isDirectory || root.mkdirs())
        if (previous.isDirectory) {
            if (!folder.exists()) check(previous.renameTo(folder)) else check(previous.deleteRecursively())
        }
        // Clean up incomplete legacy imports on upgrade. Keep a previously verified installation.
        File(root, "incoming").deleteRecursively()
        File(root, "unpacking").deleteRecursively()
        File(root, "partial").delete()
    }

    private fun verifyFile(file: File, part: Part, work: Work, report: Boolean) {
        require(file.length() == part.bytes)
        val hash = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(128 * 1024)
        file.inputStream().use { input ->
            while (true) {
                work.check()
                val count = input.read(buffer)
                if (count < 0) break
                hash.update(buffer, 0, count)
                if (report) work.advance(count)
            }
        }
        require(hash.digest().joinToString("") { "%02x".format(it) } == part.hash)
    }

    fun verify(work: Work = Work(size)) {
        require(present())
        parts.forEach { verifyFile(File(folder, it.name), it, work, report = true) }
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
