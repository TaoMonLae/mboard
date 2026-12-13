package org.eimg.mboard.ui

import android.annotation.SuppressLint
import android.content.Context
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
import org.eimg.mboard.engine.Dimensions
import org.eimg.mboard.engine.Layout

internal class Tool(val caption: String, val name: String = caption, val weight: Float = 1f,
    val highlighted: Boolean = false, val icon: Int = 0, val content: View? = null,
    val enabled: Boolean = true, val voice: Boolean = false, val hold: (() -> Unit)? = null,
    val tap: () -> Unit = {})

@SuppressLint("ViewConstructor")
internal class Keys(context: Context, private val prefs: Prefs, private val target: TouchTarget) :
    FrameLayout(context) {
    // Center the whole typing surface, including the toolbar and popup coordinates.
    // Measure after the outer IME has applied its navigation and cutout insets.
    private val body = object : FrameLayout(context) {
        override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
            val width = MeasureSpec.getSize(widthMeasureSpec)
            val limit = context.dp(Dimensions.MAX_TABLET_WIDTH)
            val spec = if (width > limit && tablet)
                MeasureSpec.makeMeasureSpec(limit, MeasureSpec.EXACTLY) else widthMeasureSpec
            super.onMeasure(spec, heightMeasureSpec)
        }
    }
    private val tablet = with(resources.configuration) { Dimensions.tablet(screenWidthDp, screenHeightDp) }
    private val bar = context.row()
    private val inline = FrameLayout(context)
    private val popup = KeyPopup(context)
    private val rows = context.column()
    private val header = FrameLayout(context)
    private val caps = mutableListOf<KeyCap>()
    private var tools: List<Tool> = emptyList()
    private var toolbarVersion = 0L
    private var toolColors: Palette? = null
    private var budget = 0
    private var style = -1
    private var current: Layout? = null
    var palette = context.colors
        private set
    var boardHeight = 0
        private set

    init {
        layoutDirection = LAYOUT_DIRECTION_LTR
        header.addView(bar, -1, -1)
        header.addView(inline, -1, -1)
        body.addView(context.column().apply {
            addView(header)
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
        caps.forEach { it.retire() }
        toolbar(emptyList())
    }

    val showingStrip get() = inline.childCount > 0

    fun strip(view: View?) {
        if (view != null && view.parent === inline) return
        if (view != null && childCount > 1) {
            removeViewAt(1)
            body.visibility = VISIBLE
        }
        inline.removeAllViews()
        if (view != null) inline.addView(view, -1, -1)
        updateHeader()
    }

    private fun updateHeader() {
        inline.visibility = if (showingStrip) VISIBLE else GONE
        bar.visibility = if (showingStrip) INVISIBLE else VISIBLE
    }

    fun panel(view: View?, height: Int = boardHeight) {
        if (childCount > 1 || view != null) cancelTouch()
        strip(null)
        if (childCount > 1) removeViewAt(1)
        body.visibility = if (view == null) VISIBLE else GONE
        if (view != null) addView(view, -1, height)
    }

    fun render(layout: Layout, force: Boolean = false, heightLimit: Int = 0) {
        if (!force && layout == current && budget == heightLimit) return
        val previous = current
        // Preserve the second pointer when a sentence capital is consumed.
        // Only normal Latin letter keys may be carried across a case change.
        if (!force && previous != null && !layout.my && !layout.numeric &&
            layout.layer == org.eimg.mboard.engine.Layer.LETTERS &&
            layout == previous.copy(shift = layout.shift) && budget == heightLimit &&
            caps.any { it.isPressed }) {
            val next = layout.rows().flatten()
            if (next.size == caps.size && caps.indices.all { i -> !caps[i].isPressed ||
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
        val size = Dimensions.forWindow(cfg.screenWidthDp, cfg.screenHeightDp, targetRows, prefs.taller)
        val fixed = context.dp(size.toolbar) + context.dp(4)
        val content = if (heightLimit > 0) (heightLimit - fixed).coerceAtLeast(lines.size)
            else if (tablet) context.dp(size.row * targetRows)
            else context.dp(size.row) * targetRows
        val id = prefs.theme
        if (force || style != id) {
            style = id
            palette = BoardStyle.palette(style, context)
            setBackgroundColor(palette.base)
            updateNavigationContrast()
            if (tools.isNotEmpty()) toolbar(tools)
            if (style == BoardStyle.PHOTO) Photos.load(context) {
                if (it != null && style == BoardStyle.PHOTO) background = PhotoBackground(it, prefs.focus)
            }
        }
        header.layoutParams = LinearLayout.LayoutParams(-1, context.dp(size.toolbar))
        rows.setPadding(context.dp(2), 0, context.dp(2), context.dp(4))
        val font = size.font - if (layout.my && prefs.small) 3 else 0
        val metrics = BurmeseMetrics(context, font)
        for ((index, line) in lines.withIndex()) {
            val strip = context.row()
            val height = content * (index + 1) / lines.size - content * index / lines.size
            rows.addView(strip, -1, height)
            for (key in line) {
                val cap = KeyCap(context, key, target, prefs, layout.field.sensitive, palette, font, popup, metrics, size.keyScale)
                caps += cap
                strip.weighted(cap, key.weight, height = -1)
            }
        }
        boardHeight = fixed + content
        // A full-size drawing layer must never claim the IME window's entire height.
        body.layoutParams = LayoutParams(-1, boardHeight, Gravity.CENTER_HORIZONTAL)
    }

    fun toolbar(tools: List<Tool>) {
        // Keep accessibility focus and avoid reinflating the idle strip for each keystroke.
        // Both recycled and fresh buttons look up the latest action by index.
        val same = toolColors == palette && this.tools.size == tools.size && tools.indices.all { i ->
            val a = this.tools[i]
            val b = tools[i]
            a.caption == b.caption && a.name == b.name && a.icon == b.icon &&
                a.weight == b.weight && a.highlighted == b.highlighted && a.content === b.content &&
                a.enabled == b.enabled && a.voice == b.voice && (a.hold == null) == (b.hold == null)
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
                if (showingStrip || body.visibility != VISIBLE || token != toolbarVersion) return null
                return this.tools.getOrNull(index)?.takeIf { it.enabled }
            }
            val invoke: () -> Unit = { currentTool()?.tap?.invoke() }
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
                } else context.iconButton(tool.icon, tool.name, if (tool.icon == R.drawable.ic_mic) palette.voiceTint else palette.ink, invoke).apply {
                    if (tablet) scaleType = ImageView.ScaleType.FIT_CENTER
                }
                button.isEnabled = tool.enabled
                if (!tool.enabled) button.alpha = .38f
                if (tool.weight == 0f) bar.addView(button, context.dp(46), -1)
                else bar.weighted(button, tool.weight, height = -1)
                continue
            }
            val button = Button(context).apply {
                isAllCaps = false
                contentDescription = tool.name
                text = tool.caption
                setTextColor(if (tool.voice) palette.voiceTint else if (tool.highlighted) palette.accent else palette.ink)
                setAutoSizeTextTypeUniformWithConfiguration(12, 18, 1, TypedValue.COMPLEX_UNIT_DIP)
                minWidth = 0
                minHeight = 0
                maxLines = 1
                ellipsize = android.text.TextUtils.TruncateAt.END
                setPadding(context.dp(3), 0, context.dp(3), 0)
                gravity = Gravity.CENTER
                background = context.ripple(if (tool.highlighted) palette.soft else 0, 24)
                stateListAnimator = null
                isSoundEffectsEnabled = false
                isEnabled = tool.enabled
                if (!tool.enabled) alpha = .45f
                setOnClickListener { invoke() }
                if (tool.hold != null) {
                    setOnLongClickListener {
                        // Consume stale holds too. Android otherwise asks the detached view for a context menu.
                        currentTool()?.hold?.invoke()
                        true
                    }
                    ViewCompat.replaceAccessibilityAction(this, AccessibilityActionCompat.ACTION_LONG_CLICK,
                        "Review dictation") { _, _ -> performLongClick() }
                }
            }
            bar.weighted(button, tool.weight, height = -1)
        }
    }
}
