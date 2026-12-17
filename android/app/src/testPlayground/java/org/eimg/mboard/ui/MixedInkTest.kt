package org.eimg.mboard.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class MixedInkTest {
    private fun mark(x: Int, width: Int, height: Int = 50, start: Long = 0) =
        Mark(x.toFloat(), (x + width).toFloat(), height.toFloat(), start, start + 100)

    @Test fun mixedLineKeepsTheIWithTheHWhenAShorterThirdWordIsAdded() {
        val strokes = listOf(mark(34, 92, 50), mark(181, 0, 81), mark(227, 0, 81),
            mark(181, 46, 0), mark(245, 0, 48), mark(245, 1, 1), mark(285, 64, 34))
        assertEquals(listOf(listOf(0), listOf(1, 2, 3, 4, 5), listOf(6)),
            groupInk(strokes).map { it.indices })
    }

    @Test fun delayedMarksStayWithTheEarlierWordInOriginalStrokeOrder() {
        val strokes = listOf(mark(30, 34), mark(115, 45), mark(35, 20, 9, 600), mark(77, 2, 4, 900))
        assertEquals(listOf(listOf(0, 2, 3), listOf(1)), groupInk(strokes).map { it.indices })
    }

    @Test fun pauseCanSupportAGapButDoesNotCutTouchingLetters() {
        assertEquals(1, groupInk(listOf(mark(0, 40), mark(37, 20, start = 800))).size)
        assertEquals(1, groupInk(listOf(mark(0, 40), mark(53, 20, start = 150))).size)
        assertEquals(2, groupInk(listOf(mark(0, 40), mark(53, 20, start = 800))).size)
    }

    @Test fun boundedWorkIncludesEveryStrokeOnce() {
        val marks = List(10) { mark(it * 35, 10, 22) }
        val groups = groupInk(marks)
        assertEquals(6, groups.size)
        assertEquals(marks.indices.toList(), groups.flatMap { it.indices })
        assertEquals(emptyList<InkGroup>(), groupInk(emptyList()))
    }

    @Test fun ranksModelChoicesWithoutRewritingOrDuplicatingThem() {
        val words = InkWords(setOf("က", "ပါ", "မင်္ဂလာပါ"), setOf("hi", "meeting"))
        assertEquals("က", words.rank(listOf("က", "က်", "m"), listOf("m", "n", "M")).first())
        assertEquals("Hi", words.rank(listOf("ပါ", "Hi"), listOf("Hi", "hi")).first())
        assertEquals("မင်္ဂလာပါ", words.rank(listOf("မင်္ဂလာပါ"), listOf("Ming")).first())
        assertEquals(listOf("Meeting"), words.rank(listOf("Meeting"), listOf("Meeting")))
        assertEquals(listOf("၃"), words.rank(listOf("၃"), emptyList()))
        assertEquals(emptyList<String>(), words.rank(emptyList(), emptyList()))
    }

    private val mixed = InkWords(setOf("မှာ"), setOf("zoom", "book", "look", "good"))

    @Test fun wholeLineCanRecoverAWordLostAfterSplitting() {
        val line = alignedWords(listOf("zoom မှာ", "200mm", "see you soon"), 2)
        assertEquals(listOf(listOf("zoom"), listOf("မှာ")), line)
        val first = mixed.rank(listOf("200m"), listOf("200m"), line[0])
        val second = mixed.rank(listOf("မှာ"), listOf("mar"), line[1])
        assertEquals("zoom မှာ", first.first() + " " + second.first())
        assertEquals("200m", first[1])
    }

    @Test fun deeperCandidatesCanResolveConflictingReadings() {
        val options = mixed.rank(listOf("200m"), listOf("200m", "20om", "200 m", "Zoom"), listOf("Zoom"))
        assertEquals(listOf("Zoom", "200m"), options.take(2))
        assertEquals("book", mixed.rank(listOf("b00k"), listOf("b00k", "book")).first())
    }

    @Test fun distinguishRoundLowercaseLettersFromTallNarrowZeros() {
        val word = listOf(mark(0, 26, 56), mark(30, 29, 36), mark(65, 29, 36), mark(99, 42, 38))
        val distance = listOf(mark(0, 26, 56), mark(30, 29, 56), mark(65, 29, 56), mark(99, 42, 38))
        assertEquals("zoom", mixed.rank(listOf("200m"), listOf("200m"), marks = word).first())
        assertEquals("200m", mixed.rank(listOf("200m"), listOf("200m"), listOf("200m"), word).first())
        assertEquals("200m", mixed.rank(listOf("Zoom"), listOf("200m"), marks = distance).first())
        val longTail = distance.dropLast(1) + mark(99, 42, 55)
        assertEquals("200m", mixed.rank(listOf("Zoom"), listOf("200m"), marks = longTail).first())
        assertEquals("200m", mixed.rank(listOf("200m"), listOf("200m", "Zoom"), listOf("200m")).first())
    }

    @Test fun numbersAndUnrelatedWordsArePreservedWhenEvidenceIsMissing() {
        for (literal in listOf("200", "200m", "200 m", "200km", "2.00", "၂၀၀", "A200", "100%")) {
            assertEquals(literal, mixed.rank(listOf(literal), listOf(literal)).first())
        }
        assertEquals(listOf("200m", "zoom"), mixed.rank(listOf("200m"), listOf("200m")))
        assertEquals("good", mixed.rank(listOf("good"), listOf("good"), listOf("zoom")).first())
    }
}
