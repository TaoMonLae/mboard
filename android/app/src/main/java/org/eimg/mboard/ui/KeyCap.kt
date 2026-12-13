package org.eimg.mboard.ui

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.drawable.InsetDrawable
import android.os.Bundle
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.Button
import org.eimg.mboard.engine.Command
import org.eimg.mboard.engine.Key
import kotlin.math.abs

internal interface TouchTarget {
    fun accept(key: Key, alternate: String? = null)
    fun feedback(alternate: Boolean)
    fun moveCursor(steps: Int)
    fun switchLanguage()
    fun preview(choices: List<String>, selected: Int)
}

/** Per-key native accessibility node. Painted gaps stay inside its touch area. */
@SuppressLint("ViewConstructor")
internal class KeyCap(
    context: Context, private val key: Key, private val target: TouchTarget,
    private val prefs: Prefs, private val privateField: Boolean,
    palette: Palette, font: Int
) : Button(context) {
    private val hint = if (prefs.hints && !privateField) key.choices.firstOrNull() else null
    private val ink = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = palette.muted
        textSize = context.dp(10).toFloat()
        textAlign = Paint.Align.RIGHT
    }
    private val delay = prefs.hold
    private val space = key.command == Command.SPACE
    private val delete = key.command == Command.DELETE
    private var downX = 0f
    private var downY = 0f
    private var origin = 0f
    private var held = false
    private var swiped = false
    private var expanded = false
    private var selectedIndex = 0
    private var direction = 1

    init {
        val special = key.command != Command.TYPE
        val face = when {
            key.active -> palette.accent
            special -> palette.soft
            else -> palette.card
        }
        isAllCaps = false
        isSoundEffectsEnabled = false
        isHapticFeedbackEnabled = false
        text = key.label
        contentDescription = key.name
        setTextColor(if (key.active) palette.onAccent else palette.ink)
        gravity = Gravity.CENTER
        minWidth = 0
        minHeight = 0
        setPadding(context.dp(3), if (hint != null) context.dp(6) else 0, context.dp(3), 0)
        maxLines = 1
        setHorizontallyScrolling(false)
        val size = if (special && key.label.length > 1) minOf(17, font) else font
        setAutoSizeTextTypeUniformWithConfiguration(9, size.coerceAtLeast(10), 1,
            TypedValue.COMPLEX_UNIT_DIP)
        background = InsetDrawable(context.ripple(face, 7), context.dp(2), context.dp(2),
            context.dp(2), context.dp(2))
        stateListAnimator = null
        setOnClickListener { target.accept(key) }
        if (key.choices.isNotEmpty()) setOnLongClickListener {
            target.accept(key, key.choices.first())
            true
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        hint?.let {
            if (height >= context.dp(38)) {
                ink.textSize = context.dp(10).toFloat()
                if (ink.measureText(it) > width * 0.52f) ink.textSize *= width * 0.52f / ink.measureText(it)
                canvas.drawText(it, width - context.dp(5).toFloat(), context.dp(12).toFloat(), ink)
            }
        }
    }

    override fun onInitializeAccessibilityNodeInfo(info: AccessibilityNodeInfo) {
        super.onInitializeAccessibilityNodeInfo(info)
        key.choices.forEachIndexed { i, label ->
            info.addAction(AccessibilityNodeInfo.AccessibilityAction(ALTERNATE + i, label))
        }
    }

    override fun performAccessibilityAction(action: Int, args: Bundle?): Boolean {
        if (action - ALTERNATE in key.choices.indices) {
            target.accept(key, key.choices[action - ALTERNATE])
            return true
        }
        return super.performAccessibilityAction(action, args)
    }

    private val repeat = object : Runnable {
        override fun run() {
            if (isPressed && isShown) {
                target.accept(key)
                postDelayed(this, 68)
            }
        }
    }
    private val expand = Runnable {
        if (isPressed && isShown && held && !privateField && key.choices.size > 1) {
            expanded = true
            target.preview(key.choices, 0)
        }
    }
    private val hold = Runnable {
        if (isPressed && isShown && !swiped) {
            held = true
            target.feedback(true)
            if (!space && !privateField) {
                target.preview(key.choices.take(1), 0)
                postDelayed(expand, delay)
            }
        }
    }

    fun cancelTouch() {
        removeCallbacks(hold)
        removeCallbacks(expand)
        removeCallbacks(repeat)
        isPressed = false
        if (held && !space && !privateField) target.preview(emptyList(), 0)
        held = false
        swiped = false
        expanded = false
        selectedIndex = 0
    }

    override fun onDetachedFromWindow() {
        cancelTouch()
        super.onDetachedFromWindow()
    }

    override fun performClick() = super.performClick()

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                cancelTouch()
                isPressed = true
                drawableHotspotChanged(event.x, event.y)
                downX = event.rawX
                origin = downX
                downY = event.rawY
                direction = if (downX > resources.displayMetrics.widthPixels / 2) -1 else 1
                if (delete) {
                    performClick()
                    postDelayed(repeat, delay + 120)
                } else if (space || key.choices.isNotEmpty()) postDelayed(hold, delay)
            }
            MotionEvent.ACTION_MOVE -> {
                if (!isPressed) return true
                val dx = event.rawX - downX
                val dy = event.rawY - downY
                when {
                    space && abs(dy) > maxOf(context.dp(22).toFloat(), abs(dx)) -> cancelTouch()
                    space && held -> {
                        val steps = ((event.rawX - origin) / context.dp(13)).toInt()
                        if (steps != 0) {
                            target.moveCursor(steps.coerceIn(-8, 8))
                            origin += steps * context.dp(13)
                        }
                    }
                    space -> if (abs(dx) >= context.dp(34)) swiped = true
                    abs(dy) > height * 1.4f -> cancelTouch()
                    expanded -> {
                        val step = minOf(context.dp(32), resources.displayMetrics.widthPixels /
                            (key.choices.size * 2)).coerceAtLeast(context.dp(13))
                        val index = ((direction * dx + step / 2) / step).toInt()
                            .coerceIn(key.choices.indices)
                        if (index != selectedIndex) {
                            selectedIndex = index
                            target.preview(key.choices, index)
                        }
                    }
                    !held && (event.x < -width / 2f || event.x > width * 1.5f ||
                        abs(dy) > height * 0.8f) -> cancelTouch()
                }
            }
            MotionEvent.ACTION_UP -> {
                if (!isPressed) return true
                val swipe = swiped
                val long = held
                val choice = selectedIndex
                cancelTouch()
                when {
                    delete -> Unit
                    swipe -> target.switchLanguage()
                    long && !space -> target.accept(key, key.choices[choice])
                    !long -> performClick()
                }
            }
            MotionEvent.ACTION_CANCEL -> cancelTouch()
        }
        return true
    }

    companion object { private const val ALTERNATE = 0x01090000 }
}
