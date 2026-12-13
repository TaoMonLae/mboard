package org.eimg.mboard

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.ComponentName
import android.content.Intent
import android.graphics.Rect
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.inputmethod.InputMethodManager
import android.widget.*
import org.eimg.mboard.speech.canRecord
import org.eimg.mboard.ui.*

class Practice : Activity() {
    lateinit var field: EditText
        private set
    companion object {
        internal const val MICROPHONE = "org.eimg.mboard.KEYBOARD_MICROPHONE"
        private const val REQUEST_AUDIO = 31
    }

    private val prefs by lazy { Prefs(this) }
    private lateinit var setup: LinearLayout
    private lateinit var microphone: Switch
    private lateinit var allowMicrophone: Button
    private lateinit var theme: Button
    private var syncing = false
    private val imm by lazy { getSystemService(InputMethodManager::class.java) }
    private var expanded = false
    private var status = -1

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        tabPage(false, ::openSpeechTab) {
            brandHeader(false) {
                addView(iconButton(R.drawable.ic_gear, "Keyboard preferences") {
                    open(Preferences::class.java)
                }, dp(48), dp(48))
            }
            setup = column()
            item(setup, 16)
            field = EditText(context).apply {
                setHint(R.string.hint)
                inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
                isSaveEnabled = false
                importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO
                gravity = Gravity.TOP or Gravity.START
                minLines = if (resources.configuration.screenHeightDp >= 740) 4 else 3
                setTextColor(colors.ink)
                setHintTextColor(colors.muted)
                textSize = 16f
                setLineSpacing(dp(4).toFloat(), 1f)
                setPadding(dp(16), dp(12), dp(16), dp(12))
                fun border(focus: Boolean) = tile(colors.card, 18).apply {
                    setStroke(dp(if (focus) 2 else 1), if (focus) this@Practice.colors.accent else this@Practice.colors.line)
                }
                background = border(false)
                setOnFocusChangeListener { _, focus -> background = border(focus) }
            }
            item(row().apply {
                weighted(label("စာရိုက်စမ်းရန်", 16f, colors.ink, true))
                addView(action("Clear") { field.text.clear() }.apply {
                    textSize = 14f
                    background = ripple(0, 10)
                    contentDescription = "Clear practice text"
                    minimumHeight = dp(48)
                    setPadding(dp(10), 0, dp(10), 0)
                })
            }, 8)
            item(field, 0)
            microphone = settingSwitch(getString(R.string.mic_toggle), prefs.keyboardDictation) { enabled ->
                if (!syncing) {
                    prefs.keyboardDictation = enabled
                    syncMicrophone()
                    if (enabled && !canRecord()) requestMicrophone()
                }
            }
            allowMicrophone = settingRow(getString(R.string.mic_allow), icon = R.drawable.ic_mic) {
                requestMicrophone()
            }
            group {
                item(microphone, 0)
                item(allowMicrophone, 0)
            }
            group {
                item(settingRow("Translation", icon = R.drawable.ic_translate, kind = RowKind.PAGE) {
                    open(Models::class.java)
                }, 0)
                theme = settingRow("Themes", icon = R.drawable.ic_brush, kind = RowKind.PAGE) {
                    open(Themes::class.java)
                }
                item(theme, 0)
                item(settingRow("Help & Info", icon = R.drawable.ic_help, kind = RowKind.PAGE) {
                    open(Help::class.java)
                }, 0)
            }
        }
        if (intent.action == MICROPHONE) showMicrophone()
        if (state == null && intent.action == Intent.ACTION_MAIN && prefs.flag(SPEECH_TAB)) {
            openSpeechTab()
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.action == MICROPHONE) showMicrophone()
    }

    private fun showMicrophone() {
        field.clearFocus()
        microphone.post {
            val group = microphone.parent as View
            group.requestRectangleOnScreen(Rect(0, 0, group.width, group.height), true)
        }
    }

    private fun syncMicrophone() {
        syncing = true
        microphone.isChecked = prefs.keyboardDictation
        syncing = false
        allowMicrophone.visibility = if (microphone.isChecked && !canRecord()) View.VISIBLE else View.GONE
    }

    private fun requestMicrophone() {
        if (!prefs.keyboardDictation || canRecord()) return
        requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), REQUEST_AUDIO)
    }

    override fun onRequestPermissionsResult(code: Int, permissions: Array<out String>, results: IntArray) {
        super.onRequestPermissionsResult(code, permissions, results)
        if (code != REQUEST_AUDIO) return
        syncMicrophone()
        if (prefs.keyboardDictation && !canRecord() && results.isNotEmpty()) {
            AlertDialog.Builder(this)
                .setTitle("မိုက်ခရိုဖုန်း အသုံးပြုခွင့် လိုအပ်ပါသည်")
                .setMessage("Settings တွင် MBoard → Permissions → Microphone ကို ဖွင့်ပါ။")
                .setPositiveButton("Settings") { _, _ ->
                    startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
                }.setNegativeButton("ပိတ်ရန်", null).show()
        }
    }

    override fun onResume() {
        super.onResume()
        syncMicrophone()
        theme.text = settingText("Themes", BoardStyle.names[prefs.theme])
        status = -1
        refresh()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus && ::setup.isInitialized) refresh()
    }

    private fun refresh() {
        val component = ComponentName(this, Keyboard::class.java)
        val selected = if (Build.VERSION.SDK_INT >= 34) imm.currentInputMethodInfo?.component == component
            else Settings.Secure.getString(contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD) ==
                component.flattenToShortString()
        val enabled = imm.enabledInputMethodList.any { it.component == component }
        val step = if (selected) 2 else if (enabled) 1 else 0
        if (step == status) return
        status = step
        setup.removeAllViews()
        setup.background = tile(colors.card, 20)
        setup.setPadding(dp(16), dp(14), dp(16), dp(16))
        with(setup) {
            if (selected && !expanded) {
                item(action("✓   MBoard selected  ·  Manage") {
                    expanded = true
                    status = -1
                    refresh()
                }, 0)
                return
            }
            item(label(if (selected) "ကီးဘုတ် အသင့်ဖြစ်ပါပြီ" else "Keyboard ထည့်ရန်",
                19f, colors.ink, true), 0)
            note(if (!enabled) "Android Settings တွင် MBoard ကို ဖွင့်ပြီး ဒီနေရာသို့ ပြန်လာပါ။"
                else "ကီးဘုတ်စာရင်းထဲမှ MBoard ကို ရွေးပါ။")
            item(action(if (enabled) "✓   Enabled in Settings" else "1    Enable MBoard", !enabled) {
                runCatching { startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS)) }.onFailure {
                    android.widget.Toast.makeText(this@Practice,
                        "Android Settings တွင် On-screen keyboard ကို ရှာပါ။",
                        android.widget.Toast.LENGTH_LONG).show()
                }
            }, 14)
            item(action(if (selected) "✓   MBoard selected" else "2    Choose keyboard", enabled) {
                imm.showInputMethodPicker()
            })
        }
    }

    private fun open(type: Class<out Activity>) = startActivity(Intent(this, type))
}
