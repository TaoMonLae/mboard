package org.eimg.mboard

internal interface Editor {
    fun mark(value: String): Boolean
    fun finish()
    fun commit(value: String)
    fun delete()
}

/** Own only the active marked syllable. Never replay an uncertain write. */
internal class Session(private val editor: Editor) {
    private var text = ""
    private var start = -1
    private var literal = true

    fun begin(cursor: Int, privateField: Boolean) {
        text = ""
        start = cursor
        literal = privateField
    }

    fun finish() {
        if (text.isNotEmpty()) {
            if (start >= 0) start += text.length
            text = ""
            editor.finish()
        }
    }

    fun selection(left: Int, right: Int, from: Int, to: Int) {
        if (text.isNotEmpty() && (left != right || right != to || from < 0 ||
                to - from != text.length || (start >= 0 && start != from))) {
            finish()
        }
        start = if (text.isEmpty()) minOf(left, right) else from
    }

    fun type(key: String) {
        if (literal || !Burmese.accepts(key)) {
            finish()
            editor.commit(key)
            if (start >= 0) start += key.length
            return
        }
        if (Burmese.boundary(text, key) || text.length >= 64) finish()
        update(Burmese.append(text, key))
    }

    fun backspace() {
        if (text.isEmpty()) {
            start = -1
            editor.delete()
        } else update(text.dropLast(1))
    }

    private fun update(next: String) {
        text = next
        if (!editor.mark(next)) {
            text = ""
            start = -1
            editor.finish()
            literal = true
        } else if (next.isEmpty()) editor.finish()
    }
}
