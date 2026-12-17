package org.eimg.mboard.ui

import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.os.Handler

/** Keep only the copy time. Listen for metadata changes only while an eligible editor is visible. */
internal class QuickPaste(private val context: Context, private val main: Handler, private val redraw: () -> Unit) {
    private val clipboard by lazy { context.getSystemService(ClipboardManager::class.java) }
    private var watching = false
    private var dismissed: Long? = null
    var offer: Long? = null
        private set

    private val changed = ClipboardManager.OnPrimaryClipChangedListener {
        if (watching) {
            refresh()
            redraw()
        }
    }
    private val expire = Runnable {
        offer = null
        redraw()
    }

    fun watch(enabled: Boolean) {
        main.removeCallbacks(expire)
        offer = null
        if (watching != enabled) {
            watching = enabled
            // A managed device may deny clipboard access.
            try {
                if (enabled) clipboard.addPrimaryClipChangedListener(changed)
                else clipboard.removePrimaryClipChangedListener(changed)
            } catch (_: SecurityException) {
                watching = false
                return
            }
        }
        if (enabled) refresh()
    }

    private fun refresh() {
        main.removeCallbacks(expire)
        val now = System.currentTimeMillis()
        offer = runCatching { recentText(clipboard.primaryClipDescription, now) }.getOrNull()
            ?.takeUnless { it == dismissed }
        offer?.let { main.postDelayed(expire, LIFETIME - (now - it)) }
    }

    fun dismiss() {
        dismissed = offer ?: return
        main.removeCallbacks(expire)
        offer = null
    }

    /** Recheck the description on the actual returned clip to reject a replacement mid-tap. */
    fun take(timestamp: Long): String? {
        if (!watching || offer != timestamp) return null
        dismiss()
        return runCatching {
            if (recentText(clipboard.primaryClipDescription) != timestamp) return null
            context.explicitPaste(4096, timestamp)?.takeIf { it.isNotBlank() }
        }.getOrNull()
    }

    companion object {
        const val LIFETIME = 60_000L

        fun recentText(description: ClipDescription?, now: Long = System.currentTimeMillis(),
            lifetime: Long = LIFETIME): Long? {
            // HTML and other formatted copies can supply Item.text without advertising text/plain.
            if (description == null || !description.hasMimeType("text/*") ||
                description.hasMimeType(ClipDescription.MIMETYPE_TEXT_URILIST) ||
                description.hasMimeType(ClipDescription.MIMETYPE_TEXT_INTENT) ||
                description.extras?.getBoolean(ClipDescription.EXTRA_IS_SENSITIVE) == true) return null
            return description.timestamp.takeIf { it > 0 && now - it in 0 until lifetime }
        }
    }
}
