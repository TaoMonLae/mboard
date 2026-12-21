package org.eimg.mboard.engine

import java.math.BigDecimal
import java.math.MathContext
import java.math.RoundingMode

internal enum class Offer { WORD, KEEP, NEXT, SHORTCUT, CALC }
internal class Candidate(
    val title: String, val input: String = title,
    val before: Int = 0, val after: Int = 0, val kind: Offer = Offer.WORD
) {
    val keep get() = kind == Offer.KEEP
    companion object {
        fun keep(text: String) = Candidate("“$text”", text, kind = Offer.KEEP)
    }
}

internal class Shortcut(val key: String, val value: String) {
    fun valid() = key.isNotBlank() && key.none { it.isWhitespace() || it.isISOControl() } &&
        key.codePointCount(0, key.length) <= 64 && key.length <= 256 &&
        value.isNotBlank() && value.length <= 4096 && '\u0000' !in value && key != value
}

internal object Shortcuts {
    private const val OPEN = "([{\"'“‘"
    private const val CLOSE = ".,!?;:)]}”’\"'၊။"
    fun rightBoundary(right: String) = right.firstOrNull()?.let { it.isWhitespace() || it in CLOSE } != false

    fun replacements(at: Window, saved: List<Shortcut>): List<Candidate> {
        if (!at.collapsed || !rightBoundary(at.right)) return emptyList()
        val found = saved.filter {
            val index = at.left.length - it.key.length
            it.valid() && index >= 0 && at.left.endsWith(it.key, true) &&
                (if (index == 0) at.hasStart else at.left[index - 1].let { c -> c.isWhitespace() || c in OPEN })
        }.sortedWith(compareByDescending<Shortcut> { it.key.length }.thenByDescending { at.left.endsWith(it.key) })
        if (found.isEmpty()) return emptyList()
        val count = found.first().key.length
        return found.filter { it.key.length == count }.distinctBy { it.value }.take(2).map {
            Candidate(it.value, it.value, count, kind = Offer.SHORTCUT)
        }
    }
}

/** A bounded decimal expression, never code evaluation. */
internal object Calculator {
    private const val NUMBER = "([+-]?[0-9၀-၉႐-႙]+(?:\\.[0-9၀-၉႐-႙]+)?)"
    private val pattern = Regex("(?:^|[\\s(\\[{“‘\"'])(" + NUMBER +
        "\\h*([+*/×÷-])\\h*" + NUMBER + "\\h*=)\\z")
    private fun decimal(raw: String): BigDecimal? {
        if (raw.count { it.isDigit() } > 12) return null
        return ascii(raw).toBigDecimalOrNull()
    }

    private fun ascii(value: String) =
        value.map { it.digitToIntOrNull()?.digitToChar() ?: it }.joinToString("")

    private fun localized(value: String, firstDigit: Char): String {
        val zero = when (firstDigit) {
            in '၀'..'၉' -> '၀'
            in '႐'..'႙' -> '႐'
            else -> return value
        }
        return value.map { if (it in '0'..'9') zero + (it - '0') else it }.joinToString("")
    }

    // Only shorten the visible label. TalkBack and insertion keep the full decimal.
    fun preview(title: String, fits: (String) -> Boolean): String {
        val answer = title.substringAfter('=')
        val longFraction = answer.substringAfter('.', "").length > 8
        if (!longFraction && fits(title)) return title
        if ('=' in title) return title.substringBefore('=') + "=…"
        val number = ascii(answer).toBigDecimalOrNull() ?: return title
        val firstDigit = answer.firstOrNull { it.isDigit() } ?: return title
        for (precision in (if (longFraction) 6 else 8) downTo 1) {
            val rounded = number.round(MathContext(precision, RoundingMode.HALF_EVEN)).stripTrailingZeros()
            val exponent = rounded.precision() - rounded.scale() - 1
            val amount = if (exponent in -3..5) rounded.toPlainString()
                else rounded.movePointLeft(exponent).toPlainString() + "e" + exponent
            val label = (if (number.compareTo(rounded) == 0) "" else "≈") + localized(amount, firstDigit)
            if (fits(label)) return label
        }
        return "…"
    }

    fun offers(at: Window): List<Candidate> {
        if (!at.collapsed || !at.left.endsWith("=") || !Shortcuts.rightBoundary(at.right)) return emptyList()
        val window = at.left.takeLast(65)
        val m = pattern.find(window) ?: return emptyList()
        val (expression, a, op, b) = m.destructured
        val prefix = window.dropLast(expression.length)
        if (expression.length > 64 || prefix.isEmpty() && at.position > window.length) return emptyList()
        // An operator on a previous line is not part of this calculation.
        val line = prefix.takeLastWhile { it !in "\r\n\u000b\u000c\u0085\u2028\u2029" }
        val char = line.trimEnd().lastOrNull()
        if (char != null && char in "+-−*/×÷^%") return emptyList()
        if (char?.isDigit() == true && (a.first() in "+-" ||
                line.last() != '\t' && line.getOrNull(line.lastIndex - 1)?.isDigit() == true &&
                    a.takeWhile { it.isDigit() }.length == 3)) return emptyList()
        if (char == null && line == prefix && at.position > window.length) return emptyList()
        val first = decimal(a) ?: return emptyList()
        val second = decimal(b) ?: return emptyList()
        val result = when (op) {
            "+" -> first + second
            "-" -> first - second
            "*", "×" -> first * second
            else -> if (second.signum() == 0) return emptyList()
                else first.divide(second, MathContext(12, RoundingMode.HALF_EVEN))
        }.stripTrailingZeros().toPlainString()
        val answer = localized(result, a.first { it.isDigit() })
        return listOf(Candidate(answer, answer, expression.length, kind = Offer.CALC),
            Candidate(expression + answer, answer, kind = Offer.CALC))
    }
}
