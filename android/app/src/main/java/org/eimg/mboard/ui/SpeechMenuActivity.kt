package org.eimg.mboard.ui

import android.app.AlertDialog
import android.content.Intent
import android.os.Bundle
import android.view.WindowManager
import org.eimg.mboard.R
import org.eimg.mboard.speech.RecordingRetention

/** Keep child settings on the normal activity back stack. Only the recorder modifies notes. */
class SpeechMenuActivity : MBoardActivity() {
    internal companion object {
        const val READER = "reader"
        const val HAS_HISTORY = "hasHistory"
        const val HAS_CONTINUOUS = "hasContinuous"
        const val CONTINUOUS_ONLY = "continuousOnly"

        const val SHOW_CONTINUOUS = RESULT_FIRST_USER
        const val SHOW_ALL = RESULT_FIRST_USER + 1
        const val CLEAR_NOTES = RESULT_FIRST_USER + 2
        const val DELETE_AUDIO = RESULT_FIRST_USER + 3
    }

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        val reading = intent.getBooleanExtra(READER, false)
        val filtered = intent.getBooleanExtra(CONTINUOUS_ONLY, false)
        page("Menu") {
            group("Library") {
                item(settingRow("Saved Audio", icon = R.drawable.ic_wave, kind = RowKind.PAGE) {
                    startActivity(Intent(this@SpeechMenuActivity, SavedAudioActivity::class.java))
                }, 0)
                if (!reading && intent.getBooleanExtra(HAS_CONTINUOUS, false)) {
                    item(settingRow("Continuous Notes Only", icon = R.drawable.ic_infinity) {
                        complete(if (filtered) SHOW_ALL else SHOW_CONTINUOUS)
                    }.apply {
                        setTextColor(colors.ink)
                        isSelected = filtered
                        if (filtered) {
                            val check = context.getDrawable(R.drawable.ic_check)?.mutate()?.apply { setTint(colors.accent) }
                            setCompoundDrawablesRelativeWithIntrinsicBounds(compoundDrawablesRelative[0], null, check, null)
                        }
                    }, 0)
                }
            }
            group(if (reading) "Read Aloud" else "Speech & Translation") {
                item(settingRow("Manage Voices", icon = R.drawable.ic_read_aloud, kind = RowKind.PAGE) {
                    startActivity(Intent(this@SpeechMenuActivity, ReadingVoicesActivity::class.java))
                }, 0)
                if (!reading) item(settingRow("Translation", icon = R.drawable.ic_translate, kind = RowKind.PAGE) {
                    startActivity(Intent(this@SpeechMenuActivity, Models::class.java))
                }, 0)
            }
            if (!reading) group("Data & Storage") {
                item(settingRow("Original Recordings", icon = R.drawable.ic_wave, kind = RowKind.CHOICE) {
                    recordingSettings { complete(DELETE_AUDIO) }
                }, 0)
                item(settingRow("Clear History…", icon = R.drawable.ic_trash) {
                    confirmNoteDeletion(all = true) { complete(CLEAR_NOTES) }
                }.apply {
                    isEnabled = intent.getBooleanExtra(HAS_HISTORY, false)
                    val tint = if (!isEnabled) colors.muted else if (night) 0xffffb4ab.toInt() else 0xffba1a1a.toInt()
                    setTextColor(tint)
                    compoundDrawablesRelative[0]?.setTint(tint)
                    if (!isEnabled) alpha = .5f
                }, 0)
            }
            group {
                guideRow(Help.ABOUT_MSPEECH, R.drawable.ic_wave)
                item(settingRow("Help & Info", icon = R.drawable.ic_help, kind = RowKind.PAGE) {
                    startActivity(Intent(this@SpeechMenuActivity, Help::class.java))
                }, 0)
            }
        }
    }

    private fun complete(action: Int) {
        setResult(action)
        finish()
    }
}

internal fun MBoardActivity.recordingSettings(deleteAll: () -> Unit) {
    val choices = RecordingRetention.entries
    AlertDialog.Builder(this).setTitle("Original Recordings")
        .setSingleChoiceItems(choices.map { it.title }.toTypedArray(), RecordingRetention.selected(this).ordinal) { _, index ->
            choices[index].save(this)
        }.setPositiveButton("Done", null)
        .setNeutralButton("Delete All Recordings…") { _, _ -> confirmAudioDeletion(all = true, deleteAll) }
        .setView(label("For new notes only. Audio stays on this device, outside backups. Existing recordings keep their original expiration dates.", 14f, colors.muted).apply {
            setPadding(dp(24), dp(12), dp(24), dp(8))
        }).show()
}

internal fun MBoardActivity.confirmAudioDeletion(all: Boolean, delete: () -> Unit) {
    AlertDialog.Builder(this).setTitle(if (all) "Delete all recordings?" else "Delete this recording?")
        .setMessage("Audio will be permanently deleted. Text and translations will stay.")
        .setNegativeButton("Cancel", null)
        .setPositiveButton("Delete") { _, _ -> delete() }.show()
}

internal fun MBoardActivity.confirmNoteDeletion(all: Boolean, delete: () -> Unit) {
    AlertDialog.Builder(this).setTitle(if (all) "Delete all saved notes?" else "Delete this note?")
        .setMessage("ဖျက်ပြီးပါက ပြန်ယူ၍ မရပါ။ သိမ်းထားသော ဘာသာပြန်ချက်များနှင့် မူရင်းအသံများကိုလည်း ဖျက်ပါမည်။")
        .setNegativeButton("Cancel", null)
        .setPositiveButton("Delete") { _, _ -> delete() }.show()
}
