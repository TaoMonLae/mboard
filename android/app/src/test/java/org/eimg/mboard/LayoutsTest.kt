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
        assertEquals("ုံး", keys.getValue("ုံ").choices.first())
        assertTrue("က္ခ" in keys.getValue("က").choices)
        assertEquals("္", keys.getValue("်").choices.first())
        val numbers = normal.copy(numberRow = true).rows()
        assertEquals("1", numbers.first().first().choices.single())
    }

    @Test fun paOTonesReplaceOnlyUnshiftedBurmesePunctuation() {
        for (pali in listOf(true, false)) {
            val base = normal.copy(paliSanskrit = pali)
            val paO = base.copy(paO = true)
            val row = paO.rows().last()
            assertEquals(base.rows().dropLast(1), paO.rows().dropLast(1))
            assertEquals("ꩻ", row[1].label)
            assertTrue(row[1].emojiShortcut)
            assertEquals("ႏ", row[row.lastIndex - 1].label)
            assertEquals(listOf("။", "၊", ".", ",", "?", "!", ":", ";"), row[row.lastIndex - 1].choices)
            for (other in listOf(base.copy(shift = Shift.ONCE), base.copy(my = false),
                    base.copy(layer = Layer.SYMBOLS), base.copy(layer = Layer.NUMPAD))) {
                assertEquals(other.rows(), other.copy(paO = true).rows())
            }
        }
    }

    @Test fun paliSanskritExtendsOnlyTheBurmeseSlideMenus() {
        for (numbers in listOf(false, true)) {
            val layout = normal.copy(numberRow = numbers)
            val everyday = layout.rows().flatten().associate { it.label to it.choices }
            val extended = layout.copy(paliSanskrit = true).rows().flatten().associate { it.label to it.choices }
            assertEquals(everyday.keys, extended.keys)
            everyday.forEach { (label, choices) ->
                val more = extended.getValue(label)
                assertEquals(choices.firstOrNull(), more.firstOrNull())
                assertTrue(more.containsAll(choices))
                assertEquals(more.distinct(), more)
            }
            assertEquals(listOf("ဿ"), everyday["သ"])
            assertEquals(listOf("ဓ", "ူး", "ူ့"), everyday["ူ"])
            assertEquals(listOf("ဤ"), everyday["အ"])
            assertEquals(listOf("ဤ"), extended["အ"])
            assertEquals(if (numbers) listOf("ုံး") else listOf("ုံး", "၄"), everyday["ုံ"])
            assertEquals("င်္", everyday.getValue("င")[1])
            assertEquals(if (numbers) "င်္" else "၄", layout.copy(shift = Shift.ONCE).rows()[if (numbers) 1 else 0][3].label)
            for (key in listOf("ဈ", "ထ", "ခ", "ာ", "ယ")) {
                assertFalse(everyday.getValue(key).any { it in "![]{}.,/?" })
            }
            assertFalse("မ္ဖ" in everyday.getValue("မ"))
            assertFalse("ရ်္" in everyday.getValue("ရ"))
            assertTrue("မ္ဖ" in extended.getValue("မ"))
            assertEquals("ၒ ၓ ၖ ၗ ရ်္ ၑ".split(' ') + if (numbers) emptyList() else listOf("၇"), extended["ရ"])
            assertEquals("ၔ ၕ ၘ ၙ".split(' '), extended.getValue("လ").takeLast(4))
            assertTrue("ၐ" in extended.getValue("ယ"))
            for ((key, values) in mapOf("ော" to "ေါ် ော့ ေါ့", "ါ" to "ဲ့", "ြ" to "ြီ ြီး",
                    "ိ" to "ိုင် ိုက်")) {
                assertTrue(everyday.getValue(key).containsAll(values.split(' ')))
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
