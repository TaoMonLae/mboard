package org.eimg.mboard.probe

import android.app.Activity
import android.os.Bundle
import android.text.InputType.*
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.*

/** Synthetic test fields. No intent payloads, files, permissions or persistence. */
class Editors : Activity() {
    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        val body = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(24, 24, 24, 40)
        }
        val result = TextView(this).apply { id = R.id.result }
        fun editor(key: Int, name: String, type: Int, flags: Int = 0) = EditText(this).apply {
            id = key
            hint = name
            isSingleLine = true
            inputType = type
            imeOptions = flags or EditorInfo.IME_ACTION_DONE
            importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO
            isSaveEnabled = false
            setOnEditorActionListener { _, action, _ ->
                if (action == EditorInfo.IME_ACTION_DONE) result.setText(R.string.done)
                true
            }
            setOnClickListener {
                requestFocus()
                post { getSystemService(InputMethodManager::class.java).showSoftInput(this, 0) }
            }
            body.addView(this)
        }
        val first = editor(R.id.prose, "Message", TYPE_CLASS_TEXT)
        editor(R.id.amount, "Number", TYPE_CLASS_NUMBER or TYPE_NUMBER_FLAG_DECIMAL or TYPE_NUMBER_FLAG_SIGNED)
        editor(R.id.email, "Email", TYPE_CLASS_TEXT or TYPE_TEXT_VARIATION_EMAIL_ADDRESS)
        editor(R.id.secret, "Password", TYPE_CLASS_TEXT or TYPE_TEXT_VARIATION_PASSWORD)
        editor(R.id.private_field, "Private", TYPE_CLASS_TEXT, EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING)
        editor(R.id.search, "Search", TYPE_CLASS_TEXT or TYPE_TEXT_FLAG_AUTO_COMPLETE or
            TYPE_TEXT_FLAG_NO_SUGGESTIONS).imeOptions = EditorInfo.IME_ACTION_SEARCH
        editor(R.id.url, "Address bar", TYPE_CLASS_TEXT or TYPE_TEXT_VARIATION_URI).imeOptions = EditorInfo.IME_ACTION_GO
        body.addView(result)
        val scroll = ScrollView(this).apply { addView(body) }
        if (android.os.Build.VERSION.SDK_INT >= 35) scroll.setOnApplyWindowInsetsListener { view, insets ->
            val bars = insets.getInsets(android.view.WindowInsets.Type.systemBars() or
                android.view.WindowInsets.Type.ime())
            view.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            insets
        }
        setContentView(scroll)
        first.requestFocus()
        first.post { first.performClick() }
    }
}
