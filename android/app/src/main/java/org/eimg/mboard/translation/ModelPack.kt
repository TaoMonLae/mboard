package org.eimg.mboard.translation

import java.io.File
import java.security.MessageDigest
import java.util.concurrent.CancellationException

/** The keyboard only sees a complete, authenticated model directory. */
internal class ModelPack(private val root: File, val parts: List<Part> = RELEASE) {
    data class Part(val name: String, val bytes: Long, val hash: String,
                    val packed: Part? = null, val compatibleHash: String? = null)
    val folder = File(root, REVISION)
    private val downloads = File(root, "download-$VERSION")
    private val incoming = File(root, "unpacking")
    private val transfers = parts.map { it.packed ?: it }
    val downloadSize = transfers.sumOf { it.bytes }
    private val previous = File(root, "previous")
    val size = parts.sumOf { it.bytes }

    companion object {
        const val REVISION = "a54829110fb5e663fadd427c13270fde8636060c"
        const val VERSION = "translation-v1"
        const val URL = "https://github.com/eimg/mboard/releases/download/$VERSION/"
        val RELEASE = listOf(
            Part("tokenizer.model", 2_210_735, "abb0486c9edaaf32ee5b10074db0077263407d1fe4006c74ad2c6261285b6403"),
            Part("model.safetensors", 421_812_880, "7bf0e46888a7ee4c229d0333147cf5f9948243d95f41c014a02a7f4ebe94b277",
                packed = Part("model.q10", 263_849_316, "0fb4ac32c2680bc08840cc84836e59ef2035a5e0713dcbe1f32bf189250e4952"),
                compatibleHash = "b5792cccff854efe02b92ee77817de84786ddcadb022a26bdfe9ee6c594a2349")
        )
    }

    fun savedBytes() = transfers.sumOf { File(downloads, it.name).length().coerceAtMost(it.bytes) }
    fun discardDownload() { check(downloads.deleteRecursively()) }

    fun download(work: Work, transfer: ModelTransfer = ModelTransfer()) {
        recover()
        check(downloads.isDirectory || downloads.mkdir())
        for (part in transfers) {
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
        check(incoming.mkdir())
        try {
            for (part in parts) {
                work.check()
                val dest = File(incoming, part.name)
                if (part.packed == null) {
                    File(downloads, part.name).copyTo(dest)
                } else {
                    TranslationWeights.expand(File(downloads, part.packed.name), dest, part.bytes, work)
                }
                verifyFile(dest, part, work, report = false)
            }
            work.check()
            publish(incoming)
            downloads.deleteRecursively()
        } catch (_: IllegalArgumentException) {
            downloads.deleteRecursively()
            throw ModelTransfer.InvalidModel()
        } finally {
            incoming.deleteRecursively()
        }
    }

    fun present(): Boolean = parts.all {
        val file = File(folder, it.name)
        file.isFile && file.length() == it.bytes
    }
    fun hasFiles() = folder.exists() || previous.exists() || savedBytes() > 0
    fun recover() {
        check(root.isDirectory || root.mkdirs())
        if (previous.isDirectory) {
            if (!folder.exists()) check(previous.renameTo(folder)) else check(previous.deleteRecursively())
        }
        // Clean up incomplete legacy imports on upgrade. Keep a previously verified installation.
        File(root, "incoming").deleteRecursively()
        incoming.deleteRecursively()
        File(root, "download-$REVISION").deleteRecursively()
        File(root, "partial").delete()
        // A process death after publish can leave the entire download behind.
        // Preserve a paused repair if the installed files only look complete.
        if (downloads.isDirectory && savedBytes() == downloadSize && present() &&
            runCatching { verify() }.isSuccess) {
            downloads.deleteRecursively()
        }
    }

    private fun verifyFile(file: File, part: Part, work: Work, report: Boolean, installed: Boolean = false) {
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
        val digest = hash.digest().joinToString("") { "%02x".format(it) }
        require(digest == part.hash || (installed && digest == part.compatibleHash))
    }

    fun verify(work: Work = Work(size)) {
        require(present())
        parts.forEach { verifyFile(File(folder, it.name), it, work, report = true, installed = true) }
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
