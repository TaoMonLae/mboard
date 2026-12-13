package org.eimg.mboard

import org.eimg.mboard.translation.*
import org.junit.Assert.*
import org.junit.Test
import java.util.concurrent.CancellationException
import java.util.concurrent.atomic.AtomicBoolean

class PassageTest {
    private class Model(val result: (String) -> String = { " A \n B " }) : SentenceModel {
        val parts = mutableListOf<String>()
        override fun tokens(input: String) = Passage.boundaries(input).size - 1
        override fun infer(input: String, toBurmese: Boolean): String {
            check(tokens(input) in 1..128)
            parts += input
            return result(input)
        }
    }

    @Test fun preserveSeparatorsAndOnlyTranslateSource() {
        val model = Model()
        val result = Passage.translate("\n  နေ\t\r\n  \nက\u2028 123  \n", false, model)
        assertEquals("\n  A B\t\r\n  \nA B\u2028 123  \n", result.text)
        assertEquals(listOf("နေ", "က"), model.parts)
        assertTrue(result.uncertain)
        assertFalse(Passage.toBurmese("မင်္ဂလာပါ"))
        assertTrue(Passage.toBurmese("Thank you"))
    }

    @Test fun boundedSegmentationKeepsClustersAndSafeBoundaries() {
        for (unit in listOf("က္က", "င်္ဂ", "မျက်", "ကျောင်း", "👩🏽‍💻", "🇲🇲", "e\u0301")) {
            assertEquals(unit, listOf(0, unit.length), Passage.boundaries(unit))
        }
        val model = Model()
        val line = "က".repeat(100) + "။" + "က္က".repeat(110)
        assertEquals("A B A B", Passage.translate(line, false, model).text)
        assertTrue(model.parts.first().endsWith("။"))
        assertEquals(line, model.parts.joinToString(""))
        assertEquals(2, model.parts.size)
    }

    @Test fun recoveryDisclosedWhenModelEchoes() {
        val model = Model { if (it.endsWith(".")) "မင်္ဂလာပါ။" else it }
        val result = Passage.translate("Hello!", true, model)
        assertTrue(result.retried)
        assertEquals(listOf("Hello!", "Hello."), model.parts)
        assertFalse(result.uncertain)
        assertEquals("မင်္ဂလာပါ။", result.text)
        val same = Passage.translate("a@example.com", true, Model { it })
        assertTrue(same.uncertain)
        assertFalse(same.retried)
    }

    @Test fun rejectInvalidAndExcessiveWorkBeforeDecoding() {
        val model = Model()
        for (bad in listOf("", " ", "x\u0000y", "x\uD800", "a".repeat(2001),
            "x" + "ီ".repeat(11000), "က\n".repeat(129))) {
            assertThrows(Passage.Problem::class.java) { Passage.translate(bad, false, model) }
        }
        assertTrue(model.parts.isEmpty())
        val stop = AtomicBoolean(true)
        assertThrows(CancellationException::class.java) { Passage.translate("က", false, model, stop) }
        assertTrue(model.parts.isEmpty())
    }
}
