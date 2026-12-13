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
