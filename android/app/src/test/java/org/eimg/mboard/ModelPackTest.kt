package org.eimg.mboard

import org.eimg.mboard.translation.ModelPack
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.CancellationException
import java.util.zip.*

class ModelPackTest {
    @get:Rule val temp = TemporaryFolder()
    private val files = linkedMapOf("tokenizer.model" to "small", "model.safetensors" to "verified")
    private val pack by lazy {
        ModelPack(temp.newFolder(), files.map { (name, s) ->
            val hash = MessageDigest.getInstance("SHA-256").digest(s.toByteArray())
            ModelPack.Part(name, s.length.toLong(), hash.joinToString("") { "%02x".format(it) })
        })
    }
    private fun zip(data: Map<String, String> = files, stored: Boolean = true) =
        ByteArrayOutputStream().apply {
            ZipOutputStream(this).use { stream ->
                for ((name, s) in data) {
                    val bytes = s.toByteArray()
                    stream.putNextEntry(ZipEntry(name).apply {
                        if (stored) {
                            method = ZipEntry.STORED
                            size = bytes.size.toLong()
                            crc = CRC32().apply { update(bytes) }.value
                        }
                    })
                    stream.write(bytes)
                    stream.closeEntry()
                }
            }
        }.toByteArray().inputStream()

    @Test fun onlyPublishExactCompletePackAndKeepPreviousOnFailure() {
        val progress = mutableListOf<Int>()
        pack.unpack(zip(files + ("LICENSE.txt" to "License")),
            ModelPack.Work(pack.size) { p, _ -> progress += p })
        assertTrue(pack.present())
        assertEquals(100, progress.last())
        assertFalse(File(pack.folder, "LICENSE.txt").exists())
        pack.verify()
        for (wrong in listOf(
            zip(files + ("model.safetensors" to "tampered")),
            zip(files + ("../bad" to "x")),
            zip(mapOf("tokenizer.model" to "small")),
            zip(files + ("model.safetensors" to "toolong123")),
            zip(stored = false))) {
            assertThrows(Exception::class.java) { pack.unpack(wrong, ModelPack.Work(pack.size)) }
            pack.verify()
        }
        assertFalse(File(pack.folder.parentFile, "bad").exists())
        File(pack.folder, "model.safetensors").writeText("replaced")
        assertThrows(IllegalArgumentException::class.java) { pack.verify() }
        pack.remove()
        assertFalse(pack.present())
    }

    @Test fun interruptedImportAndRecoveryNeverExposePartialFiles() {
        val work = ModelPack.Work(pack.size).apply { cancelled = true }
        assertThrows(CancellationException::class.java) { pack.unpack(zip(), work) }
        assertFalse(pack.present())
        assertFalse(pack.folder.exists())
        pack.unpack(zip(), ModelPack.Work(pack.size))
        val old = File(pack.folder.parentFile, "previous")
        assertTrue(pack.folder.renameTo(old))
        pack.recover()
        pack.verify()
    }

    @Test fun cancellationAfterStagingIsRecoverableAndRehashesBothFiles() {
        pack.unpack(zip(), ModelPack.Work(pack.size))
        val (first, second) = pack.parts
        fun stream(part: ModelPack.Part) = files.getValue(part.name).byteInputStream()
        assertFalse(pack.stage(first, stream(first), ModelPack.Work(pack.size)))
        lateinit var work: ModelPack.Work
        work = ModelPack.Work(pack.size) { percent, _ -> if (percent == 100) work.cancelled = true }
        assertThrows(CancellationException::class.java) { pack.stage(second, stream(second), work) }
        pack.verify()
        pack.recover()
        assertEquals(2, pack.staged().size)
        val staged = pack.folder.parentFile!!.resolve("incoming").resolve(first.name)
        staged.writeText("wrong")
        assertThrows(IllegalArgumentException::class.java) { pack.resume(ModelPack.Work(pack.size)) }
        pack.verify()
        staged.writeText("small")
        pack.resume(ModelPack.Work(pack.size))
        assertTrue(pack.staged().isEmpty())
        pack.verify()
        pack.folder.resolve(first.name).writeText("x")
        assertFalse(pack.present())
        assertTrue(pack.hasFiles())
        pack.remove()
        assertFalse(pack.hasFiles())
    }

    @Test fun blockedProviderDoesNotHoldTheModelQueueAfterCancel() {
        val work = ModelPack.Work(42)
        val entered = java.util.concurrent.CountDownLatch(1)
        val release = java.util.concurrent.CountDownLatch(1)
        val task = java.util.concurrent.FutureTask {
            org.eimg.mboard.translation.ProviderStream(work) {
                entered.countDown()
                while (release.count != 0L) {
                    try { release.await() } catch (_: InterruptedException) { /* stalled provider */ }
                }
                "text".byteInputStream()
            }.use { stream -> assertThrows(CancellationException::class.java) { stream.read() } }
        }
        Thread(task).start()
        try {
            assertTrue(entered.await(5, java.util.concurrent.TimeUnit.SECONDS))
            work.cancelled = true
            task.get(5, java.util.concurrent.TimeUnit.SECONDS)
            org.eimg.mboard.translation.ProviderStream(ModelPack.Work(5)) {
                "retry".byteInputStream()
            }.use { assertEquals("retry", it.readBytes().decodeToString()) }
        } finally {
            release.countDown()
        }
        val bytes = ByteArray(512000) { it.toByte() }
        org.eimg.mboard.translation.ProviderStream(ModelPack.Work(bytes.size.toLong())) {
            bytes.inputStream()
        }.use { assertArrayEquals(bytes, it.readBytes()) }
    }

    @Test fun originalsCanBeStagedInEitherOrder() {
        for (parts in listOf(pack.parts, pack.parts.reversed())) {
            for ((index, part) in parts.withIndex()) {
                val input = files.getValue(part.name).byteInputStream()
                assertEquals(index == 1, pack.stage(part, input, ModelPack.Work(pack.size)))
                assertEquals(index == 1, pack.present())
                if (index == 0) assertEquals(listOf(part.name), pack.staged())
            }
            pack.verify()
            assertTrue(pack.staged().isEmpty())
            pack.remove()
        }
    }
}
