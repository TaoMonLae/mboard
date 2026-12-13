package org.eimg.mboard.translation

import android.app.ActivityManager
import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.Looper
import java.util.concurrent.CancellationException
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

internal sealed interface Status {
    data class Reading(val message: String) : Status
    data class Result(val review: Translation) : Status
    data class Failure(val message: String, val setup: Boolean = false) : Status
}

internal class TranslationJob {
    val stopped = AtomicBoolean()
    @Volatile private var checking: ModelPack.Work? = null
    fun cancel() {
        stopped.set(true)
        checking?.cancelled = true
    }
    fun check(work: ModelPack.Work) {
        checking = work
        if (stopped.get()) work.cancelled = true
    }
}

internal data class ModelStatus(
    val ready: Boolean = false, val staged: List<String> = emptyList(), val busy: String? = null,
    val percent: Int = 0, val bytes: Long = 0, val message: String? = null, val hasFiles: Boolean = false
)

/** The shared queue ensures installation/removal never races an active read-only mapping. */
internal object Offline {
    private val worker = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())
    private var verified: List<Long>? = null
    private fun pack(app: Context) = ModelPack(app.noBackupFilesDir.resolve("translator"))
    private fun stamp(files: ModelPack) = files.parts.flatMap { part ->
        val file = files.folder.resolve(part.name)
        listOf(file.length(), file.lastModified())
    }

    fun translate(context: Context, source: String, my: Boolean, update: (Status) -> Unit): TranslationJob {
        val job = TranslationJob()
        val app = context.applicationContext
        fun notify(value: Status) {
            if (!job.stopped.get()) main.post { if (!job.stopped.get()) update(value) }
        }
        notify(Status.Reading("Preparing translation…"))
        worker.execute {
            if (job.stopped.get()) return@execute
            try {
                Passage.validate(source)
                val files = pack(app)
                files.recover()
                if (!files.present()) {
                    notify(Status.Failure("Import the English ↔ Burmese model to translate offline.", true))
                    return@execute
                }
                if (verified != stamp(files)) {
                    val checking = ModelPack.Work(files.size) { percent, _ ->
                        if (percent % 5 == 0) notify(Status.Reading("Verifying model  ·  $percent%"))
                    }
                    job.check(checking)
                    try {
                        files.verify(checking)
                    } catch (cancel: CancellationException) {
                        throw cancel
                    } catch (_: Exception) {
                        verified = null
                        notify(Status.Failure("Model verification failed. Import the original files again.", true))
                        return@execute
                    }
                    verified = stamp(files)
                }
                if (job.stopped.get()) return@execute
                val info = ActivityManager.MemoryInfo()
                app.getSystemService(ActivityManager::class.java).getMemoryInfo(info)
                if (info.lowMemory || info.availMem < info.threshold + 32L * 1024 * 1024) {
                    notify(Status.Failure("Not enough memory. Close other apps and try again."))
                    return@execute
                }
                val result = Decoder(files.folder, job.stopped).use { decoder ->
                    Passage.translate(source, my, decoder, job.stopped) { n, total ->
                        notify(Status.Reading("Translating offline  ·  $n / $total"))
                    }
                }
                notify(Status.Result(result))
            } catch (invalid: Passage.Problem) {
                notify(Status.Failure(invalid.explanation))
            } catch (_: CancellationException) {
                // The view has discarded the request.
            } catch (_: LinkageError) {
                notify(Status.Failure("Translation is unavailable for this Android runtime."))
            } catch (_: Throwable) {
                notify(Status.Failure("Could not translate. Try a shorter passage or verify the model."))
            }
        }
        return job
    }

    private var state = ModelStatus()
    private var operation: ModelPack.Work? = null
    private val listeners = mutableSetOf<(ModelStatus) -> Unit>()
    private fun publish(new: ModelStatus) {
        state = new
        listeners.toList().forEach { it(state) }
    }

    fun observe(context: Context, listener: (ModelStatus) -> Unit) {
        listeners.add(listener)
        listener(state)
        if (operation != null) return
        val app = context.applicationContext
        worker.execute {
            val files = pack(app)
            val status = runCatching {
                files.recover()
                ModelStatus(files.present(), files.staged(), hasFiles = files.hasFiles())
            }.getOrElse { ModelStatus(message = "Cannot open model storage") }
            main.post {
                if (operation == null) publish(status.copy(message = status.message ?: state.message))
            }
        }
    }

    fun forget(listener: (ModelStatus) -> Unit) { listeners.remove(listener) }
    fun cancel() { operation?.cancelled = true }

    fun import(context: Context, uri: Uri, part: ModelPack.Part?) {
        val app = context.applicationContext
        act(app, "Importing") { files, work ->
            require(uri.scheme == "content")
            val complete = ProviderStream(work) {
                requireNotNull(app.contentResolver.openInputStream(uri))
            }.use { stream ->
                if (part == null) {
                    files.unpack(stream, work)
                    true
                } else files.stage(part, stream, work)
            }
            if (complete) {
                verified = stamp(files)
                "Both files verified. Ready for offline translation."
            } else "File verified. Import the other file to finish."
        }
    }

    fun resume(context: Context) {
        act(context.applicationContext, "Checking files") { files, work ->
            files.resume(work)
            verified = stamp(files)
            "Both files verified. Ready for offline translation."
        }
    }

    fun verify(context: Context) {
        act(context.applicationContext, "Verifying") { files, work ->
            verified = null
            files.verify(work)
            verified = stamp(files)
            "Both SHA-256 checks passed."
        }
    }

    fun remove(context: Context) {
        act(context.applicationContext, "Removing") { files, _ ->
            verified = null
            files.remove()
            "Model and partial files removed."
        }
    }

    private fun act(app: Context, action: String, run: (ModelPack, ModelPack.Work) -> String) {
        if (operation != null) return
        val files = pack(app)
        val work = ModelPack.Work(files.size) { percent, bytes ->
            main.post { publish(state.copy(percent = percent, bytes = bytes)) }
        }
        operation = work
        publish(state.copy(busy = action, percent = 0, bytes = 0, message = null))
        worker.execute {
            val message = try {
                work.check()
                run(files, work)
            } catch (_: CancellationException) {
                "Cancelled. The installed model was left in place."
            } catch (_: Exception) {
                when (action) {
                    "Removing" -> "Could not remove all model files. Try again."
                    "Verifying" -> "Verification failed. Import the original model files again."
                    else -> "Import failed. Check the file, its version and available storage."
                }
            }
            val status = ModelStatus(files.present(), files.staged(), message = message, hasFiles = files.hasFiles())
            main.post {
                operation = null
                publish(status)
            }
        }
    }
}
