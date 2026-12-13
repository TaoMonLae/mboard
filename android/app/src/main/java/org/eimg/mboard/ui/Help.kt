package org.eimg.mboard.ui

import android.app.Activity
import android.app.AlertDialog
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.ListView
import android.widget.TextView
import java.util.concurrent.Executors

class Help : Activity() {
    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        page("Tips and privacy") {
            title("မြန်မာ • Burmese")
            note("ေ + က + ျ + ာ + ့  →  ကျော့\nက + ္ + က  →  က္က\nHold ် for stacking and ုံ for kinzi. Hold a little longer and slide to choose another alternate.")
            title("Moving and editing")
            note("Swipe Space to change languages. Hold, then drag it horizontally to move. Double tap Space after a word for a full stop. Tap Shift twice to lock English capitals.")
            note("Tap a suggestion to use it or choose the quoted spelling to keep your text. Type ၃×4= for an offline answer. Undo appears only after the editor confirms a change.")
            title("Your data")
            note("MBoard has no internet permission. No ads, analytics or keystroke logs. Passwords, numeric and private fields use literal keys. In ordinary text the keyboard reads nearby text to compose and suggest.")
            note("Personal learning is optional and off initially. Review and remove words and shortcuts in Keyboard preferences. Turn off or clear recent emoji in Keyboard preferences. The photo background is stored as a reduced copy. Remove it in Themes. App data is excluded from backups.")
            title("Voice notes and dictation")
            note("Allow the microphone in MSpeech Lite. To dictate in the keyboard, also enable Keyboard microphone. Android may mute other apps or block recording during calls. Stop to review a phrase. Tap Insert only when ready.")
            note("Freococo works offline. The microphone closes before recognition. Audio is never saved. Only explicitly saved text enters MSpeech Lite history. Copy and Share send the selected text outside MBoard.")
            title("Translation")
            note("Import the optional English ↔ Burmese model in Translation. To translate a draft, place the cursor at the end, tap the globe or Keyboard tools and review the result. Replace or Add below only if it looks right.")
            note("Translate clipboard reads plain text only when tapped. The model may echo words or change meaning. Check important translations with a speaker. Save a translation with a voice note to keep it after model removal.")
            title("Open-source licenses")
            note("MBoard " + packageManager.getPackageInfo(packageName, 0).versionName)
            assets.list("licenses").orEmpty().sorted().forEach { file ->
                item(action(file.substringBeforeLast('.').replace('-', ' ')) {
                    openNotice(file)
                })
            }
        }
    }

    // Some runtime notices span thousands of lines. Lay out only the visible paragraphs.
    private fun openNotice(file: String) {
        val list = ListView(this).apply {
            divider = null
            setPadding(dp(20), dp(12), dp(20), dp(12))
            clipToPadding = false
        }
        val window = AlertDialog.Builder(this).setTitle(file.substringBeforeLast('.'))
            .setView(list).setPositiveButton("Close", null).show()
        reader.execute {
            val pages = runCatching {
                assets.open("licenses/$file").bufferedReader().useLines { lines ->
                    lines.chunked(14).map { it.joinToString("\n") }.toList()
                }
            }.getOrElse { listOf("Could not open this notice.") }
            runOnUiThread {
                if (isFinishing || isDestroyed || !window.isShowing) return@runOnUiThread
                list.adapter = object : BaseAdapter() {
                    override fun getCount() = pages.size
                    override fun getItem(position: Int) = pages[position]
                    override fun getItemId(position: Int) = position.toLong()
                    override fun areAllItemsEnabled() = false
                    override fun isEnabled(position: Int) = false
                    override fun getView(position: Int, recycled: View?, parent: ViewGroup): View =
                        (recycled as? TextView ?: label("", 13f)).apply { text = getItem(position) }
                }
            }
        }
    }

    companion object { private val reader = Executors.newSingleThreadExecutor() }
}
