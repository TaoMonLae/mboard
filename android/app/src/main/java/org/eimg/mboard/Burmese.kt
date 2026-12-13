package org.eimg.mboard

/** Port of MBoard Core/BurmeseComposition.swift (MIT). All keys are BMP. */
internal object Burmese {
    private const val E = "\u200Cေ"
    private const val MARKS = "ျြွှိီုူဲံ့ေ်"
    private fun Char.base() = this in 'က'..'ဪ' || this == 'ဿ'

    fun accepts(key: String) = key.first() in 'က'..'ဿ' || key.first() in 'ၐ'..'ၙ'

    fun boundary(text: String, key: String) = text.isNotEmpty() &&
        (key == "ေ" || (key.first().base() && text != E &&
            !text.endsWith("္") && !text.endsWith("င်္ေ")))

    private fun pending(s: String) = s.takeLast(4).let {
        it.length == 4 && it.startsWith(E) && it[2].base() && it.last() == '္'
    }

    fun append(text: String, key: String): String = when {
        key == "ေ" -> text + E
        key.length > 1 && text == E && key.first().base() -> key + "ေ"
        key.length > 1 && pending(text) -> text + key
        else -> key.fold(text, ::insert)
    }

    private fun insert(s: String, c: Char): String {
        if (c.base()) {
            if (s == E) return (if (c == 'ဥ') "ဉ" else c.toString()) + "ေ"
            if (s.endsWith("င်္ေ")) return s.dropLast(1) + c + "ေ"
            if (pending(s)) return s.dropLast(4) + s.takeLast(2) + c + "ေ"
        }
        if (c == '္' && s.endsWith("ေ") && s.getOrNull(s.length - 2)?.base() == true) {
            return s.dropLast(2) + E + s[s.length - 2] + c
        }
        if (s == "ဥ" && c in "ိီ") return "ဦ"
        if (s.firstOrNull()?.base() != true) return s + c
        val out = StringBuilder(if (s == "ဥ" && c in "ျြွှဲါာ္်") "ဉ" else s)
        if (c == '်' && s.endsWith("ဩော")) return s.dropLast(3) + "ဪ"
        val sealed = 'ါ' in s || 'ာ' in s || "့်" in s || "့့" in s
        if (sealed && c !in 'ျ'..'ှ' || s.endsWith("့်") || s.endsWith("့့")) return s + c

        // Replacements cannot cross a base or a closed spelling.
        val conflicts = when (c) {
            in 'ျ'..'ှ' -> c.toString()
            'ိ', 'ီ' -> "ိီဲ်"
            'ု', 'ူ' -> "ုူ"
            'ဲ', '်' -> "ိီဲံ်"
            'ံ' -> "ဲံ်"
            else -> ""
        }
        for (i in out.lastIndex downTo 0) {
            if (out[i] !in MARKS) break
            if (out[i] in conflicts) out.deleteCharAt(i)
        }
        val follows = when (c) {
            'ျ' -> "ြွှေိီုူဲံ့ါာ"
            'ြ' -> "ွှေိီုူဲံ့ါာ"
            'ွ' -> "ှေိီုူဲံ့ါာ"
            'ှ' -> "ေိီုူဲံ့ါာ်"
            'ိ', 'ီ' -> "ုူံ့"
            'ု', 'ူ' -> "ဲံ့"
            'ဲ', 'ံ' -> "့"
            '့' -> "်"
            '်' -> "ျြွေုူ"
            else -> ""
        }
        var i = out.length
        while (i > 0 && out[i - 1] in follows) i--
        when {
            i > 0 && out[i - 1] == 'စ' && c == 'ျ' -> out[i - 1] = 'ဈ'
            i > 0 && out[i - 1] == 'သ' && c == 'ြ' -> out[i - 1] = 'ဩ'
            else -> out.insert(i, c)
        }
        return out.toString()
    }
}
