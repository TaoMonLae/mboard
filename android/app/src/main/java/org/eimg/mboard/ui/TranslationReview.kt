package org.eimg.mboard.ui

import android.content.Context
import android.graphics.Typeface
import android.view.View
import org.eimg.mboard.engine.Window
import org.eimg.mboard.translation.*

internal fun interface Translator {
    fun request(context: Context, text: String, my: Boolean, report: (Status) -> Unit): TranslationJob
}

/** A transient result owned by one IME panel and one exact cursor snapshot. */
internal class TranslationReview(
    private val panel: Tray, private val at: Window, private val source: String,
    private val clipboard: Boolean, private val setup: () -> Unit,
    private val apply: (Window, Int, String) -> Unit,
    private val translator: Translator = Translator(Offline::translate),
    private val progress: ((String?) -> Unit)? = null
) {
    private var generation = 0
    private var job: TranslationJob? = null
    private var my = Passage.toBurmese(source)
    private val ctx get() = panel.context

    fun dispose() {
        generation++
        job?.cancel()
        job = null
    }

    private fun pending(message: String) {
        if (progress != null) progress.invoke(message) else panel.message(message)
    }

    fun begin() {
        dispose()
        val token = generation
        panel.heading.text = direction(my)
        panel.buttons.removeAllViews()
        pending("Preparing translation…")
        job = translator.request(ctx, source, my) { result ->
            if (token != generation) return@request
            when (result) {
                is Status.Reading -> pending(result.message)
                is Status.Failure -> {
                    progress?.invoke(null)
                    panel.message(result.message)
                    if (result.setup) panel.button("Model setup", true) {
                        if (token == generation) setup()
                    } else panel.button("Try again", true) { if (token == generation) begin() }
                }
                is Status.Result -> show(result.review, token)
            }
        }
    }

    private fun show(result: Translation, token: Int) {
        progress?.invoke(null)
        val body = panel.body
        body.removeAllViews()
        body.item(ctx.label(result.text, 20f).apply {
            accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
        }, 0)
        body.note(result.explanation())
        body.item(ctx.row().apply {
            weighted(ctx.action("Switch direction") {
                if (token == generation) {
                    my = !my
                    begin()
                }
            }, 1.7f)
            weighted(ctx.action("Copy") { if (token == generation) ctx.copyPrivate(result.text) }, gap = 8)
        })
        body.item(ctx.label(if (clipboard) "Clipboard" else "Original draft", 14f, ctx.colors.muted)
            .apply { setTypeface(typeface, Typeface.BOLD) }, 12)
        body.note(source)
        (body.parent as? View)?.scrollTo(0, 0)
        fun use(before: Int, value: String) {
            if (token != generation) return
            dispose()
            apply(at, before, value)
        }
        if (clipboard) panel.button("Insert translation", true) { use(0, result.text) }
        else {
            if (result.text != source) panel.button("Replace") { use(source.length, result.text) }
            panel.button("Add below", true) { use(0, "\n\n" + result.text) }
        }
    }
}
