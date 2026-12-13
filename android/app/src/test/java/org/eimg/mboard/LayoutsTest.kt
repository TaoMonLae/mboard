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
            for (c in listOf(Command.ENTER, Command.SPACE, Command.DELETE, Command.LANGUAGE)) {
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
