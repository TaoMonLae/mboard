package org.eimg.mboard.ui

import android.graphics.drawable.Drawable
import android.inputmethodservice.InputMethodService
import android.text.TextUtils
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.inputmethod.InputMethodManager
import android.widget.BaseAdapter
import android.widget.ListPopupWindow
import android.widget.ListView
import android.widget.TextView
import org.eimg.mboard.R
import org.eimg.mboard.engine.RegionalLanguage

internal data class TypingLanguage(val my: Boolean, val regional: RegionalLanguage? = null) {
    val title get() = regional?.title ?: if (my) "မြန်မာ" else "English"
    val label get() = regional?.label ?: if (my) "Burmese" else "English"

    companion object {
        val Burmese = TypingLanguage(true)
        val English = TypingLanguage(false)
    }
}

/** The globe owns the initial touch. A stationary lift leaves the list open for a tap. */
internal class LanguageMenu(private val anchor: View, private val target: TouchTarget, private val palette: Palette) {
    private val context = anchor.context
    private val manager = context.getSystemService(InputMethodManager::class.java)
    private val popup = ListPopupWindow(context)
    private class Choice(val title: String, val icon: Drawable?, val selected: Boolean = false, val pick: () -> Unit)
    private val rows = mutableListOf<Choice>()
    private var highlighted: View? = null
    private var dragged = false
    private val location = IntArray(2)

    fun show(onDismiss: () -> Unit) {
        // Build upward from the globe in cycle order, keeping Burmese within easy reach.
        addOtherKeyboards()
        val firstLayout = rows.size
        for (language in target.languages.asReversed()) {
            val current = language == target.currentLanguage
            val check = if (current) context.getDrawable(R.drawable.ic_check)?.mutate()?.apply {
                setTint(palette.accent)
            } else null
            rows += Choice(language.title, check, current) { target.switchLanguage(language) }
        }
        popup.anchorView = anchor
        popup.isModal = true
        popup.inputMethodMode = ListPopupWindow.INPUT_METHOD_NOT_NEEDED
        popup.width = minOf(context.dp(236), anchor.rootView.width)
        anchor.getLocationOnScreen(location)
        popup.horizontalOffset = maxOf((anchor.width - popup.width) / 2, context.dp(8) - location[0])
        popup.setBackgroundDrawable(context.tile(palette.card, 16))
        popup.setAdapter(object : BaseAdapter() {
            override fun getCount() = rows.size
            override fun getItem(position: Int) = rows[position]
            override fun getItemId(position: Int) = position.toLong()
            override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
                val choice = rows[position]
                val line = context.column().apply {
                    contentDescription = choice.title
                    isSelected = choice.selected
                    importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_YES
                }
                if (firstLayout > 0 && position == firstLayout) {
                    line.addView(View(context).apply { setBackgroundColor(palette.line) }, -1, context.dp(1))
                }
                val size = context.dp(22)
                line.addView(TextView(context).apply {
                    text = choice.title
                    textSize = 17f
                    setTextColor(if (choice.selected) palette.accent else palette.ink)
                    importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                    gravity = Gravity.CENTER_VERTICAL
                    maxLines = 1
                    ellipsize = TextUtils.TruncateAt.END
                    minimumHeight = context.dp(48)
                    val pad = context.dp(16)
                    setPadding(if (choice.icon == null) pad + size + pad else pad, 0, pad, 0)
                    choice.icon?.setBounds(0, 0, size, size)
                    setCompoundDrawables(choice.icon, null, null, null)
                    compoundDrawablePadding = pad
                }, -1, -2)
                return line
            }
        })
        popup.setOnItemClickListener { _, _, position, _ -> pick(position) }
        popup.setOnDismissListener(onDismiss)
        try {
            popup.show()
            popup.listView?.apply {
                divider = null
                // When the window is short, open at the layouts nearest the globe.
                isStackFromBottom = true
            }
        } catch (_: WindowManager.BadTokenException) {
            onDismiss()
        }
    }

    private fun addOtherKeyboards() {
        val service = context as? InputMethodService ?: return
        val others = try {
            // Omit voice-only services. A keyboard can manage languages without subtypes.
            manager.enabledInputMethodList.filter { ime ->
                ime.packageName != context.packageName && (ime.subtypeCount == 0 ||
                    (0 until ime.subtypeCount).any { !ime.getSubtypeAt(it).isAuxiliary })
            }
        } catch (_: RuntimeException) {
            rows += Choice("Select keyboard", context.getDrawable(R.drawable.ic_keyboard)) {
                manager.showInputMethodPicker()
            }
            return
        }
        val pm = context.packageManager
        for (ime in others) {
            val label = runCatching { ime.loadLabel(pm).toString() }.getOrDefault(ime.packageName)
            val icon = runCatching { ime.loadIcon(pm) }.getOrNull()
            rows += Choice(label, icon) {
                try {
                    service.switchInputMethod(ime.id)
                } catch (_: RuntimeException) {
                    // A keyboard can be disabled or disappear while the menu is open.
                    manager.showInputMethodPicker()
                }
            }
        }
    }

    private fun pick(index: Int) {
        if (!popup.isShowing) return
        dismiss()
        rows[index].pick()
    }

    private fun position(list: ListView, event: MotionEvent): Int {
        // During the entrance animation a row can briefly overlap the held globe.
        if (event.y >= 0 && event.y < anchor.height) return ListView.INVALID_POSITION
        list.getLocationOnScreen(location)
        val x = (event.rawX - location[0]).toInt()
        val y = (event.rawY - location[1]).toInt()
        // A small overshoot on a long upward slide should still land on the top row.
        // Use the full visible width and exclude the list's own edge padding.
        if (x !in 0 until list.width || list.childCount == 0) return ListView.INVALID_POSITION
        val top = list.getChildAt(0).top.coerceAtLeast(0)
        if (dragged && y < top && y >= top - context.dp(16)) return list.firstVisiblePosition
        return list.pointToPosition(x, y)
    }

    fun track(event: MotionEvent) {
        val list = popup.listView ?: return
        val index = position(list, event)
        val row = list.getChildAt(index - list.firstVisiblePosition)
        if (highlighted === row) return
        highlighted?.background = null
        highlighted = row
        if (row != null) {
            dragged = true
            row.background = context.tile(palette.soft, 12)
        }
    }

    fun release(event: MotionEvent) {
        val list = popup.listView ?: return
        val index = position(list, event)
        if (index >= 0) pick(index) else if (dragged) dismiss()
    }

    fun dismiss() = popup.dismiss()
}
