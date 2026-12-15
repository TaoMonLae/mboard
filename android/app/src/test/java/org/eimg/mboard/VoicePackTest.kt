package org.eimg.mboard

import org.eimg.mboard.speech.ReadingVoices
import org.eimg.mboard.speech.VoicePack
import org.eimg.mboard.translation.ModelPack
import org.eimg.mboard.translation.ModelTransfer
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.concurrent.CancellationException
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class VoicePackTest {
    @get:Rule val temp = TemporaryFolder()
    private val sample = ByteArrayOutputStream().apply {
        ZipOutputStream(this).use {
            for (name in listOf("voice.json", "encoder.bin", "NOTICE")) {
                it.putNextEntry(ZipEntry(name))
                it.write(name.toByteArray())
                it.closeEntry()
            }
        }
    }.toByteArray()
    private val hash = MessageDigest.getInstance("SHA-256").digest(sample).joinToString("") { "%02x".format(it) }
    private val zip = ModelPack.Part("voice.zip", sample.size.toLong(), hash)
    private val pack by lazy {
        VoicePack(zip, mapOf("voice.json" to 10L, "encoder.bin" to 11L),
            File(temp.root, "voice"), File(temp.root, zip.name))
    }

    @Test fun resumedVoiceRequiresVerificationAndPublishesOnlyModelData() {
        pack.partial.writeBytes(sample.copyOf(12))
        val response = object : HttpURLConnection(URL("https://example.invalid")) {
            override fun connect() = Unit
            override fun disconnect() = Unit
            override fun usingProxy() = false
            override fun getResponseCode() = 206
            override fun getContentLengthLong() = zip.bytes - 12
            override fun getHeaderField(name: String?) = "bytes 12-${zip.bytes-1}/${zip.bytes}"
            override fun getInputStream() = sample.inputStream(12, sample.size-12)
        }
        pack.download(ModelPack.Work(zip.bytes), ModelTransfer { url ->
            assertEquals(ReadingVoices.RELEASES + "download/voices-v1/voice.zip", url)
            response
        })
        assertEquals("bytes=12-", response.getRequestProperty("Range"))
        assertTrue(pack.ready())
        assertEquals(pack.sizes.keys, pack.folder.list()!!.toSet())
        assertFalse(pack.partial.exists())
        File(pack.folder, "voice.json").delete()
        assertFalse(pack.ready())
    }

    @Test fun interruptedOrCorruptPackCannotBeSelected() {
        pack.partial.writeBytes(sample)
        val work = ModelPack.Work(zip.bytes).apply { cancelled = true }
        assertThrows(CancellationException::class.java) { pack.download(work) }
        assertFalse(pack.ready())
        assertTrue(pack.partial.exists())
        pack.partial.writeBytes(sample.copyOf().also { it[10]++ })
        assertThrows(ModelTransfer.InvalidModel::class.java) { pack.download(ModelPack.Work(zip.bytes)) }
        assertFalse(pack.ready())
        assertFalse(pack.partial.exists())
    }

    @Test fun interruptedExtractionRetainsOnlyResumableBytesAndNeverDeletesAnInstallation() {
        val staging = File(temp.root, "voice.tmp")
        staging.mkdirs()
        File(staging, "encoder.bin").writeText("partial")
        pack.partial.writeBytes(sample.copyOf(12))
        pack.recover()
        assertFalse(staging.exists())
        assertEquals(12L, pack.partial.length())
        assertTrue(pack.discardDownload())
        assertFalse(pack.partial.exists())
        pack.partial.writeBytes(sample)
        pack.download(ModelPack.Work(zip.bytes))
        pack.partial.writeBytes(sample)
        pack.recover()
        assertFalse(pack.partial.exists())
        assertTrue(pack.ready())
    }
}
