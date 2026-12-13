package org.eimg.mboard

import org.eimg.mboard.engine.*
import org.junit.Assert.*
import org.junit.Test
import java.nio.FloatBuffer
import java.nio.LongBuffer

class SpeechTest {
    @Test fun ctcRepeatsUnknownAndBadIds() {
        val dictionary = listOf("blank", "unknown", "က", "ကျော်")
        fun read(vararg frames: Long) = Transcript.decode(LongBuffer.wrap(frames), dictionary)
        assertEquals("ကကကျော်\uFFFD", read(0, 2, 2, 0, 2, 3, 3, 1, 1, 0))
        assertEquals("", read(0, 0))
        assertThrows(IllegalArgumentException::class.java) { read(2, Long.MAX_VALUE) }
        assertThrows(IllegalArgumentException::class.java) { read(-1) }
    }

    @Test fun audioLimitPauseAndWipe() {
        val p = Phrase(16000)
        val quiet = ShortArray(1600)
        val loud = ShortArray(1600) { Short.MIN_VALUE }
        repeat(5) { p.push(quiet, 1600) }
        assertFalse(p.ready)
        repeat(4) { p.push(loud, 1600) }
        assertTrue(p.ready)
        repeat(16) { p.push(quiet, 1600) }
        assertFalse(p.finished)
        p.push(quiet, 1600)
        assertTrue(p.finished)
        p.close()
        assertFalse(p.ready)
        assertEquals(0, p.level)
        repeat(205) { p.push(loud, 1600) }
        assertEquals(20, p.elapsed)
        assertTrue(p.finished)
        val result = FloatBuffer.allocate(320000)
        p.export(result)
        assertEquals(320000, result.remaining())
        assertEquals(-1f, result.get(), 0f)
        p.close()
    }

    @Test fun previewNeedsFreshVoiceAndSilenceTimesOutOnBothRoutes() {
        for (rate in listOf(16000, 48000)) {
            val chunk = rate / 100
            val voice = ShortArray(chunk) { 1500 }
            val quiet = ShortArray(chunk) { 150 }
            Phrase(rate).use { p ->
                repeat(599) { p.push(quiet, chunk) }
                assertFalse(p.finished)
                p.push(quiet, chunk)
                assertTrue(p.finished)
                assertFalse(p.ready)
            }
            Phrase(rate, Phrase.KEYBOARD_SECONDS).use { p ->
                repeat(12) { p.push(voice, chunk) }
                repeat(57) { p.push(quiet, chunk) }
                assertFalse(p.takePreview())
                p.push(quiet, chunk)
                assertTrue(p.takePreview())
                repeat(70) { p.push(quiet, chunk) }
                assertFalse(p.takePreview())
                p.push(voice, chunk)
                assertTrue(p.takePreview())
                repeat(169) { p.push(quiet, chunk) }
                assertFalse(p.finished)
                p.push(quiet, chunk)
                assertTrue(p.finished)
            }
            Phrase(rate, Phrase.KEYBOARD_SECONDS).use { p ->
                repeat(1499) { p.push(voice, chunk) }
                assertFalse(p.finished)
                p.push(voice, chunk)
                assertTrue(p.finished)
            }
        }
    }

    @Test fun decimationAndSpacing() {
        Phrase(48000).use { p ->
            p.push(ShortArray(24000) { if (it % 3 == 0) 3072 else 0 }, 24000)
            val result = FloatBuffer.allocate(8000)
            p.export(result)
            assertEquals(8000, result.remaining())
            assertEquals(0.03125f, result.get(), 0f)
        }
        val at = Window(1, 2, "Hi", "bye")
        assertEquals(" က ", Transcript.insertion(at, "က", true))
        assertEquals("က", Transcript.insertion(at, "က", false))
        assertThrows(IllegalArgumentException::class.java) {
            Transcript.insertion(Window(1, 1, "x", "", "y"), "က", true)
        }
    }
}
