package org.eimg.mboard.translation

/** ML Kit receives one short passage at a time. The English intermediate can grow
 * beyond the original draft's written-unit limit, but still has a byte ceiling. */
internal object LanguagePass {
    private const val UNITS = 160
    private val breaks = Regex("[${Passage.BREAKS}\\t]+")
    private const val END = "!?。！？။…"

    private fun incomplete(): Nothing =
        throw Passage.Problem("Translation may be incomplete. Try a shorter passage.")

    // Return the original substrings, including whitespace between requests.
    private fun split(text: String, limit: Int): List<String> {
        val offsets = Passage.boundaries(text, Passage.MAX_BYTES)
        val parts = mutableListOf<String>()
        var start = 0
        fun at(i: Int) = text[offsets[i]]
        fun space(i: Int) = at(i).isWhitespace() || at(i) in Passage.BREAKS
        while (start < offsets.lastIndex) {
            var end = start
            if (space(start)) {
                while (end < offsets.lastIndex && space(end)) end++
            } else {
                val bound = minOf(start + limit, offsets.lastIndex)
                var word = start
                while (end < bound && at(end) !in Passage.BREAKS && at(end) != '\t') {
                    val c = at(end++)
                    if (c.isWhitespace()) word = end
                    if (c in END || c == '.' && (end == offsets.lastIndex || space(end))) {
                        while (end < bound && at(end) in "!?。！？…\"”’)]」』") end++
                        break
                    }
                }
                if (end == bound && end < offsets.lastIndex && !space(end) &&
                    at(end - 1) !in END && word > start) end = word
                while (space(end - 1)) end--
            }
            parts += text.substring(offsets[start], offsets[end])
            start = end
        }
        return parts
    }

    fun translate(text: String, progress: (Int, Int) -> Unit = { _, _ -> }, toEnglish: Boolean = false,
                  infer: (String) -> String): Translation {
        Passage.validateBytes(text)
        val parts = split(text, UNITS)
        val total = parts.count { it.any(Char::isLetter) }
        var remaining = Passage.MAX_PASSES - total
        if (remaining < 0) incomplete()
        var current = 0
        var uncertain = false
        val result = StringBuilder()

        fun append(source: String, retry: Boolean) {
            if (source.none(Char::isLetter)) {
                result.append(source)
                return
            }
            progress(current, total)
            val raw = infer(source)
            if (raw.length > Passage.MAX_BYTES || '\u0000' in raw) incomplete()
            val translated = raw.replace(breaks, " ").trim()
            val letters = source.count(Char::isLetter)
            // A single short phrase for a long sentence may be missing most of it.
            // Allow compact target scripts, then retry once at a smaller boundary.
            if (translated.isEmpty() || letters >= 32 && translated.count(Char::isLetter) * 8 < letters) {
                if (!retry || letters < 2) incomplete()
                val half = (Passage.boundaries(source).size - 1) / 2
                if (half == 0) incomplete()
                val smaller = split(source, half)
                val needed = smaller.count { it.any(Char::isLetter) }
                if (needed < 2 || needed > remaining) incomplete()
                remaining -= needed
                for (part in smaller) append(part, false)
                uncertain = true
                return
            }
            if (translated == source || '\uFFFD' in translated) uncertain = true
            // Japanese and Chinese sentences often touch. Restore a word boundary
            // for the English decoder without adding spaces to the original layout.
            if (toEnglish && result.isNotEmpty() && !result.last().isWhitespace() &&
                result.last() !in Passage.BREAKS && translated.first().isLetter()) result.append(' ')
            result.append(translated)
            if (result.length > Passage.MAX_BYTES) incomplete()
        }

        for (part in parts) {
            if (part.any(Char::isLetter)) current++
            append(part, true)
        }
        val output = result.toString()
        Passage.validateBytes(output)
        return Translation(output, uncertain || output == text, false)
    }
}
