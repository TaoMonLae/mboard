package org.eimg.mboard.engine

/** Rows come in priority order. Match a suffix of unspaced text, replacing the verified prefix so marks stay with their base. */
internal class RegionalWordList(words: List<String>) {
    private val buckets = words.filter { it.isNotEmpty() }.groupBy { it.first() }

    fun matches(at: Window, history: History, language: RegionalLanguage, day: Long): List<Candidate> {
        if (!at.collapsed || at.right.firstOrNull()?.isMyanmarWord() == true) return emptyList()
        val run = at.left.takeLast(40).takeLastWhile(RegionalLanguage::letterOrMark)
        for (i in run.indices) {
            val words = buckets[run[i]] ?: continue
            if (i > 0 && run[i - 1] == '္') continue
            val prefix = run.substring(i)
            val learned = history.rank(prefix, null, day, emptySet(), regional = language)
            val offers = (learned.asSequence() + words.asSequence())
                .filter { it.length > prefix.length && it.startsWith(prefix) }
                .distinct().take(3).map { Candidate(it, before = prefix.length) }.toList()
            if (offers.isNotEmpty()) return offers
        }
        return emptyList()
    }
}
