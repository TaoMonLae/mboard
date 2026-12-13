package org.eimg.mboard

import org.eimg.mboard.translation.ModelPack
import org.eimg.mboard.translation.ModelTransfer
import java.net.HttpURLConnection
import java.net.URL
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.CancellationException

class ModelPackTest {
    @get:Rule val temp = TemporaryFolder()
    private val files = linkedMapOf("tokenizer.model" to "small", "model.safetensors" to "verified")
    private val pack by lazy {
        ModelPack(temp.newFolder(), files.map { (name, s) ->
            val hash = MessageDigest.getInstance("SHA-256").digest(s.toByteArray())
            ModelPack.Part(name, s.length.toLong(), hash.joinToString("") { "%02x".format(it) })
        })
    }
    private class Response(val data: String, val code: Int = 200, val range: String? = null) :
        HttpURLConnection(URL("https://example.invalid/")) {
        override fun connect() = Unit
        override fun disconnect() = Unit
        override fun usingProxy() = false
        override fun getInputStream() = data.byteInputStream()
        override fun getResponseCode() = code
        override fun getHeaderField(name: String?) = if (name == "Content-Range") range else null
        override fun getContentLengthLong() = -1L
    }

    private fun partial() {
        val transfer = ModelTransfer { url ->
            assertTrue(url.startsWith(ModelPack.URL))
            if (url.endsWith("tokenizer.model")) Response("small") else Response("ver")
        }
        assertThrows(java.io.IOException::class.java) { pack.download(ModelPack.Work(pack.size), transfer) }
        assertEquals(8L, pack.savedBytes())
    }

    @Test fun resumableDownloadReusesOnlyVerifiedFilesAndValidRanges() {
        partial()
        assertFalse(pack.present())
        val wrong = Response("ified", 206, "bytes 2-7/8")
        assertThrows(java.io.IOException::class.java) {
            pack.download(ModelPack.Work(pack.size), ModelTransfer { wrong })
        }
        assertEquals(8L, pack.savedBytes())
        val resumed = Response("ified", 206, "bytes 3-7/8")
        val relaunched = ModelPack(pack.folder.parentFile!!, pack.parts)
        relaunched.download(ModelPack.Work(pack.size), ModelTransfer { url ->
            assertTrue(url.endsWith("model.safetensors"))
            resumed
        })
        assertEquals("bytes=3-", resumed.getRequestProperty("Range"))
        assertEquals("identity", resumed.getRequestProperty("Accept-Encoding"))
        assertEquals(0L, pack.savedBytes())
        pack.verify()
    }

    @Test fun ignoredRangeReplacesPrefixAndCorruptionNeverReplacesInstalledFiles() {
        partial()
        pack.download(ModelPack.Work(pack.size), ModelTransfer { Response("verified") })
        pack.verify()
        partial()
        assertThrows(ModelTransfer.InvalidModel::class.java) {
            pack.download(ModelPack.Work(pack.size), ModelTransfer { Response("tampered") })
        }
        assertEquals(5L, pack.savedBytes())
        pack.discardDownload()
        assertEquals(0L, pack.savedBytes())
        pack.verify()
    }

    @Test fun pauseAtCompletionStillRequiresWholeFileVerificationOnResume() {
        lateinit var work: ModelPack.Work
        work = ModelPack.Work(pack.size) { percent, _ -> if (percent == 100) work.cancelled = true }
        assertThrows(CancellationException::class.java) {
            pack.download(work, ModelTransfer { Response(files.getValue(it.substringAfterLast('/'))) })
        }
        assertFalse(pack.present())
        assertEquals(pack.size, pack.savedBytes())
        pack.download(ModelPack.Work(pack.size), ModelTransfer { error("Already downloaded") })
        pack.verify()
    }

    @Test fun interruptedSwapRecoversPreviousVersionAndChecksEveryByte() {
        pack.download(ModelPack.Work(pack.size), ModelTransfer { Response(files.getValue(it.substringAfterLast('/'))) })
        val old = File(pack.folder.parentFile, "previous")
        assertTrue(pack.folder.renameTo(old))
        pack.recover()
        pack.verify()
        File(pack.folder, "model.safetensors").writeText("replaced")
        assertThrows(IllegalArgumentException::class.java) { pack.verify() }
        pack.remove()
        assertFalse(pack.hasFiles())
    }

    @Test fun rejectedRangeClearsOnlyTheInvalidPrefix() {
        partial()
        assertThrows(java.io.IOException::class.java) {
            pack.download(ModelPack.Work(pack.size), ModelTransfer { Response("", 416) })
        }
        assertEquals(5L, pack.savedBytes())
        assertFalse(pack.present())
    }
}
