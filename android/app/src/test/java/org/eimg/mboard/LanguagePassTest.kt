package org.eimg.mboard

import org.eimg.mboard.translation.*
import org.junit.Assert.*
import org.junit.Test
import java.util.concurrent.CancellationException

class LanguagePassTest {
    @Test fun longEnglishIntermediateKeepsEverySentenceAndSeparator() {
        val source = (1..45).joinToString("\r\n\n") { "  Please confirm order $it.  Delivery tomorrow!\t123" }
        assertTrue(source.length > Passage.MAX_UNITS)
        val calls = mutableListOf<String>()
        val result = Direction(false, "ja").translate("မြန်မာ", { _, _ ->
            Translation(source, false, false)
        }, { english, from, to ->
            assertEquals("en", from)
            assertEquals("ja", to)
            LanguagePass.translate(english) { part ->
                calls += part
                if (part == "Delivery tomorrow!") "明日配達！"
                else "注文" + part.filter(Char::isDigit) + "を確認してください。"
            }
        })
        assertEquals(90, calls.size)
        assertEquals("Please confirm order 45.", calls[88])
        assertEquals((1..45).joinToString("\r\n\n") { "  注文${it}を確認してください。  明日配達！\t123" }, result.text)
        assertFalse(result.uncertain)
    }

    @Test fun splitUnpunctuatedTextAndJapaneseWithoutBreakingWrittenUnits() {
        val source = "Price 3.14 today. " + "👩🏽‍💻e\u0301".repeat(190) + "\n日本語。確認しました！"
        val calls = mutableListOf<String>()
        val result = LanguagePass.translate(source) { calls += it; it }
        assertEquals(source, result.text)
        assertTrue(result.uncertain)
        assertEquals("Price 3.14 today.", calls.first())
        assertEquals(listOf("日本語。", "確認しました！"), calls.takeLast(2))
        assertTrue(calls.all { Passage.boundaries(it).size <= 161 })
        assertTrue(calls.drop(1).dropLast(2).all { it.startsWith("👩🏽‍💻") && it.endsWith("e\u0301") })
    }

    @Test fun abbreviatedOutputRetriesSmallerPiecesOrFailsWithoutReturningAPartialDraft() {
        val text = "Please review all of the documents very carefully before sending them to the office."
        val parts = mutableListOf<String>()
        val result = LanguagePass.translate(text) { part ->
            if (part == text) "短" else {
                parts += part
                "translated($part)"
            }
        }
        assertTrue(result.uncertain)
        assertEquals(text, parts.joinToString(" "))
        assertEquals(parts.joinToString(" ") { "translated($it)" }, result.text)
        for (answer in listOf("短", "", "a\u0000b", "あ".repeat(12000))) {
            assertThrows(Passage.Problem::class.java) { LanguagePass.translate(text) { answer } }
        }
    }

    @Test fun adjacentJapaneseSentencesGiveEnglishDecoderAWordBoundary() {
        val translated = LanguagePass.translate("一。二。\n三。", toEnglish = true) { "Sentence." }
        assertEquals("Sentence. Sentence.\nSentence.", translated.text)
    }

    @Test fun stopsBetweenCallsAndLimitsTotalWork() {
        var calls = 0
        assertThrows(Passage.Problem::class.java) {
            LanguagePass.translate("Hello.\n".repeat(129)) { calls++; it }
        }
        assertEquals(0, calls)
        assertThrows(CancellationException::class.java) {
            LanguagePass.translate("One. Two. Three.", { n, total ->
                assertEquals(3, total)
                if (n == 2) throw CancellationException()
            }) { calls++; it }
        }
        assertEquals(1, calls)
    }
}
