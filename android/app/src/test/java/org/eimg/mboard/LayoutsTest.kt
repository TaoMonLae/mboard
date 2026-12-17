package org.eimg.mboard

import org.eimg.mboard.engine.*
import org.junit.Assert.*
import org.junit.Test

class LayoutsTest {
    private val normal = Layout(true, Layer.LETTERS, Shift.OFF, FieldRules(), false, "Next")
    @Test fun accessToAllLayersAndCommands() {
        for (my in listOf(true, false)) for (layer in Layer.entries) for (shift in Shift.entries) {
            val rows = normal.copy(my = my, layer = layer, shift = shift).rows()
            val keys = rows.flatten()
            val switch = if (layer == Layer.NUMPAD) Command.DIGITS else Command.LANGUAGE
            for (c in listOf(Command.ENTER, Command.SPACE, Command.DELETE, switch)) {
                assertEquals(1, keys.count { it.command == c })
            }
            assertTrue(rows.all { it.isNotEmpty() && it.size <= 10 })
            assertTrue(keys.all { it.label.isNotBlank() && it.weight >= 1f })
        }
        val keys = normal.rows().flatten().associateBy { it.label }
        assertEquals("င်္", keys.getValue("ုံ").choices.first())
        assertTrue("က္ခ" in keys.getValue("က").choices)
        assertEquals("္", keys.getValue("်").choices.first())
        val numbers = normal.copy(numberRow = true).rows()
        assertEquals("1", numbers.first().first().choices.single())
    }

    @Test fun burmeseShortcutsAndOptionalDigits() {
        for (numbers in listOf(false, true)) {
            val rows = normal.copy(numberRow = numbers).rows().drop(if (numbers) 1 else 0)
            val keys = rows.flatten().associate { it.label to it.choices }
            for ((i, key) in rows.first().withIndex()) {
                val digit = "၁၂၃၄၅၆၇၈၉၀"[i].toString()
                assertEquals(if (numbers) emptyList() else listOf(digit),
                    key.choices.filter { it.any(Char::isDigit) })
                if (!numbers) assertEquals(digit, key.choices.last())
            }
            for (key in rows.flatten()) assertEquals(key.choices.distinct(), key.choices)
            assertEquals(if (numbers) listOf("ွ", "ကျပ်") else listOf("ွ", "ကျပ်", "၂"), keys["ဝ"])
            assertEquals(listOf("၎င်း", "မ္ပ", "မ္ဖ", "မ္ဗ", "မ္ဘ", "မ္မ"), keys["မ"])
            assertEquals(listOf("ဏ", "စ္စ", "စ္ဆ", "ဏ္ဋ", "ဏ္ဌ", "ဏ္ဍ", "ဏ္ဏ"), keys["စ"])
            for ((key, shortcut) in listOf("က" to "က္လ", "ု" to "ဒ္မ", "န" to "န္တွ",
                "ဟ" to "ဟ္မ", "ဟ" to "ဟ္ဝ", "သ" to "သ္တ", "သ" to "သ္န", "သ" to "သ္မ",
                "င" to "င်္ဂ", "ျ" to "ျွ", "ြ" to "ြှ", "ိ" to "ို့", "း" to "င်း")) {
                assertTrue(shortcut in keys.getValue(key))
            }
        }
        assertEquals("ကျပ်", normal.copy(shift = Shift.ONCE, numberRow = true).rows()[1][1].label)
    }

    @Test fun burmeseOnlyGivesTheGlobeWidthToSpaceOnEveryPage() {
        for (layer in Layer.entries) {
            val page = normal.copy(layer = layer)
            val previous = page.rows().last()
            val current = page.copy(languageSwitch = false).rows().last()
            assertFalse(current.any { it.command == Command.LANGUAGE })
            assertEquals(previous.filter { it.command == Command.LANGUAGE || it.command == Command.SPACE }
                .sumOf { it.weight.toDouble() }, current.single { it.command == Command.SPACE }.weight.toDouble(), .001)
        }
    }

    @Test fun numpadOccupiesTwoSlotsAndKeepsAllSymbols() {
        for (my in listOf(true, false)) {
            val first = normal.copy(my = my, layer = Layer.SYMBOLS).rows()[2]
            assertEquals(Command.NUMPAD, first.first().command)
            assertEquals(2f, first.first().weight)
            assertEquals("=%<>[]{}", first.drop(1).joinToString("") { it.label })
            val more = normal.copy(my = my, layer = Layer.MORE).rows()[2]
            assertEquals("%©®™✓\\|", more.filter { it.command == Command.TYPE }.joinToString("") { it.label })
            for (local in listOf(true, false)) {
                val pad = normal.copy(my = my, layer = Layer.NUMPAD, myanmarDigits = local,
                    numberRow = true, languageSwitch = false).rows()
                assertEquals(5, pad.size)
                val keys = pad.take(3).flatMap { it.slice(1..3) } + pad[3][2]
                assertEquals(if (local) "၁၂၃၄၅၆၇၈၉၀" else "1234567890", keys.joinToString("") { it.label })
                assertEquals(if (local) "၀၀၀" else "000", pad[3][1].choices.single())
                assertEquals(listOf("Ks", "MMK", "$", "฿"), pad[0][4].choices)
                assertEquals("=", pad[2].last().label)
                assertEquals(Command.DELETE, pad[3].last().command)
                assertEquals(Command.ENTER, pad.last().last().command)
                assertEquals(Command.SYMBOLS, pad.last()[1].command)
                assertFalse(pad.last()[1].numpadShortcut)
                assertEquals(Command.DIGITS, pad.last()[2].command)
                assertEquals(Command.LETTERS, pad.last()[0].command)
            }
        }
    }

    @Test fun numericAndEmail() {
        val pad = normal.copy(field = FieldRules(Field.NUMBER, decimal = true), decimalMark = ",")
        assertEquals("123456789,0⌫Next", pad.rows().flatten().joinToString("") { it.label })
        for (field in listOf(FieldRules(Field.NUMBER, true), FieldRules(Field.DATE, true),
            FieldRules(Field.PHONE, true), FieldRules(Field.NUMBER, true, decimal = true, signed = true))) {
            val rows = normal.copy(field = field).rows()
            assertEquals(listOf("123", "456", "789"), rows.take(3).map { row ->
                row.joinToString("") { it.label }
            })
            assertEquals("0", rows[3][1].label)
            assertEquals(1, rows.flatten().count { it.command == Command.DELETE })
            assertEquals(1, rows.flatten().count { it.command == Command.ENTER })
        }
        val email = normal.copy(field = FieldRules(Field.EMAIL))
        assertTrue(email.rows().last().any { it.label == "@" })
    }

    @Test fun adjustableHeightReservesHostSpaceAndKeepsTheToolbarFixed() {
        for ((width, height) in listOf(360 to 800, 480 to 320, 600 to 600, 840 to 1280)) {
            for (rows in 5..6) {
                val levels = (75..150 step 5).map { Dimensions.forWindow(width, height, rows, it) }
                assertTrue(levels.zipWithNext().all { (a, b) -> b.row >= a.row })
                assertEquals(1, levels.map { it.toolbar }.distinct().size)
                assertEquals(1, levels.map { it.font }.distinct().size)
                val largest = levels.last()
                val board = largest.row * rows + largest.toolbar + 4
                if (Dimensions.tablet(width, height)) assertTrue(board + Dimensions.SEARCH_RESULTS <= height * .55)
                else assertTrue(board < height * .70)
            }
        }
    }

    @Test fun compactDefaultAndExplicitTallerSetting() {
        val normal = Dimensions.forWindow(360, 800, 5, false)
        val taller = Dimensions.forWindow(360, 800, 5, true)
        assertEquals(264, 5 * normal.row + normal.toolbar + 4)
        assertEquals(52, taller.row)
        assertEquals(normal.toolbar, taller.toolbar)
        assertEquals(normal.font, taller.font)
    }

    @Test fun emojiHoldOnlyOnEligibleLetterLayouts() {
        for (my in listOf(true, false)) {
            val layout = normal.copy(my = my)
            assertEquals(if (my) "၊" else ",", layout.rows().flatten().single { it.emojiShortcut }.label)
            for (restricted in listOf(layout.copy(layer = Layer.SYMBOLS), layout.copy(layer = Layer.MORE),
                layout.copy(field = FieldRules(Field.PASSWORD, true)))) {
                assertFalse(restricted.rows().flatten().any { it.emojiShortcut })
            }
        }
    }

    @Test fun tabletScalingKeepsRoomForSearchAndDoesNotMagnifyTallerLabels() {
        for (width in listOf(600, 720, 800, 1000, 1280, 1600)) {
            for (height in listOf(600, 640, 720, 800, 960, 1200, 1600)) {
                for (rows in 4..6) {
                    val normal = Dimensions.forWindow(width, height, rows, false)
                    val tall = Dimensions.forWindow(width, height, rows, true)
                    assertTrue(tall.row in normal.row..(normal.row * 1.2 + .5).toInt())
                    assertEquals(normal, tall.copy(row = normal.row))
                    assertTrue(tall.row * rows + tall.toolbar + 4 + 48 <= height * .55)
                }
            }
        }
        val portrait = Dimensions.forWindow(800, 1200, 5, false)
        assertEquals(56, portrait.row)
        assertEquals(67, Dimensions.forWindow(800, 1200, 5, true).row)
        assertEquals(portrait, Dimensions.forWindow(800, 1200, 6, false))
        val large = Dimensions.forWindow(1000, 1200, 5, false)
        assertTrue(large.font > portrait.font && large.keyScale > portrait.keyScale)
        assertEquals(large, Dimensions.forWindow(1500, 1200, 5, false))
    }

    @Test fun narrowAndShortWindowsKeepPhoneMetrics() {
        assertEquals(Dimensions(47, 41, 22), Dimensions.forWindow(599, 1000, 5, false))
        assertEquals(Dimensions(32, 40, 16), Dimensions.forWindow(900, 390, 6, false))
    }

    @Test fun adaptiveBounds() {
        for (height in listOf(320, 390, 480, 730, 960, 1440)) {
            for (count in 4..6) {
                val sizes = Dimensions.forWindow(360, height, count, true)
                assertTrue(sizes.row >= 27)
                assertTrue(sizes.row * count + sizes.toolbar + 8 < height * 0.7)
            }
        }
    }
}
