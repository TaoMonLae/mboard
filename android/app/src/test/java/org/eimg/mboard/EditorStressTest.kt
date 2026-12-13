package org.eimg.mboard

import org.eimg.mboard.engine.*
import org.junit.Test
import java.util.Random

/** Seed N runs independently. Reproduce with -PstressStart=N -PstressSeeds=1. */
class EditorStressTest {
    private val first = (System.getProperty("stressStart") ?: "0").toLong()
    private val count = (System.getProperty("stressSeeds") ?: "160").toInt().also { require(it > 0) }
    private val samples = listOf("A", "xy", "မြန်မာ", "င်္က", "e\u0301", "✈️", "😀", "👨‍👩‍👧", "🇲🇲", " ", "\n", "ကျ")
    private fun Random.token() = samples[nextInt(samples.size)]
    private fun exercise(run: (Random, Long) -> Unit) {
        repeat(count) {
            val seed = first + it
            try { run(Random(seed), seed) }
            catch (e: Throwable) { throw AssertionError("Replay seed $seed", e) }
        }
        println("PASS $count independent seeds from $first, 64 actions per seed")
    }

    @Test fun hostileTransactions() = exercise { rng, _ ->
        var source = "❮" + rng.token() + "❯"
        repeat(64) { step ->
            val prefix = source.take(1) + rng.token()
            val suffix = rng.token() + source.takeLast(1)
            val a = rng.token()
            val b = rng.token()
            val proposed = rng.token()
            val old = prefix + a + b + suffix
            val port = Buffer(old, prefix.length + a.length)
            val edits = VerifiedEdits(port)
            val before = port.read(256)
            val mode = rng.nextInt(9)
            when (mode) {
                0 -> port.epoch++
                1 -> port.select(0, 0)
                2 -> port.value += "!"
                3 -> port.rejectSelection = true
                4 -> port.accept = false
            }
            val actual = port.value
            val state = edits.apply(before, a.length, proposed, b.length)
            check(port.batches == 0)
            if (mode < 4) {
                check(port.value == actual && port.writes == 0 && !edits.canUndo)
            } else {
                check(port.value == prefix + proposed + suffix && port.writes == 1)
                if (mode == 4) {
                    check(state == VerifiedEdits.Result.UNCONFIRMED && !edits.canUndo)
                } else {
                    check(state == VerifiedEdits.Result.VERIFIED)
                    when (mode) {
                        5 -> port.epoch++
                        6 -> port.select(1, 1)
                        7 -> port.value = "?" + port.value
                    }
                    val changed = port.value
                    val result = edits.undo()
                    if (mode == 8) {
                        check(result == VerifiedEdits.Result.VERIFIED && port.value == old)
                        check(port.start == before.position && port.end == port.start)
                    } else check(port.value == changed && port.writes == 1)
                }
            }
            check(!edits.canUndo && edits.undo() == VerifiedEdits.Result.STALE)
            check(port.batches == 0) { "Unbalanced batch at $step" }
            source = port.value
        }
    }

    /** The reference tracks a list of independent input tokens, never an IME composition span. */
    @Test fun compositionAndLifecycle() = exercise { rng, seed ->
        val host = Field()
        val ime = Session(host)
        val expected = mutableListOf("❮", "❯")
        var cursor = 1
        var secret = false
        var pending = false
        fun restart() {
            ime.finish()
            host.caret = expected.take(cursor).sumOf { it.length }
            ime.begin(host.caret, secret)
            pending = false
        }
        restart()
        repeat(64) { step ->
            val action = rng.nextInt(15)
            val at = host.window()
            if (!secret) ime.align(at)
            when (action) {
                0, 1, 2 -> {
                    cursor = 1 + rng.nextInt(expected.size - 1)
                    if (action == 0) secret = !secret
                    restart()
                }
                3, 4 -> {
                    if (cursor > 1) {
                        val token = expected[cursor - 1]
                        if (token.length == 1 || token.codePointCount(0, token.length) == 1 || pending) {
                            ime.backspace()
                            if (pending) expected[cursor - 1] = "\u200C" else expected.removeAt(--cursor)
                            pending = false
                        }
                    }
                }
                5 -> {
                    if (!secret) {
                        val ack = host.ack
                        repeat(2) { ime.selection(host.caret, host.caret, ack, if (ack < 0) -1 else host.caret) }
                    }
                }
                6 -> {
                    if (!secret && ime.composing) {
                        ime.selection(0, 0, -1, -1, at)
                    }
                }
                else -> {
                    val key = when (action) {
                        7, 8 -> "ေ"
                        9, 10 -> "က"
                        else -> listOf("a", "e\u0301", "😀", "🇲🇲", "👨‍👩‍👧", " ")[rng.nextInt(6)]
                    }
                    ime.type(key)
                    if (pending && key == "က") expected[cursor - 1] = "ကေ"
                    else expected.add(cursor++, if (!secret && key == "ေ") "\u200Cေ" else key)
                    pending = !secret && key == "ေ"
                }
            }
            check(host.value == expected.joinToString("") && host.caret == expected.take(cursor).sumOf { it.length }) {
                "seed=$seed step=$step action=$action"
            }
            if (secret) check(!ime.composing && host.ack < 0)
        }
    }

    private class Field : Editor {
        var value = "❮❯"
        var caret = 1
        var ack = -1
        fun window() = Window(0, caret, value.take(caret), value.drop(caret))
        private fun replace(start: Int, text: String) {
            check(start >= 1 && caret < value.length)
            value = value.replaceRange(start, caret, text)
            caret = start + text.length
        }
        override fun mark(value: String): Boolean {
            if (ack < 0) ack = caret
            replace(ack, value)
            return true
        }
        override fun finish() { ack = -1 }
        override fun commit(value: String) { check(ack < 0); replace(caret, value) }
        override fun delete() { check(ack < 0); replace(value.offsetByCodePoints(caret, -1), "") }
    }
}
