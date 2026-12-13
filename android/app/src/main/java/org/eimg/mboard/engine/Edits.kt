package org.eimg.mboard.engine

/**
 * A bounded editor window. Positions are absolute UTF-16 offsets. The epoch
 * changes even if the same app restarts input with identical text.
 */
internal class Window(
    val epoch: Long, val position: Int, val left: String, val right: String,
    val selected: String = "", val whole: Boolean = false
) {
    val collapsed get() = selected.isEmpty()
    val atEnd get() = collapsed && right.isEmpty()
    val hasStart get() = position == left.length

    fun matches(other: Window?): Boolean = other != null && other.epoch == epoch &&
        position == other.position && selected == other.selected &&
        other.left.endsWith(left) && other.right.startsWith(right) &&
        (right.isNotEmpty() || other.right.isEmpty()) &&
        (!whole || (left == other.left && right == other.right))

    fun afterInsertion(text: String) = Window(epoch, position + text.length, left + text, right)

    fun bounded(n: Int = 96) = Window(epoch, position, left.takeLast(n), right.take(n), selected)
}

internal interface EditPort {
    fun read(radius: Int): Window?
    fun select(start: Int, end: Int): Boolean
    fun write(value: String): Boolean
    fun beginBatch()
    fun endBatch()
}

/** A single confirmed transaction. Never delete first or retry after a write. */
internal class VerifiedEdits(private val port: EditPort) {
    enum class Result { STALE, UNCONFIRMED, VERIFIED }

    private class Restore(
        val expected: Window, val inserted: Int, val original: String,
        val cursor: Int, val backspace: Boolean
    )

    private var restore: Restore? = null
    val canUndo get() = restore != null
    val onDelete get() = restore?.backspace == true
    val undoPosition get() = restore?.expected?.position

    fun forget() { restore = null }

    fun apply(
        expected: Window, before: Int, value: String, after: Int = 0,
        backspace: Boolean = false, remember: Boolean = true
    ): Result {
        forget()
        if (!expected.collapsed || before !in 0..expected.left.length ||
            after !in 0..expected.right.length || expected.position < expected.left.length ||
            value.length > MAX || before + after > MAX) return Result.STALE
        val start = expected.position - before
        val end = expected.position + after
        val prefix = expected.left.dropLast(before)
        val suffix = expected.right.drop(after)
        val original = expected.left.takeLast(before) + expected.right.take(after)
        if (prefix.lastOrNull()?.isHighSurrogate() == true ||
            suffix.firstOrNull()?.isLowSurrogate() == true) return Result.STALE

        val radius = maxOf(128, expected.left.length, expected.right.length, value.length + 64)
        val anchor = prefix.takeLast(48)
        val tail = suffix.take(48)
        val selected = Window(expected.epoch, start, anchor, tail, original)
        val result = Window(expected.epoch, start + value.length, anchor + value, tail)
        port.beginBatch()
        try {
            if (!expected.matches(port.read(radius))) return Result.STALE
            if (start != end) {
                if (!port.select(start, end)) return Result.STALE
                // Editors may clamp or ignore setSelection even on a true return.
                val actual = port.read(radius)
                if (!selected.matches(actual)) {
                    if (actual?.epoch == expected.epoch && actual.position == start &&
                        actual.selected == original) port.select(expected.position, expected.position)
                    return Result.STALE
                }
            }
            if (!port.write(value)) return Result.UNCONFIRMED
        } finally {
            port.endBatch()
        }
        if (!result.matches(port.read(radius))) return Result.UNCONFIRMED
        if (remember) restore = Restore(result, value.length, original, expected.position, backspace)
        return Result.VERIFIED
    }

    fun undo(): Result {
        val edit = restore ?: return Result.STALE
        val result = apply(edit.expected, edit.inserted, edit.original, remember = false)
        if (result == Result.VERIFIED &&
            edit.cursor != edit.expected.position - edit.inserted + edit.original.length) {
            port.select(edit.cursor, edit.cursor)
        }
        return result
    }

    companion object { const val MAX = 32768 }
}
