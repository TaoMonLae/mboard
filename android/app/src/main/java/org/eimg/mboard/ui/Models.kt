package org.eimg.mboard.ui

import android.app.AlertDialog
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.widget.*
import org.eimg.mboard.R
import org.eimg.mboard.translation.ModelPack
import org.eimg.mboard.translation.ModelStatus
import org.eimg.mboard.translation.Offline

class Models : MBoardActivity() {
    private lateinit var summary: TextView
    private lateinit var statusText: TextView
    private lateinit var actionArea: LinearLayout
    private lateinit var meter: ProgressBar
    private val listener: (ModelStatus) -> Unit = { show(it) }
    private var last: ModelStatus? = null

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        page("Translation") {
            item(column().apply {
                background = tile(colors.soft, 24)
                setPadding(dp(20), dp(18), dp(20), dp(18))
                item(label("English ↔ မြန်မာ", 23f, colors.ink, true), 0)
                item(label("Freococo 210M Pro  ·  424 MB", 15f, colors.muted), 4)
            })
            val card = column().apply {
                background = tile(colors.card)
                setPadding(dp(16), dp(14), dp(16), dp(16))
                summary = label("", 18f, colors.ink, true)
                item(summary, 0)
                meter = ProgressBar(context, null, android.R.attr.progressBarStyleHorizontal).apply {
                    progressTintList = android.content.res.ColorStateList.valueOf(colors.accent)
                    progressBackgroundTintList = android.content.res.ColorStateList.valueOf(colors.soft)
                }
                item(meter, 10)
                statusText = label("", 15f, colors.muted).apply {
                    accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
                }
                item(statusText)
                actionArea = column()
                item(actionArea)
            }
            item(card, 14)
            group {
                item(settingRow(Help.TRANSLATION, icon = R.drawable.ic_help, kind = RowKind.PAGE) {
                    startActivity(Intent(context, Help::class.java).putExtra(Help.GUIDE, Help.TRANSLATION))
                }, 0)
            }
        }
    }

    private fun individualFiles() {
        val parts = ModelPack.RELEASE
        val imports = parts.map { part ->
            val verb = if (part.name in last?.staged.orEmpty()) "Replace staged" else "Import"
            "$verb ${part.name}"
        }
        val links = parts.map { "Get ${it.name}  ↗" }
        AlertDialog.Builder(this).setTitle("Individual model files")
            .setItems((imports + links).toTypedArray()) { _, index ->
                if (last?.busy != null) return@setItems
                if (index < parts.size) choose(41 + index)
                else {
                    val part = parts[index - parts.size]
                    val intent = Intent(Intent.ACTION_VIEW, Uri.parse(ModelPack.URL + part.name + "?download=true"))
                    runCatching { startActivity(intent) }.onFailure {
                        Toast.makeText(this, "No browser available", Toast.LENGTH_SHORT).show()
                    }
                }
            }.setNegativeButton("Cancel", null).show()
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
            else -> ""
        }
        statusText.visibility = if (statusText.text.isEmpty()) View.GONE else View.VISIBLE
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
            item(settingRow("Individual model files…") { individualFiles() }, 0)
            if (state.hasFiles || state.ready || state.staged.isNotEmpty()) {
                item(settingRow("Remove all model files", icon = R.drawable.ic_trash) {
                    AlertDialog.Builder(this@Models).setTitle("Remove the translation model?")
                        .setMessage("သိမ်းထားသော စာများနှင့် ဘာသာပြန်ချက်များကို မဖျက်ပါ။")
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
