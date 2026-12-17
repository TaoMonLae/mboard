package org.eimg.mboard.ui

import org.eimg.mboard.engine.isLatinLetter
import org.eimg.mboard.engine.isMyanmarWord

/** All distances are in the pad's 360 × 180 coordinate space. */
internal data class Mark(val left: Float, val right: Float, val height: Float, val start: Long, val end: Long)

internal data class InkGroup(val indices: List<Int>, val left: Float, val right: Float)

/** Split only through whitespace. Delayed dots and vowels can return to an earlier group. */
internal fun groupInk(marks: List<Mark>): List<InkGroup> {
    if (marks.isEmpty()) return emptyList()
    val order = marks.indices.sortedBy { marks[it].left }
    val tallest = marks.maxOf { it.height }
    val heights = marks.map { it.height }.filter { it >= tallest * .4f }.sorted()
    // Lowercase letters and shorter groups shouldn't shrink the space threshold for tall letters.
    val unit = maxOf(tallest * .8f, heights[heights.size / 2]).coerceIn(24f, 84f)
    val gaps = mutableListOf<Pair<Int, Float>>()
    var edge = 0
    for (i in 1 until order.size) {
        val previous = marks[order[edge]]
        val next = marks[order[i]]
        val space = next.left - previous.right
        val pause = next.start - previous.end
        // A pause alone could just be the writer adding a mark or crossing a letter.
        val threshold = if (pause >= 350) .22f else .31f
        if (space >= unit * threshold) gaps.add(i to space)
        if (next.right > previous.right) edge = i
    }
    // Attach small detached marks to their nearest neighbour, including end punctuation.
    val cuts = gaps.sortedByDescending { it.second }.take(5).sortedBy { it.first }
    val groups = mutableListOf<InkGroup>()
    var from = 0
    for (to in cuts.map { it.first } + order.size) {
        val indices = order.subList(from, to).sorted()
        groups.add(InkGroup(indices, indices.minOf { marks[it].left }, indices.maxOf { marks[it].right }))
        from = to
    }
    while (groups.size > 1) {
        val i = groups.indexOfFirst { group ->
            group.right - group.left < unit * .34f && group.indices.all { marks[it].height < unit * .38f }
        }
        if (i < 0) break
        val before = if (i == 0) Float.MAX_VALUE else groups[i].left - groups[i - 1].right
        val after = if (i == groups.lastIndex) Float.MAX_VALUE else groups[i + 1].left - groups[i].right
        val at = if (before < after) i - 1 else i
        val left = groups[at]
        val right = groups.removeAt(at + 1)
        groups[at] = InkGroup((left.indices + right.indices).sorted(), left.left, right.right)
    }
    return groups
}

internal data class InkChoice(val options: List<String>, val selected: String = options.first())

/** A joined or split word makes the positions unreliable for the whole line. */
internal fun alignedWords(lines: List<String>, count: Int): List<List<String>> {
    val space = Regex("\\s+")
    val rows = lines.map { it.trim().split(space) }.filter { it.size == count }
    return List(count) { index -> rows.map { it[index] }.distinct() }
}

/** The single-language rows are unchanged. Only Mixed uses this ranking. */
internal class InkWords(private val burmese: Set<String>, private val english: Set<String>) {
    fun rank(my: List<String>, en: List<String>, context: List<String> = emptyList(),
             marks: List<Mark> = emptyList()): List<String> {
        val scores = linkedMapOf<String, Int>()
        for ((model, results) in listOf(my, en).withIndex()) {
            for ((index, raw) in results.withIndex()) {
                val text = raw.trim()
                if (text.isEmpty()) continue
                val word = text.trim { !it.isLetterOrDigit() && !it.isMyanmarWord() }
                val latin = word.any { it.isLatinLetter() }
                val mm = word.any { it.isMyanmarWord() }
                val key = word.lowercase()
                val supported = context.any { it.equals(text, ignoreCase = true) }
                // Search further down the list only for corroborated readings.
                if (index >= 3 && !supported && key !in english && word !in burmese) continue
                var score = 10 - minOf(index, 3) * 4
                if (supported && (key in english || word in burmese)) score += 4
                if (mm && model == 0 || latin && model == 1) score += 2
                if (mm && word in burmese) score += if (word.length > 1) 6 else 3
                if (latin && key in english) score += if (word.length > 2) 8 else 5
                if (latin && word.length == 1 && key != "i" && key != "a") score -= 3
                if (latin && word.length in 2..6 && word.all { it.isUpperCase() }) score += 3
                if (latin && word.length >= 3 && word.first().isUpperCase() &&
                    word.drop(1).all { it.isLowerCase() }) score += 3
                if (mm && word.first() !in 'က'..'ဪ' && word.first() !in '၌'..'၏') score -= 6
                if (word.isEmpty()) score -= 4
                // The Burmese recognizer can itself emit Latin words and numbers.
                val other = if (model == 0) en else my
                val agreement = other.indexOfFirst { it.trim().equals(text, ignoreCase = true) }
                if (agreement in 0..2) score += 7 - agreement * 3
                scores[text] = maxOf(scores[text] ?: Int.MIN_VALUE, score)
            }
        }
        val ranked = scores.keys.sortedByDescending { scores[it] }
        return resolveLookalikes(ranked, context, marks)
    }

    /** A numeric reading such as 200m can resemble a word. Never rewrite a number by itself. */
    private fun resolveLookalikes(ranked: List<String>, context: List<String>, marks: List<Mark>): List<String> {
        val best = ranked.firstOrNull() ?: return ranked
        fun letters(s: String) = s.lowercase().replace('2', 'z').replace('0', 'o').replace('5', 's')
        val key = letters(best)
        if (key.length < 4 || key !in english || best.none { it.isLatinLetter() }) return ranked
        val alternatives = ranked.filter { it.any(Char::isDigit) && letters(it) == key }
        val numeric = alternatives.firstOrNull { it.first().isDigit() && it.dropWhile(Char::isDigit).all(Char::isLetter) }
            ?: alternatives.firstOrNull() ?: return ranked
        val fromLine = context.firstOrNull { it.equals(key, ignoreCase = true) }
        val fromGroup = ranked.firstOrNull { it.equals(key, ignoreCase = true) }
        val word = fromGroup ?: fromLine ?: key
        val lineNumber = context.any { it.equals(numeric, ignoreCase = true) }
        val preferred = when (roundLetters(numeric, marks)) {
            Rounds.TALL -> numeric
            Rounds.WIDE -> if (lineNumber && fromLine == null && fromGroup == null) numeric else word
            Rounds.UNKNOWN -> when {
                lineNumber && fromLine == null -> numeric
                fromLine != null && !lineNumber -> word
                !lineNumber && fromGroup in ranked.take(3) -> word
                else -> best
            }
        }
        // Keep the alternative adjacent, even if neither recognizer offered the spelling.
        return (listOf(preferred, word, numeric) + ranked).distinct()
    }

    private enum class Rounds { TALL, WIDE, UNKNOWN }

    // Only compare dimensions when neighboring strokes can be mapped to individual characters.
    private fun roundLetters(text: String, marks: List<Mark>): Rounds {
        if (marks.size != text.length || !text.last().isLowerCase()) return Rounds.UNKNOWN
        val pair = text.indexOf("00")
        if (pair < 0) return Rounds.UNKNOWN
        val sorted = marks.sortedBy { it.left }
        if (sorted.zipWithNext().any { (a, b) -> a.right > b.left + 3f }) return Rounds.UNKNOWN
        val suffix = sorted.last().height
        if (suffix <= 0) return Rounds.UNKNOWN
        val loops = sorted.subList(pair, pair + 2)
        // A trailing pen flick can make the unit artificially tall. For especially narrow
        // loops, compare with the preceding digit as well.
        val leading = sorted.first().height
        return when {
            loops.all { it.height >= suffix * 1.2f && it.right - it.left < it.height * .72f } ||
                (pair > 0 && text.take(pair).all(Char::isDigit) && loops.all {
                    it.height in leading * .85f..leading * 1.15f && it.right - it.left < it.height * .62f
                }) -> Rounds.TALL
            loops.all { it.height in suffix * .7f..suffix * 1.15f &&
                it.right - it.left >= it.height * .75f } -> Rounds.WIDE
            else -> Rounds.UNKNOWN
        }
    }

    companion object {
        fun load(read: (String) -> List<String>) = InkWords(
            (read("BurmeseWords.txt") + read("conversational.txt")).toHashSet(),
            (read("EnglishSpelling.txt") + read("english.txt") + read("contractions.txt") +
                listOf("a", "i", "hi", "ok", "zoom", "wifi", "chat", "facebook", "google", "youtube"))
                .map { it.lowercase() }.toHashSet()
        )
    }
}
