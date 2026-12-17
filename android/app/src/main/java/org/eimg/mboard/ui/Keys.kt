package org.eimg.mboard.ui

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Typeface
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ImageView
import org.eimg.mboard.R
import androidx.core.view.ViewCompat
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat.AccessibilityActionCompat
import org.eimg.mboard.engine.Command
import org.eimg.mboard.engine.Dimensions
import org.eimg.mboard.engine.Calculator
import org.eimg.mboard.engine.Layout
import kotlin.math.roundToInt

internal class Tool(val caption: String, val name: String = caption, val weight: Float = 1f,
    val undo: Boolean = false, val icon: Int = 0, val content: View? = null,
    val enabled: Boolean = true, val hold: Hold? = null, val calculation: Boolean = false,
    val copyTime: Long? = null,
    val tap: () -> Unit = {}) {
    class Hold(val name: String, val action: () -> Unit)
}

@SuppressLint("ViewConstructor")
internal class Keys(context: Context, private val prefs: Prefs, private val target: TouchTarget) :
    FrameLayout(context) {
    // Center the whole typing surface, including the toolbar and popup coordinates.
    // Measure after the outer IME has applied its navigation and cutout insets.
    private val body = object : FrameLayout(context) {
        override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
            val width = MeasureSpec.getSize(widthMeasureSpec)
            val limit = context.dp(Dimensions.MAX_TABLET_WIDTH)
            // Resolve before measuring the toolbar so a narrower IME never
            // draws a frame with the wide set of actions.
            val wide = tablet && width >= context.dp(Dimensions.WIDE_PANEL_WIDTH) && floating == null
            if (wideToolbar != wide) {
                wideToolbar = wide
                toolbarWidthChanged?.invoke()
            }
            val spec = if (width > limit && tablet)
                MeasureSpec.makeMeasureSpec(limit, MeasureSpec.EXACTLY) else widthMeasureSpec
            super.onMeasure(spec, heightMeasureSpec)
        }
    }
    private val tablet = context.tabletWindow
    var wideToolbar = false
        private set
    var toolbarWidthChanged: (() -> Unit)? = null
    private val bar = context.row()
    private val popup = KeyPopup(context)
    private val rows = context.column()
    private val stack = context.column()
    private var inputPanel: View? = null
    private val caps = mutableListOf<KeyCap>()
    private var tools: List<Tool> = emptyList()
    private var toolbarVersion = 0L
    private var toolColors: Palette? = null
    private var budget = 0
    private var style = -1
    private var current: Layout? = null
    private lateinit var dimensions: Dimensions
    var palette = context.colors
        private set
    private var normalHeight = 0
    var floating: FloatingBoard? = null
        private set
    private val container: FrameLayout get() = floating?.content ?: this
    val boardHeight get() = floating?.content?.height?.takeIf { it > 0 } ?: normalHeight

    // Only the top-level IME can float. Emoji search also uses Keys.
    fun setFloating(enabled: Boolean, dock: () -> Unit) {
        if (enabled == (floating != null)) return
        cancelTouch()
        container.removeView(body)
        floating?.let { removeView(it) }
        background = null
        floating = if (enabled) FloatingBoard(context, prefs, dock).also { addView(it, -1, -1) } else null
        container.addView(body)
        style = -1
        requestLayout()
    }

    fun keepOpaque(value: Boolean, recording: Boolean = false) {
        floating?.keepOpaque(value || showingPanel || inputPanel != null, recording)
    }

    init {
        layoutDirection = LAYOUT_DIRECTION_LTR
        body.addView(stack.apply {
            addView(bar)
            addView(rows)
        })
        body.addView(popup, -1, -1)
        addView(body)
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        updateNavigationContrast()
        // A theme change can replace the input view inside an already-inset IME window.
        if (android.os.Build.VERSION.SDK_INT >= 35 && context is android.inputmethodservice.InputMethodService) {
            requestApplyInsets()
        }
    }

    private fun updateNavigationContrast() {
        if (android.os.Build.VERSION.SDK_INT < 35 || !isAttachedToWindow ||
            context !is android.inputmethodservice.InputMethodService) return
        val flag = android.view.WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
        val light = android.graphics.Color.luminance(palette.base) > .5f
        windowInsetsController?.setSystemBarsAppearance(if (light) flag else 0, flag)
    }

    fun cancelTouch() = caps.forEach { it.cancelTouch() }

    fun retire() {
        toolbarWidthChanged = null
        caps.forEach { it.retire() }
        toolbar(emptyList())
    }

    val showingPanel get() = container.childCount > 1

    // Keep the regular toolbar, keyboard geometry and tablet width for handwriting.
    fun inputPanel(view: View?) {
        if (view === inputPanel) return
        cancelTouch()
        inputPanel?.let(stack::removeView)
        inputPanel = view
        stack.isMotionEventSplittingEnabled = view == null
        rows.visibility = if (view == null) VISIBLE else GONE
        if (view != null) stack.addView(view, LinearLayout.LayoutParams(-1, 0, 1f))
        keepOpaque(false)
    }

    fun panel(view: View?, height: Int = boardHeight) {
        if (showingPanel || view != null) cancelTouch()
        if (showingPanel) container.removeViewAt(1)
        body.visibility = if (view == null) VISIBLE else GONE
        if (view != null) container.addView(view, -1, if (floating == null) height else -1)
        keepOpaque(false)
    }

    fun limit(setting: Adjustment): Int {
        val language = setting.my ?: return 150
        val layout = current ?: return setting.portraitLimit(context, prefs)
        val cap = caps.firstOrNull() ?: return setting.portraitLimit(context, prefs)
        if (cap.width == 0 || cap.height == 0) return setting.portraitLimit(context, prefs)
        return context.labelLimit(language, dimensions, cap.width, cap.height, prefs.hints && !layout.field.sensitive)
    }

    fun preview(controls: Resize?) {
        body.importantForAccessibility = if (controls == null) IMPORTANT_FOR_ACCESSIBILITY_AUTO
            else IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        if (controls != null) {
            cancelTouch()
            floating?.keepOpaque(true)
            container.addView(object : FrameLayout(context) {
                init {
                    isClickable = true
                    addView(controls, -1, -2)
                }

                override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
                    super.onLayout(changed, left, top, right, bottom)
                    if (changed && controls.setting.my != null) controls.updateLimit(limit(controls.setting))
                    // Keep rows in their real positions, hiding any cut through by the slider.
                    for (index in 0 until rows.childCount) {
                        val row = rows.getChildAt(index)
                        row.alpha = if (rows.top + row.top >= controls.bottom) 1f else 0f
                    }
                }
            }, -1, -1)
        } else {
            for (index in 0 until rows.childCount) rows.getChildAt(index).alpha = 1f
            panel(null)
        }
    }

    fun render(layout: Layout, force: Boolean = false, heightLimit: Int = 0, draft: Int? = null,
               labelPercent: Int? = null) {
        if (draft == null && labelPercent == null && !force && layout == current && budget == heightLimit) return
        val previous = current
        // Preserve the second pointer when a sentence capital is consumed.
        // Keep a held cursor key repeating when it crosses a sentence boundary.
        if (draft == null && labelPercent == null && !force && previous != null && !layout.my && !layout.numeric &&
            layout.layer == org.eimg.mboard.engine.Layer.LETTERS &&
            layout == previous.copy(shift = layout.shift) && budget == heightLimit &&
            caps.any { it.isPressed }) {
            val next = layout.rows().flatten()
            if (next.size == caps.size && caps.indices.all { i -> !caps[i].isPressed ||
                    next[i].command == Command.CURSOR_LEFT || next[i].command == Command.CURSOR_RIGHT ||
                    next[i].label.singleOrNull()?.lowercaseChar()?.let { it in 'a'..'z' } == true }) {
                caps.indices.forEach { i -> caps[i].updateLetter(next[i]) }
                current = layout
                return
            }
        }
        budget = heightLimit
        cancelTouch()
        current = layout
        caps.forEach { it.retire() }
        caps.clear()
        rows.removeAllViews()
        val lines = layout.rows()
        val cfg = resources.configuration
        // Reserve the same total space across languages and punctuation pages.
        // Distribute rounding pixels instead of clipping the last row of emoji search.
        val targetRows = if (layout.numeric) lines.size else if (layout.numberRow) 6 else 5
        val size = if (floating != null) Dimensions(40, 40, 21)
            else Dimensions.forWindow(cfg.screenWidthDp, cfg.screenHeightDp, targetRows, draft ?: prefs.heightPercent)
        dimensions = size
        val fixed = context.dp(size.toolbar) + context.dp(4)
        val content = if (heightLimit > 0) (heightLimit - fixed).coerceAtLeast(lines.size)
            else if (tablet) context.dp(size.row * targetRows)
            else context.dp(size.row) * targetRows
        val id = prefs.theme
        if (force || style != id) {
            style = id
            palette = BoardStyle.palette(style, context)
            container.setBackgroundColor(palette.base)
            floating?.palette(palette)
            updateNavigationContrast()
            if (tools.isNotEmpty()) toolbar(tools)
            if (style == BoardStyle.PHOTO) Photos.load(context) {
                if (it != null && style == BoardStyle.PHOTO) container.background = PhotoBackground(it, prefs.focus)
            }
        }
        bar.layoutParams = LinearLayout.LayoutParams(-1, context.dp(size.toolbar))
        rows.setPadding(context.dp(2), 0, context.dp(2), context.dp(4))
        val percent = labelPercent ?: prefs.labelPercent(layout.my)
        val font = (size.font * percent / 100f).roundToInt()
        val metrics = BurmeseMetrics(context, font)
        for ((index, line) in lines.withIndex()) {
            val strip = context.row()
            val height = content * (index + 1) / lines.size - content * index / lines.size
            if (floating == null) rows.addView(strip, -1, height)
            else rows.addView(strip, LinearLayout.LayoutParams(-1, 0, 1f))
            for (key in line) {
                val cap = KeyCap(context, key, target, prefs, layout.field.sensitive, palette, font, popup, metrics, size.keyScale, size.font)
                caps += cap
                strip.weighted(cap, key.weight, height = -1)
            }
        }
        normalHeight = fixed + content
        body.layoutParams = LayoutParams(-1, if (floating == null) normalHeight else -1, Gravity.CENTER_HORIZONTAL)
    }

    fun toolbar(tools: List<Tool>) {
        // Keep accessibility focus and avoid reinflating the idle strip for each keystroke.
        // Both recycled and fresh buttons look up the latest action by index.
        val same = toolColors == palette && this.tools.size == tools.size && tools.indices.all { i ->
            val a = this.tools[i]
            val b = tools[i]
            a.caption == b.caption && a.name == b.name && a.icon == b.icon &&
                a.weight == b.weight && a.undo == b.undo && a.copyTime == b.copyTime && a.content === b.content &&
                a.enabled == b.enabled && a.hold?.name == b.hold?.name && a.calculation == b.calculation
        }
        this.tools = tools
        if (same) return
        toolColors = palette
        val token = ++toolbarVersion
        bar.removeAllViews()
        for ((index, tool) in tools.withIndex()) {
            if (tool.content != null) {
                if (tool.weight == 0f) bar.addView(tool.content, context.dp(46), -1)
                else bar.weighted(tool.content, tool.weight, height = -1)
                continue
            }
            fun currentTool(): Tool? {
                if (showingPanel || token != toolbarVersion) return null
                return this.tools.getOrNull(index)?.takeIf { it.enabled }
            }
            val invoke: () -> Unit = { currentTool()?.tap?.invoke() }
            fun View.bindHold() {
                val hold = tool.hold ?: return
                setOnLongClickListener {
                    // Consume stale holds without opening a context menu on a detached view.
                    currentTool()?.hold?.action?.invoke()
                    true
                }
                ViewCompat.replaceAccessibilityAction(this, AccessibilityActionCompat.ACTION_LONG_CLICK,
                    hold.name) { _, _ -> performLongClick() }
            }
            if (tool.icon != 0) {
                val button = if (tool.icon == R.drawable.mboard_mask) context.row().apply {
                    gravity = Gravity.CENTER
                    contentDescription = tool.name
                    isFocusable = true
                    isSoundEffectsEnabled = false
                    background = context.ripple(0, 16)
                    addView(ImageView(context).apply {
                        setImageResource(tool.icon)
                        setColorFilter(palette.ink)
                        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
                    }, context.dp(36), context.dp(36))
                    addView(ImageView(context).apply {
                        setImageResource(R.drawable.ic_down)
                        setColorFilter(palette.ink)
                        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
                    }, LinearLayout.LayoutParams(context.dp(14), context.dp(14)).apply {
                        // The launcher mask includes transparent padding on both sides.
                        marginStart = -context.dp(5)
                    })
                    setOnClickListener { invoke() }
                } else context.iconButton(tool.icon, tool.name, palette.ink, invoke).apply {
                    if (tablet) {
                        scaleType = ImageView.ScaleType.FIT_CENTER
                        val inset = context.dp(if (floating == null) 8 else 9)
                        setPadding(inset, inset, inset, inset)
                    }
                }
                button.isEnabled = tool.enabled
                button.bindHold()
                if (!tool.enabled) button.alpha = .38f
                if (tool.weight == 0f) bar.addView(button, context.dp(46), -1)
                else bar.weighted(button, tool.weight, height = -1)
                continue
            }
            if (tool.copyTime != null) {
                val paste = context.row().apply {
                    gravity = Gravity.CENTER
                    contentDescription = tool.name
                    background = context.ripple(0, 20)
                    isSoundEffectsEnabled = false
                    isFocusable = true
                    addView(ImageView(context).apply {
                        setImageResource(R.drawable.ic_clipboard)
                        setColorFilter(palette.ink)
                    }, context.dp(18), context.dp(18))
                    addView(android.widget.TextView(context).apply {
                        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
                        text = tool.caption
                        setTextColor(palette.ink)
                        setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15f)
                        setPadding(context.dp(6), 0, 0, 0)
                    })
                    setOnClickListener { invoke() }
                }
                bar.weighted(paste, tool.weight, height = -1)
                continue
            }
            val button = Button(context).apply {
                isAllCaps = false
                contentDescription = tool.name
                text = tool.caption
                if (tool.calculation) {
                    addOnLayoutChangeListener { _, left, _, right, _, oldLeft, _, oldRight, _ ->
                        if (right - left == oldRight - oldLeft) return@addOnLayoutChangeListener
                        val available = right - left - compoundPaddingLeft - compoundPaddingRight
                        val measure = android.text.TextPaint(paint).apply { textSize = context.dp(12).toFloat() }
                        text = Calculator.preview(tool.name) { measure.measureText(it) <= available }
                    }
                }
                setTextColor(palette.ink)
                if (tool.undo) typeface = Typeface.DEFAULT
                setAutoSizeTextTypeUniformWithConfiguration(12, if (tool.undo) 14 else 18, 1, TypedValue.COMPLEX_UNIT_DIP)
                minWidth = 0
                minHeight = 0
                maxLines = 1
                ellipsize = android.text.TextUtils.TruncateAt.END
                setPadding(context.dp(3), 0, context.dp(3), 0)
                gravity = Gravity.CENTER
                background = context.ripple(0, 24)
                stateListAnimator = null
                isSoundEffectsEnabled = false
                isEnabled = tool.enabled
                if (!tool.enabled) alpha = .45f
                setOnClickListener { invoke() }
                bindHold()
            }
            bar.weighted(button, tool.weight, height = -1)
        }
    }
}
