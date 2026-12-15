package org.eimg.mboard.engine

import kotlin.math.roundToInt

internal enum class Layer { LETTERS, SYMBOLS, MORE }
internal enum class Shift { OFF, AUTO, ONCE, LOCKED }
internal enum class Command { TYPE, SHIFT, DELETE, LANGUAGE, SPACE, ENTER, SYMBOLS, MORE }
internal data class Key(
    val label: String, val choices: List<String> = emptyList(), val command: Command = Command.TYPE,
    val name: String = label, val weight: Float = 1f, val active: Boolean = false,
    val locked: Boolean = false, val emojiShortcut: Boolean = false
)

internal data class Layout(
    val my: Boolean, val layer: Layer, val shift: Shift, val field: FieldRules,
    val numberRow: Boolean, val action: String, val decimalMark: String = ".",
    val languageSwitch: Boolean = true
) {
    val numeric get() = field.numeric
    fun rows(): List<List<Key>> = Layouts.rows(this)
}

internal data class Dimensions(val row: Int, val toolbar: Int, val font: Int, val keyScale: Float = 1f) {
    companion object {
        private const val MIN_TABLET_SIZE = 600
        const val MAX_TABLET_WIDTH = 1000
        const val SEARCH_RESULTS = 48

        fun tablet(width: Int, height: Int) = minOf(width, height) >= MIN_TABLET_SIZE

        fun forWindow(width: Int, height: Int, rows: Int, taller: Boolean): Dimensions =
            forWindow(width, height, rows, if (taller) 120 else 100)

        fun forWindow(width: Int, height: Int, rows: Int, heightPercent: Int): Dimensions {
            val percent = heightPercent.coerceIn(75, 150)
            if (tablet(width, height)) {
                val growth = (width.coerceAtMost(MAX_TABLET_WIDTH) - MIN_TABLET_SIZE).toFloat() /
                    (MAX_TABLET_WIDTH - MIN_TABLET_SIZE)
                val bar = 44 + (4 * growth).roundToInt()
                val desired = 48 + (16 * growth).roundToInt()
                // Keep typing and search rows identical. Reserve results before spending
                // spare height on larger keys, and keep at least 45% for the host.
                val fixed = bar + 4
                val limit = height * 55 / 100 - SEARCH_RESULTS
                val standard = minOf(desired, (minOf(height * 46 / 100, limit) - fixed) / rows)
                val size = minOf((standard * percent / 100f).roundToInt(), (limit - fixed) / rows)
                    .coerceAtLeast(minOf(27, standard))
                val font = minOf(22 + (6 * growth).roundToInt(), standard * 52 / 100)
                return Dimensions(size, bar, font, maxOf(1f, font / 21f))
            }

            val scale = ((width - 480) / 35).coerceIn(0, 14)
            val bar = (height / 12).coerceIn(34, 40) + scale / 2
            val desired = 44 + scale
            val standardBudget = if (height < 500) 62 else 43
            fun available(budget: Int) = ((height * budget / 100 - bar - 8) / rows).coerceAtLeast(27)
            val standard = minOf(desired, available(standardBudget))
            // Keep the previous 52dp Taller preset and reserve space for the host.
            val budget = if (height < 500) 62 else 43 + (percent - 100).coerceAtLeast(0) * 3 / 10
            val size = minOf(standard * percent / 100, available(budget)).coerceAtLeast(27)
            return Dimensions(size, bar, minOf(21 + scale / 2, standard * 52 / 100))
        }
    }
}

/** MBoard Core/KeyboardLegends.swift. The first alternate is the default. */
internal object Layouts {
    private val base = listOf(
        "ဈ ဝ ဋ ုံ ော ဪ ရ ဂ ဟ ၏", "ဆ တ န မ အ ပ က င သ စ",
        "ေ ျ ိ ် ါ ့ ြ ု ူ း", "ဖ ထ ခ လ ဘ ည ာ ယ"
    ).map { it.split(' ') }
    private val upper = listOf(
        "၁ ၂ ၃ ၄ ၅ ၆ ၇ ၈ ၉ ၀", "ဍ ဏ္ဍ ဣ ၎င်း ဤ ၌ ဥ ၍ ဿ ဏ",
        "ဗ ှ ီ ္ ွ ံ ဲ ဒ ဓ ဏ္ဌ", "ဇ ဌ ဃ ဠ ဎ ဉ ဦ ဧ"
    ).map { it.split(' ') }
    private val holds = "ဍ္ဎ ကျပ် ဋ္ဌ င်္ ေါ ဩ ၒ ၔ ၐ".split(" ")
    // Include shifted compounds when sizing the base layer so switching Shift cannot move its baseline.
    val burmeseLegends = (base.flatten() + upper.flatten() + holds).distinct()

    private val stacks = mapOf(
        "ဈ" to "ဍ္ဍ", "ဋ" to "ဋ္ဋ", "ဂ" to "ဂ္ဂ ဂ္ဃ", "ဆ" to "ဍ္ဍ ဍ္ဎ",
        "တ" to "တ္တ တ္ထ", "န" to "န္တ န္ထ န္ဒ န္ဓ န္န", "မ" to "မ္ပ မ္ဗ မ္ဘ မ္မ",
        "ပ" to "ပ္ပ ပ္ဖ", "က" to "က္က က္ခ", "င" to "င်္",
        "စ" to "စ္စ စ္ဆ ဏ္ဋ ဏ္ဍ ဏ္ဌ ဏ္ဎ ဏ္ဏ", "ေ" to "ဗ္ဗ ဗ္ဘ",
        "ု" to "ဒ္ဒ ဒ္ဓ", "ဖ" to "ဇ္ဇ ဇ္ဈ", "လ" to "လ္လ", "ည" to "ဉ္စ ဉ္ဆ ဉ္ဇ ဉ္ဈ"
    ).mapValues { it.value.split(' ') }
    private val accents = mapOf(
        'a' to "àáâäæãåāǎăą", 'c' to "çćčċ", 'd' to "ďð", 'e' to "éēêëèěẽėę",
        'g' to "ğġ", 'h' to "ħ", 'i' to "ìíîïǐĩīıį", 'k' to "ķ", 'l' to "łļľ",
        'n' to "ñńņň", 'o' to "òóôöǒœøõōő", 'r' to "ř", 's' to "ßşșśš",
        't' to "țťþ", 'u' to "ùúûüǔũūűůų", 'w' to "ŵ", 'y' to "ýŷÿ", 'z' to "źžż"
    )
    private const val digits = "1234567890"
    private const val localDigits = "၁၂၃၄၅၆၇၈၉၀"
    private fun command(c: Command, label: String, name: String, width: Float, on: Boolean = false) =
        Key(label, command = c, name = name, weight = width, active = on)
    private val erase = command(Command.DELETE, "⌫", "Delete", 1.38f)
    private fun enter(label: String, width: Float = 1.8f) =
        command(Command.ENTER, label, if (label == "↵") "Return" else label, width, true)
    private fun characters(line: String) = line.map { Key(it.toString()) }
    private fun english(upper: Boolean) = listOf("qwertyuiop", "asdfghjkl", "zxcvbnm").map { line ->
        fun letter(c: Char) = when {
            !upper -> c
            c == 'ß' -> 'ẞ'
            c == 'ı' -> 'İ'
            else -> c.uppercaseChar()
        }.toString()
        line.map { Key(letter(it), accents[it].orEmpty().map(::letter)) }
    }
    private fun burmese(shift: Boolean, numbers: Boolean) = base.mapIndexed { row, keys ->
        keys.mapIndexed { column, text ->
            val hold = if (row == 0) holds.getOrNull(column) else upper[row][column]
            when {
                !shift -> Key(text, listOfNotNull(hold) + stacks[text].orEmpty())
                row == 0 && numbers -> Key(hold ?: text)
                else -> Key(upper[row][column])
            }
        }
    }

    private fun pad(layout: Layout): List<List<Key>> {
        val field = layout.field
        val lines = listOf("123", "456", "789").map(::characters)
        val delete = erase.copy(weight = 1f)
        val done = enter(layout.action, 1f)
        val zero = Key("0")
        // Keep digits in fixed columns, including in signed and decimal fields.
        val bottom = when {
            field.field == Field.PHONE -> listOf(
                listOf(Key("*"), zero, Key("#")), listOf(Key("+"), delete, done))
            field.field == Field.DATE -> listOf(
                listOf(Key("/"), zero, Key("-")), listOf(Key(":"), delete, done))
            field.signed && field.decimal -> listOf(
                listOf(Key("-"), zero, Key(layout.decimalMark)), listOf(delete, done))
            field.signed || field.decimal -> listOf(
                listOf(Key(if (field.decimal) layout.decimalMark else "-"), zero, delete), listOf(done))
            else -> listOf(listOf(delete, zero, done))
        }
        return lines + bottom
    }

    // The ordinary ten-letter row is stable across Shift, symbols and number rows.
    fun sizingRow(my: Boolean) = if (my) burmese(false, false)[1] else english(false)[0]

    fun rows(layout: Layout): List<List<Key>> = with(layout) {
        if (numeric) return pad(this)
        val letters = layer == Layer.LETTERS
        val more = layer == Layer.MORE
        val local = my && letters
        val rows = mutableListOf<List<Key>>()
        if (letters && numberRow) {
            rows += when {
                shift == Shift.ONCE -> characters("!@#$%^&*()")
                my -> localDigits.mapIndexed { i, digit -> Key(digit.toString(), listOf(digits[i].toString())) }
                else -> characters(digits)
            }
        }
        val lines = when {
            more -> listOf("~\u0060±•√π÷×\u00a7∆", "£¢€¥^°=≠…—", "%©®™✓[]").map(::characters)
            !letters -> listOf(if (my) localDigits else digits, "@#\$_&-+()/",
                "=%<>[]{}\\|", "*\"':;!?").map(::characters)
            my -> burmese(shift != Shift.OFF, numberRow)
            else -> english(shift != Shift.OFF)
        }
        rows += lines.dropLast(1)
        val modifier = if (letters) Key("Shift", command = Command.SHIFT, weight = 1.35f,
            active = shift != Shift.OFF, locked = shift == Shift.LOCKED)
            else command(Command.MORE, if (more) "123" else "÷×", "More symbols", 1.4f)
        rows += listOf(modifier) + lines.last() + erase
        val punctuation = when {
            more -> "≤"
            !letters -> ","
            field.field == Field.EMAIL -> "@"
            field.field == Field.URL -> "/"
            local -> "၊"
            else -> ","
        }
        val end = when {
            more -> Key("≥")
            local -> Key("။", listOf(".", ",", "?", "!", ":", ";"))
            else -> Key(".", listOf(",", "?", "!", ":", ";", "@", "#", "/",
                "&", "%", "+", "\"", "-", "'", "(", ")"))
        }
        rows += listOfNotNull(
            command(Command.SYMBOLS, if (letters) "?123" else if (my) "ကခဂ" else "ABC",
                if (letters) "Symbols" else "Letters", 1.5f),
            Key(punctuation, emojiShortcut = letters && !field.sensitive),
            Key(if (my) "Switch to English" else "Switch to Burmese",
                command = Command.LANGUAGE, weight = 1.2f, active = true).takeIf { languageSwitch },
            command(Command.SPACE, if (my) "မြန်မာ" else "English", "Space", if (languageSwitch) 3.8f else 5f),
            end, enter(action)
        )
        rows
    }
}
