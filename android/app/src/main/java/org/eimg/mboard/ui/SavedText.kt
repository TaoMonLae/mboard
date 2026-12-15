package org.eimg.mboard.ui

import android.annotation.SuppressLint
import android.app.AlertDialog
import android.content.Context
import android.os.Bundle
import android.text.InputFilter
import android.text.TextUtils
import android.view.View
import android.util.AtomicFile
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Toast
import org.eimg.mboard.engine.VerifiedEdits
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

internal data class Snippet(val text: String, val title: String = "", val pinned: Boolean = false,
    val id: String = UUID.randomUUID().toString()) {
    val valid get() = text.isNotBlank() && text.length <= 4096 && title.length <= 80 &&
        '\u0000' !in text && '\u0000' !in title
    val caption get() = (if (pinned) "★ " else "") + title.ifBlank { text.take(96) }
}

// Both clients run in the app process. Reject stale edits instead of overwriting newer entries.
internal class SavedText(context: Context) {
    private val file = AtomicFile(File(context.noBackupFilesDir, "saved-text.json"))
    companion object { const val LIMIT = 128 }

    private fun valid(items: List<Snippet>) = items.size <= LIMIT && items.all { it.valid } &&
        items.map { it.id }.distinct().size == items.size

    fun load(): List<Snippet>? = synchronized(SavedText::class.java) {
        runCatching {
            if (!file.baseFile.exists()) return emptyList()
            val data = JSONArray(file.readFully().decodeToString())
            require(data.length() <= LIMIT)
            List(data.length()) { index ->
                val item = data.getJSONObject(index)
                Snippet(item.getString("text"), item.getString("title"), item.getBoolean("pinned"),
                    item.getString("id"))
            }.also { require(valid(it)) }
        }.getOrNull()
    }

    fun save(before: List<Snippet>, next: List<Snippet>): Boolean = synchronized(SavedText::class.java) {
        if (!valid(next) || before != load()) return false
        runCatching {
            val data = JSONArray()
            next.sortedByDescending { it.pinned }.forEach {
                data.put(JSONObject().put("id", it.id).put("text", it.text)
                    .put("title", it.title).put("pinned", it.pinned))
            }
            val out = file.startWrite()
            try {
                out.write(data.toString().encodeToByteArray())
                file.finishWrite(out)
            } catch (e: Exception) {
                file.failWrite(out)
                throw e
            }
        }.isSuccess
    }
}

@SuppressLint("ViewConstructor")
internal class SavedTextTray(context: Context, private val edits: VerifiedEdits, private val current: () -> Boolean,
    close: () -> Unit) : Tray(context, "Saved Text", close) {
    private val undo = context.action("Undo") {
        if (current() && edits.canUndo) {
            edits.undo()
            refreshTitle()
        }
    }.apply {
        contentDescription = "Undo saved text"
        setPadding(context.dp(14), 0, context.dp(14), 0)
        visibility = View.GONE
    }

    init { header.addView(undo, 0, LinearLayout.LayoutParams(context.dp(96), context.dp(40))) }

    fun insert(text: String): Boolean {
        val sent = current() && edits.insertExplicitText(text, current)
        refreshTitle()
        return sent
    }

    fun selectionChanged(start: Int, end: Int) {
        if (edits.canUndo && (start != end || end != edits.undoPosition)) {
            edits.forget()
            refreshTitle()
        }
    }

    fun refreshTitle(review: Boolean = false) {
        val showUndo = !review && edits.canUndo
        heading.visibility = if (showUndo) View.INVISIBLE else View.VISIBLE
        undo.visibility = if (showUndo) View.VISIBLE else View.GONE
    }
}

internal fun Context.savedTextPanel(tray: SavedTextTray, live: () -> Boolean,
    manage: (String?) -> Unit) {
    val store = SavedText(this)
    fun error(message: String) = Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
    fun show() {
        tray.refreshTitle()
        tray.body.removeAllViews()
        tray.buttons.removeAllViews()
        val items = store.load() ?: return tray.message("Couldn’t open Saved Text.")
        fun save(next: List<Snippet>) {
            if (!live()) return
            if (!store.save(items, next)) return error("Couldn’t save. Reopen Saved Text and try again.")
            show()
        }
        fun preview(item: Snippet, adding: Boolean) {
            tray.refreshTitle(review = true)
            tray.message(item.text)
            tray.scroll.scrollTo(0, 0)
            tray.buttons.removeAllViews()
            tray.button("Back") { show() }
            if (adding) {
                tray.button("Save", true) { save(items + item) }
            } else {
                tray.button("Edit") { if (live()) manage(item.id) }
                tray.button(if (item.pinned) "Unpin" else "Pin", true) {
                    save(items.map { if (it == item) item.copy(pinned = !item.pinned) else it })
                }
            }
        }
        if (items.isEmpty()) {
            tray.message("စာတိုများကို မှတ်သားထားရန်အတွက် Paste လုပ်ပါ၊ သို့မဟုတ် Manage ကို နှိပ်ပြီး စီမံပါ။")
        } else {
            tray.body.item(label("Tap to insert. Hold to preview.", 13f, colors.muted), 0)
        }
        items.chunked(2).forEach { pair ->
            tray.body.item(row().apply {
                pair.forEach { item ->
                    weighted(label(item.caption, 16f).apply {
                        maxLines = 2
                        ellipsize = TextUtils.TruncateAt.END
                        setPadding(dp(12), dp(6), dp(12), dp(6))
                        gravity = android.view.Gravity.CENTER_VERTICAL
                        background = ripple(colors.card, 12)
                        setOnClickListener {
                            if (live() && (store.load()?.contains(item) != true || !tray.insert(item.text)))
                                error("Couldn’t insert. Reopen Saved Text.")
                        }
                        setOnLongClickListener {
                            if (live()) preview(item, false)
                            true
                        }
                    }, gap = if (childCount == 0) 0 else 6, height = dp(68))
                }
            }, 5)
        }
        tray.button("Manage") { if (live()) manage(null) }
        tray.button("Paste to save", true) {
            if (!live()) return@button
            if (items.size >= SavedText.LIMIT) return@button error("Remove an item first (128 limit).")
            val text = explicitPaste(4096)
            if (text.isNullOrBlank()) error("Copy one plain text item up to 4096 characters.")
            else preview(Snippet(text), true)
        }
    }
    show()
}

class SavedTextActivity : MBoardActivity() {
    private val store by lazy { SavedText(this) }
    private lateinit var entries: LinearLayout
    private var items = emptyList<Snippet>()

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        page("Saved Text") {
            note("သိမ်းထားသောစာများ · On this device only. Avoid passwords or codes. Tap an item to edit. Hold a card on the keyboard to preview.")
            item(action("Add text", true) { edit(null) })
            entries = column()
            item(entries)
        }
    }

    override fun onResume() {
        super.onResume()
        refresh()
        val id = intent.getStringExtra("edit") ?: return
        intent.removeExtra("edit")
        items.find { it.id == id }?.let { edit(it) }
    }

    private fun refresh() {
        entries.removeAllViews()
        items = store.load() ?: return entries.note("Couldn’t open Saved Text.")
        items.forEach { item ->
            entries.item(settingRow(item.caption, if (item.title.isEmpty()) null else item.text.take(96),
                kind = RowKind.PAGE) { edit(item) }.apply {
                maxLines = 3
                ellipsize = TextUtils.TruncateAt.END
                background = ripple(colors.card, 14)
            })
        }
    }

    private fun edit(original: Snippet?) {
        val before = items
        val fields = column().apply { setPadding(dp(16), 0, dp(16), dp(12)) }
        fun field(prompt: String, limit: Int) = reviewField(prompt, limit).apply {
            imeOptions = imeOptions or EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING
            // An IME can paste via commitText, bypassing the context menu.
            // Reject the whole edit instead of silently saving a partial reply.
            filters = arrayOf(InputFilter { _, start, end, dest, from, to ->
                val remaining = limit - (dest.length - (to - from))
                if (end - start <= remaining) null else {
                    Toast.makeText(context, "Too long. Limit is $limit characters.", Toast.LENGTH_SHORT).show()
                    dest.subSequence(from, to)
                }
            })
        }
        val title = field("Title (optional)", 80).apply {
            isSingleLine = true
            minLines = 1
            setText(original?.title)
        }
        val text = field("Type or paste text", 4096).apply {
            setText(original?.text)
        }
        fields.item(title)
        fields.item(text)
        var pinned = original?.pinned == true
        fields.item(settingSwitch("Pin to top", pinned) { pinned = it })
        val dialog = AlertDialog.Builder(this).setTitle(if (original == null) "Add text" else "Edit text")
            .setView(ScrollView(this).apply { addView(fields) })
            .setNegativeButton("Cancel", null).setPositiveButton("Save", null).create()
        fun save(next: List<Snippet>) {
            if (store.save(before, next)) {
                dialog.dismiss()
                refresh()
            } else text.error = "Couldn’t save. Reopen Saved Text and try again."
        }
        var position = before.indexOf(original)
        if (original != null) {
            if (before.size > 1) {
                fields.item(settingRow("Position", (position + 1).toString(), kind = RowKind.CHOICE) { row ->
                    val positions = Array(before.size) { (it + 1).toString() }
                    AlertDialog.Builder(this).setTitle("Position (pinned items first)")
                        .setSingleChoiceItems(positions, position) { picker, index ->
                            position = index
                            (row as android.widget.Button).text = settingText("Position", positions[index])
                            picker.dismiss()
                        }.show()
                })
            }
            fields.item(action("Delete") {
                AlertDialog.Builder(this).setTitle("Delete saved text?").setNegativeButton("Cancel", null)
                    .setPositiveButton("Delete") { _, _ -> save(before - original) }.show()
            })
        }
        dialog.window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        dialog.show()
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            val updated = (original ?: Snippet("")).copy(text = text.text.toString(),
                title = title.text.toString(), pinned = pinned)
            when {
                original == null && before.size >= SavedText.LIMIT -> text.error = "Remove an item first (128 limit)."
                !updated.valid -> text.error = "Enter text"
                original == null -> save(before + updated)
                else -> save(before.toMutableList().apply {
                    remove(original)
                    add(position, updated)
                })
            }
        }
    }
}
