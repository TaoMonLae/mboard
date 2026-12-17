package org.eimg.mboard.ui

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.os.Build
import android.view.MotionEvent
import android.view.View
import com.google.mlkit.vision.digitalink.common.Point
import com.google.mlkit.vision.digitalink.recognition.Ink

/** One line in a fixed coordinate space so rotating the device preserves the ink. */
@SuppressLint("ViewConstructor") // Created in code with the active drawing session.
internal class WritingPad(context: Context, private val session: InkSession) : View(context) {
    private val pen = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = context.colors.ink
        strokeWidth = 3f
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        style = Paint.Style.STROKE
    }
    private val guide = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = context.colors.line
        strokeWidth = 1f
        pathEffect = DashPathEffect(floatArrayOf(5f, 5f), 0f)
    }
    private val hint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = context.colors.muted
        textAlign = Paint.Align.CENTER
        textSize = 16f
    }
    private var pointer = -1
    private val current = mutableListOf<Ink.Point>()
    private val path = Path()
    private val scale get() = width / WIDTH

    init {
        background = context.tile(context.colors.card, 20)
        clipToOutline = true
        contentDescription = "Write one line here with a finger or stylus"
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        setMeasuredDimension(w, w / 2)
    }

    override fun onDraw(canvas: Canvas) {
        canvas.scale(scale, scale)
        canvas.drawLine(12f, 120f, WIDTH - 12, 120f, guide)
        for (x in session.boundaries) canvas.drawLine(x, 12f, x, HEIGHT - 12, guide)
        if (session.strokes.isEmpty() && current.isEmpty()) {
            canvas.drawText("ဒီမှာ ရေးပါ  ·  Write here", WIDTH / 2, 96f, hint)
        }
        fun draw(points: List<Point>) {
            if (points.isEmpty()) return
            val start = points.first()
            canvas.drawPoint(start.x, start.y, pen)
            path.rewind()
            path.moveTo(start.x, start.y)
            for (point in points) path.lineTo(point.x, point.y)
            canvas.drawPath(path, pen)
        }
        for (stroke in session.strokes) draw(stroke.pointsInGlobalCoordinates)
        draw(current)
    }

    @SuppressLint("ClickableViewAccessibility") // Raw stroke input, no click action.
    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (event.actionMasked == MotionEvent.ACTION_DOWN) {
            parent.requestDisallowInterceptTouchEvent(true)
            pointer = event.getPointerId(0)
            current.clear()
            session.beginStroke()
        }
        val index = event.findPointerIndex(pointer)
        if (index < 0 || event.actionMasked == MotionEvent.ACTION_CANCEL) {
            finishStroke(false)
            return true
        }
        fun point(x: Float, y: Float, time: Long) {
            current.add(Ink.Point.create((x / scale).coerceIn(0f, WIDTH), (y / scale).coerceIn(0f, HEIGHT), time))
        }
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE -> {
                for (i in 0 until event.historySize) {
                    point(event.getHistoricalX(index, i), event.getHistoricalY(index, i), event.getHistoricalEventTime(i))
                }
                point(event.getX(index), event.getY(index), event.eventTime)
                invalidate()
            }
            MotionEvent.ACTION_POINTER_UP, MotionEvent.ACTION_UP -> if (event.actionIndex == index) {
                point(event.getX(index), event.getY(index), event.eventTime)
                finishStroke(Build.VERSION.SDK_INT < 33 || event.flags and MotionEvent.FLAG_CANCELED == 0)
            }
        }
        return true
    }

    private fun finishStroke(commit: Boolean) {
        if (pointer < 0) return
        pointer = -1
        parent.requestDisallowInterceptTouchEvent(false)
        val stroke = if (commit) Ink.Stroke.builder().apply { current.forEach(::addPoint) }.build() else null
        current.clear()
        session.finishStroke(stroke)
        invalidate()
    }

    companion object {
        const val WIDTH = 360f
        const val HEIGHT = 180f
    }
}
