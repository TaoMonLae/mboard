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

    @Test fun firstDownloadSelectsOnceAndRemovalOnlyFallsBackToInstalledVoices() {
        val voices = ReadingVoices(app)
        assertNull(voices.selected)
        assertFalse(voices.showUpgradeNotice)
        val info = app.packageManager.getPackageInfo(app.packageName, 0)
        info.firstInstallTime = 1L
        info.lastUpdateTime = 2L
        shadowOf(app.packageManager).installPackage(info)
        ReadingVoices.recordUpgrade(app)
        assertFalse(voices.showUpgradeNotice)
        // Simulate an update from a version without a migration marker.
        app.getSharedPreferences("keyboard", 0).edit().clear().commit()
        ReadingVoices.recordUpgrade(app)
        assertTrue(voices.showUpgradeNotice)
        stageVoice(app, ReadingVoice.SHOON)
        assertFalse(voices.showUpgradeNotice)
        // An upgrade from a build with Htet Myat bundled can leave a stale ID
        // alongside a downloaded voice. A new download must not steal selection.
        app.getSharedPreferences("keyboard", 0).edit().clear()
            .putString(ReadingVoices.KEY, ReadingVoice.HTET_MYAT.id).commit()
        ReadingVoices.recordUpgrade(app)
        assertFalse(voices.showUpgradeNotice)
        assertEquals(ReadingVoice.SHOON, voices.selected)
        stageVoice(app, ReadingVoice.HTET_MYAT)
        assertEquals(ReadingVoice.SHOON, voices.selected)
        voices.remove(ReadingVoice.SHOON)
        assertEquals(ReadingVoice.HTET_MYAT, voices.selected)
        voices.remove(ReadingVoice.HTET_MYAT)
        assertNull(voices.selected)
        assertFalse(voices.showUpgradeNotice)
    }

    @Test fun missingVoiceDoesNotFallBackAndTypingDefersSynthesis() {
        stageVoice(app, ReadingVoice.HTET_MYAT)
        val item = SavedReading("Hello", ReadingVoice.SHOON, 1f)
        item.save(app)
        SavedReading("Waiting", ReadingVoice.HTET_MYAT, 1f).save(app)
        val library = app.savedAudio
        library.busy(this, true)
        library.resume(this)
        fun awaitState(expected: AudioState) {
            repeat(200) {
                shadowOf(Looper.getMainLooper()).idle()
                if (library.items.singleOrNull { it.reading == item }?.state == expected) return
                Thread.sleep(10)
            }
            assertEquals(expected, library.items.singleOrNull { it.reading == item }?.state)
        }
        awaitState(AudioState.MISSING_VOICE)
        stageVoice(app, ReadingVoice.SHOON)
        awaitState(AudioState.WAITING)
        ReadingVoices(app).remove(ReadingVoice.SHOON)
        awaitState(AudioState.MISSING_VOICE)
        assertEquals(AudioState.WAITING, library.items.single { it.reading != item }.state)
        assertFalse(item.audio(app).exists())
        library.pause(this)
        library.busy(this, false)
    }
}

// Sparse files exercise availability and selection only. Smoke.voices uses real weights.
internal fun stageVoice(context: android.content.Context, voice: ReadingVoice) {
    val library = ReadingVoices(context)
    val pack = library.pack(voice)
    pack.folder.mkdirs()
    pack.sizes.forEach { (name, size) ->
        java.io.RandomAccessFile(pack.folder.resolve(name), "rw").use { it.setLength(size) }
    }
    library.didInstall(voice)
}
