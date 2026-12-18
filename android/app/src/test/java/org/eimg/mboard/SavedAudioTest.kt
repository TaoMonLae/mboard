package org.eimg.mboard

import android.os.Looper
import androidx.core.content.FileProvider
import org.eimg.mboard.speech.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf

@RunWith(RobolectricTestRunner::class)
class SavedAudioTest {
    private val app get() = RuntimeEnvironment.getApplication()

    @Test fun rateIsContinuousAcrossModelWindows() {
        val source = ShortArray(24000) { (it % 4096).toShort() }
        for (speed in listOf(0.8f, 1f, 1.2f)) {
            val rate = ReadingRate(speed)
            val pieces = source.toList().chunked(137).flatMap { rate.convert(it.toShortArray()).toList() }
            assertEquals(24000.0 / speed, pieces.size.toDouble(), 2.0)
            assertArrayEquals(ReadingRate(speed).convert(source), pieces.toShortArray())
        }
    }

    @Test fun storageValidatesRequestsAndOnlyAudioIsShareable() {
        val first = SavedReading("မင်္ဂလာပါ။ Hello!", ReadingVoice.SHOON, 1.2f, created = 1)
        val next = SavedReading("Second", ReadingVoice.HTET_MYAT, 0.8f, created = 2)
        first.save(app)
        next.save(app)
        assertThrows(IllegalStateException::class.java) { first.save(app) }
        assertThrows(IllegalArgumentException::class.java) { first.copy(text = " ") }
        assertThrows(IllegalArgumentException::class.java) { first.copy(text = "x".repeat(2001)) }
        assertThrows(IllegalArgumentException::class.java) { first.copy(speed = 0f) }
        first.metadata(app).parentFile!!.resolve("partial.tmp").writeText("unfinished")
        assertEquals(listOf(next, first), SavedReading.load(app))
        val authority = app.packageName + ".readings"
        assertThrows(IllegalArgumentException::class.java) {
            FileProvider.getUriForFile(app, authority, first.metadata(app))
        }
        val file = first.audio(app)
        file.parentFile!!.mkdirs()
        file.writeBytes(byteArrayOf(1, 2, 3))
        assertEquals("content", FileProvider.getUriForFile(app, authority, file).scheme)
        first.delete(app)
        assertFalse(file.exists())
        assertEquals(listOf(next), SavedReading.load(app))
    }

    @Test fun missingVoiceDoesNotFallBackAndTypingDefersSynthesis() {
        val item = SavedReading("Hello", ReadingVoice.SHOON, 1f)
        item.save(app)
        SavedReading("Waiting", ReadingVoice.HTET_MYAT, 1f).save(app)
        val library = app.savedAudio
        library.busy(this, true)
        library.resume(this)
        for (i in 0 until 200) {
            shadowOf(Looper.getMainLooper()).idle()
            if (library.items.isNotEmpty()) break
            Thread.sleep(10)
        }
        assertEquals(AudioState.MISSING_VOICE, library.items.single { it.reading == item }.state)
        assertEquals(AudioState.WAITING, library.items.single { it.reading != item }.state)
        assertFalse(item.audio(app).exists())
        library.pause(this)
        library.busy(this, false)
    }
}
