package org.eimg.mboard.ui

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.widget.*
import org.eimg.mboard.translation.ModelPack
import org.eimg.mboard.translation.ModelStatus
import org.eimg.mboard.translation.Offline

class Models : Activity() {
    private lateinit var summary: TextView
    private lateinit var statusText: TextView
    private lateinit var actionArea: LinearLayout
    private lateinit var meter: ProgressBar
    private val listener: (ModelStatus) -> Unit = { show(it) }
    private var last: ModelStatus? = null

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        page("Translation model") {
            title("English ↔ မြန်မာ")
            note("Freococo MyanmarTranslator 210M Pro  ·  424 MB")
            val card = column().apply {
                background = tile(colors.card)
                setPadding(dp(16), dp(14), dp(16), dp(16))
                summary = label("", 18f, colors.ink, true)
                item(summary, 0)
                meter = ProgressBar(context, null, android.R.attr.progressBarStyleHorizontal)
                item(meter, 10)
                statusText = label("", 15f, colors.muted).apply {
                    accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
                }
                item(statusText)
                actionArea = column()
                item(actionArea)
            }
            item(card, 14)
            title("Local installation")
            note("Choose MBoard-English-Myanmar.zip from Files, or import both originals below. Allow about 425 MB of free space in addition to your downloaded files.")
            note("MBoard verifies file sizes and SHA-256 checksums. Only a complete verified pair replaces an installed model. The keyboard and voice notes use the same private copy.")
            title("Get files in your browser")
            note("These links open the model publisher on Hugging Face. Your browser handles the download. MBoard sends no drafts or notes.")
            for (part in ModelPack.RELEASE) {
                item(action("Open ${part.name}  ↗") {
                    val intent = Intent(Intent.ACTION_VIEW, Uri.parse(ModelPack.URL + part.name + "?download=true"))
                    runCatching { startActivity(intent) }.onFailure {
                        Toast.makeText(context, "No browser available", Toast.LENGTH_SHORT).show()
                    }
                })
            }
            note("Revision  " + ModelPack.REVISION.take(12) + "  ·  Apache 2.0")
        }
    }

    override fun onStart() {
        super.onStart()
        Offline.observe(this, listener)
    }
    override fun onStop() {
        Offline.forget(listener)
        super.onStop()
    }

    private fun show(state: ModelStatus) {
        val old = last
        last = state
        summary.text = when {
            state.busy != null -> "${state.busy}  ·  ${state.percent}%"
            state.staged.size == ModelPack.RELEASE.size -> "Finish checking both files"
            state.ready -> "Installed on this device"
            state.staged.isNotEmpty() -> "One more file needed"
            else -> "Model not installed"
        }
        meter.visibility = if (state.busy == null) View.GONE else View.VISIBLE
        meter.progress = state.percent
        statusText.text = when {
            state.busy != null -> "${state.bytes / 1_000_000} of 424 MB checked"
            state.message != null -> state.message
            state.ready -> "Available to the keyboard, translator and voice notes."
            else -> "Translation is optional. Typing and dictation work without this model."
        }
        if (old != null && state.busy == old.busy && state.ready == old.ready && old.staged == state.staged && old.hasFiles == state.hasFiles) return
        with(actionArea) {
            removeAllViews()
            if (state.busy != null) {
                if (state.busy != "Removing") item(action("Cancel") { Offline.cancel() })
                return
            }
            if (state.staged.size == ModelPack.RELEASE.size) {
                item(action("Verify and finish import", true) { Offline.resume(context) })
            }
            if (state.ready) item(action("Verify model", true) { Offline.verify(context) })
            item(action("Import model ZIP", !state.ready) { choose(40) })
            ModelPack.RELEASE.forEachIndexed { index, part ->
                val verb = if (part.name in state.staged) "Replace staged" else "Import"
                item(action("$verb ${part.name}") { choose(41 + index) })
            }
            if (state.hasFiles || state.ready || state.staged.isNotEmpty()) {
                item(action("Remove all model files") {
                    AlertDialog.Builder(this@Models).setTitle("Remove the translation model?")
                        .setMessage("Saved notes and their translations will stay on your device.")
                        .setNegativeButton("Cancel", null)
                        .setPositiveButton("Remove") { _, _ -> Offline.remove(context) }.show()
                })
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun choose(code: Int) {
        val picker = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            type = "*/*"
            addCategory(Intent.CATEGORY_OPENABLE)
            putExtra(Intent.EXTRA_LOCAL_ONLY, true)
        }
        runCatching { startActivityForResult(picker, code) }.onFailure {
            Toast.makeText(this, "Files is unavailable", Toast.LENGTH_SHORT).show()
        }
    }

    @Deprecated("Platform file picker")
    override fun onActivityResult(code: Int, result: Int, data: Intent?) {
        super.onActivityResult(code, result, data)
        if (result != RESULT_OK || code !in 40..42) return
        val uri = data?.data ?: return
        Offline.import(this, uri, ModelPack.RELEASE.getOrNull(code - 41))
    }
}
