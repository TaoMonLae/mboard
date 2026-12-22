package org.eimg.mboard

import android.text.InputType.*
import org.eimg.mboard.editor.fieldRules
import org.eimg.mboard.engine.*
import org.junit.Assert.*
import org.junit.Test

class TypingTest {
    private fun at(s: String) = Window(1L, s.length, s, "")

    @Test fun correctAA() {
        fun type(sequence: String, preceding: String = "") =
            sequence.split(' ').fold("") { s, k -> Burmese.append(s, k, true, preceding) }
        for (c in "ခဂငဒပဝ") assertEquals("${c}ါ", type("$c ာ"))
        assertEquals("ကာ", type("က ါ"))
        assertEquals("ခေါ", type("ခ ော"))
        assertEquals("ပြာ", type("ပ ါ ြ"))
        assertEquals("ဒွါ", type("ဒ ွ ာ"))
        assertEquals("င်္ကာ", type("င်္ က ါ"))
        assertEquals("ပ္ပါ", type("ပ ္ ပ ါ"))
        assertEquals("ပ္ပာ", type("ပ ္ ပ ာ"))
        assertEquals("ဏ္ဍါ", type("ဏ္ဍ ါ"))
        assertEquals("ခ္ကါ", type("ခ ္ က ာ"))
        assertEquals("ါ", type("ာ", "ခ"))
        assertEquals("ါ", type("ါ"))
        assertEquals("ခာ", Burmese.append("ခ", "ာ"))
    }

    @Test fun capitalizationModesAndFields() {
        fun caps(s: String, mode: Caps) = Typing.upper(at(s), CapitalRequest.SENTENCE, mode)
        assertTrue(caps("Hello. ", Caps.SENTENCE))
        assertTrue(caps("ရပါတယ်။", Caps.SENTENCE))
        assertFalse(caps("ဒီနေ့ ", Caps.SENTENCE))
        assertTrue(caps("ဒီနေ့ ", Caps.AFTER_BURMESE))
        assertFalse(caps("ဒီနေ့ team ", Caps.AFTER_BURMESE))
        assertTrue(caps("ဒီနေ့ 3.14 team ", Caps.MIXED))
        assertFalse(caps("ဒီနေ့။ team ", Caps.MIXED))
        assertFalse(caps("", Caps.OFF))
        assertFalse(Typing.upper(at(""), CapitalRequest.NONE, Caps.MIXED))
        assertEquals(Field.EMAIL, fieldRules(TYPE_CLASS_TEXT or TYPE_TEXT_VARIATION_EMAIL_ADDRESS, 0).field)
        assertFalse(fieldRules(TYPE_CLASS_TEXT or TYPE_TEXT_VARIATION_URI, 0).assist)
        assertTrue(fieldRules(TYPE_CLASS_NUMBER or TYPE_NUMBER_FLAG_DECIMAL, 0).decimal)
        assertFalse(fieldRules(TYPE_CLASS_TEXT or TYPE_TEXT_FLAG_NO_SUGGESTIONS, 0).assist)
    }

    @Test fun plainTextUsesThePreferenceWithoutRequiringAnEditorHint() {
        for (type in listOf(TYPE_CLASS_TEXT, TYPE_CLASS_TEXT or TYPE_TEXT_FLAG_MULTI_LINE,
                TYPE_CLASS_TEXT or TYPE_TEXT_VARIATION_SHORT_MESSAGE)) {
            val request = fieldRules(type, 0).capitals
            fun initials(mode: Caps) = listOf("ဒီနေ့", "ဒီနေ့ Team ").map { Typing.upper(at(it), request, mode) }
            assertEquals(listOf(false, false), initials(Caps.OFF))
            assertEquals(listOf(false, false), initials(Caps.SENTENCE))
            assertEquals(listOf(true, false), initials(Caps.AFTER_BURMESE))
            assertEquals(listOf(true, true), initials(Caps.MIXED))
            assertTrue(Typing.upper(at(""), request, Caps.SENTENCE))
        }
        for (flag in listOf(TYPE_TEXT_VARIATION_PASSWORD, TYPE_TEXT_VARIATION_EMAIL_ADDRESS,
                TYPE_TEXT_VARIATION_URI, TYPE_TEXT_FLAG_AUTO_COMPLETE, TYPE_TEXT_FLAG_NO_SUGGESTIONS)) {
            assertEquals(CapitalRequest.NONE, fieldRules(TYPE_CLASS_TEXT or flag, 0).capitals)
        }
        assertEquals(CapitalRequest.WORDS, fieldRules(TYPE_CLASS_TEXT or TYPE_TEXT_FLAG_CAP_WORDS, 0).capitals)
        assertEquals(CapitalRequest.ALL, fieldRules(TYPE_CLASS_TEXT or TYPE_TEXT_FLAG_CAP_CHARACTERS, 0).capitals)
    }

    @Test fun mixedSpacingAndDoubleSpace() {
        assertTrue(Typing.needsSpace(at("အေး"), "a"))
        for (word in listOf("ပအိုဝ်ႏ", "ခွိုꩻ")) {
            assertTrue(Typing.needsSpace(at(word), "a"))
            assertTrue(Typing.spaceAfterWord(word))
        }
        for (accent in listOf("v̀", "v́", "ø̀", "ǿ", "V̀", "V́", "Ø̀", "Ǿ", "ā", "ī", "ō", "ū", "Ā", "Ī", "Ō", "Ū")) {
            assertTrue(Typing.needsSpace(at(accent), "က"))
            assertTrue(Typing.needsSpace(at("က"), accent))
            assertTrue(Typing.spaceAfterWord(accent))
        }
        assertTrue(Typing.needsSpace(at("Hi"), "ေ"))
        assertFalse(Typing.needsSpace(at("hi "), "က"))
        assertFalse(Typing.needsSpace(at("က"), "9"))
        assertFalse(Typing.needsSpace(at("က။"), "w"))
        val spaces = SpacePair()
        assertFalse(spaces.tap(200, at("Hi")))
        assertTrue(spaces.tap(500, at("Hi ")))
        assertFalse(spaces.tap(550, at("Hi ")))
        assertFalse(spaces.tap(800, at("Hi")))
        assertFalse(spaces.tap(810, at("Wo ")))
        assertFalse(spaces.tap(850, at("Hi")))
        assertFalse(spaces.tap(1400, at("Hi ")))
    }

    @Test fun ownershipSurvivesDelayedAckButNotCaretMovement() {
        val output = mutableListOf<String>()
        val session = Session(object : Editor {
            override fun mark(value: String) = output.add(value)
            override fun finish() { output.add("finish") }
            override fun commit(value: String) { output.add(value) }
            override fun delete() { output.add("delete") }
        })
        session.begin(0, false)
        session.type("က")
        session.type("ု")
        session.selection(1, 1, 0, 1)
        session.type("ိ")
        assertEquals("ကို", output.last())
        session.align(at("other"))
        session.backspace()
        assertEquals(listOf("finish", "delete"), output.takeLast(2))
        session.begin(0, false)
        session.type("ေ")
        session.type("က")
        assertTrue(session.revise(at("ကေ"), "ဥ", false))
        assertEquals("ဉေ", output.last())
    }
}
