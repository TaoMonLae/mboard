package org.eimg.mboard.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.view.View
import android.view.ViewGroup
import org.eimg.mboard.R
import kotlin.math.abs

/** A non-interactive layer inside the IME. The pressed key owns the pointer until lift. */
internal class KeyPopup(context: Context) : View(context) {
    private var source: KeyCap? = null
    private var preview = false
    private val anchor = Rect()
    private val bounds = Rect()
    private val ink = Paint(Paint.ANTI_ALIAS_FLAG)
    private val smile = context.getDrawable(R.drawable.ic_smile)!!.mutate()
    private var palette = context.colors
    private var columns = 1
    private var rows = 1
    private var cellW = 1f
    private var cellH = 1
    private var leftward = false
    private var leading = 0
    private val gap = context.dp(2)
    private var x0 = 0
    private var y0 = 0
    private var emoji = false
    var choices = emptyList<String>()
        private set
    var selected = 0
        private set

    init {
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    fun dismiss(key: KeyCap) {
        if (source !== key) return
        animate().cancel()
        source = null
        choices = emptyList()
        invalidate()
    }

    fun release(key: KeyCap) {
        if (source !== key || !preview) return
        animate().alpha(0f).setDuration(90).withEndAction { dismiss(key) }.start()
    }

    fun updatePreview(key: KeyCap, label: String) {
        if (source === key && preview) {
            choices = listOf(label)
            invalidate()
        }
    }

    fun show(key: KeyCap, values: List<String>, face: Boolean, colors: Palette, tap: Boolean = false) {
        // A new thumb may replace the visual preview without cancelling the first thumb's tap.
        // Keep a held alternate in control until it is released.
        if (source !== key && source != null && !preview) {
            if (tap) return
            source?.cancelTouch()
        }
        animate().cancel()
        alpha = 1f
        preview = tap
        source = key
        palette = colors
        choices = values
        selected = 0
        emoji = face
        key.getDrawingRect(anchor)
        (parent as ViewGroup).offsetDescendantRectToMyCoords(key, anchor)
        val available = (width - 2 * gap).coerceAtLeast(1)
        val count = values.size.coerceAtLeast(1)
        val strip = !tap && key.singleRowHold
        val preferred = when {
            key.contentDescription == "။" -> count
            count > 4 -> (count + 1) / 2
            else -> count
        }
        columns = if (strip) count else minOf(preferred, (available / context.dp(40)).coerceAtLeast(1))
        rows = (count + columns - 1) / columns
        // Anchor A and O on the previous strip, then share its width with the middle macron.
        val span = if (strip && count > 1) key.holdWidthInCells ?: columns else columns
        val unit = minOf(available / span, (key.width + context.dp(14)).coerceIn(context.dp(50), context.dp(60)))
        cellH = minOf(context.dp(48), key.height + context.dp(6), (height - 2 * gap) / rows).coerceAtLeast(1)
        // Fit the strip in the toolbar and keep digits at the right edge on both sides.
        if (strip) cellH = minOf(cellH, (anchor.top - 2 * gap).coerceAtLeast(1))
        leftward = !strip && !face && anchor.centerX() > width / 2
        // Extend right-side menus to the left without changing the short hold.
        leading = if (strip && count > 1) key.leadingHoldChoices else 0
        val start = if (leftward) columns - 1 else leading
        x0 = (anchor.centerX() - unit * start - unit / 2)
            .coerceIn(gap, (width - gap - span * unit).coerceAtLeast(gap))
        cellW = span * unit.toFloat() / columns
        y0 = (anchor.top - rows * cellH - gap).coerceAtLeast(gap)
        invalidate()
    }

    /** The closest row is the default row. Slide sideways on the key or up into the grid. */
    fun track(x: Float, y: Float, dx: Float, dy: Float) {
        val slop = context.dp(8)
        val next = if (choices.size < 2 || abs(dx) < slop && abs(dy) < slop) 0 else {
            val column = ((x + anchor.left - x0) / cellW).toInt().coerceIn(0, columns - 1)
            val row = if (abs(dy) < slop) rows - 1
                else ((y + anchor.top - y0) / cellH).toInt().coerceIn(0, rows - 1)
            val offset = if (leftward) columns - 1 - column else (column + columns - leading) % columns
            ((rows - 1 - row) * columns + offset).coerceAtMost(choices.lastIndex)
        }
        if (next != selected) {
            selected = next
            invalidate()
        }
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        source?.cancelTouch()
    }

    override fun onDraw(canvas: Canvas) {
        if (source == null) return
        val x = x0.toFloat()
        val y = y0.toFloat()
        val right = x + columns * cellW
        val bottom = y + rows * cellH
        val r = context.dp(14).toFloat()
        ink.color = 0x33000000
        canvas.drawRoundRect(x, y + gap, right, bottom + gap, r, r, ink)
        ink.color = palette.line
        canvas.drawRoundRect(x, y, right, bottom, r, r, ink)
        ink.color = palette.card or android.graphics.Color.BLACK
        canvas.drawRoundRect(x + 1, y + 1, right - 1, bottom - 1, r, r, ink)
        if (emoji) {
            val half = minOf(context.dp(15), cellH / 3)
            val cx = x0 + cellW.toInt() / 2
            val cy = y0 + cellH / 2
            smile.setTint(palette.ink)
            smile.setBounds(cx - half, cy - half, cx + half, cy + half)
            smile.draw(canvas)
            return
        }
        choices.forEachIndexed { i, value ->
            val col = if (leftward) columns - 1 - i % columns else (i + leading) % columns
            val l = x + col * cellW
            val t = y + (rows - 1 - i / columns) * cellH
            val active = choices.size > 1 && i == selected
            if (active) {
                ink.color = palette.accent
                canvas.drawRoundRect(l + gap, t + gap, l + cellW - gap, t + cellH - gap, r, r, ink)
            }
            ink.color = if (active) palette.onAccent else palette.ink
            val text = keyFace(value)
            ink.textSize = context.dp(if (preview) 32 else 27).toFloat()
            ink.getTextBounds(text, 0, text.length, bounds)
            ink.textSize *= minOf(1f, (cellW - gap * 4f) / bounds.width().coerceAtLeast(1),
                (cellH - gap * 4f) / bounds.height().coerceAtLeast(1))
            ink.getTextBounds(text, 0, text.length, bounds)
            canvas.drawText(text, l + cellW / 2f - bounds.exactCenterX(),
                t + cellH / 2f - bounds.exactCenterY(), ink)
        }
    }
}
